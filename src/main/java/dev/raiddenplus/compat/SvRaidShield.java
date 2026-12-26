package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Server side of the Scarlet/Violet 5 star and higher Tera Raid rules in our dens. */
public final class SvRaidShield {
    static final int MIN_STARS = 5;
    static final int CHECK = 4;
    static final int GAP = 70;
    static final int AFTER_UP = 110;
    static final int AFTER_BREAK = 80;
    static final int ORB_FULL = 3;
    static final int ORB_STEAL = 1;
    static final String CONDITION = "raiddenplussvshield";
    static final int FX_RAISE = 0;
    static final int FX_HIT = 1;
    static final int FX_HIT_LAST = 2;
    static final int FX_BREAK = 3;
    static final int FX_BOSS = 4;
    static final int FX_PLAYERS = 5;
    static final int FX_ORB = 6;
    static final int FX_ORB_FULL = 7;
    static final int FX_STOP = 8;
    private static final List<String> FX_NAMES = List.of("raise", "hit", "hitlast", "break", "boss", "players", "orb", "orbfull", "stop");

    public record State(float shield, int orb, int full, boolean used, int boss) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("sv_raid_shield"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, s) -> {
            buf.writeFloat(s.shield);
            buf.writeVarInt(s.orb);
            buf.writeVarInt(s.full);
            buf.writeBoolean(s.used);
            buf.writeVarInt(s.boss + 1);
        }, buf -> new State(buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readVarInt() - 1));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Fx(int kind, int boss) implements CustomPacketPayload {
        public static final Type<Fx> TYPE = new Type<>(RaidDenPlus.id("sv_raid_shield_fx"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Fx> CODEC = StreamCodec.of((buf, f) -> {
            buf.writeVarInt(f.kind);
            buf.writeVarInt(f.boss + 1);
        }, buf -> new Fx(buf.readVarInt(), buf.readVarInt() - 1));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final State NONE = new State(0, 0, 0, false, -1);

    private record Act(boolean hp, int at, String what, int move) {
    }

    private record Script(int shieldHp, int shieldTime, int shieldBreak, List<Act> acts) {
    }

    private static final class Raid {
        Script script;
        String from;
        boolean raised, up, breaking;
        boolean forced;
        boolean scripted;
        float shield;
        final Set<Integer> done = new HashSet<>();
        final ArrayDeque<Act> queue = new ArrayDeque<>();
        long nextAt;
        final Set<PokemonBattle> shielded = Collections.newSetFromMap(new WeakHashMap<>());
        final Map<UUID, Integer> orb = new HashMap<>();
        final Set<UUID> used = new HashSet<>();
    }

    private record Later(long at, Runnable what) {
    }

    private static final Map<RaidInstance, Raid> RAIDS = new WeakHashMap<>();
    private static final Map<UUID, State> SENT = new HashMap<>();
    private static final List<Later> LATER = new ArrayList<>();
    private static final Random RANDOM = new Random();
    private static @Nullable Map<Integer, Map<Integer, Script>> scripts;
    private static final Map<Integer, Script> DEFAULTS = new HashMap<>();
    private static long now;

    public static void register() {
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
        PayloadTypeRegistry.playS2C().register(Fx.TYPE, Fx.CODEC);
        ServerTickEvents.END_SERVER_TICK.register(SvRaidShield::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            RAIDS.clear();
            SENT.clear();
            LATER.clear();
        });
        SvRaidCheer.listen((player, kind) -> charge(player, "a cheer"));
        CobblemonEvents.TERASTALLIZATION.subscribe(event -> {
            ServerPlayer player = event.getPokemon().getEffectedPokemon().getOwnerPlayer();
            Raid r = player == null ? null : ruled(player);
            if (r == null) return;
            r.used.add(player.getUUID());
            RaidDenPlus.LOGGER.debug("{} Terastallized: their Tera Orb is spent for this raid", player.getName().getString());
            if (FabricLoader.getInstance().isModLoaded("mega_showdown")) LATER.add(new Later(now + 1, () -> SvRaidOrb.refund(player)));
        });
        if (DevBuild.on()) commands();
    }

    private static void tick(MinecraftServer server) {
        now++;
        for (int i = LATER.size() - 1; i >= 0; i--) {
            if (LATER.get(i).at > now) continue;
            Runnable what = LATER.remove(i).what;
            try {
                what.run();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("A scheduled raid shield task failed", e);
            }
        }
        Set<UUID> inOne = new HashSet<>();
        for (RaidInstance raid : SvRaidAccess.raids()) {
            try {
                if (!orbRules(raid)) continue;
                Raid r = of(raid);
                if (rules(raid)) {
                    if (r.breaking) breakShield(raid, r);
                    if (now % CHECK == 0) run(raid, r);
                }
                for (ServerPlayer player : SvRaidAccess.players(raid)) {
                    inOne.add(player.getUUID());
                    if (now % CHECK == 0) sync(player, raid, r);
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Raid shield update failed", e);
            }
        }
        for (UUID id : List.copyOf(SENT.keySet())) {
            if (inOne.contains(id)) continue;
            SENT.remove(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) send(player, NONE);
        }
    }

    private static boolean rules(RaidInstance raid) {
        Raid r = RAIDS.get(raid);
        return SvRaidAccess.ours(raid) && !MaxRaids.isMax(raid) && SvRaidAccess.active(raid) && !SvRaidTimer.outOfTime(raid)
                && (SvRaidAccess.stars(raid) >= MIN_STARS || r != null && (r.forced || r.scripted));
    }

    private static boolean orbRules(RaidInstance raid) {
        return SvRaidAccess.ours(raid) && !MaxRaids.isMax(raid) && SvRaidAccess.active(raid) && !SvRaidTimer.outOfTime(raid);
    }

    private static @Nullable Raid ruled(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.raidOf(player);
        return raid != null && orbRules(raid) ? of(raid) : null;
    }

    private static Raid of(RaidInstance raid) {
        return RAIDS.computeIfAbsent(raid, k -> {
            Raid r = new Raid();
            PokemonEntity boss = SvRaidAccess.boss(raid);
            int stars = SvRaidAccess.stars(raid);
            int table = Math.min(6, Math.max(MIN_STARS, stars));
            int dex = boss == null ? 0 : boss.getPokemon().getSpecies().getNationalPokedexNumber();
            Script own = scripts().getOrDefault(table, Map.of()).get(dex);
            r.script = own != null ? own : DEFAULTS.getOrDefault(table, new Script(50, 30, 25, List.of()));
            r.from = own != null ? "the game's" : "the commonest";
            RaidBoss file = raid.boss();
            if (file != null && file.getScript() != null && !file.getScript().isEmpty()) {
                r.script = new Script(-1, -1, r.script.shieldBreak, List.of());
                r.from = "its file's";
                r.scripted = true;
            }
            RaidDenPlus.LOGGER.debug(
                    "{} stars, {} (dex {}): {} script, shield at {}% HP or {}% time, broken by {}% of its HP, {} action(s)", stars,
                    boss == null ? "?" : boss.getPokemon().getSpecies().getName(), dex, r.from, r.script.shieldHp, r.script.shieldTime,
                    r.script.shieldBreak, r.script.acts.size());
            return r;
        });
    }

    private static void run(RaidInstance raid, Raid r) {
        List<PokemonBattle> battles = SvRaidAccess.battles(raid);
        if (battles.isEmpty()) return;
        float hp = SvRaidAccess.hp(raid) * 100;
        int max = SvRaidAccess.maxTime(raid);
        float time = max <= 0 ? 100 : 100f * SvRaidAccess.time(raid) / max;
        if (hp <= 0) return;
        for (int i = 0; i < r.script.acts.size(); i++) {
            Act act = r.script.acts.get(i);
            if (r.done.contains(i) || (act.hp ? hp : time) > act.at) continue;
            r.done.add(i);
            r.queue.add(act);
        }
        if (!r.raised && (hp <= r.script.shieldHp || time <= r.script.shieldTime))
            raise(raid, r, "at " + Math.round(hp) + "% HP, " + Math.round(time) + "% time");
        if (r.up) {
            for (PokemonBattle battle : battles) {
                if (r.shielded.add(battle)) {
                    eval(battle, "for (let p of battle.sides[1].active) { if (p && !p.volatiles['" + CONDITION + "']) p.addVolatile('"
                            + CONDITION + "'); }");
                }
            }
        }
        if (!r.queue.isEmpty() && now >= r.nextAt) {
            Act act = r.queue.poll();
            r.nextAt = now + GAP;
            act(raid, r, act.what, act.move);
        }
    }

    static void scriptShield(RaidInstance raid, boolean up) {
        if (MaxRaids.isMax(raid) || !SvRaidAccess.active(raid) || SvRaidTimer.outOfTime(raid)) return;
        Raid r = of(raid);
        if (up && !r.up) {
            raise(raid, r, "its script");
        } else if (!up && r.up) {
            breakShield(raid, r);
        }
    }

    static void scriptAct(RaidInstance raid, String what, int move) {
        Raid r = of(raid);
        if (rules(raid)) {
            r.queue.add(new Act(true, 0, what, move));
        } else {
            LATER.add(new Later(now + 1, () -> {
                if (SvRaidAccess.active(raid)) act(raid, r, what, move);
            }));
        }
    }

    private static void raise(RaidInstance raid, Raid r, String why) {
        r.raised = r.up = true;
        r.breaking = false;
        r.shield = r.script.shieldBreak / 100f;
        r.shielded.clear();
        r.nextAt = Math.max(r.nextAt, now + AFTER_UP);
        Component boss = name(raid);
        fx(raid, FX_RAISE);
        say(raid, Component.translatable("raid_den_plus.sv_raid.shield_up", boss));
        LATER.add(new Later(now + 55, () -> {
            if (r.up && SvRaidAccess.active(raid)) say(raid, Component.translatable("raid_den_plus.sv_raid.shield_stop", boss));
        }));
        RaidDenPlus.LOGGER.debug("The shield is up ({}): {}% of the boss's HP to break it", why, r.script.shieldBreak);
    }

    private static void breakShield(RaidInstance raid, Raid r) {
        r.breaking = r.up = false;
        r.shield = 0;
        r.nextAt = Math.max(r.nextAt, now + AFTER_BREAK);
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            eval(battle, "for (let p of battle.sides[1].active) { if (p && p.volatiles['" + CONDITION + "']) p.removeVolatile('" + CONDITION
                    + "'); }");
        }
        r.shielded.clear();
        fx(raid, FX_BREAK);
        say(raid, Component.translatable("raid_den_plus.sv_raid.shield_broke", name(raid)));
        RaidDenPlus.LOGGER.debug("The shield broke at {}% HP", Math.round(SvRaidAccess.hp(raid) * 100));
    }

    public static float damage(RaidInstance raid, float amount) {
        if (MaxRaids.isMax(raid)) return amount;
        Raid r = RAIDS.get(raid);
        if (r == null || !r.up || amount <= 0) return amount;
        float max = SvRaidAccess.maxHealth(raid);
        float left = SvRaidAccess.health(raid);
        if (max <= 0) return amount;
        float through = Math.min(amount, Math.max(0, left - 1));
        float full = r.script.shieldBreak / 100f;
        float before = r.shield;
        r.shield = Math.max(0, before - amount / max);
        if (r.shield <= 0 || through < amount) {
            r.shield = 0;
            r.breaking = true;
        } else if (third(before, full) != third(r.shield, full)) {
            fx(raid, third(r.shield, full) <= 1 ? FX_HIT_LAST : FX_HIT);
        }
        return through;
    }

    private static int third(float value, float full) {
        return (int) Math.ceil(value / full * 3);
    }

    private static void act(RaidInstance raid, Raid r, String what, int move) {
        Component boss = name(raid);
        switch (what) {
            case "boss" -> {
                for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
                    eval(battle,
                            "for (let p of battle.sides[1].active) { if (!p) continue; let cut = false; for (let i in p.boosts) { if (p.boosts[i] < 0) { p.boosts[i] = 0; cut = true; } } "
                                    + "if (cut) battle.add('-clearnegativeboost', p, '[silent]'); if (p.status) p.cureStatus(); }");
                }
                fx(raid, FX_BOSS);
                say(raid, Component.translatable("raid_den_plus.sv_raid.boss_reset", boss));
            }
            case "players" -> {
                for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
                    eval(battle,
                            "for (let p of battle.sides[0].active) { if (!p || !p.hp) continue; p.clearBoosts(); battle.add('-clearboost', p, '[silent]'); "
                                    + "for (let v of ['cheerattack', 'cheerdefense']) { if (p.volatiles[v]) delete p.volatiles[v]; } if (!p.volatiles['gastroacid']) p.addVolatile('gastroacid'); }");
                }
                fx(raid, FX_PLAYERS);
                say(raid, Component.translatable("raid_den_plus.sv_raid.players_reset", boss));
            }
            case "orb" -> {
                for (ServerPlayer player : SvRaidAccess.players(raid)) {
                    r.orb.merge(player.getUUID(), 0, (had, zero) -> Math.max(0, had - ORB_STEAL));
                }
                fx(raid, FX_ORB);
                say(raid, Component.translatable("raid_den_plus.sv_raid.orb_stolen", boss));
            }
            case "move" -> {
                MoveTemplate template = move > 0 ? Moves.getByNumericalId(move) : ownStatusMove(raid);
                if (template == null) {
                    RaidDenPlus.LOGGER.debug("Extra move {} left out: none to use", move);
                    return;
                }
                boolean attack = template.getDamageCategory() != DamageCategories.INSTANCE.getSTATUS();
                for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
                    if (attack) {
                        eval(battle, ATTACK.replace("MOVE", template.getName()));
                    } else {
                        eval(battle, "let b = battle.sides[1].active[0]; if (b && b.hp) battle.actions.runMove('" + template.getName()
                                + "', b, 0, null, null, true);");
                    }
                }
                RaidDenPlus.LOGGER.debug("Extra move: {}", template.getName());
                return;
            }
            default -> {
                RaidDenPlus.LOGGER.warn("Unknown raid boss action: {}", what);
                return;
            }
        }
        RaidDenPlus.LOGGER.debug("The boss's action: {} at {}% HP", what, Math.round(SvRaidAccess.hp(raid) * 100));
    }

    private static @Nullable MoveTemplate ownStatusMove(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        if (boss == null) return null;
        List<MoveTemplate> all = new ArrayList<>();
        for (Move each : boss.getPokemon().getMoveSet().getMoves()) {
            if (each.getTemplate().getDamageCategory() == DamageCategories.INSTANCE.getSTATUS()) all.add(each.getTemplate());
        }
        return all.isEmpty() ? null : all.get(RANDOM.nextInt(all.size()));
    }

    private static final String ATTACK = "let b = battle.sides[1].active[0], m = battle.dex.moves.get('MOVE'); "
            + "if (b && b.hp && !m.flags.charge && !m.selfdestruct && !m.selfSwitch && !m.forceSwitch) { "
            + "let all = battle.sides[0].active.filter(p => p && p.hp).concat(b), had = ['mustrecharge', 'lockedmove'].filter(v => b.volatiles[v]); "
            + "for (let p of all) p.damage = function (d, s, e) { return this.hp <= 1 ? 0 : Object.getPrototypeOf(this).damage.call(this, Math.min(d, this.hp - 1), s, e); }; "
            + "try { battle.actions.runMove('MOVE', b, 0, null, null, true); } finally { "
            + "for (let p of all) delete p.damage; for (let v of ['mustrecharge', 'lockedmove']) if (!had.includes(v)) delete b.volatiles[v]; } }";

    static void eval(PokemonBattle battle, String script) {
        battle.writeShowdownAction(">eval " + script);
    }

    static Component name(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        return boss == null ? Component.literal("The boss") : boss.getPokemon().getSpecies().getTranslatedName();
    }

    static void say(RaidInstance raid, Component line) {
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            if (!battle.getEnded()) battle.broadcastChatMessage(line);
        }
        RaidKnockouts.say(raid, line);
    }

    public static void moved(MoveInstruction move, PokemonBattle battle) {
        try {
            BattlePokemon user = move.getMessage().battlePokemon(0, battle);
            if (user == null) return;
            if (user.getEffectedPokemon().getOwnerPlayer() != null || user.getActor() instanceof SvRaidHelperActor)
                RaidTurns.allyMoved(battle, user, move);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read a raid move's user", e);
        }
    }

    public static void picked(BattleActor actor, List<? extends ShowdownActionResponse> responses) {
        if (!(actor instanceof PlayerBattleActor p)) return;
        ServerPlayer player = p.getEntity();
        if (player == null) return;
        for (var each : responses) {
            if (each instanceof MoveActionResponse) {
                charge(player, "a move picked");
                return;
            }
        }
    }

    private static void charge(ServerPlayer player, String why) {
        Raid r = ruled(player);
        if (r == null || r.used.contains(player.getUUID())) return;
        int had = r.orb.getOrDefault(player.getUUID(), 0);
        if (had >= ORB_FULL) return;
        r.orb.put(player.getUUID(), had + 1);
        RaidDenPlus.LOGGER.debug("{}'s Tera Orb {} of {} ({})", player.getName().getString(), had + 1, ORB_FULL, why);
        if (had + 1 == ORB_FULL) LATER.add(new Later(now + 40, () -> send(player, new Fx(FX_ORB_FULL, -1))));
    }

    public static @Nullable Boolean mayTerastallize(ServerPlayer player) {
        Raid r = ruled(player);
        return r == null ? null
                : Boolean.valueOf(!r.used.contains(player.getUUID()) && r.orb.getOrDefault(player.getUUID(), 0) >= ORB_FULL);
    }

    private static void sync(ServerPlayer player, RaidInstance raid, Raid r) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        State state = new State(r.up ? Math.max(r.shield, 0.001f) : 0, r.orb.getOrDefault(player.getUUID(), 0), ORB_FULL,
                r.used.contains(player.getUUID()), boss == null ? -1 : boss.getId());
        if (state.equals(SENT.get(player.getUUID()))) return;
        SENT.put(player.getUUID(), state);
        send(player, state);
    }

    private static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (ServerPlayNetworking.canSend(player, payload.type())) ServerPlayNetworking.send(player, payload);
    }

    static void fx(RaidInstance raid, int kind) {
        PokemonEntity boss = SvRaidAccess.boss(raid);
        for (ServerPlayer player : SvRaidAccess.players(raid)) {
            send(player, new Fx(kind, boss == null ? -1 : boss.getId()));
        }
    }

    private static Map<Integer, Map<Integer, Script>> scripts() {
        if (scripts != null) return scripts;
        scripts = new HashMap<>();
        try (InputStream in = SvRaidShield.class.getResourceAsStream("/data/raid_den_plus/sv_raid/boss_actions.json")) {
            if (in == null) throw new IOException("boss_actions.json isn't in the jar");
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (int stars : new int[]{5, 6}) {
                Map<Integer, Script> table = new HashMap<>();
                for (Map.Entry<String, JsonElement> each : root.getAsJsonObject(String.valueOf(stars)).entrySet()) {
                    table.put(Integer.parseInt(each.getKey()), script(each.getValue().getAsJsonObject()));
                }
                scripts.put(stars, table);
                DEFAULTS.put(stars, script(root.getAsJsonObject("default").getAsJsonObject(String.valueOf(stars))));
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read boss_actions.json; every boss uses the default script", e);
        }
        return scripts;
    }

    private static Script script(JsonObject json) {
        JsonArray shield = json.getAsJsonArray("shield");
        List<Act> acts = new ArrayList<>();
        for (JsonElement each : json.getAsJsonArray("acts")) {
            JsonArray a = each.getAsJsonArray();
            acts.add(new Act(a.get(0).getAsString().equals("hp"), a.get(1).getAsInt(), a.get(2).getAsString(),
                    a.size() > 3 ? a.get(3).getAsInt() : 0));
        }
        return new Script(shield.get(0).getAsInt(), shield.get(1).getAsInt(), shield.get(2).getAsInt(), List.copyOf(acts));
    }

    private static void commands() {
        DevCommands.register(dev -> dev.then(Commands.literal("svraid")
                .then(Commands.literal("shield")
                        .then(Commands.literal("on").executes(c -> dev(c, "on", 0)))
                        .then(Commands.literal("break").executes(c -> dev(c, "break", 0)))
                        .then(Commands.literal("state").executes(c -> dev(c, "state", 0))))
                .then(Commands.literal("act")
                        .then(Commands.argument("what", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("boss", "players", "orb", "move"), b))
                                .executes(c -> dev(c, StringArgumentType.getString(c, "what"), 0))
                                .then(Commands.argument("move", IntegerArgumentType.integer(0))
                                        .executes(c -> dev(c, StringArgumentType.getString(c, "what"),
                                                IntegerArgumentType.getInteger(c, "move"))))))
                .then(Commands.literal("orb")
                        .then(Commands.argument("charge", IntegerArgumentType.integer(0, ORB_FULL))
                                .executes(c -> dev(c, "setorb", IntegerArgumentType.getInteger(c, "charge")))))
                .then(Commands.literal("fx")
                        .then(Commands.argument("kind", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(FX_NAMES, b))
                                .executes(SvRaidShield::devFx)))));
    }

    private static int dev(CommandContext<CommandSourceStack> ctx, String what, int number) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid == null || !SvRaidAccess.ours(raid)) {
            ctx.getSource().sendFailure(Component.literal("You're not in a raid in one of our dens"));
            return 0;
        }
        Raid r = of(raid);
        r.forced = true;
        switch (what) {
            case "on" -> raise(raid, r, "/crd dev svraid");
            case "break" -> {
                if (r.up) breakShield(raid, r);
            }
            case "setorb" -> {
                r.used.remove(player.getUUID());
                r.orb.put(player.getUUID(), number);
            }
            case "state" -> {
            }
            case "boss", "players", "orb", "move" -> act(raid, r, what, number);
            default -> {
                ctx.getSource().sendFailure(Component.literal("Boss, players, orb or move"));
                return 0;
            }
        }
        String shield = r.up ? "up, " + Math.round(r.shield * 1000) / 10.0 + "% of max HP left of " + r.script.shieldBreak + "%"
                : r.raised ? "broken" : "not yet (at " + r.script.shieldHp + "% HP or " + r.script.shieldTime + "% time)";
        String line = SvRaidAccess.stars(raid) + " stars, " + r.from + " script; HP " + Math.round(SvRaidAccess.hp(raid) * 100)
                + "%, shield " + shield + "; actions done " + r.done.size() + " of " + r.script.acts.size() + ", waiting " + r.queue.size()
                + "; your orb " + r.orb.getOrDefault(player.getUUID(), 0) + "/" + ORB_FULL
                + (r.used.contains(player.getUUID()) ? ", spent" : "");
        RaidDenPlus.LOGGER.debug(line);
        ctx.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int devFx(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        int kind = FX_NAMES.indexOf(StringArgumentType.getString(ctx, "kind"));
        if (kind < 0) {
            ctx.getSource().sendFailure(Component.literal("Effects: " + FX_NAMES));
            return 0;
        }
        RaidInstance raid = SvRaidAccess.raidOf(player);
        PokemonEntity on = raid == null ? null : SvRaidAccess.boss(raid);
        if (on == null || on.isRemoved()) {
            on = null;
            Vec3 at = player.position();
            for (PokemonEntity each : player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(32))) {
                if (on == null || each.position().distanceToSqr(at) < on.position().distanceToSqr(at)) on = each;
            }
        }
        if (on == null) {
            ctx.getSource().sendFailure(Component.literal("No Pokémon near"));
            return 0;
        }
        if (kind == FX_RAISE || kind == FX_HIT || kind == FX_HIT_LAST) send(player, new State(0.25f, 2, ORB_FULL, false, on.getId()));
        if (kind == FX_BREAK || kind == FX_STOP) send(player, NONE);
        send(player, new Fx(kind, on.getId()));
        RaidDenPlus.LOGGER.debug("Dev shield effect {} on {}", FX_NAMES.get(kind), on.getPokemon().getSpecies().getName());
        return 1;
    }
}
