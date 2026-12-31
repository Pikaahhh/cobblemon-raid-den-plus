package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

abstract class BossAct {
    static final int OFF = 0;
    static final int NEVER_TICKS = 100000;
    static final int HIT_ONCE_TICKS = 10000;
    private static final double MAX_FRONT_LENGTH = 6;

    final MegaFight fight;
    final Combatant boss;
    final ZaMoves.Move move;
    final MoveAction action;
    BossActs.Entry entry;
    MoveChanges moveFile = MoveChanges.NOTHING;
    int phase;
    int phaseTicks;

    BossAct(MegaFight fight, ZaMoves.Move move, MoveAction.Placement placement) {
        this.fight = fight;
        this.boss = fight.boss;
        this.move = move;
        action = createAction(move, 1, placement);
    }

    // Runs the attack each tick and returns true once it's over
    boolean tick() {
        phaseTicks++;
        return step();
    }

    boolean step() { return true; }

    // Also runs when the act gets cut short so anything it was holding has to be given back here
    abstract void cleanUp();

    boolean isAway() { return false; }
    boolean outlastsStun() { return false; }
    double changeDamageTaken(Shot shot, Combatant attacker, double damage) { return damage; }
    boolean tryEvade(Shot shot) { return false; }
    boolean isImmovable() { return false; }
    boolean hidesBoss() { return false; }
    List<MegaFightNet.Mark> getMarks() { return List.of(); }

    final void enterPhase(int newPhase) {
        phase = newPhase;
        phaseTicks = 0;
    }

    final void beginPhase(int newPhase, Vec3 pos, Vec3 direction, double radius, int ticks, int flags, double extra) {
        enterPhase(newPhase);
        sendPhase(newPhase, pos, direction, radius, ticks, flags, extra);
    }

    final void beginPhase(int newPhase, Vec3 pos, double radius, int ticks) {
        beginPhase(newPhase, pos, Vec3.ZERO, radius, ticks, 0, 0);
    }

    final void sendPhase(int sentPhase, Vec3 pos, Vec3 direction, double radius, int ticks, int flags, double extra) {
        fight.packets.sendEffect(MegaFightNet.FX_ACT, action, sentPhase, pos, direction, radius, ticks, flags, extra);
    }

    final void sendPhase(int sentPhase, Vec3 pos, double radius, int ticks) {
        sendPhase(sentPhase, pos, Vec3.ZERO, radius, ticks, 0, 0);
    }

    final void sendOff() { beginPhase(OFF, bossPos(), 0, 0); }

    final boolean finish() {
        cleanUp();
        return true;
    }

    final Vec3 bossPos() { return boss.entity.position(); }

    final double getFrontLength() {
        return Mth.clamp(PartnerPlace.getSize(boss.entity).front(), boss.halfWidth(), MAX_FRONT_LENGTH);
    }

    final Vec3 findSpotAwayFrom(Vec3 avoided, double distance) {
        Vec3 best = bossPos();
        Vec3 offset = best.subtract(avoided).multiply(1, 0, 1);
        double bestDistance = offset.length();
        if (bestDistance >= distance) return best;

        if (bestDistance < 0.1) offset = fight.wallCentre.subtract(avoided).multiply(1, 0, 1);
        double backAngle = Math.atan2(offset.z, offset.x);
        for (int i = 0; i < 24; i++) {
            double angle = backAngle + (i % 2 == 0 ? 1 : -1) * Math.PI / 12 * ((i + 1) / 2);
            Vec3 pos = fight.arena.keepInArena(avoided.add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance), boss.halfWidth());
            double reached = pos.subtract(avoided).horizontalDistance();
            if (reached >= distance - 0.3) return pos;
            if (reached > bestDistance) {
                bestDistance = reached;
                best = pos;
            }
        }
        return best;
    }

    final boolean walkTo(Vec3 pos, Vec3 face, double speed) {
        Vec3 offset = pos.subtract(bossPos()).multiply(1, 0, 1);
        double distance = offset.length();
        if (distance < 0.4) return true;
        boss.steer(offset.scale(Math.min(speed, distance * 0.4) / distance), 0.08, face, fight.tick);
        return false;
    }

    void setHidden(boolean hidden) {
        boss.gone = hidden;
        boss.entity.setInvisible(hidden);
    }

    final @Nullable Vec3 positionOf(@Nullable Fighter fighter) {
        if (fighter == null) return null;
        return fight.trainers.getTrainerPos(fighter);
    }

    final List<Vec3> getTrainerPositions() {
        return fight.fighters.values().stream().map(fight.trainers::getTrainerPos).filter(Objects::nonNull).toList();
    }

    final void faceFocus(double acceleration) {
        boss.stand(positionOf(fight.turns.pickFocus()), acceleration, fight.tick);
    }

    final Vec3 randomArenaPos(double maxDistance) {
        double angle = fight.random.nextDouble() * Math.PI * 2;
        double distance = Math.sqrt(fight.random.nextDouble()) * maxDistance; // Without the square root they bunch up in the middle
        return fight.wallCentre.add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
    }

    final MoveAction createAction(ZaMoves.Move usedMove, double partnerDamageScale, MoveAction.Placement placement) {
        MoveAction created = new MoveAction(boss, usedMove, -1, null, null, fight.tick, placement);
        created.usesFullZaEffect = true;
        created.damageScale = partnerDamageScale;
        return created;
    }

    final Shot addShot(MoveAction shotAction, Vec3 pos, double radius, int ticks, double trainerDamage, int repeatTicks) {
        ZaMoves.Attack attack = shotAction.move.attacks.getFirst();
        Shot shot = new Shot(shotAction, attack, attack.bullets().getFirst(), pos, Vec3.ZERO, fight.tick + ticks, radius);
        shot.startsAt = fight.tick;
        shot.trainerDamage = trainerDamage;
        shot.repeatEvery = repeatTicks;
        fight.shots.live.add(shot);
        return shot;
    }

    static void endShot(@Nullable Shot shot) { if (shot != null) shot.isSpent = true; }

    final void startBigMove() {
        fight.turns.onBigMoveStart();
        fight.phases.bossRoar();
    }

    final void logMove(ZaMoves.Move usedMove) {
        fight.log(boss, Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false),
                FightMoves.getMoveName(usedMove)), usedMove);
    }

    final void playSound(Vec3 pos, SoundEvent sound, double volume, double pitch) {
        MegaFightSounds.play(fight.level, pos, sound, SoundSource.HOSTILE, (float) (MegaFightSounds.BOSS_VOLUME * volume), (float) pitch);
    }

    final void playSound(Vec3 pos, SoundEvent sound) { playSound(pos, sound, 1, 1); }

    final void playChargeSound(ZaMoves.Move usedMove) {
        playSound(boss.centre(), MegaFightSounds.getChargeSound(usedMove, true));
    }

    final void playReleaseSound(ZaMoves.Move usedMove) { playReleaseSound(usedMove, boss.centre()); }

    final void playReleaseSound(ZaMoves.Move usedMove, Vec3 pos) {
        playSound(pos, MegaFightSounds.getReleaseSound(usedMove, true));
    }

    static MegaFightNet.Mark createRingMark(int id, Vec3 pos, double y, double radius, int age, int totalTicks) {
        return new MegaFightNet.Mark(id, MegaFightNet.MARK_RING, (float) pos.x, (float) y, (float) pos.z, (float) radius, 0, 0, 0, age,
                totalTicks);
    }

    static MegaFightNet.Mark createLaneMark(int id, Vec3 pos, double y, Vec3 direction, double length, double halfWidth, int age,
            int totalTicks) {
        return new MegaFightNet.Mark(id, MegaFightNet.MARK_LINE, (float) pos.x, (float) y, (float) pos.z, (float) halfWidth,
                (float) direction.x, (float) direction.z, (float) length, age, totalTicks);
    }

    static double easeInOut(double progress) {
        progress = Mth.clamp(progress, 0, 1);
        return progress * progress * (3 - 2 * progress);
    }

    static double horizontalDistance(Vec3 a, Vec3 b) { return Math.hypot(a.x - b.x, a.z - b.z); }

    static boolean isAnyNear(Collection<Vec3> positions, Vec3 pos, double minDistance) {
        return positions.stream().anyMatch(other -> horizontalDistance(other, pos) < minDistance);
    }

    static Vec3 horizontalOffset(Vec3 from, Vec3 to) { return new Vec3(to.x - from.x, 0, to.z - from.z); }

    static Vec3 directionOr(Vec3 offset, double minLengthSqr, Vec3 fallback) {
        return offset.lengthSqr() < minLengthSqr ? fallback : offset.normalize();
    }

    static Vec3 directionFromAngle(double angle) { return new Vec3(Math.cos(angle), 0, Math.sin(angle)); }

    static Vec3 bottomCentre(AABB box) {
        return new Vec3((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
    }

    static double halfWidthOf(AABB box) { return Math.max(box.getXsize(), box.getZsize()) / 2; }

    final void cleanUpStage(String... tags) {
        phase = OFF;
        if (boss.action != null && boss.action.stage != null) {
            BossStage stage = boss.action.stage;
            boss.action = null;
            stage.cancel();
        }
        fight.damageCheck = null;
        clearTags(tags);
        ActsShot.landBoss(fight, boss);
    }

    final void clearTags(String... tags) { for (String tag : tags) fight.phases.setBossTag(tag, false); }
}
