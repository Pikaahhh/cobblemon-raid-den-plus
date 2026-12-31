package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.battles.model.actor.FleeableBattleActor;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.ShowdownMoveset.Gimmick;
import com.cobblemon.mod.common.battles.actor.MultiPokemonBattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.ai.RandomBattleAI;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.dev.DevCommands;
import kotlin.Pair;
import kotlin.Unit;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class BattleMovesDev {
    private static final Set<MoveTarget> SINGLE_FOE_TARGETS = EnumSet.of(MoveTarget.normal, MoveTarget.any, MoveTarget.adjacentFoe);

    private BattleMovesDev() {}

    static void register() {
        DevCommands.register(BattleMovesDev::addCommands);
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> event.getDispatcher()
                .register(addCommands(Commands.literal("raiddenplus").requires(source -> source.hasPermission(2)))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> addCommands(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("battlemove")
                .then(wordArgument("move")
                        .executes(BattleMovesDev::showMove)
                        .then(wordArgument("how")
                                .suggests((context, builder) ->
                                        SharedSuggestionProvider.suggest(List.of("hit", "miss", "block", "fail", "go", "come",
                                                "back"), builder))
                                .executes(BattleMovesDev::showMove)
                                .then(lookArgument()))
                        .then(lookArgument())));
        root.then(Commands.literal("battlefoe")
                .then(Commands.argument("moves", StringArgumentType.greedyString())
                        .executes(BattleMovesDev::teachMoves)));
        root.then(Commands.literal("battlefight")
                .executes(BattleMovesDev::startFight)
                .then(Commands.literal("double").executes(BattleMovesDev::startDoubleFight)));
        return root.then(Commands.literal("battlechoose")
                .then(Commands.literal("tera").then(chooseArgument(Gimmick.TERASTALLIZATION)))
                .then(Commands.literal("mega").then(chooseArgument(Gimmick.MEGA_EVOLUTION)))
                .then(chooseArgument(null).then(wordArgument("other").executes(context -> chooseMove(context, null)))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> wordArgument(String name) {
        return Commands.argument(name, StringArgumentType.word());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> lookArgument() {
        return Commands.literal("as").then(wordArgument("look").suggests((context, builder) -> {
            BattleMove move = BattleMoveTable.get(StringArgumentType.getString(context, "move"));
            return SharedSuggestionProvider.suggest(move == null ? Set.<String>of() : move.looks.keySet(), builder);
        }).executes(BattleMovesDev::showMove));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> chooseArgument(@Nullable Gimmick gimmick) {
        return wordArgument("move").executes(context -> chooseMove(context, gimmick));
    }

    // Brigadier throws an error if they didn't type that one
    private static String getTyped(CommandContext<CommandSourceStack> context, String name, String fallback) {
        if (context.getNodes().stream().anyMatch(node -> node.getNode().getName().equals(name))) {
            return StringArgumentType.getString(context, name);
        }
        return fallback;
    }

    private static List<PokemonEntity> getNearbyPokemon(ServerPlayer player, Vec3 from) {
        List<PokemonEntity> nearby = new ArrayList<>(player.level()
                .getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(24)));
        nearby.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(from)));
        return nearby;
    }

    private static List<PokemonEntity> getWildPokemon(ServerPlayer player) {
        return getNearbyPokemon(player, player.position()).stream().filter(entity -> entity.getPokemon().isWild()).toList();
    }

    private static int teachMoves(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        List<MoveTemplate> moves = Arrays.stream(StringArgumentType.getString(context, "moves").split("[,/ ]+")).map(Moves::getByName)
                .filter(Objects::nonNull).toList();
        List<PokemonEntity> wild;
        if (moves.isEmpty()) wild = List.of();
        else wild = getWildPokemon(context.getSource().getPlayerOrException());
        for (PokemonEntity entity : wild) {
            entity.getPokemon().getMoveSet().clear();
            for (int i = 0; i < Math.min(4, moves.size()); i++) entity.getPokemon().getMoveSet().setMove(i, moves.get(i).create());
        }
        List<String> names = moves.stream().map(MoveTemplate::getName).toList();
        context.getSource().sendSuccess(() -> Component.literal("[battlefoe] " + wild.size() + " know " + names), false);
        return wild.size();
    }

    private static int startFight(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PokemonEntity wild = getWildPokemon(player).stream().filter(PokemonEntity::isAlive).findFirst().orElse(null);
        if (wild != null && wild.forceBattle(player)) return 1;
        return 0;
    }

    private static final class WildSide extends MultiPokemonBattleActor implements FleeableBattleActor {
        private final PokemonEntity leader;

        WildSide(List<BattlePokemon> team, PokemonEntity leader) {
            super(team, new RandomBattleAI(), UUID.randomUUID());
            this.leader = leader;
        }

        @Override public float getFleeDistance() { return -1; }

        @Override
        public Pair<ServerLevel, Vec3> getWorldAndPosition() {
            if (leader.level() instanceof ServerLevel level) return new Pair<>(level, leader.position());
            return null;
        }
    }

    private static int startDoubleFight(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        List<PokemonEntity> wild = getWildPokemon(player).stream().filter(PokemonEntity::isAlive).limit(2).toList();
        List<BattlePokemon> team = Cobblemon.INSTANCE.getStorage().getParty(player).toBattleTeam(false, false, null);
        if (wild.size() < 2 || team.size() < 2) {
            context.getSource().sendFailure(Component.literal("[battlefight] it takes two on both sides"));
            return 0;
        }

        List<BattlePokemon> wildTeam = new ArrayList<>();
        for (PokemonEntity entity : wild) {
            wildTeam.add(new BattlePokemon(entity.getPokemon(), entity.getPokemon(), afterBattle -> Unit.INSTANCE));
        }
        BattleRegistry.startBattle(BattleFormat.Companion.getGEN_9_DOUBLES(), new BattleSide(new PlayerBattleActor(player.getUUID(), team)),
                new BattleSide(new WildSide(wildTeam, wild.getFirst())), true).ifSuccessful(battle -> {
                    for (PokemonEntity entity : wild) entity.setBattleId(battle.getBattleId());
                    return Unit.INSTANCE;
                });
        return 1;
    }

    private static int chooseMove(CommandContext<CommandSourceStack> context, @Nullable Gimmick gimmick) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String move = StringArgumentType.getString(context, "move");
        String other = getTyped(context, "other", move);
        String gimmickId = gimmick == null ? null : gimmick.getId();
        ServerPlayer player = source.getPlayerOrException();
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        BattleActor actor = battle == null ? null : battle.getActor(player);
        if (actor == null || actor.getRequest() == null || !actor.getMustChoose()) {
            source.sendFailure(Component.literal("[battlechoose] nothing to choose now"));
            return 0;
        }
        String foePnx = null;
        for (BattleSide side : battle.getSides()) {
            if (side.getActivePokemon().containsAll(actor.getActivePokemon())) continue;
            for (var slot : side.getActivePokemon()) {
                if (foePnx == null && slot.getBattlePokemon() != null && slot.getBattlePokemon().getHealth() > 0) foePnx = slot.getPNX();
            }
        }

        var active = actor.getRequest().getActive();
        for (boolean aimed : new boolean[]{true, false}) {
            try {
                List<ShowdownActionResponse> responses = new ArrayList<>();
                for (int i = 0; i < actor.getActivePokemon().size(); i++) {
                    String moveId = i == 0 ? move : other;
                    boolean needsTarget = aimed && active != null && i < active.size() && active.get(i).getMoves().stream()
                            .anyMatch(option -> option.getId().equals(moveId) && SINGLE_FOE_TARGETS.contains(option.getTarget()));
                    String targetPnx = needsTarget ? foePnx : null;
                    String firstTurnGimmick = i == 0 ? gimmickId : null;
                    responses.add(new MoveActionResponse(moveId, targetPnx, firstTurnGimmick));
                }
                actor.setActionResponses(responses);
                String message = "[battlechoose] " + move + (gimmickId == null ? "" : " with " + gimmickId) + ", turn " + battle.getTurn();
                source.sendSuccess(() -> Component.literal(message), false);
                return 1;
            } catch (RuntimeException e) {
                actor.getResponses().clear();
            }
        }
        source.sendFailure(Component.literal("[battlechoose] it can't use " + move));
        return 0;
    }

    private static int showMove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String move = StringArgumentType.getString(context, "move");
        String how = getTyped(context, "how", "hit");
        List<PokemonEntity> nearby = getNearbyPokemon(context.getSource().getPlayerOrException(), context.getSource().getPosition());
        if (nearby.size() < 2) return 0;

        PokemonEntity user = nearby.getFirst();
        PokemonEntity target = nearby.get(1);
        String look = BattleMoveTable.pickLook(move, getTyped(context, "look", ""), user);
        String details = " " + how;
        String skipReason = null;
        BattleMove battleMove = BattleMoveTable.get(move, look);
        if (battleMove == null && ZaMoves.get(move) == null) skipReason = "no look";
        else if (MoveFx.getOwnAnimation(move, user) != null) skipReason = "has its own animation";
        else if (KeptAnims.getOwnStrikeSeconds(move, user) > 0
                || BattleMoveTable.hasOwnAnimation(move, user.getPokemon().getSpecies().getResourceIdentifier().getPath())) {
            skipReason = "its user's own animation";
        }

        if (skipReason != null) details = ": left as it is, " + skipReason;
        else if (!look.isEmpty()) {
            details += battleMove == null || battleMove == BattleMoveTable.get(move) ? ", no look for " + look + ": the ordinary one"
                    : " as " + look;
        }
        Component message = Component.literal("[battlemove] " + move + details);
        context.getSource().sendSuccess(() -> message, false);
        if (skipReason != null) return 1;
        if (how.equals("back") || how.equals("fail")) {
            BattleMoves.send(user, new BattleMoves.MoveUsedPacket(move, user, -1, BattleMoves.GO_BACK, 0, ""));
            return 1;
        }
        int turn = UserPath.WHOLE_MOVE;
        if (how.equals("go")) turn = UserPath.GO_ONLY;
        else if (how.equals("come")) turn = UserPath.COME_ONLY;
        BattleStage.Result result = BattleStage.Result.HIT;
        if (how.equals("miss")) result = BattleStage.Result.MISS;
        else if (how.equals("block")) result = BattleStage.Result.BLOCKED;
        boolean isLingering = BattleParts.DELAYED_EFFECTS.contains(move);
        boolean isDelayedStrike = BattleParts.DELAYED_STRIKES.contains(move);
        boolean leavesField = BattleMoves.leavesField(battleMove);
        boolean isSecondTurn = turn == UserPath.COME_ONLY;
        boolean isFirstTurn = turn == UserPath.GO_ONLY && !isLingering;
        boolean hitsTarget = !isFirstTurn && (battleMove == null || battleMove.isAimed()
                || battleMove.effectPath == BattleMove.EffectPath.AROUND);
        double hitTime;
        if (isDelayedStrike && isSecondTurn) hitTime = BattleParts.getStrikeTime(battleMove);
        else hitTime = BattleMoves.getHitTime(battleMove, move, user, target, turn);
        if (isSecondTurn && isLingering) {
            PokemonEntity receiver = move.equals("wish") ? user : target;
            BattleMoves.send(receiver, new BattleMoves.MoveUsedPacket(move, receiver, -1, turn, hitTime, look));
            return 1;
        }

        if (isFirstTurn && !leavesField) {
            MoveFx.playGathering(move, user, target, !isDelayedStrike,
                    BattleParts.getGatherTime(battleMove, ZaMoves.get(move)) + BattleParts.HOLD_SECONDS);
        } else if (!isDelayedStrike || !isSecondTurn) {
            MoveFx.playGeneric(move, user, target, result == BattleStage.Result.HIT && hitsTarget, hitTime - BattleMove.DEFAULT_HIT_TIME,
                    battleMove);
        }

        List<Integer> targetIds;
        List<Integer> resultIds;
        if (hitsTarget) {
            targetIds = List.of(target.getId());
            resultIds = List.of(result.ordinal());
        } else {
            targetIds = List.of();
            resultIds = List.of();
        }

        BattleMoves.send(user, new BattleMoves.MoveUsedPacket(move, user.getId(), targetIds, resultIds, target.getId(), turn,
                (float) hitTime, 0, look));
        return 1;
    }
}
