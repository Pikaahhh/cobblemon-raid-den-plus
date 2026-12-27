package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.FleeableBattleActor;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.MoveActionResponse;
import com.cobblemon.mod.common.battles.MoveTarget;
import com.cobblemon.mod.common.battles.ShowdownActionResponse;
import com.cobblemon.mod.common.battles.ShowdownMoveset;
import com.cobblemon.mod.common.battles.actor.MultiPokemonBattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.ai.RandomBattleAI;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.dev.DevCommands;
import kotlin.Pair;
import kotlin.Unit;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Commands for seeing the battles' moves, under /crd dev and /raiddenplus. */
final class BattleMovesDev {
    private BattleMovesDev() {
    }

    static void register() {
        DevCommands.register(dev -> dev.then(command()).then(foe()).then(fight()).then(choose()));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class,
                event -> event.getDispatcher()
                        .register(Commands.literal("raiddenplus")
                                .requires(source -> source.hasPermission(2))
                                .then(command())
                                .then(foe())
                                .then(fight())
                                .then(choose())));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> foe() {
        return Commands.literal("battlefoe").then(Commands.argument("moves", StringArgumentType.greedyString()).executes(c -> {
            List<MoveTemplate> moves = new ArrayList<>();
            for (String name : StringArgumentType.getString(c, "moves").split("[,/ ]+")) {
                MoveTemplate move = Moves.getByName(name);
                if (move != null) moves.add(move);
            }
            int n = 0;
            if (!moves.isEmpty()) {
                for (PokemonEntity e : near(c.getSource().getPlayerOrException())) {
                    if (e.getPokemon().isWild()) {
                        var set = e.getPokemon().getMoveSet();
                        set.clear();
                        for (int i = 0; i < Math.min(4, moves.size()); i++) {
                            set.setMove(i, moves.get(i).create());
                        }
                        n++;
                    }
                }
            }
            int all = n;
            c.getSource()
                    .sendSuccess(
                            () -> Component.literal("[battlefoe] " + all + " know " + moves.stream().map(MoveTemplate::getName).toList()),
                            false);
            return n;
        }));
    }

    private static final class WildSide extends MultiPokemonBattleActor implements FleeableBattleActor {
        private final PokemonEntity first;

        WildSide(List<BattlePokemon> team, PokemonEntity first) {
            super(team, new RandomBattleAI(), UUID.randomUUID());
            this.first = first;
        }

        @Override
        public float getFleeDistance() {
            return -1;
        }

        @Override
        public Pair<ServerLevel, Vec3> getWorldAndPosition() {
            return first.level() instanceof ServerLevel level ? new Pair<>(level, first.position()) : null;
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> fight() {
        return Commands.literal("battlefight").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            PokemonEntity wild = near(p).stream().filter(e -> e.isAlive() && e.getPokemon().isWild()).findFirst().orElse(null);
            return wild != null && wild.forceBattle(p) ? 1 : 0;
        }).then(Commands.literal("double").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            List<PokemonEntity> wild = near(p).stream().filter(e -> e.isAlive() && e.getPokemon().isWild()).limit(2).toList();
            List<BattlePokemon> team = Cobblemon.INSTANCE.getStorage().getParty(p).toBattleTeam(false, false, null);
            List<BattlePokemon> theirs = new ArrayList<>();
            if (wild.size() < 2 || team.size() < 2) {
                c.getSource().sendFailure(Component.literal("[battlefight] it takes two on both sides"));
                return 0;
            }
            for (PokemonEntity e : wild) {
                theirs.add(new BattlePokemon(e.getPokemon(), e.getPokemon(), done -> Unit.INSTANCE));
            }
            BattleRegistry
                    .startBattle(BattleFormat.Companion.getGEN_9_DOUBLES(), new BattleSide(new PlayerBattleActor(p.getUUID(), team)),
                            new BattleSide(new WildSide(theirs, wild.get(0))), true)
                    .ifSuccessful(battle -> {
                        for (PokemonEntity e : wild) {
                            e.setBattleId(battle.getBattleId());
                        }
                        return Unit.INSTANCE;
                    });
            return 1;
        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> choose() {
        return Commands.literal("battlechoose")
                .then(with("tera", ShowdownMoveset.Gimmick.TERASTALLIZATION))
                .then(with("mega", ShowdownMoveset.Gimmick.MEGA_EVOLUTION))
                .then(Commands.argument("move", StringArgumentType.word())
                        .executes(c -> choose(c.getSource(), StringArgumentType.getString(c, "move"),
                                StringArgumentType.getString(c, "move"), null))
                        .then(Commands.argument("other", StringArgumentType.word())
                                .executes(c -> choose(c.getSource(), StringArgumentType.getString(c, "move"),
                                        StringArgumentType.getString(c, "other"), null))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> with(String word, ShowdownMoveset.Gimmick gimmick) {
        return Commands.literal(word)
                .then(Commands.argument("move", StringArgumentType.word())
                        .executes(c -> choose(c.getSource(), StringArgumentType.getString(c, "move"),
                                StringArgumentType.getString(c, "move"), gimmick)));
    }

    private static int choose(CommandSourceStack source, String move, String other, ShowdownMoveset.Gimmick gimmick)
            throws CommandSyntaxException {
        ServerPlayer p = source.getPlayerOrException();
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(p);
        BattleActor actor = battle == null ? null : battle.getActor(p);
        if (actor == null || actor.getRequest() == null || !actor.getMustChoose()) {
            source.sendFailure(Component.literal("[battlechoose] nothing to choose now"));
            return 0;
        }
        String foe = null;
        for (var side : battle.getSides()) {
            if (!side.getActivePokemon().containsAll(actor.getActivePokemon())) {
                for (var slot : side.getActivePokemon()) {
                    if (foe == null && slot.getBattlePokemon() != null && slot.getBattlePokemon().getHealth() > 0) foe = slot.getPNX();
                }
            }
        }
        var active = actor.getRequest().getActive();
        for (boolean aimed : new boolean[]{true, false}) {
            try {
                List<ShowdownActionResponse> all = new ArrayList<>();
                for (int i = 0; i < actor.getActivePokemon().size(); i++) {
                    String its = i == 0 ? move : other;
                    boolean aims = false;
                    if (active != null && i < active.size()) {
                        for (var m : active.get(i).getMoves()) {
                            if (m.getId().equals(its)) {
                                aims = m.getTarget() == MoveTarget.normal || m.getTarget() == MoveTarget.any
                                        || m.getTarget() == MoveTarget.adjacentFoe;
                            }
                        }
                    }
                    all.add(new MoveActionResponse(its, aims && aimed ? foe : null, gimmick != null && i == 0 ? gimmick.getId() : null));
                }
                actor.setActionResponses(all);
                source.sendSuccess(() -> Component.literal(
                        "[battlechoose] " + move + (gimmick == null ? "" : " with " + gimmick.getId()) + ", turn " + battle.getTurn()),
                        false);
                return 1;
            } catch (RuntimeException e) {
                actor.getResponses().clear();
            }
        }
        source.sendFailure(Component.literal("[battlechoose] it can't use " + move));
        return 0;
    }

    private static List<PokemonEntity> near(ServerPlayer p) {
        List<PokemonEntity> near = new ArrayList<>(p.level().getEntitiesOfClass(PokemonEntity.class, p.getBoundingBox().inflate(24)));
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
        return near;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("battlemove")
                .then(Commands.argument("move", StringArgumentType.word())
                        .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "move"), "hit", ""))
                        .then(Commands.argument("how", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider
                                        .suggest(List.of("hit", "miss", "block", "fail", "go", "come", "back"), b))
                                .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "move"),
                                        StringArgumentType.getString(c, "how"), ""))
                                .then(as(true)))
                        .then(as(false)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> as(boolean how) {
        return Commands.literal("as").then(Commands.argument("look", StringArgumentType.word()).suggests((c, b) -> {
            BattleMove m = BattleMoveTable.get(StringArgumentType.getString(c, "move"));
            return SharedSuggestionProvider.suggest(m == null ? Set.<String>of() : m.looks().keySet(), b);
        })
                .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "move"),
                        how ? StringArgumentType.getString(c, "how") : "hit", StringArgumentType.getString(c, "look"))));
    }

    private static int dev(CommandSourceStack source, String move, String how, String word) throws CommandSyntaxException {
        ServerPlayer p = source.getPlayerOrException();
        List<PokemonEntity> near = near(p);
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(source.getPosition())));
        if (near.size() < 2) return 0;
        PokemonEntity user = near.getFirst();
        PokemonEntity target = near.get(1);
        String as = BattleMoveTable.as(move, word, user);
        BattleMove b = BattleMoveTable.get(move, as);
        String says = b == null && ZaMoves.get(move) == null ? "no look"
                : MoveFx.own(move, user) != null ? "has its own animation"
                        : KeptAnims.alone(move, user) > 0
                                || BattleMoveTable.own(move, user.getPokemon().getSpecies().getResourceIdentifier().getPath())
                                        ? "its user's own animation"
                                        : null;
        source.sendSuccess(() -> Component.literal("[battlemove] " + move + (says == null
                ? " " + how
                        + (as.isEmpty() ? ""
                                : b == null || b == BattleMoveTable.get(move) ? ", no look for " + as + ": the ordinary one" : " as " + as)
                : ": left as it is, " + says)), false);
        if (says != null) return 1;
        if (how.equals("back") || how.equals("fail")) {
            BattleMoves.send(user, new BattleMoves.Used(move, user.getId(), List.of(), List.of(), -1, BattleMoves.BACK, 0, 0, ""));
            return 1;
        }
        int turn = how.equals("go") ? UserPath.GO : how.equals("come") ? UserPath.COME : UserPath.WHOLE;
        BattleStage.Result result = how.equals("miss") ? BattleStage.Result.MISS
                : how.equals("block") ? BattleStage.Result.BLOCKED : BattleStage.Result.HIT;
        boolean lingers = BattleParts.LINGERS.contains(move);
        boolean strikes = BattleParts.STRIKES.contains(move);
        boolean leaves = b != null && b.user().leaves() && b.waits();
        boolean first = turn == UserPath.GO && !lingers;
        boolean aimed = !first && (b == null || b.aimed() || b.goes() == BattleMove.Goes.AROUND);
        double gap = BattleMoves.gap(user, target);
        double hit;
        if (strikes && turn == UserPath.COME) {
            hit = BattleParts.down(b);
        } else if (b == null || first) {
            hit = BattleMove.HIT;
        } else if (turn == UserPath.COME && (!leaves || b.user() == BattleMove.Moves.SHROUD)) {
            hit = b.secondAt(gap);
        } else {
            hit = b.hitAt(gap);
        }
        if (turn == UserPath.COME && lingers) {
            PokemonEntity on = move.equals("wish") ? user : target;
            BattleMoves.send(on, new BattleMoves.Used(move, on.getId(), List.of(), List.of(), -1, turn, (float) hit, 0, as));
            return 1;
        }
        if (first && !leaves) {
            MoveFx.gathering(move, user, target, !strikes, BattleParts.gathers(b, ZaMoves.get(move)) + BattleParts.HOLD);
        } else if (!strikes || turn != UserPath.COME) {
            MoveFx.generic(move, user, target, result == BattleStage.Result.HIT && aimed, hit - BattleMove.HIT, b);
        }
        BattleMoves.send(user, new BattleMoves.Used(move, user.getId(), aimed ? List.of(target.getId()) : List.of(),
                aimed ? List.of(result.ordinal()) : List.of(), target.getId(), turn, (float) hit, 0, as));
        return 1;
    }
}
