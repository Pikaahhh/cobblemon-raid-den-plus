package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.Packets;
import dev.raiddenplus.bodyacts.*;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.mega.DynamaxCloud;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class BattleMovesClient {
    private static final double DEFAULT_HIT_TIME = BattleMove.DEFAULT_HIT_TIME;
    private static final double REAIM_DISTANCE = 0.1;
    private static final double STRUCK_DELAY = 0.1;
    private static final double FULL_REPEAT_INTERVAL = 1.5;

    private record QueuedAction(int tick, Level level, Runnable action) {}

    private record Aimed(BattleMoves.MoveUsedPacket used, BattleMove move, double radius, HandFx.Use use, Entity user, Entity target,
            FxClock clock, Vec3 targetPos) {}

    private static final List<QueuedAction> QUEUED = new ArrayList<>();
    private static final List<Aimed> CHARGING = new ArrayList<>();
    private static int currentTick;

    private static boolean started;

    private BattleMovesClient() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> {
            // NeoForge doesn't have an event for when the game has started so this uses the first tick
            if (started) return;
            started = true;
            ZaMoves.get("");
            ZaBosses.getStage(0);
            FxScripts.getScript("", 0);
            BattleMoveTable.effectNames = FxScripts.scriptNames(); // Saves reading those big files again
            BattleMoveTable.get("");
            MoveSounds.preload();
            ZaFxData.getMesh("");
            for (String sheet : List.of("atlas", "cells", "ruin_core")) RaidRender.loadTexture(HandFxClient.getSheetTexture(sheet));
        });

        Packets.setClientHandler(BattleMoves.MoveUsedPacket.TYPE, used -> Minecraft.getInstance().execute(() -> play(used)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                QUEUED.clear();
                CHARGING.clear();
            }
            UserMoves.tick(mc);
            if (mc.level == null || mc.isPaused()) return;
            currentTick++;
            CHARGING.replaceAll(BattleMovesClient::updateAim);
            CHARGING.removeIf(aimed -> isReleased(aimed) || aimed.user.isRemoved());
            List<QueuedAction> due = QUEUED.stream().filter(task -> task.tick <= currentTick).toList();
            QUEUED.removeAll(due);
            for (QueuedAction task : due) if (task.level == mc.level) task.action.run();
        });
    }

    static void runLater(double seconds, Runnable action) {
        QUEUED.add(new QueuedAction(currentTick + (int) Math.round(seconds * 20), Minecraft.getInstance().level, action));
    }

    private static boolean isReleased(Aimed aimed) {
        return aimed.use.stopTime >= 0 || aimed.target.isRemoved() || aimed.clock.effectTime(HandFxClient.now()) >= aimed.use.releaseTime;
    }

    private static Aimed updateAim(Aimed aimed) {
        if (isReleased(aimed) || aimed.target.position().distanceTo(aimed.targetPos) < REAIM_DISTANCE) return aimed;
        List<BattleStage.Target> targets = List.of(new BattleStage.Target(getBody(aimed.target), aimed.used.getResult(0)));
        HandFxClient.aimAgain(aimed.use, new BattleStage(aimed.move, aimed.radius, getBody(aimed.user), targets, null, aimed.used.hitTime(),
                UserPath.WHOLE_MOVE, aimed.used.hitCount()));
        return new Aimed(aimed.used, aimed.move, aimed.radius, aimed.use, aimed.user, aimed.target, aimed.clock, aimed.target.position());
    }

    static @Nullable Body getBody(@Nullable Entity entity) {
        if (entity == null) return null;
        return EffectBodies.getBody(entity, 1);
    }

    static @Nullable Entity getEntity(Minecraft mc, int id) {
        if (id < 0) return null;
        return mc.level.getEntity(id);
    }

    static List<Entity> getTargets(BattleMoves.MoveUsedPacket used, Minecraft mc) {
        List<Entity> targets = new ArrayList<>();
        for (int id : used.targetIds()) if (mc.level.getEntity(id) instanceof Entity entity) targets.add(entity);
        return targets;
    }

    static BattleStage.Result getResult(BattleMoves.MoveUsedPacket used, Entity target) {
        return used.getResult(used.targetIds().indexOf(target.getId()));
    }

    private static List<PokemonEntity> getBattlers(Entity user, double range, Minecraft mc) {
        if (!(user instanceof PokemonEntity pokemon) || pokemon.getBattleId() == null) return List.of();
        return mc.level.getEntitiesOfClass(PokemonEntity.class, user.getBoundingBox().inflate(range),
                entity -> pokemon.getBattleId().equals(entity.getBattleId()));
    }

    private static void play(BattleMoves.MoveUsedPacket used) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Entity user = mc.level.getEntity(used.userId());
        BattleMove battleMove = BattleMoveTable.get(used.move(), used.look());
        if (used.turn() == BattleMoves.GO_BACK) {
            UserMoves.bringBack(used.userId());
            HandFxClient.settle(used.userId());
        } else if (used.turn() == BattleMoves.FORM_CHANGE) {
            if (!MegaFightClient.isActive() && user instanceof PokemonEntity entity) FormChangeFx.play(entity);
        } else if (user != null && battleMove != null) {
            if (MegaFightClient.isActive() != (used.turn() == BattleMoves.MEGA_FIGHT)) return;
            if (battleMove.userMovement.needsBodyAnimation() && !BodyActs.hasClip(user, used.move())) playNormalLook(used, user, mc);
            else playStaged(used, battleMove, user, mc);
        } else if (user != null && ZaMoves.get(used.move()) instanceof ZaMoves.Move move && !MegaFightClient.isActive()) {
            ZaMovePlayer.play(used, move, user, mc);
        }
    }

    // Some looks only work with a body animation. Models without it get the normal one instead
    private static void playNormalLook(BattleMoves.MoveUsedPacket used, Entity user, Minecraft mc) {
        String species = "";
        if (user instanceof PokemonEntity entity) {
            species = entity.getPokemon().getSpecies().getResourceIdentifier().getPath();
        }
        String look;
        if (!species.isEmpty() && used.look().startsWith(species)) look = used.look().substring(species.length());
        else look = "";
        BattleMove move = BattleMoveTable.get(used.move(), look);
        double delay;
        if (used.turn() == BattleMoves.MEGA_FIGHT) delay = 0;
        else delay = Math.max(0, used.hitTime() - (move == null ? DEFAULT_HIT_TIME : move.hitTime));
        runLater(delay, () -> {
            if (move == null) play(used.withHit(DEFAULT_HIT_TIME, look));
            else if (!user.isRemoved()) playStaged(used.withHit(used.hitTime() - delay, look), move, user, mc);
        });
    }

    private static void startPath(@Nullable Entity entity, @Nullable UserPath path) {
        if (entity != null && path != null && UserMoves.isAtItsSpot(entity) && !DynamaxCloud.isDynamaxed(entity)) {
            UserMoves.start(entity, path, -1, false);
        }
    }

    private static void playStaged(BattleMoves.MoveUsedPacket used, BattleMove move, Entity user, Minecraft mc) {
        int userId = user.getId();
        String bodyLook = BodyActs.getEffectLook(user, used.move(), move.effectName);
        FxScripts.Script script = bodyLook == null ? null : FxScripts.getScript(bodyLook, 0);
        if (script == null) script = FxScripts.getScript(move.effectName, 0);
        List<Entity> targets = getTargets(used, mc);
        if (script == null || targets.isEmpty() && move.isAimed() && used.turn() != UserPath.GO_ONLY
                && !BattleParts.DELAYED_EFFECTS.contains(move.id)) {
            UserMoves.bringBack(userId);
            return;
        }

        Entity first = targets.isEmpty() ? null : targets.getFirst();
        Entity foe = getEntity(mc, used.foeId());
        List<BattleStage.Target> stageTargets = targets.stream()
                .map(entity -> new BattleStage.Target(getBody(entity), getResult(used, entity))).toList();
        boolean wasAway = UserMoves.isAway(userId);
        boolean isMegaFight = used.turn() == BattleMoves.MEGA_FIGHT;
        boolean isDive = move.userMovement == BattleMove.UserMovement.DIVES;
        int turn;
        if (isMegaFight || used.turn() == UserPath.COME_ONLY && !wasAway && BattleMoves.leavesField(move)) {
            turn = UserPath.WHOLE_MOVE;
        } else {
            turn = used.turn();
        }

        // Slow moves and dives do the whole thing again for every hit and don't count here
        boolean playsOnce = !isMegaFight && move.hitCount > 1 && (isDive || move.hitInterval >= FULL_REPEAT_INTERVAL)
                && (used.hitCount() == 1 || stageTargets.stream().noneMatch(target -> target.result() == BattleStage.Result.HIT));
        BattleStage stage = new BattleStage(move, script.radius, getBody(user), stageTargets, getBody(foe),
                Mth.clamp(used.hitTime(), BattleParts.DEFAULT_STRIKE_TIME, BattleMove.MAX_HIT_TIME), turn, playsOnce ? 1 : used.hitCount());
        if (DynamaxCloud.isDynamaxed(user) || BodyActs.travels(user, used.move())) stage.cancelMovement();
        double actTime;
        if (move.isAimed() && move.effectPath == BattleMove.EffectPath.CONTACT) actTime = stage.hitTime;
        else actTime = stage.releaseTime;
        if (isMegaFight) {
            playInMegaFight(used, move, script, stage, user, first == null ? foe : first, actTime);
            return;
        }

        startReactions(stage, user, targets, mc);
        String timesSuffix = "";
        if (playsOnce) timesSuffix = "once";
        else if (isDive && used.hitCount() == 2) timesSuffix = "twice";
        BodyActs.onMoveUsed(user, used.move(), used.look() + timesSuffix, first, actTime, playsOnce ? 0 : used.hitCount());
        UrsalunaBeam.setTarget(user, first);
        Boomerang.setTarget(user, first, !stageTargets.isEmpty() && stageTargets.getFirst().result() == BattleStage.Result.MISS);
        boolean isReadying = turn == UserPath.GO_ONLY && BattleParts.READYING_MOVES.contains(used.move());
        if (!isReadying && (turn == UserPath.WHOLE_MOVE || !BodyActs.playPart(user, used.move(), turn == UserPath.GO_ONLY))) {
            BodyActs.onMoveStarted(user, used.move(), stage.hitTime);
        }
        startShines(used, move, stage, user, targets);
        if (stage.userPath != null) {
            boolean carriesTarget = stage.carriedPath != null && first != null;
            UserMoves.start(user, stage.userPath, carriesTarget ? first.getId() : -1, true);
            if (carriesTarget) UserMoves.start(first, stage.carriedPath, userId, false);
        } else if (wasAway) UserMoves.bringBack(userId);

        HandFxClient.playStaged(stage, new FxScript(script), user, first == null ? foe : first);
        if (FxScripts.coversField(script)) coverField(user, foe, targets, mc);
        playSounds(used, stage, user, targets, turn);
    }

    private static void startReactions(BattleStage stage, Entity user, List<Entity> targets, Minecraft mc) {
        if (stage.liftsTarget) {
            startPath(targets.isEmpty() ? null : targets.getFirst(), stage.carriedPath);
            stage.carriedPath = null;
        }
        for (int i = 0; i < stage.targetReactions.length; i++) {
            if (targets.get(i) != user) startPath(targets.get(i), stage.targetReactions[i]);
        }
        startPath(user, stage.userReaction);
        if (stage.reactionForAll == null) return;
        for (Entity entity : getBattlers(user, 24, mc)) {
            if (!targets.contains(entity)) startPath(entity, stage.reactionForAll.apply(getBody(entity)));
        }
    }

    private static void startShines(BattleMoves.MoveUsedPacket used, BattleMove move, BattleStage stage, Entity user,
            List<Entity> targets) {
        for (Entity entity : targets) {
            if (getResult(used, entity) == BattleStage.Result.HIT && UserMoves.isAtItsSpot(entity)) {
                BodyShine.startOnHit(entity, move.effectName, stage.hitTime);
            }
        }
        if (move.effectPath == BattleMove.EffectPath.SELF) BodyShine.startOnHit(user, move.effectName, stage.releaseTime);
    }

    private static void playSounds(BattleMoves.MoveUsedPacket used, BattleStage stage, Entity user, List<Entity> targets, int turn) {
        List<MoveSoundsClient.Hit> blows = new ArrayList<>();
        for (BattleStage.Hit hit : stage.hits) {
            Vec3 point = new Vec3(hit.point()[0], hit.point()[1], hit.point()[2]);
            blows.add(new MoveSoundsClient.Hit(hit.time(), point, hit.targetIndex() < 0 ? user : targets.get(hit.targetIndex())));
        }
        MoveSoundsClient.playMoveSounds(used.move(), used.look(), user, turn, stage.releaseTime, stage.hitTime, blows,
                BattleMovesClient::runLater);
    }

    private static void playInMegaFight(BattleMoves.MoveUsedPacket used, BattleMove move, FxScripts.Script script, BattleStage stage,
            Entity user, @Nullable Entity target, double actTime) {
        HandFxClient.playStaged(stage, new FxScript(script), user, target);
        HandFx.Use use = HandFxClient.getLatestUse(user.getId());
        boolean isDamaging = used.hitCount() > 0; // Status moves send 0
        use.isMegaFight = true;
        if (isDamaging) use.hits.clear();
        FxClock clock = HandFxClient.getClock(user.getId());
        BodyActs.onMoveUsed(user, used.move(), used.look(), target, clock.realTime(actTime));
        BodyActs.onMoveStarted(user, used.move(), stage.hitTime);
        UrsalunaBeam.setTarget(user, target);
        if (stage.userPath != null) UserMoves.startFightMove(user, move, use, stage.userPath, target, stage.hitTime);
        if (target == null || target == user) return;
        if (!used.targetIds().isEmpty()) CHARGING.add(new Aimed(used, move, script.radius, use, user, target, clock, target.position()));
        UserPath targetPath;
        if (stage.liftsTarget) targetPath = stage.carriedPath;
        else if (stage.targetReactions.length > 0) targetPath = stage.targetReactions[0];
        else targetPath = null;
        if (targetPath == null) return;
        runLater(clock.realTime(stage.hitTime) + STRUCK_DELAY, () -> {
            if (use.stopTime < 0 && (!isDamaging || !use.hits.isEmpty()) && UserMoves.isAtItsSpot(target)
                    && !HandFxClient.isUsingMove(target.getId())) {
                UserMoves.start(target, targetPath, -1, false,
                        HandFxClient.now() - (stage.liftsTarget ? stage.releaseTime : stage.hitTime + STRUCK_DELAY));
            }
        });
    }

    private static void coverField(Entity user, @Nullable Entity foe, List<Entity> targets, Minecraft mc) {
        Set<Entity> everyone = new LinkedHashSet<>(targets);
        everyone.add(user);
        if (foe != null) everyone.add(foe);
        everyone.addAll(getBattlers(user, 32, mc));
        List<Body> bodies = new ArrayList<>();
        List<double[]> trainers = new ArrayList<>();
        for (Entity entity : everyone) {
            bodies.add(getBody(entity));
            if (entity instanceof PokemonEntity pokemon && pokemon.getOwner() instanceof Entity owner) {
                trainers.add(new double[]{owner.getX(), owner.getY(), owner.getZ()});
            }
        }
        HandFx.Use use = HandFxClient.getLatestUse(user.getId());
        use.fieldCircle = BattleStage.getFieldCircle(bodies, trainers);
        use.floorHeights = EffectFloors.createFloorLookup(bodies);
    }

    static Vec3 getMiddle(Entity entity) {
        return entity.position().add(0, entity.getBbHeight() / 2, 0);
    }
}
