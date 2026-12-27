package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.struct.QueryStruct;
import com.bedrockk.molang.runtime.value.StringValue;
import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.interpreter.Effect;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectContext;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.api.moves.animations.ActionEffects;
import com.cobblemon.mod.common.api.moves.animations.keyframes.ActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.AddHoldsActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.AnimationActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.EntitySoundActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.RemoveHoldsActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.SequenceActionEffectKeyframe;
import com.cobblemon.mod.common.api.scheduling.SchedulingFunctionsKt;
import com.cobblemon.mod.common.battles.MoveTarget;
import com.cobblemon.mod.common.battles.dispatch.DispatchResultKt;
import com.cobblemon.mod.common.battles.dispatch.InstructionSet;
import com.cobblemon.mod.common.battles.dispatch.InterpreterInstruction;
import com.cobblemon.mod.common.battles.dispatch.WaitDispatch;
import com.cobblemon.mod.common.battles.interpreter.instructions.ActivateInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.EndInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.FormeChangeInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.HealInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.SingleTurnInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.StatusInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.TurnInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoves;
import kotlin.Unit;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** The Mega fight's move effects in ordinary battles, for moves nothing else animates. */
public final class BattleMoves {
    static final int BACK = 3;
    static final int FIGHT = 4;
    static final int CHANGES = 5;
    private static final ResourceLocation GENERIC = ResourceLocation.fromNamespaceAndPath("cobblemon", "generic_move");
    private static final String GATHERS = "status";
    private static final double FORM_CHANGE_SECONDS = 0.55;

    record Used(String move, int user, List<Integer> targets, List<Integer> results, int foe, int turn, float hit, int times, String as)
            implements CustomPacketPayload {
        static final Type<Used> TYPE = new Type<>(RaidDenPlus.id("battle_move_used"));
        static final StreamCodec<RegistryFriendlyByteBuf, Used> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUtf(p.move);
            buf.writeVarInt(p.user);
            buf.writeCollection(p.targets, (b, id) -> b.writeVarInt(id));
            buf.writeCollection(p.results, (b, r) -> b.writeVarInt(r));
            buf.writeVarInt(p.foe);
            buf.writeVarInt(p.turn);
            buf.writeFloat(p.hit);
            buf.writeVarInt(p.times);
            buf.writeUtf(p.as);
        }, buf -> new Used(buf.readUtf(), buf.readVarInt(), buf.readList(b -> b.readVarInt()), buf.readList(b -> b.readVarInt()),
                buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readVarInt(), buf.readUtf()));

        @Override
        public Type<Used> type() {
            return TYPE;
        }

        BattleStage.Result result(int i) {
            BattleStage.Result[] all = BattleStage.Result.values();
            return i >= 0 && i < results.size() && results.get(i) >= 0 && results.get(i) < all.length ? all[results.get(i)]
                    : BattleStage.Result.HIT;
        }
    }

    private record Halfway(PokemonBattle battle, BattlePokemon who, PokemonEntity entity, String move, boolean left, int until,
            @Nullable BattleMessage said) {
        boolean over() {
            BattleMessage now = battle.getMinorBattleActions().get(who.getUuid());
            return battle.getEnded() || entity.isRemoved() || who.getHealth() <= 0 || battle.getTurn() >= until
                    || now != null && now != said && now.getId().equals("cant");
        }
    }

    private record Coming(PokemonBattle battle, String move, String as, String spot, PokemonEntity user, int until) {
    }

    private record Read(MoveInstruction move, BattleOutcome came, int turn, String as) {
    }

    private static final List<Halfway> HALFWAY = new ArrayList<>();
    private static final List<Coming> COMING = new ArrayList<>();
    private static @Nullable Read read;
    private static final double SAID = 1;
    private static final double READIED = 1.5;

    private BattleMoves() {
    }

    static void register() {
        Packets.toClient(Used.TYPE, Used.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            for (Iterator<Halfway> it = HALFWAY.iterator(); it.hasNext();) {
                Halfway h = it.next();
                if (!h.over()) continue;
                it.remove();
                back(h.entity);
            }
            COMING.removeIf(c -> c.battle.getEnded() || c.battle.getTurn() >= c.until);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            HALFWAY.clear();
            COMING.clear();
            read = null;
        });
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> preload());
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            if (event.getPlayer() == null) preload();
        });
        if (DevBuild.on()) BattleMovesDev.register();
    }

    private static void preload() {
        ZaMoves.get("");
        BattleMoveTable.get("");
        MoveSounds.preload();
        MoveFx.own("", null);
    }

    static boolean shown(String id, PokemonEntity user) {
        return (BattleMoveTable.shown(id, user) || ZaMoves.get(id) != null) && MoveFx.own(id, user) == null
                && KeptAnims.alone(id, user) <= 0
                && !BattleMoveTable.own(id, user.getPokemon().getSpecies().getResourceIdentifier().getPath());
    }

    private static boolean leaves(@Nullable BattleMove b) {
        return b != null && b.user().leaves() && b.waits();
    }

    private static Read read(MoveInstruction move, PokemonBattle battle, BattlePokemon user, PokemonEntity at, String id) {
        if (read != null && read.move == move) return read;
        BattleOutcome came = BattleOutcome.of(move, battle);
        Halfway was = null;
        for (Halfway h : HALFWAY) {
            if (h.entity == at) was = h;
        }
        HALFWAY.remove(was);
        boolean shown = shown(id, at);
        boolean goes = shown && !came.failed;
        boolean second = was != null && goes && was.move.equals(id);
        if (was != null && !second) back(at);
        int turn = !goes ? UserPath.WHOLE
                : came.charging || came.begins && (BattleParts.STORES.contains(id) || BattleParts.STRIKES.contains(id))
                        || BattleParts.LINGERS.contains(id) ? UserPath.GO : second ? UserPath.COME : UserPath.WHOLE;
        if (turn == UserPath.GO && !BattleParts.apart(id))
            halfway(battle, user, at, id, leaves(BattleMoveTable.get(id)), came.charging ? 2 : 4);
        return read = new Read(move, came, turn, BattleMoveTable.as(id, word(move.getMessage(), id), at));
    }

    static String word(BattleMessage said, String id) {
        String anim = said.optionalArgument("anim");
        String type = said.optionalArgument("type");
        String called = anim == null ? "" : plain(anim);
        if (called.startsWith(id) && called.length() > id.length()) return called.substring(id.length());
        return type == null || id.equals("terablast") ? "" : plain(type);
    }

    private static String plain(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static void halfway(PokemonBattle battle, BattlePokemon user, PokemonEntity at, String id, boolean left, int turns) {
        HALFWAY.removeIf(h -> h.entity == at);
        HALFWAY.add(new Halfway(battle, user, at, id, left, battle.getTurn() + turns, battle.getMinorBattleActions().get(user.getUuid())));
    }

    public static void used(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target) {
        try {
            String id = move.getEffect().getId().toLowerCase(Locale.ROOT);
            BattlePokemon user = move.getUserPokemon();
            PokemonEntity at = user == null ? null : user.getEntity();
            if (at == null) return;
            Read r = read(move, battle, user, at, id);
            BattleOutcome came = r.came;
            if (came.failed || !shown(id, at)) return;
            BattleMove b = BattleMoveTable.get(id, r.as);
            List<BattlePokemon> on;
            if (hitsEveryone(id, b)) {
                on = others(battle, user);
            } else if (!came.charging) {
                on = targets(move, battle, target, came);
            } else {
                on = b != null && b.carry() && came.taken != null ? List.of(came.taken) : List.of();
            }
            List<Integer> ids = new ArrayList<>();
            List<Integer> results = new ArrayList<>();
            for (BattlePokemon t : on) {
                if (t.getEntity() != null && t.getEntity() != at && !ids.contains(t.getEntity().getId())) {
                    ids.add(t.getEntity().getId());
                    results.add(came.on(t).ordinal());
                }
            }
            if (BattleParts.STRIKES.contains(id) && came.begins && !on.isEmpty()) coming(battle, id, r.as, on.getFirst(), at, 3);
            if (id.equals("wish")) {
                coming(battle, id, r.as, user, at, 2);
            } else if (id.equals("yawn") && !on.isEmpty()) {
                coming(battle, id, r.as, on.getFirst(), at, 2);
            }
            Used used = new Used(id, at.getId(), ids, results, foe(battle, user), r.turn, (float) hit(b, id, at, on, r.turn), came.times,
                    r.as);
            RaidDenPlus.LOGGER.debug("{} shown in a battle: {}", id, used);
            send(at, used);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't show a move's effect in a battle", e);
        }
    }

    private static void coming(PokemonBattle battle, String id, String as, BattlePokemon on, PokemonEntity user, int turns) {
        for (var slot : battle.getActivePokemon()) {
            if (slot.getBattlePokemon() == on) {
                COMING.removeIf(c -> c.battle == battle && c.move.equals(id) && c.spot.equals(slot.getPNX()));
                COMING.add(new Coming(battle, id, as, slot.getPNX(), user, battle.getTurn() + turns));
                return;
            }
        }
    }

    public static void message(InstructionSet all, InterpreterInstruction from, PokemonBattle battle) {
        if (from instanceof SingleTurnInstruction s && BattleParts.READIES.contains(BattleOutcome.named(s.getMessage()))) {
            part(battle, () -> readies(battle, s.getMessage(), BattleOutcome.named(s.getMessage())));
        } else if (from instanceof ActivateInstruction a && BattleParts.STORES.contains(BattleOutcome.named(a.getMessage()))) {
            part(battle, () -> readies(battle, a.getMessage(), BattleOutcome.named(a.getMessage())));
        } else if (from instanceof EndInstruction e) {
            String id = BattleOutcome.named(e.getMessage());
            if (BattleParts.STORES.contains(id) && !e.getMessage().hasOptionalArgument("silent")) {
                part(battle, () -> letsGo(all, from, battle, e.getMessage(), id));
            } else if (BattleParts.apart(id)) {
                part(battle, () -> comes(all, from, battle, e.getMessage(), id));
            }
        } else if (from instanceof HealInstruction h && h.getPublicMessage().effect("from") instanceof Effect e
                && e.getId().equals("wish")) {
            part(battle, () -> comes(all, from, battle, h.getPublicMessage(), "wish"));
        } else if (from instanceof FormeChangeInstruction f) {
            part(battle, () -> formChanged(battle, f.getMessage()));
        }
    }

    private static double formChanged(PokemonBattle battle, BattleMessage said) {
        BattlePokemon who = said.battlePokemon(0, battle);
        PokemonEntity at = who == null ? null : who.getEntity();
        if (at == null || !at.getPokemon().getSpecies().getResourceIdentifier().getPath().equals("meloetta") || !shown("relicsong", at))
            return 0;
        send(at, new Used("relicsong", at.getId(), List.of(), List.of(), -1, CHANGES, 0, 0, ""));
        return FORM_CHANGE_SECONDS;
    }

    private static void part(PokemonBattle battle, Supplier<Double> shows) {
        battle.dispatch(() -> {
            double waits = 0;
            try {
                waits = shows.get();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't show a part of a move in a battle", e);
            }
            return waits > 0.03 ? new WaitDispatch((float) waits) : DispatchResultKt.getGO();
        });
    }

    private static double readies(PokemonBattle battle, BattleMessage said, String id) {
        BattlePokemon user = said.battlePokemon(0, battle);
        PokemonEntity at = user == null ? null : user.getEntity();
        if (at == null || !shown(id, at)) return 0;
        halfway(battle, user, at, id, false, BattleParts.READIES.contains(id) ? 1 : 3);
        MegaFight.animate(at, List.of(GATHERS));
        send(at, new Used(id, at.getId(), List.of(), List.of(), foe(battle, user), UserPath.GO, (float) BattleMove.HIT, 0,
                BattleMoveTable.as(id, "", at)));
        return gathers(id) + BattleParts.HOLD - (BattleParts.READIES.contains(id) ? READIED : 0);
    }

    private static double letsGo(InstructionSet all, InterpreterInstruction from, PokemonBattle battle, BattleMessage said, String id) {
        BattlePokemon user = said.battlePokemon(0, battle);
        PokemonEntity at = user == null ? null : user.getEntity();
        if (at == null) return 0;
        BattleOutcome came = BattleOutcome.after(all, from, battle);
        List<Integer> ids = new ArrayList<>();
        List<Integer> results = new ArrayList<>();
        List<BattlePokemon> on = new ArrayList<>();
        for (BattlePokemon t : came.struck) {
            if (t != user && t.getEntity() != null) {
                on.add(t);
                ids.add(t.getEntity().getId());
                results.add(came.on(t).ordinal());
            }
        }
        boolean was = HALFWAY.removeIf(h -> h.entity == at);
        if (ids.isEmpty() || !shown(id, at)) {
            if (was) back(at);
            return 0;
        }
        double hit = hit(BattleMoveTable.get(id), id, at, on, UserPath.COME);
        MegaFight.animate(at, List.of("physical"));
        send(at, new Used(id, at.getId(), ids, results, foe(battle, user), UserPath.COME, (float) hit, 0, ""));
        return hit - SAID;
    }

    private static double comes(InstructionSet all, InterpreterInstruction from, PokemonBattle battle, BattleMessage said, String id) {
        BattlePokemon on = said.battlePokemon(0, battle);
        PokemonEntity at = on == null ? null : on.getEntity();
        Coming left = null;
        for (var slot : battle.getActivePokemon()) {
            if (slot.getBattlePokemon() == on) {
                for (Coming c : COMING) {
                    if (c.battle == battle && c.move.equals(id) && c.spot.equals(slot.getPNX())) left = c;
                }
            }
        }
        COMING.remove(left);
        if (at == null || left == null) return 0;
        if (BattleParts.LINGERS.contains(id)) {
            if (id.equals("yawn") && !sleeps(all, from, on, battle)) return 0;
            send(at, new Used(id, at.getId(), List.of(), List.of(), foe(battle, on), UserPath.COME, (float) BattleMove.HIT, 0, left.as));
            return id.equals("wish") ? 0.45 : 0;
        }
        PokemonEntity user = left.user;
        if (user.isRemoved() || user.level() != at.level()) user = across(battle, on);
        if (user == null) user = at;
        double down = BattleParts.down(BattleMoveTable.get(id, left.as));
        send(at, new Used(id, user.getId(), List.of(at.getId()), List.of(BattleOutcome.after(all, from, battle).on(on).ordinal()), -1,
                UserPath.COME, (float) down, 0, left.as));
        return down - SAID;
    }

    private static boolean sleeps(InstructionSet all, InterpreterInstruction from, BattlePokemon who, PokemonBattle battle) {
        for (InterpreterInstruction i : all.getSubsequentInstructions(from)) {
            if (i instanceof StatusInstruction s) return s.getMessage().battlePokemon(0, battle) == who;
            if (i instanceof MoveInstruction || i instanceof TurnInstruction) return false;
        }
        return false;
    }

    static double gathers(String id) {
        return BattleParts.gathers(BattleMoveTable.get(id), ZaMoves.get(id));
    }

    public static @Nullable ActionEffectTimeline timeline(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target,
            @Nullable ActionEffectTimeline plays) {
        try {
            String id = move.getEffect().getId().toLowerCase(Locale.ROOT);
            BattlePokemon user = move.getUserPokemon();
            PokemonEntity at = user == null ? null : user.getEntity();
            if (at == null || plays == null || !MoveFx.stray(plays)) return plays;
            ActionEffectTimeline own = MoveFx.own(id, at);
            ActionEffectTimeline generic = ActionEffects.INSTANCE.getActionEffects().get(GENERIC);
            if (own != null) return own;
            if (generic == null || !shown(id, at)) return plays;
            plays = generic;
            Read r = read(move, battle, user, at, id);
            if (r.came.failed) return plays;
            BattleMove b = BattleMoveTable.get(id, r.as);
            if (r.turn == UserPath.GO && !BattleParts.LINGERS.contains(id)) return leaves(b) ? plays
                    : gathering(plays, at, !BattleParts.STRIKES.contains(id), BattleParts.gathers(b, ZaMoves.get(id)) + BattleParts.HOLD);
            if (MoveSounds.hasHitSound(id, r.as)) plays = withoutSounds(plays);
            return b == null ? plays
                    : typed(later(plays, hit(b, id, at, targets(move, battle, target, r.came), r.turn) - BattleMove.HIT), move.getMove(),
                            b);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't hold a battle for a move's effect", e);
            return plays;
        }
    }

    static ActionEffectTimeline gathering(ActionEffectTimeline t, PokemonEntity user, boolean acts, double seconds) {
        List<ActionEffectKeyframe> all = new ArrayList<>();
        boolean held = true;
        for (ActionEffectKeyframe k : t.getTimeline()) {
            if (k instanceof AnimationActionEffectKeyframe a) {
                if (acts) {
                    all.add(new Gathers(user));
                } else {
                    all.add(a);
                }
                double its = acts ? 0 : BattleMove.HIT;
                if (seconds > its) all.add(new Wait((float) (seconds - its)));
            } else if (k instanceof RemoveHoldsActionEffectKeyframe) {
                held = false;
            }
            if (k instanceof AddHoldsActionEffectKeyframe || !held) all.add(k);
        }
        return new ActionEffectTimeline(all, t.getCondition());
    }

    private record Gathers(PokemonEntity user) implements ActionEffectKeyframe {
        @Override
        public CompletableFuture<Unit> play(ActionEffectContext context) {
            MegaFight.animate(user, List.of(GATHERS));
            return CompletableFuture.completedFuture(Unit.INSTANCE);
        }
    }

    static ActionEffectTimeline later(ActionEffectTimeline t, double seconds) {
        if (seconds < 0.03) return t;
        List<ActionEffectKeyframe> all = new ArrayList<>(t.getTimeline());
        int at = 0;
        while (at < all.size() && !(all.get(at) instanceof AnimationActionEffectKeyframe)) {
            at++;
        }
        all.add(at == all.size() ? 0 : at, new Wait((float) Math.min(seconds, BattleMove.LATEST)));
        return new ActionEffectTimeline(all, t.getCondition());
    }

    static ActionEffectTimeline withoutSounds(ActionEffectTimeline t) {
        return new ActionEffectTimeline(withoutSounds(t.getTimeline()), t.getCondition());
    }

    private static List<ActionEffectKeyframe> withoutSounds(List<ActionEffectKeyframe> from) {
        List<ActionEffectKeyframe> all = new ArrayList<>();
        for (ActionEffectKeyframe k : from) {
            if (k instanceof SequenceActionEffectKeyframe s) {
                SequenceActionEffectKeyframe its = new SequenceActionEffectKeyframe(withoutSounds(s.getKeyframes()));
                its.setCondition(s.getCondition());
                all.add(its);
            } else if (!(k instanceof EntitySoundActionEffectKeyframe)) {
                all.add(k);
            }
        }
        return all;
    }

    static ActionEffectTimeline typed(ActionEffectTimeline t, MoveTemplate move, BattleMove look) {
        String type = ZaDamage.TYPES[look.type()];
        if (look == BattleMoveTable.get(look.id()) || type.equals(move.getElementalType().getShowdownId())) return t;
        List<ActionEffectKeyframe> all = new ArrayList<>(t.getTimeline());
        all.addFirst(new Typed(move, type));
        return new ActionEffectTimeline(all, t.getCondition());
    }

    private record Typed(MoveTemplate move, String type) implements ActionEffectKeyframe {
        @Override
        public CompletableFuture<Unit> play(ActionEffectContext context) {
            if (move.getStruct() instanceof QueryStruct own) {
                QueryStruct its = new QueryStruct(new HashMap<>(own.getFunctions())).addFunction("type", params -> new StringValue(type));
                context.getRuntime().getEnvironment().query.addFunction("move", params -> its);
            }
            return CompletableFuture.completedFuture(Unit.INSTANCE);
        }
    }

    private record Wait(float seconds) implements ActionEffectKeyframe {
        @Override
        public CompletableFuture<Unit> play(ActionEffectContext context) {
            return SchedulingFunctionsKt.delayedFuture(seconds);
        }
    }

    private static boolean hitsEveryone(String id, @Nullable BattleMove b) {
        MoveTemplate m = b == null || !b.aimed() ? null : Moves.getByName(id);
        return m != null && m.getTarget() == MoveTarget.all;
    }

    private static List<BattlePokemon> others(PokemonBattle battle, BattlePokemon user) {
        List<BattlePokemon> across = new ArrayList<>();
        List<BattlePokemon> beside = new ArrayList<>();
        for (var side : battle.getSides()) {
            boolean ours = false;
            for (var slot : side.getActivePokemon()) {
                ours |= slot.getBattlePokemon() == user;
            }
            for (var slot : side.getActivePokemon()) {
                BattlePokemon each = slot.getBattlePokemon();
                if (each != null && each != user) (ours ? beside : across).add(each);
            }
        }
        across.addAll(beside);
        return across;
    }

    private static List<BattlePokemon> targets(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target,
            BattleOutcome came) {
        List<BattlePokemon> out = new ArrayList<>();
        for (String pnx : move.getSpreadTargets()) {
            for (var slot : battle.getActivePokemon()) {
                if (pnx.equals(slot.getPNX()) && slot.getBattlePokemon() != null) out.add(slot.getBattlePokemon());
            }
        }
        if (out.isEmpty() && target != null) out.add(target);
        if (out.isEmpty()) out.addAll(came.struck);
        return out;
    }

    private static double hit(@Nullable BattleMove b, String id, PokemonEntity user, List<BattlePokemon> on, int turn) {
        if (b == null || turn == UserPath.GO && !BattleParts.LINGERS.contains(id)) return BattleMove.HIT;
        PokemonEntity first = null;
        for (BattlePokemon t : on) {
            if (first == null && t.getEntity() != null && t.getEntity() != user) first = t.getEntity();
        }
        double gap = first == null ? 0 : gap(user, first);
        return turn == UserPath.COME && (!leaves(b) || b.user() == BattleMove.Moves.SHROUD) ? b.secondAt(gap)
                : first == null ? b.hit() : b.hitAt(gap);
    }

    static double gap(Entity user, Entity target) {
        return BattleStage.gap(body(user), body(target));
    }

    static Body body(Entity e) {
        return new Body(e.getX(), e.getY(), e.getZ(), e.getBbHeight(), e.getBbWidth());
    }

    private static int foe(PokemonBattle battle, BattlePokemon user) {
        PokemonEntity e = across(battle, user);
        return e == null ? -1 : e.getId();
    }

    private static @Nullable PokemonEntity across(PokemonBattle battle, BattlePokemon user) {
        for (var side : battle.getSides()) {
            boolean ours = false;
            for (var slot : side.getActivePokemon()) {
                ours |= slot.getBattlePokemon() == user;
            }
            if (!ours) {
                for (var slot : side.getActivePokemon()) {
                    if (slot.getBattlePokemon() != null && slot.getBattlePokemon().getEntity() != null)
                        return slot.getBattlePokemon().getEntity();
                }
            }
        }
        return null;
    }

    private static void back(PokemonEntity user) {
        send(user, new Used("", user.getId(), List.of(), List.of(), -1, BACK, 0, 0, ""));
    }

    static void send(PokemonEntity user, Used used) {
        for (ServerPlayer p : MaxMoves.tracking(user)) {
            if (Packets.canSend(p, Used.TYPE)) PacketDistributor.sendToPlayer(p, used);
        }
    }
}
