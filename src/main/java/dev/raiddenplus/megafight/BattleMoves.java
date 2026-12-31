package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.struct.QueryStruct;
import com.bedrockk.molang.runtime.value.StringValue;
import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.interpreter.Effect;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.api.moves.animations.ActionEffects;
import com.cobblemon.mod.common.api.moves.animations.keyframes.*;
import com.cobblemon.mod.common.api.scheduling.SchedulingFunctionsKt;
import com.cobblemon.mod.common.battles.BattleSide;
import com.cobblemon.mod.common.battles.MoveTarget;
import com.cobblemon.mod.common.battles.dispatch.*;
import com.cobblemon.mod.common.battles.interpreter.instructions.*;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import kotlin.Unit;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.DoubleSupplier;

public final class BattleMoves {
    static final int GO_BACK = 3;
    static final int MEGA_FIGHT = 4;
    static final Set<String> FIGHT_BODY_MOVES = Set.of("behemothblade", "behemothbash");
    // Tells the client it's changing form instead of moving. UserPath has the first few turn numbers
    static final int FORM_CHANGE = 5;
    private static final ResourceLocation GENERIC_MOVE = ResourceLocation.fromNamespaceAndPath("cobblemon", "generic_move");
    private static final double FORM_CHANGE_SECONDS = 0.55;
    private static final double MESSAGE_SECONDS = 1;
    private static final double READYING_HEAD_START = 1.5;

    record MoveUsedPacket(String move, int userId, List<Integer> targetIds, List<Integer> resultIds, int foeId, int turn, float hitTime,
            int hitCount, String look) implements CustomPacketPayload {
        static final Type<MoveUsedPacket> TYPE = new Type<>(RaidDenPlus.id("battle_move_used"));
        static final StreamCodec<FriendlyByteBuf, MoveUsedPacket> CODEC = StreamCodec.of((buffer, payload) -> {
            buffer.writeUtf(payload.move);
            buffer.writeVarInt(payload.userId);
            buffer.writeCollection(payload.targetIds, FriendlyByteBuf::writeVarInt);
            buffer.writeCollection(payload.resultIds, FriendlyByteBuf::writeVarInt);
            buffer.writeVarInt(payload.foeId);
            buffer.writeVarInt(payload.turn);
            buffer.writeFloat(payload.hitTime);
            buffer.writeVarInt(payload.hitCount);
            buffer.writeUtf(payload.look);
        }, buffer -> new MoveUsedPacket(buffer.readUtf(), buffer.readVarInt(), buffer.readList(FriendlyByteBuf::readVarInt),
                buffer.readList(FriendlyByteBuf::readVarInt), buffer.readVarInt(), buffer.readVarInt(), buffer.readFloat(),
                buffer.readVarInt(), buffer.readUtf()));

        MoveUsedPacket(String move, Entity user, int foeId, int turn, double hitTime, String look) {
            this(move, user.getId(), List.of(), List.of(), foeId, turn, (float) hitTime, 0, look);
        }

        @Override public Type<MoveUsedPacket> type() { return TYPE; }
        MoveUsedPacket withHit(double hitTime, String look) {
            return new MoveUsedPacket(move, userId, targetIds, resultIds, foeId, turn, (float) hitTime, hitCount, look);
        }

        BattleStage.Result getResult(int targetIndex) {
            BattleStage.Result[] allResults = BattleStage.Result.values();
            int resultId = 0;
            if (targetIndex >= 0 && targetIndex < resultIds.size()) resultId = resultIds.get(targetIndex);
            if (resultId >= 0 && resultId < allResults.length) return allResults[resultId];
            return BattleStage.Result.HIT;
        }
    }

    // Lets us put the Pokemon back if the second turn never comes
    private record HalfwayMove(PokemonBattle battle, BattlePokemon pokemon, PokemonEntity entity, String move, int lastTurn,
            @Nullable BattleMessage startMessage) {
        boolean isOver() {
            BattleMessage lastMessage = battle.getMinorBattleActions().get(pokemon.getUuid());
            return battle.getEnded() || entity.isRemoved() || pokemon.getHealth() <= 0 || battle.getTurn() >= lastTurn
                    || lastMessage != null && lastMessage != startMessage && lastMessage.getId().equals("cant");
        }
    }

    // For moves that land on a spot a few turns later like Future Sight
    private record DelayedHit(PokemonBattle battle, String move, String look, String targetPnx, PokemonEntity user, int lastTurn) {
        boolean matches(PokemonBattle otherBattle, String id, String pnx) {
            return battle == otherBattle && move.equals(id) && targetPnx.equals(pnx);
        }
    }

    private record MoveRead(MoveInstruction move, BattleOutcome outcome, int turn, String look) {}

    private static final List<HalfwayMove> HALFWAY = new ArrayList<>();
    private static final List<DelayedHit> COMING = new ArrayList<>();
    private static @Nullable MoveRead lastRead;

    private BattleMoves() {}

    static void register() {
        Packets.registerToClient(MoveUsedPacket.TYPE, MoveUsedPacket.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            List<HalfwayMove> over = HALFWAY.stream().filter(HalfwayMove::isOver).toList();
            HALFWAY.removeAll(over);
            over.forEach(halfway -> sendBack(halfway.entity));
            COMING.removeIf(coming -> coming.battle.getEnded() || coming.battle.getTurn() >= coming.lastTurn);
        });

        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            HALFWAY.clear();
            COMING.clear();
            lastRead = null;
        });
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> preload());
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            if (event.getPlayer() == null) preload();
        });
        if (DevBuild.isDevBuild()) BattleMovesDev.register();
    }

    private static void preload() {
        ZaMoves.get("");
        ZaBosses.getStage(0);
        BattleMoveTable.get("");
        MoveSounds.preload();
        CustomMoves.load();
        Trait.load();
        MoveFx.getOwnAnimation("", null);
    }

    static boolean shouldShow(String id, PokemonEntity user) {
        return (BattleMoveTable.hasEffect(id, user) || ZaMoves.get(id) != null) && MoveFx.getOwnAnimation(id, user) == null
                && KeptAnims.getOwnStrikeSeconds(id, user) <= 0 && !BattleMoveTable.hasOwnAnimation(id,
                user.getPokemon().getSpecies().getResourceIdentifier().getPath());
    }

    static boolean leavesField(@Nullable BattleMove move) {
        return move != null && move.userMovement.leavesField() && move.staysAway;
    }

    private static String getMoveId(MoveInstruction move) {
        return move.getEffect().getId().toLowerCase(Locale.ROOT);
    }

    private static @Nullable PokemonEntity getEntity(@Nullable BattlePokemon pokemon) {
        if (pokemon == null) return null;
        return pokemon.getEntity();
    }

    // Gets asked for twice but it can only be worked out once
    private static MoveRead readMove(MoveInstruction move, PokemonBattle battle, BattlePokemon user, PokemonEntity entity, String id) {
        if (lastRead != null && lastRead.move == move) return lastRead;

        BattleOutcome outcome = BattleOutcome.fromMove(move, battle);
        HalfwayMove previous = HALFWAY.stream().filter(halfway -> halfway.entity == entity).findFirst().orElse(null);
        HALFWAY.remove(previous);
        boolean isShown = shouldShow(id, entity) && !outcome.failed;
        boolean isSecondTurn = previous != null && isShown && previous.move.equals(id);
        if (previous != null && !isSecondTurn) sendBack(entity);
        boolean startsStoring = outcome.hasBegun && (BattleParts.STORING_MOVES.contains(id) || BattleParts.DELAYED_STRIKES.contains(id));
        int turn = UserPath.WHOLE_MOVE;
        if (isShown && (outcome.charging || startsStoring || BattleParts.DELAYED_EFFECTS.contains(id))) {
            turn = UserPath.GO_ONLY;
        } else if (isSecondTurn) {
            turn = UserPath.COME_ONLY;
        }
        if (turn == UserPath.GO_ONLY && !BattleParts.hasSeparateParts(id)) startHalfway(battle, user, entity, id, outcome.charging ? 2 : 4);
        return lastRead = new MoveRead(move, outcome, turn, BattleMoveTable.pickLook(id, getLookWord(move.getMessage(), id), entity));
    }

    // Showdown sends an animation or type and that says which look it is
    static String getLookWord(BattleMessage message, String id) {
        String animation = normalise(message.optionalArgument("anim"));
        if (animation.startsWith(id) && animation.length() > id.length()) return animation.substring(id.length());
        if (id.equals("terablast")) return "";
        return normalise(message.optionalArgument("type"));
    }

    private static String normalise(@Nullable String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static void startHalfway(PokemonBattle battle, BattlePokemon user, PokemonEntity entity, String id, int turns) {
        HALFWAY.removeIf(halfway -> halfway.entity == entity);
        HALFWAY.add(new HalfwayMove(battle, user, entity, id, battle.getTurn() + turns,
                battle.getMinorBattleActions().get(user.getUuid())));
    }

    public static void showMove(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target) {
        try {
            String id = getMoveId(move);
            BattlePokemon user = move.getUserPokemon();
            PokemonEntity entity = getEntity(user);
            if (entity == null) return;
            MoveRead moveRead = readMove(move, battle, user, entity, id);
            BattleOutcome outcome = moveRead.outcome;
            if (outcome.failed || !shouldShow(id, entity)) return;
            BattleMove battleMove = BattleMoveTable.get(id, moveRead.look);
            List<BattlePokemon> targets = List.of();
            if (hitsEveryone(id, battleMove)) targets = getOthers(battle, user);
            else if (!outcome.charging) targets = getTargets(move, battle, target, outcome);
            else if (battleMove != null && battleMove.carriesTarget && outcome.pickedUp != null) targets = List.of(outcome.pickedUp);
            if (BattleParts.DELAYED_STRIKES.contains(id) && outcome.hasBegun && !targets.isEmpty()) {
                addComing(battle, id, moveRead.look, targets.getFirst(), entity, 3);
            }
            if (id.equals("wish")) addComing(battle, id, moveRead.look, user, entity, 2);
            else if (id.equals("yawn") && !targets.isEmpty()) addComing(battle, id, moveRead.look, targets.getFirst(), entity, 2);
            send(entity, id, targets, outcome, getFoeId(battle, user), moveRead.turn,
                    getTiming(battleMove, id, entity, targets, moveRead.turn).hitTime, outcome.hitCount, moveRead.look);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't show a move's effect in a battle", e);
        }
    }

    private static void addComing(PokemonBattle battle, String id, String look, BattlePokemon target, PokemonEntity user, int turns) {
        for (var slot : battle.getActivePokemon()) {
            if (slot.getBattlePokemon() != target) continue;
            COMING.removeIf(coming -> coming.matches(battle, id, slot.getPNX()));
            COMING.add(new DelayedHit(battle, id, look, slot.getPNX(), user, battle.getTurn() + turns));
            return;
        }
    }

    // For the parts that aren't the move itself, like Focus Punch getting ready or a wish coming true
    public static void onMessage(InstructionSet instructions, InterpreterInstruction instruction, PokemonBattle battle) {
        switch (instruction) {
            case SingleTurnInstruction singleTurn
                    when BattleParts.READYING_MOVES.contains(BattleOutcome.getEffectId(singleTurn.getMessage())) ->
                    showPart(battle, () -> showReadying(battle, singleTurn.getMessage(), 1, READYING_HEAD_START));
            case ActivateInstruction activate when BattleParts.STORING_MOVES.contains(BattleOutcome.getEffectId(activate.getMessage())) ->
                    showPart(battle, () -> showReadying(battle, activate.getMessage(), 3, 0));
            case EndInstruction end -> {
                String id = BattleOutcome.getEffectId(end.getMessage());
                if (BattleParts.STORING_MOVES.contains(id) && !end.getMessage().hasOptionalArgument("silent")) {
                    showPart(battle, () -> showRelease(instructions, instruction, battle, end.getMessage(), id));
                } else if (BattleParts.hasSeparateParts(id)) {
                    showPart(battle, () -> showLanding(instructions, instruction, battle, end.getMessage(), id));
                }
            }
            case HealInstruction heal when heal.getPublicMessage().effect("from") instanceof Effect effect
                    && effect.getId().equals("wish") ->
                    showPart(battle, () -> showLanding(instructions, instruction, battle, heal.getPublicMessage(), "wish"));
            case FormeChangeInstruction formeChange -> showPart(battle, () -> showFormChange(battle, formeChange.getMessage()));
            default -> {
            }
        }
    }

    private static void showPart(PokemonBattle battle, DoubleSupplier showAndGetSeconds) {
        battle.dispatch(() -> {
            double seconds = 0;
            try {
                seconds = showAndGetSeconds.getAsDouble();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't show a part of a move in a battle", e);
            }
            if (seconds > 0.03) return new WaitDispatch((float) seconds);
            return DispatchResultKt.getGO();
        });
    }

    private static double showFormChange(PokemonBattle battle, BattleMessage message) {
        PokemonEntity entity = getEntity(BattleOutcome.getPokemon(message, battle));
        if (entity == null || !entity.getPokemon().getSpecies().getResourceIdentifier().getPath().equals("meloetta")
                || !shouldShow("relicsong", entity)) {
            return 0;
        }
        send(entity, new MoveUsedPacket("relicsong", entity, -1, FORM_CHANGE, 0, ""));
        return FORM_CHANGE_SECONDS;
    }

    private static double showReadying(PokemonBattle battle, BattleMessage message, int turns, double headStart) {
        String id = BattleOutcome.getEffectId(message);
        BattlePokemon user = BattleOutcome.getPokemon(message, battle);
        PokemonEntity entity = getEntity(user);
        if (entity == null || !shouldShow(id, entity)) return 0;
        startHalfway(battle, user, entity, id, turns);
        playGatherAnimation(entity);
        send(entity, new MoveUsedPacket(id, entity, getFoeId(battle, user), UserPath.GO_ONLY, BattleMove.DEFAULT_HIT_TIME,
                BattleMoveTable.pickLook(id, "", entity)));
        return BattleParts.getGatherTime(BattleMoveTable.get(id), ZaMoves.get(id)) + BattleParts.HOLD_SECONDS - headStart;
    }

    private static double showRelease(InstructionSet instructions, InterpreterInstruction instruction, PokemonBattle battle,
            BattleMessage message, String id) {
        BattlePokemon user = BattleOutcome.getPokemon(message, battle);
        PokemonEntity entity = getEntity(user);
        if (entity == null) return 0;
        BattleOutcome outcome = BattleOutcome.fromInstructions(instructions, instruction, battle);
        List<BattlePokemon> targets = outcome.affected.stream().filter(target -> target != user && target.getEntity() != null).toList();
        boolean wasHalfway = HALFWAY.removeIf(halfway -> halfway.entity == entity);
        if (targets.isEmpty() || !shouldShow(id, entity)) {
            if (wasHalfway) sendBack(entity);
            return 0;
        }
        double hitTime = getHitTime(BattleMoveTable.get(id), id, entity, getFirstEntity(targets, entity), UserPath.COME_ONLY);
        FightPackets.playAnimation(entity, List.of("physical"));
        send(entity, id, targets, outcome, getFoeId(battle, user), UserPath.COME_ONLY, hitTime, 0, "");
        return hitTime - MESSAGE_SECONDS;
    }

    private static double showLanding(InstructionSet instructions, InterpreterInstruction instruction, PokemonBattle battle,
            BattleMessage message, String id) {
        BattlePokemon target = BattleOutcome.getPokemon(message, battle);
        PokemonEntity entity = getEntity(target);
        DelayedHit landing = null;
        for (var slot : battle.getActivePokemon()) {
            for (DelayedHit coming : COMING) {
                if (slot.getBattlePokemon() == target && coming.matches(battle, id, slot.getPNX())) landing = coming;
            }
        }

        COMING.remove(landing);
        if (entity == null || landing == null) return 0;
        if (BattleParts.DELAYED_EFFECTS.contains(id)) {
            if (id.equals("yawn") && !fallsAsleep(instructions, instruction, target, battle)) return 0;
            send(entity, new MoveUsedPacket(id, entity, getFoeId(battle, target), UserPath.COME_ONLY, BattleMove.DEFAULT_HIT_TIME,
                    landing.look));
            return id.equals("wish") ? 0.45 : 0;
        }

        PokemonEntity user = landing.user;
        if (user.isRemoved() || user.level() != entity.level()) user = findOpponent(battle, target);
        if (user == null) user = entity;
        double strikeTime = BattleParts.getStrikeTime(BattleMoveTable.get(id, landing.look));
        send(entity, new MoveUsedPacket(id, user.getId(), List.of(entity.getId()),
                List.of(BattleOutcome.fromInstructions(instructions, instruction, battle).getResult(target).ordinal()), -1,
                UserPath.COME_ONLY, (float) strikeTime, 0, landing.look));
        return strikeTime - MESSAGE_SECONDS;
    }

    private static boolean fallsAsleep(InstructionSet instructions, InterpreterInstruction start, BattlePokemon pokemon,
            PokemonBattle battle) {
        for (InterpreterInstruction instruction : instructions.getSubsequentInstructions(start)) {
            if (instruction instanceof StatusInstruction status) return BattleOutcome.getPokemon(status.getMessage(), battle) == pokemon;
            if (instruction instanceof MoveInstruction || instruction instanceof TurnInstruction) return false;
        }
        return false;
    }

    public static @Nullable ActionEffectTimeline adjustTimeline(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target,
            @Nullable ActionEffectTimeline timeline) {
        try {
            String id = getMoveId(move);
            BattlePokemon user = move.getUserPokemon();
            PokemonEntity entity = getEntity(user);
            if (entity == null || timeline == null || !MoveFx.isNotForMoves(timeline)) return timeline;
            ActionEffectTimeline ownTimeline = MoveFx.getOwnAnimation(id, entity);
            ActionEffectTimeline generic = ActionEffects.INSTANCE.getActionEffects().get(GENERIC_MOVE);
            if (ownTimeline != null) return ownTimeline;
            if (generic == null || !shouldShow(id, entity)) return timeline;
            timeline = generic;
            MoveRead moveRead = readMove(move, battle, user, entity, id);
            if (moveRead.outcome.failed) return timeline;
            BattleMove battleMove = BattleMoveTable.get(id, moveRead.look);
            if (moveRead.turn == UserPath.GO_ONLY && !BattleParts.DELAYED_EFFECTS.contains(id)) {
                if (leavesField(battleMove)) return timeline;
                return createGatherTimeline(timeline, entity, !BattleParts.DELAYED_STRIKES.contains(id),
                    BattleParts.getGatherTime(battleMove, ZaMoves.get(id)) + BattleParts.HOLD_SECONDS);
            }
            if (MoveSounds.hasHitSound(id, moveRead.look)) timeline = withoutSounds(timeline);
            Timing timing = getTiming(battleMove, id, entity, getTargets(move, battle, target, moveRead.outcome), moveRead.turn);
            timeline = addWait(addWait(timeline, timing.hitTime - timing.travelTime - BattleMove.DEFAULT_HIT_TIME, 0),
                    timing.travelTime, 1);
            if (battleMove == null) return timeline;
            return withLookType(timeline, move.getMove(), battleMove);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't hold a battle for a move's effect", e);
            return timeline;
        }
    }

    private static void playGatherAnimation(PokemonEntity user) {
        FightPackets.playAnimation(user, List.of("status"));
    }

    private static ActionEffectKeyframe createWait(double seconds) {
        return context -> SchedulingFunctionsKt.delayedFuture((float) seconds);
    }

    static ActionEffectTimeline createGatherTimeline(ActionEffectTimeline timeline, PokemonEntity user, boolean playsAnimation,
            double seconds) {
        List<ActionEffectKeyframe> keyframes = new ArrayList<>();
        boolean isHeld = true;
        for (ActionEffectKeyframe keyframe : timeline.getTimeline()) {
            if (keyframe instanceof AnimationActionEffectKeyframe) {
                keyframes.add(!playsAnimation ? keyframe : context -> {
                    playGatherAnimation(user);
                    return CompletableFuture.completedFuture(Unit.INSTANCE);
                });
                double animationSeconds = playsAnimation ? 0 : BattleMove.DEFAULT_HIT_TIME;
                if (seconds > animationSeconds) keyframes.add(createWait(seconds - animationSeconds));
            } else if (keyframe instanceof RemoveHoldsActionEffectKeyframe) isHeld = false;
            if (keyframe instanceof AddHoldsActionEffectKeyframe || !isHeld) keyframes.add(keyframe);
        }
        return new ActionEffectTimeline(keyframes, timeline.getCondition());
    }

    static ActionEffectTimeline delayTimeline(ActionEffectTimeline timeline, double seconds) {
        return addWait(timeline, seconds, 0);
    }

    private static ActionEffectTimeline addWait(ActionEffectTimeline timeline, double seconds, int keyframesAfter) {
        if (seconds < 0.03) return timeline;
        List<ActionEffectKeyframe> keyframes = new ArrayList<>(timeline.getTimeline());
        int index = 0;
        while (index < keyframes.size() && !(keyframes.get(index) instanceof AnimationActionEffectKeyframe)) index++;
        if (index == keyframes.size() && keyframesAfter > 0) return timeline;
        keyframes.add(index == keyframes.size() ? 0 : index + keyframesAfter, createWait(Math.min(seconds, BattleMove.MAX_HIT_TIME)));
        return new ActionEffectTimeline(keyframes, timeline.getCondition());
    }

    static ActionEffectTimeline withoutSounds(ActionEffectTimeline timeline) {
        return new ActionEffectTimeline(withoutSounds(timeline.getTimeline()), timeline.getCondition());
    }

    static List<ActionEffectKeyframe> withoutSounds(List<ActionEffectKeyframe> keyframes) {
        List<ActionEffectKeyframe> kept = new ArrayList<>();
        for (ActionEffectKeyframe keyframe : keyframes) {
            if (keyframe instanceof SequenceActionEffectKeyframe sequence) {
                SequenceActionEffectKeyframe silentSequence = new SequenceActionEffectKeyframe(withoutSounds(sequence.getKeyframes()));
                silentSequence.setCondition(sequence.getCondition());
                kept.add(silentSequence);
            } else if (keyframe instanceof ParallelActionEffectKeyframe parallel) {
                ParallelActionEffectKeyframe silentParallel = new ParallelActionEffectKeyframe();
                silentParallel.setKeyframes(withoutSounds(parallel.getKeyframes()));
                silentParallel.setCondition(parallel.getCondition());
                kept.add(silentParallel);
            } else if (!isSound(keyframe)) kept.add(keyframe);
        }
        return kept;
    }

    private static boolean isSound(ActionEffectKeyframe keyframe) {
        return keyframe instanceof EntitySoundActionEffectKeyframe || keyframe instanceof EntityMoLangActionEffectKeyframe molang
                && molang.getExpressions().stream().allMatch(expression -> expression.contains("q.sound("));
    }

    // Cobblemon's particles use the move's type and need to be told when a look has a different one
    static ActionEffectTimeline withLookType(ActionEffectTimeline timeline, MoveTemplate move, BattleMove look) {
        String type = ZaDamage.TYPES[look.type];
        if (look == BattleMoveTable.get(look.id) || type.equals(move.getElementalType().getShowdownId())) return timeline;
        List<ActionEffectKeyframe> keyframes = new ArrayList<>(timeline.getTimeline());
        keyframes.addFirst(context -> {
            if (move.getStruct() instanceof QueryStruct moveStruct) {
                QueryStruct lookStruct = new QueryStruct(new HashMap<>(moveStruct.getFunctions()))
                        .addFunction("type", params -> new StringValue(type));
                context.getRuntime().getEnvironment().query.addFunction("move", params -> lookStruct);
            }
            return CompletableFuture.completedFuture(Unit.INSTANCE);
        });
        return new ActionEffectTimeline(keyframes, timeline.getCondition());
    }

    private static boolean hitsEveryone(String id, @Nullable BattleMove move) {
        return move != null && move.isAimed() && Moves.getByName(id) instanceof MoveTemplate template
                && template.getTarget() == MoveTarget.all;
    }

    private static boolean hasPokemon(BattleSide side, BattlePokemon pokemon) {
        return side.getActivePokemon().stream().anyMatch(slot -> slot.getBattlePokemon() == pokemon);
    }

    private static List<BattlePokemon> getOthers(PokemonBattle battle, BattlePokemon user) {
        List<BattlePokemon> others = new ArrayList<>();
        for (boolean isOwnSide : new boolean[]{false, true}) {
            for (BattleSide side : battle.getSides()) {
                for (var slot : side.getActivePokemon()) {
                    if (slot.getBattlePokemon() instanceof BattlePokemon pokemon && pokemon != user
                            && hasPokemon(side, user) == isOwnSide) {
                        others.add(pokemon);
                    }
                }
            }
        }
        return others;
    }

    private static List<BattlePokemon> getTargets(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target,
            BattleOutcome outcome) {
        List<BattlePokemon> targets = new ArrayList<>();
        for (String pnx : move.getSpreadTargets()) {
            for (var slot : battle.getActivePokemon()) {
                if (pnx.equals(slot.getPNX()) && slot.getBattlePokemon() != null) targets.add(slot.getBattlePokemon());
            }
        }
        if (targets.isEmpty() && target != null) targets.add(target);
        return targets.isEmpty() ? outcome.affected : targets;
    }

    private static @Nullable PokemonEntity getFirstEntity(List<BattlePokemon> targets, PokemonEntity user) {
        return targets.stream().map(BattlePokemon::getEntity).filter(entity -> entity != null && entity != user).findFirst().orElse(null);
    }

    private record Timing(double travelTime, double hitTime) {}

    private static Timing getTiming(@Nullable BattleMove move, String id, PokemonEntity user, List<BattlePokemon> targets, int turn) {
        PokemonEntity firstTarget = getFirstEntity(targets, user);
        double gap = firstTarget == null ? 0 : getGap(user, firstTarget);
        double releaseHitTime = move == null ? BattleMove.DEFAULT_HIT_TIME : move.hitTime;
        double travelTime;
        if (turn != UserPath.WHOLE_MOVE || firstTarget == null) {
            travelTime = 0;
        } else {
            travelTime = Math.min(BattleMove.MAX_HIT_TIME - releaseHitTime, move == null ? getTravelTime(ZaMoves.get(id), gap)
                : move.getTravelTime(gap));
        }
        if (travelTime < 0.03) return new Timing(0, getHitTime(move, id, user, firstTarget, turn));
        return new Timing(travelTime, releaseHitTime + travelTime);
    }

    private static double getTravelTime(@Nullable ZaMoves.Move move, double gap) {
        if (move == null || move.isStatus() && !MoveShape.hasTargetEffects(move) || MoveShape.isFalling(move)) return 0;
        return switch (MoveShape.getPlacement(false, move)) {
            case LINE -> RollingWave.MOVES.contains(move.id) ? RollingWave.getSeconds(gap) : BattleMove.BEAM_TIME;
            case FLYING -> MoveShape.getBullets(move).mapToDouble(ZaMoves.Bullet::velocity).filter(velocity -> velocity > 0)
                    .map(velocity -> Math.min(BattleMove.MAX_FLIGHT_TIME, gap / velocity)).findFirst().orElse(0);
            default -> 0;
        };
    }

    static double getHitTime(@Nullable BattleMove move, String id, PokemonEntity user, @Nullable PokemonEntity firstTarget, int turn) {
        if (move == null || turn == UserPath.GO_ONLY && !BattleParts.DELAYED_EFFECTS.contains(id)) return BattleMove.DEFAULT_HIT_TIME;
        double gap = firstTarget == null ? 0 : getGap(user, firstTarget);
        if (turn == UserPath.COME_ONLY && (!leavesField(move) || move.userMovement == BattleMove.UserMovement.SHROUD)) {
            return move.getSecondHitTime(gap);
        }
        if (firstTarget == null) return move.hitTime;
        return move.getHitTime(gap);
    }

    static double getGap(Entity user, Entity target) {
        return BattleStage.getGap(getBody(user), getBody(target));
    }

    static Body getBody(Entity entity) {
        return new Body(entity.getX(), entity.getY(), entity.getZ(), entity.getBbHeight(), entity.getBbWidth());
    }

    private static int getFoeId(PokemonBattle battle, BattlePokemon user) {
        if (findOpponent(battle, user) instanceof PokemonEntity entity) return entity.getId();
        return -1;
    }

    private static @Nullable PokemonEntity findOpponent(PokemonBattle battle, BattlePokemon user) {
        for (BattleSide side : battle.getSides()) {
            if (hasPokemon(side, user)) continue;
            for (var slot : side.getActivePokemon()) if (getEntity(slot.getBattlePokemon()) instanceof PokemonEntity entity) return entity;
        }
        return null;
    }

    private static void sendBack(PokemonEntity user) {
        send(user, new MoveUsedPacket("", user, -1, GO_BACK, 0, ""));
    }

    private static void send(PokemonEntity user, String id, List<BattlePokemon> targets, BattleOutcome outcome, int foeId, int turn,
            double hitTime, int hitCount, String look) {
        Map<Integer, Integer> results = new LinkedHashMap<>();
        for (BattlePokemon target : targets) {
            if (target.getEntity() instanceof PokemonEntity entity && entity != user) {
                results.putIfAbsent(entity.getId(), outcome.getResult(target).ordinal());
            }
        }
        send(user, new MoveUsedPacket(id, user.getId(), List.copyOf(results.keySet()), List.copyOf(results.values()), foeId, turn,
                (float) hitTime, hitCount, look));
    }

    static void send(PokemonEntity user, MoveUsedPacket used) {
        Packets.getTrackingPlayers(user).forEach(player -> Packets.send(player, used));
    }
}
