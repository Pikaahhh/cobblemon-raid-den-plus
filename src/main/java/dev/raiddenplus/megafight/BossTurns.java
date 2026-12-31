package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.MoveAction.Phase;
import dev.raiddenplus.megafight.MoveAction.Placement;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.ToIntFunction;

import static dev.raiddenplus.megafight.MoveShape.*;

// Picks what the boss does next
final class BossTurns {
    static final int BOSS_MAX_PAUSE = 50;

    static final int BIG_MIN_CHARGE_FRAMES = 60;
    static final double BOSS_ACCELERATION = 0.05;
    static final double BOSS_RECAST_SCALE = 0.5;
    private static final double[] PAUSE_BY_PLAYERS = {1, 0.85, 0.6, 0.4};
    private static final int BIG_MESSAGE_INTERVAL = 300;

    record BossTarget(@Nullable Combatant pokemon, @Nullable Fighter trainer) {}

    private final MegaFight fight;
    long allOutAt = -1;
    int[] scriptedActUses = new int[0];
    private Map<String, MoveChanges> moveFiles;
    List<ZaMoves.Move> bossMoves;
    private final Map<BossActs.Entry, Long> actDueAt = new HashMap<>();
    private BossActs.@Nullable Entry currentEntry;
    BossActs.@Nullable Entry requestedAct;
    private int turnActIndex;
    private long lastTrainerAimAt;
    private @Nullable ZaMoves.Move plannedMove;

    private long lastBigMessageAt = -BIG_MESSAGE_INTERVAL;

    BossTurns(MegaFight fight) { this.fight = fight; }

    MoveChanges getMoveFile(String name) {
        if (moveFiles == null) moveFiles = MoveChanges.loadAll(fight.level.getServer());
        return moveFiles.getOrDefault(name, MoveChanges.NOTHING);
    }

    private boolean tickAct(BossAct act) {
        BossAct previousAct = fight.tickingAct;
        double bossDamage = fight.boss.damageMultiplier;
        fight.tickingAct = act;
        fight.boss.damageMultiplier = act.moveFile.damage();
        try {
            return act.tick();
        } finally {
            fight.tickingAct = previousAct;
            fight.boss.damageMultiplier = bossDamage;
        }
    }

    void aimAtLure(Combatant combatant) {
        if (fight.boss.action != null || fight.currentAct != null) return;
        fight.bossAim = new BossTarget(combatant, null);
        plannedMove = null;
    }

    void resetBossPlans() {
        if (fight.phases.brain != null) fight.phases.brain.reset();
        fight.arena.returnToArena();
        fight.boss.stopSlide();
        plannedMove = null;
        fight.isChasing = false;
    }

    void tickBoss() {
        fight.phases.refillHp();
        tickSideActs();
        if (fight.isOver) return;
        if (fight.formChangeAt > 0) {
            fight.phases.tickFormChange();
            return;
        }
        if (fight.boss.isFrozen(fight.tick)) return;
        if (fight.stunStage != 0) {
            fight.phases.tickStun();
            return;
        }
        if (fight.currentAct != null) {
            BossAct tickedAct = fight.currentAct;
            if (tickAct(tickedAct) && fight.currentAct == tickedAct) endCurrentAct();
            return;
        }

        if (fight.boss.action != null && (fight.boss.isAsleepOrFrozen() || fight.specialMoves.isBossLifted())
                && fight.boss.action.phase != Phase.ATTACK) {
            fight.moves.cancelMove(fight.boss, false);
        }
        if (fight.boss.action != null) {
            fight.moves.tickAction(fight.boss);
            return;
        }
        if (fight.boss.isSliding(fight.tick)) {
            fight.boss.moveWithPhysics(0, 0, fight.tick);
            return;
        }
        if (allOutAt >= 0 || fight.specialMoves.isBossLifted()) {
            fight.boss.stand(null, BOSS_ACCELERATION, fight.tick);
            return;
        }
        boolean isHidden = isBossHidden();
        for (int i = 0; i < scriptedActUses.length && !isHidden; i++) {
            if (!fight.bossFile.timedActs().get(i).isDue(fight.boss.hp / fight.boss.maxHp, fight.tick / 20.0, scriptedActUses[i])) continue;
            scriptedActUses[i]++;
            startAct(fight.bossFile.timedActs().get(i).act());
            return;
        }

        if (fight.bossAim == null || !fight.reach.isValid(fight.bossAim)) {
            fight.bossAim = pickAim();
            plannedMove = null;
            if (fight.bossAim == null && fight.phases.brain != null) {
                fight.phases.brain.reset();
                fight.arena.returnToArena();
            }
        }

        if (fight.bossAim == null || fight.phases.brain == null && fight.boss.isAsleepOrFrozen()) {
            fight.boss.stand(fight.bossAim == null ? null : fight.reach.getAimPos(fight.bossAim), BOSS_ACCELERATION, fight.tick);
            return;
        }
        if (fight.phases.brain != null) {
            tickBrain();
            return;
        }
        boolean isDue = fight.tick >= fight.nextBossMoveAt;
        if (isDue && !isHidden && getDueAct() instanceof BossActs.Entry dueAct) {
            startAct(dueAct);
            return;
        }
        if (isDue && !isHidden && (fight.isBigMoveDue || fight.tick >= fight.nextBigMoveAt) && getBigMove() != null) {
            startBigMove();
            return;
        }
        if (plannedMove == null || !isReady(plannedMove) || !canUse(plannedMove, fight.bossAim)) {
            plannedMove = pickMove(fight.bossAim, false);
        }
        Vec3 pos = fight.reach.getAimPos(fight.bossAim);
        if (plannedMove == null && fight.tick >= fight.nextBossMoveAt + 12) plannedMove = pickMove(fight.bossAim, true);
        if (!isDue || plannedMove == null || !(fight.boss.angleTo(pos) <= 35)) {
            moveCloser(pos);
            return;
        }
        ZaMoves.Move move = plannedMove;
        BossTarget aim = fight.bossAim;
        plannedMove = null;
        fight.bossAim = null;
        fight.isChasing = false;
        fight.bossCooldowns.put(move.id, fight.tick + Math.round(move.cooldownSeconds * 20 * BOSS_RECAST_SCALE));
        startBossMove(aim, move, "", null);
    }

    private @Nullable BossTarget pickAim() {
        if (fight.specialMoves.getLure() instanceof Combatant combatant) return new BossTarget(combatant, null);
        Fighter focus = pickFocus();
        if (focus == null) return null;
        Combatant combatant = focus.activePartner();
        boolean isTrainerDue = fight.tick - lastTrainerAimAt >= 160;
        if (fight.getPlayer(focus) != null && (combatant == null || isTrainerDue || fight.random.nextDouble() < 0.6)) {
            return new BossTarget(null, focus);
        }
        if (combatant == null) return null;
        return new BossTarget(combatant, null);
    }

    @Nullable
    Fighter pickFocus() {
        List<Fighter> candidates = new ArrayList<>();
        for (Fighter fighter : fight.fighters.values()) {
            if (FightTrainers.canBeTargeted(fighter) && fight.getPlayer(fighter) != null) candidates.add(fighter);
        }
        if (candidates.size() < 2) {
            if (candidates.isEmpty()) return null;
            return candidates.getFirst();
        }

        double[] damageDealt = new double[candidates.size()];
        double[] weights = new double[candidates.size()];
        double mostDamage = 0;
        double nearestDistance = Double.MAX_VALUE;
        double totalWeight = 0;
        int nearest = 0;
        for (int i = 0; i < damageDealt.length; i++) {
            Fighter fighter = candidates.get(i);
            mostDamage = Math.max(mostDamage, damageDealt[i] = fighter.recentDamage(fight.tick));
            double distance = fight.getPlayer(fighter).distanceToSqr(fight.boss.entity);
            if (fighter.activePartner() != null) {
                distance = Math.min(distance, fighter.activePartner().entity.distanceToSqr(fight.boss.entity));
            }
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = i;
            }
        }

        for (int i = 0; i < damageDealt.length; i++) {
            Fighter fighter = candidates.get(i);
            boolean isInFront = fight.boss.angleTo(fight.getPlayer(fighter).position()) <= 90;
            double damageShare = 0;
            if (mostDamage > 0) damageShare = 0.75 * damageDealt[i] / mostDamage;
            else if (i == nearest) damageShare = 0.5;
            weights[i] = (1 + fighter.timesNotTargeted) * (1 + damageShare) * (isInFront ? 1.35 : 1);
            totalWeight += weights[i];
        }

        double roll = fight.random.nextDouble() * totalWeight;
        for (int i = 0; i < weights.length; i++) {
            if ((roll -= weights[i]) < 0) return candidates.get(i);
        }
        return candidates.getLast();
    }

    boolean canUse(ZaMoves.Move move, BossTarget aim) {
        MoveAction probe = new MoveAction(fight.boss, move, -1, aim.pokemon, aim.trainer, fight.tick, getPlacement(true, move));
        probe.radius = fight.reach.getMoveRadius(probe);
        return fight.reach.isInReach(probe) || fight.footwork.canLunge(probe);
    }

    private void moveCloser(Vec3 target) {
        double gap = fight.boss.horizontalDistance(target) - fight.boss.halfWidth();
        double stopDistance = 5;
        if (plannedMove == null && fight.tick >= fight.nextBossMoveAt) stopDistance = 0.8;
        if (!fight.isChasing && (plannedMove == null || gap > 15) && gap > stopDistance) fight.isChasing = true;
        if (fight.isChasing && gap <= stopDistance) fight.isChasing = false;
        if (fight.isChasing && !fight.specialMoves.isBossPinned()) {
            runBossTo(target);
            return;
        }
        fight.boss.stand(target, BOSS_ACCELERATION, fight.tick);
    }

    private void runBossTo(Vec3 goal) {
        Vec3 pos = fight.boss.entity.position();
        Vec3 toGoal = fight.boss.horizontalOffset(goal);
        double distance = toGoal.length();
        if (distance < 0.3) {
            fight.boss.stand(null, BOSS_ACCELERATION, fight.tick);
            return;
        }

        double speed = Math.min(distance, 0.38 * (fight.phases.brain != null && fight.tick < fight.runUntil
                ? Math.max(1, fight.runSpeed) : 1));
        List<Combatant> obstacles = new ArrayList<>();
        for (Fighter fighter : fight.fighters.values()) if (fighter.activePartner() != null) obstacles.add(fighter.activePartner());
        Vec3 wantedVelocity = PartnerSpots.steerAround(pos, toGoal.scale(speed / distance), fight.boss.halfWidth(), obstacles,
                3 + fight.boss.halfWidth());
        for (Fighter fighter : fight.fighters.values()) {
            ServerPlayer player = fight.getPlayer(fighter);
            if (player != null) {
                wantedVelocity = wantedVelocity.add(PartnerSpots.getSidestep(pos, wantedVelocity.normalize(), fight.boss.halfWidth(),
                        player.position(), 0.3, 3 + fight.boss.halfWidth()).scale(speed));
            }
        }

        if (fight.boss.isBlocked(fight.tick)) {
            Vec3 pathStep = fight.boss.findPathDirection(goal, fight.tick);
            if (pathStep != null) wantedVelocity = pathStep.scale(speed);
        }
        float yawLeft = fight.boss.turnToYaw(Combatant.yawOf(wantedVelocity), 8.2f / MegaFight.BOSS_TURN_SPEED);
        double alignment = Math.max(0, Math.cos(Math.toRadians(yawLeft)));
        Vec3 stride = fight.boss.forward().scale(wantedVelocity.length() * alignment * alignment);
        if (!hasSpaceAt(pos.add(stride.scale(2)))) stride = Vec3.ZERO;
        fight.boss.steer(stride, BOSS_ACCELERATION, pos.add(fight.boss.forward().scale(4)), fight.tick);
    }

    private boolean hasSpaceAt(Vec3 spot) {
        AABB box = fight.boss.getHitbox().move(spot.x - fight.boss.entity.getX(), spot.y - fight.boss.entity.getY(),
                spot.z - fight.boss.entity.getZ()).inflate(0.1, 0, 0.1);
        for (Fighter fighter : fight.fighters.values()) {
            Combatant combatant = fighter.activePartner();
            if (combatant != null && box.intersects(combatant.getHitbox())) return false;
            ServerPlayer player = fight.getPlayer(fighter);
            if (player != null && box.intersects(player.getBoundingBox())) return false;
        }
        return true;
    }

    private boolean isReady(ZaMoves.Move move) {
        Long readyAt = fight.bossCooldowns.get(move.id);
        return (readyAt == null || readyAt <= fight.tick) && !fight.specialMoves.isBlocked(move);
    }

    void startBossMove(BossTarget aim, ZaMoves.Move move, String point, ZaBosses.@Nullable Stage stage) {
        fight.moves.startMove(fight.boss, move, -1, aim.pokemon, aim.trainer);
        fight.specialMoves.onBossMove(move, point, stage != null);
        if (aim.trainer != null) lastTrainerAimAt = fight.tick;
        Fighter focused = aim.trainer == null ? aim.pokemon.owner : aim.trainer;
        for (Fighter fighter : fight.fighters.values()) {
            if (fighter == focused) fighter.timesNotTargeted = 0;
            else fighter.timesNotTargeted++;
        }

        if (stage != null) {
            fight.nextBossMoveAt = fight.tick;
            startStage(fight.boss, point, stage);
            return;
        }
        fight.nextBossMoveAt = Long.MAX_VALUE;
        fight.moves.tickAction(fight.boss);
        if (fight.boss.action == null) fight.nextBossMoveAt = fight.tick + MegaFight.BOSS_MIN_PAUSE;
    }

    private void startStage(Combatant combatant, String point, ZaBosses.@Nullable Stage stage) {
        if (stage == null) return;
        fight.moves.startCharge(combatant.action);
        combatant.action.stage = new BossStage(fight, combatant.action, stage, point);
    }

    private void tickBrain() {
        if (fight.tick < fight.runUntil && fight.specialMoves.isBossPinned()) fight.runUntil = 0;
        if (fight.tick < fight.runUntil) {
            Vec3 goal = fight.runTarget == null ? fight.reach.getAimPos(fight.bossAim) : fight.runTarget;
            if (fight.boss.horizontalDistance(goal) - (fight.runTarget != null ? 0 : fight.boss.halfWidth()) > fight.runStopDistance
                    && !fight.boss.aloft) {
                runBossTo(goal);
                return;
            }
            fight.runUntil = 0;
        }

        if (fight.specialMoves.getEncoreMove() instanceof ZaMoves.Move repeatedMove) {
            BrainBody body = new BrainBody(fight);
            if (!body.isBusy() && body.useMove(repeatedMove.number, fight.specialMoves.getEncoreTarget())) return;
        }
        fight.phases.brain.tick(fight.tick);
        if (fight.isOver || fight.boss.action != null || fight.tick < fight.runUntil) return;
        fight.boss.stand(fight.boss.aloft ? null : fight.reach.getAimPos(fight.bossAim), BOSS_ACCELERATION, fight.tick);
    }

    boolean startHelperMove(Combatant combatant, int moveNumber, String point, @Nullable Combatant targetPokemon,
            @Nullable Fighter targetTrainer) {
        ZaMoves.Move move = ZaMoves.getByNumber(moveNumber);
        if (move == null || targetPokemon == null && targetTrainer == null) return false;
        fight.moves.startMove(combatant, move, -1, targetPokemon, targetTrainer);
        combatant.action.damageScale = BossHelpers.HELPER_DAMAGE_SHARE;
        startStage(combatant, point, ZaBosses.getStage(moveNumber));
        return true;
    }

    void startStagedMove(Combatant combatant, int moveNumber, int chargeFrames, @Nullable Combatant targetPokemon,
            @Nullable Fighter targetTrainer) {
        ZaMoves.Move move = ZaMoves.getByNumber(moveNumber);
        if (move == null) return;
        fight.damage.startScreen(moveNumber);
        fight.moves.startMove(combatant, chargeFrames > 0 ? move.withChargeFrames(chargeFrames) : move, -1, targetPokemon, targetTrainer);
        startStage(combatant, "", ZaBosses.getStage(moveNumber));
    }

    void onBigMoveStart() {
        fight.isBigMoveDue = false;
        fight.nextBigMoveAt = fight.tick + (fight.isZygarde ? MegaFight.ZYGARDE_BIG_MOVE_INTERVAL : MegaFight.BIG_MOVE_INTERVAL);
        if (fight.isZygarde && fight.tick - lastBigMessageAt < BIG_MESSAGE_INTERVAL) return;
        lastBigMessageAt = fight.tick;
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE);
        fight.log(fight.boss, "big_charge");
    }

    void setGone(Combatant combatant, boolean isGone) {
        combatant.gone = isGone;
        combatant.entity.setInvisible(isGone);
        Vec3 centre = combatant.centre();
        if (combatant.action != null && combatant.action.stage != null || combatant == fight.boss && fight.currentAct != null) return;
        fight.packets.sendParticles(ParticleTypes.POOF, centre.x, centre.y, centre.z, 24, combatant.halfWidth(),
                combatant.entity.getBbHeight() * 0.3, combatant.halfWidth());
    }

    private @Nullable ZaMoves.Move pickMove(BossTarget aim, boolean ignoresCooldown) {
        if (fight.specialMoves.getEncoreMove() instanceof ZaMoves.Move repeatedMove && canUse(repeatedMove, aim)) return repeatedMove;
        ZaMoves.Move bigMove = getBigMove();
        List<ZaMoves.Move> readyMoves = new ArrayList<>();
        for (ZaMoves.Move move : bossMoves) {
            if (move == bigMove && bossMoves.size() > 1 || (ignoresCooldown ? fight.specialMoves.isBlocked(move) : !isReady(move))
                    || !canUse(move, aim)) {
                continue;
            }
            readyMoves.addAll(Collections.nCopies(move.isStatus() ? 1 : 8, move));
        }
        if (readyMoves.isEmpty()) return null;
        return readyMoves.get(fight.random.nextInt(readyMoves.size()));
    }

    void onBossMoveEnd(MoveAction action) {
        if (fight.phases.brain != null && action.move.number == MegaFight.DARK_FIELD) fight.phases.setBossTag("BosoMega_Houkou", true);
        if (action.isBigMove) {
            fight.nextBossMoveAt = fight.tick + scalePause(BOSS_MAX_PAUSE);
            return;
        }

        boolean isCloseMove = action.isLunging || action.placement == Placement.IN_FRONT
                || action.move.approach == ZaMoves.MOVE_RUN_IN && action.move.getReach() <= MegaFight.BOSS_LUNGE_REACH_HEATED;
        if (isCloseMove && !fight.specialMoves.isBossPinned() && fight.reach.isTargetAlive(action)
                && fight.reach.getGapToTarget(action) <= 3 && fight.random.nextDouble() < 0.5) {
            fight.boss.slide(fight.boss.forward().scale(-1), 2.5, 5, fight.tick);
            Vec3 pos = fight.boss.entity.position();
            fight.packets.sendParticles(ParticleTypes.POOF, pos.x, pos.y + 0.1, pos.z, 6, fight.boss.halfWidth() * 0.5, 0.05,
                    fight.boss.halfWidth() * 0.5);
        }

        if (fight.isHeated && fight.random.nextDouble() < 0.25 && pickAim() instanceof BossTarget aim
                && pickMove(aim, false) instanceof ZaMoves.Move followUp && followUp != action.move) {
            fight.bossAim = aim;
            plannedMove = followUp;
            fight.nextBossMoveAt = fight.tick + 6;
            return;
        }
        int pauseTicks = MegaFight.BOSS_MIN_PAUSE + fight.random.nextInt(BOSS_MAX_PAUSE - MegaFight.BOSS_MIN_PAUSE + 1);
        fight.nextBossMoveAt = fight.tick + scalePause(pauseTicks * (fight.isHeated ? 0.7 : 1));
    }

    long scalePause(double ticks) {
        long activeCount = fight.fighters.values().stream().filter(fighter -> !fighter.outOfFight).count();
        return Math.max(1, Math.round(ticks * PAUSE_BY_PLAYERS[(int) Mth.clamp(activeCount, 1, MegaFight.MAX_PLAYERS) - 1]));
    }

    BossActs.@Nullable Entry getTurnAct() {
        List<BossActs.Entry> turnActs = fight.bossActs.stream().filter(entry -> entry.when() == BossActs.When.TURN).toList();
        if (turnActs.isEmpty()) return null;
        return turnActs.get(turnActIndex % turnActs.size());
    }

    private BossActs.@Nullable Entry getDueAct() {
        if (requestedAct == null) {
            return fight.bossActs.stream().filter(entry -> entry.when() != BossActs.When.TURN
                    && fight.tick >= actDueAt.getOrDefault(entry, (long) entry.firstTick())).findFirst().orElse(null);
        }
        BossActs.Entry requested = requestedAct;
        requestedAct = null;
        return requested;
    }

    private void startAct(BossActs.Entry entry) {
        ZaMoves.Move move = BossActs.getMove(entry);
        actDueAt.put(entry, Long.MAX_VALUE);
        if (move == null) {
            RaidDenPlus.LOGGER.warn("Mega fight: there's no {} for {}'s own act", entry.move(), fight.boss.pokemon.getSpecies().getName());
            fight.bossActs = fight.bossActs.stream().filter(other -> other != entry).toList();
            return;
        }

        fight.bossAim = null;
        plannedMove = null;
        fight.isChasing = false;
        MoveChanges moveFile = getMoveFile(entry.move() + (entry.isOrdinaryMove() ? "" : BossFile.BOSS_MOVE_SUFFIX));
        double bossDamage = fight.boss.damageMultiplier;
        fight.boss.damageMultiplier = moveFile.damage();
        BossAct newAct = entry.maker().create(fight, move);
        fight.boss.damageMultiplier = bossDamage;
        newAct.entry = entry;
        newAct.moveFile = moveFile;
        if (entry.when() == BossActs.When.BESIDE) {
            fight.sideActs.add(newAct);
            fight.nextBossMoveAt = fight.tick + MegaFight.BOSS_MIN_PAUSE;
            return;
        }

        if (entry.when() == BossActs.When.TURN) fight.isBigMoveDue = false;
        currentEntry = entry;
        fight.currentAct = newAct;
    }

    private void endCurrentAct() {
        BossActs.Entry entry = currentEntry;
        fight.currentAct = null;
        currentEntry = null;
        fight.nextBossMoveAt = fight.tick + MegaFight.BOSS_MIN_PAUSE;
        if (entry == null) return;
        if (entry.when() == BossActs.When.TURN) {
            fight.isBigMoveDue = false;
            fight.nextBigMoveAt = fight.tick + entry.repeatTicks();
        } else {
            scheduleNextUse(entry);
        }
    }

    <T extends BossAct> @Nullable T findSideAct(Class<T> type) {
        return fight.sideActs.stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
    }

    private void scheduleNextUse(BossActs.@Nullable Entry entry) {
        if (entry == null) return;
        actDueAt.put(entry, entry.repeatTicks() <= 0 ? Long.MAX_VALUE : fight.tick + entry.repeatTicks());
    }

    boolean isBossHidden() {
        return fight.sideActs.stream().anyMatch(BossAct::hidesBoss) || fight.currentAct != null && fight.currentAct.hidesBoss();
    }

    private void tickSideActs() {
        for (BossAct act : List.copyOf(fight.sideActs)) {
            if (!tickAct(act)) continue;
            if (fight.isOver) return;
            if (fight.sideActs.remove(act)) scheduleNextUse(act.entry);
        }
    }

    void stopActs(boolean includeLasting) {
        if (fight.currentAct != null) {
            fight.currentAct.cleanUp();
            if (currentEntry != null && currentEntry.when() != BossActs.When.TURN) scheduleNextUse(currentEntry);
        }
        fight.currentAct = null;
        currentEntry = null;
        for (BossAct act : List.copyOf(fight.sideActs)) {
            if (!includeLasting && act.outlastsStun()) continue;
            act.cleanUp();
            fight.sideActs.remove(act);
            scheduleNextUse(act.entry);
        }
    }

    boolean isBossBusy() {
        return fight.currentAct != null || fight.boss.action != null || fight.stunStage != 0 || fight.formChangeAt > 0 || fight.boss.aloft
                || fight.boss.gone || fight.boss.isAsleepOrFrozen() || fight.boss.isFrozen(fight.tick) || fight.boss.isSliding(fight.tick);
    }

    void delayBoss(int ticks) { fight.nextBossMoveAt = Math.max(fight.nextBossMoveAt, fight.tick + ticks); }

    private static @Nullable ZaMoves.Move findHighest(List<ZaMoves.Move> moves, ToIntFunction<ZaMoves.Move> score) {
        return moves.stream().filter(move -> !move.isStatus()).max(Comparator.comparingInt(score)).orElse(null);
    }

    private static @Nullable ZaMoves.Move findBigMove(List<ZaMoves.Move> moves) {
        ZaMoves.Move longest = findHighest(moves, move -> move.chargeFrames);
        if (longest != null && longest.chargeFrames >= BIG_MIN_CHARGE_FRAMES) return longest;
        return findHighest(moves, move -> move.power);
    }

    @Nullable
    ZaMoves.Move getStrongestMove() { return findHighest(bossMoves, move -> move.power); }

    @Nullable
    ZaMoves.Move getBigMove() {
        if (getTurnAct() instanceof BossActs.Entry turnAct) return BossActs.getMove(turnAct);
        return findBigMove(bossMoves);
    }

    @Nullable
    ZaMoves.Move getFinisher() {
        for (BossActs.When when : List.of(BossActs.When.TURN, BossActs.When.OPENER, BossActs.When.BESIDE)) {
            for (BossActs.Entry entry : fight.bossActs) {
                if (entry.when() == when && BossActs.getMove(entry) instanceof ZaMoves.Move actMove && !actMove.isStatus()) return actMove;
            }
        }
        return findBigMove(bossMoves.stream().filter(move -> !MegaFight.UNNAMED_MOVES.contains(move.number)).toList());
    }

    void startBigMove() {
        ZaMoves.Move move = getBigMove();
        if (move == null) return;

        fight.isBigMoveDue = false;
        if (getTurnAct() instanceof BossActs.Entry turnAct) {
            turnActIndex++;
            startAct(turnAct);
            return;
        }

        fight.nextBigMoveAt = fight.tick + MegaFight.BIG_MOVE_INTERVAL;
        fight.checkDamage = 0;
        fight.isChasing = false;
        Combatant target = null;
        Fighter trainer = null;
        if (fight.bossAim != null) {
            target = fight.bossAim.pokemon;
            trainer = fight.bossAim.trainer;
        }

        fight.moves.startMove(fight.boss, move, -1, target, trainer);
        MoveAction action = fight.boss.action;
        action.damageScale = 2.5;
        action.isBigMove = action.usesFullZaEffect = true;
        action.hasPlacedEffect = false;
        double widestRadius = getBullets(move).mapToDouble(ZaMoves.Bullet::radius).reduce(0, Math::max);
        if (widestRadius <= 0) action.radius = fight.boss.halfWidth() + 8;
        else action.radius = Mth.clamp(widestRadius, fight.boss.halfWidth() + 4, 16);
        action.windup = move.chargeFrames >= BIG_MIN_CHARGE_FRAMES ? action.getChargeTicks() : 60;
        action.placement = Placement.AROUND_USER;
        fight.moves.startCharge(action);
        fight.boss.entity.cry();
        fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.ROAR);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_BIG_CHARGE);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_ROAR);
        fight.log(fight.boss, "big_charge");
        fight.nextBossMoveAt = Long.MAX_VALUE;
    }

    void releaseBigMove(MoveAction action) {
        int ticks = MegaFight.BIG_SPREAD_TICKS + MegaFight.BIG_LINGER_TICKS;
        fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.RELEASE_SPECIAL);
        fight.bigFieldPos = fight.boss.entity.position();
        MegaFightSounds.play(fight.level, fight.boss.centre(), MegaFightSounds.BOSS_BIG_RELEASE, SoundSource.HOSTILE,
                MegaFightSounds.BOSS_VOLUME, 0.8f);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.getReleaseSound(action.move, true));
        Shot field = new Shot(action, fight.bigFieldPos.add(0, 0.5, 0), fight.tick + ticks, action.radius);
        field.growFrom = fight.boss.halfWidth();
        field.growStartedAt = fight.tick;
        field.growTicks = MegaFight.BIG_SPREAD_TICKS;
        int hitInterval = (int) Math.round(field.attack.hitInterval() * 20);
        field.repeatEvery = hitInterval < ticks ? hitInterval : 0;
        fight.shots.live.add(field);
        fight.packets.sendEffect(MegaFightNet.FX_SHOT, action, field.id, field.pos, Vec3.ZERO, action.radius, ticks, MegaFightNet.FX_AREA);
        action.attackEndsAt = Math.max(action.attackEndsAt, fight.tick + MegaFight.BIG_SPREAD_TICKS);
        fight.bigFieldStartedAt = fight.tick;
        fight.bigFieldMove = action;
    }
}
