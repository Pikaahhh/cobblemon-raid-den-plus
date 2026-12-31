package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class RockBlastAct extends BossAct {
    static final int RISE = 1;
    static final int FIRE = 2;
    static final int LAND = 3;

    static final int ROCK_THROWN = 8;
    static final int ROCK_BREAKS = 9;
    static final int STAYS_FLAG = 1 << 16;

    static final int ROCK_FLY_TICKS = 32;
    private static final int RISE_TICKS = 34;
    private static final int LAND_TICKS = 30;
    private static final int ROCK_COUNT = 6;

    private static final int ROCK_GAP_TICKS = 26;
    private static final int FIRST_ROCK_TICKS = 12;
    private static final int THROW_WIND_UP_TICKS = 6;

    private static final double HOVER_HEIGHT = 9;
    private static final double ROCK_RADIUS = 1.2;
    private static final double MAX_NUDGE = 1.5;
    private static final double MAX_CENTRE_DISTANCE = 12;
    private static final double TRAINER_DAMAGE = 35;
    private static final double PARTNER_DAMAGE_SCALE = 5;

    private record Rock(int id, int seed, Vec3 pos, long landsAt, boolean stays) {}

    private final List<Rock> rocks = new ArrayList<>();
    private final RockWalls walls;
    private Vec3 startPos = bossPos();
    private Vec3 endPos;
    private int rocksThrown;

    RockBlastAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        action.damageScale = PARTNER_DAMAGE_SCALE;
        RockWalls oldWalls = fight.turns.findSideAct(RockWalls.class);
        if (oldWalls == null) fight.sideActs.add(oldWalls = new RockWalls(fight, move));
        walls = oldWalls;
        startBigMove();
        fight.packets.sendPose(boss, "rockblast_rise", -1);
        Vec3 offset = horizontalOffset(fight.wallCentre, startPos);
        double distance = offset.length();
        if (distance > MAX_CENTRE_DISTANCE) offset = offset.scale(MAX_CENTRE_DISTANCE / distance);
        endPos = new Vec3(fight.wallCentre.x + offset.x, fight.arena.getFloorY(fight.wallCentre) + HOVER_HEIGHT,
                fight.wallCentre.z + offset.z);
        phase = RISE;
    }

    private Vec3 findLandingSpot() {
        double halfWidth = boss.halfWidth() + 0.5;
        for (double share = 1; share > 0; share -= 0.1) {
            Vec3 pos = fight.wallCentre.add((startPos.x - fight.wallCentre.x) * share, 0, (startPos.z - fight.wallCentre.z) * share);
            if (walls.isClear(pos, halfWidth)) return new Vec3(pos.x, fight.arena.getFloorY(pos), pos.z);
        }
        return new Vec3(fight.wallCentre.x, fight.arena.getFloorY(fight.wallCentre), fight.wallCentre.z);
    }

    @Override
    boolean step() {
        if (positionOf(fight.turns.pickFocus()) instanceof Vec3 pos) boss.turnTo(pos, 2);
        switch (phase) {
            case RISE -> {
                flyTo(startPos.lerp(endPos, easeInOut(phaseTicks / (double) RISE_TICKS)));
                if (phaseTicks >= RISE_TICKS) {
                    enterPhase(FIRE);
                    logMove(move);
                }
            }
            case FIRE -> {
                flyTo(endPos.add(0, 0.25 * Math.sin(phaseTicks * 0.15), 0));
                int throwTick = FIRST_ROCK_TICKS + rocksThrown * ROCK_GAP_TICKS;
                if (rocksThrown < ROCK_COUNT && phaseTicks == throwTick - THROW_WIND_UP_TICKS) {
                    fight.packets.sendPose(boss, "rockblast_fire", MegaFightAnims.RELEASE_PHYSICAL);
                }
                if (rocksThrown < ROCK_COUNT && phaseTicks == throwTick) throwRock();
                if (rocksThrown >= ROCK_COUNT && rocks.isEmpty()) {
                    enterPhase(LAND);
                    fight.packets.sendPose(boss, "rockblast_land", -1);
                    startPos = bossPos();
                    endPos = findLandingSpot();
                }
            }
            default -> flyTo(startPos.lerp(endPos, easeInOut(phaseTicks / (double) LAND_TICKS)));
        }

        for (Rock rock : List.copyOf(rocks)) if (fight.tick >= rock.landsAt) landRock(rock);
        if (phase != LAND || phaseTicks < LAND_TICKS) return false;

        fight.arena.moveTo(boss, endPos);
        return finish();
    }

    private void flyTo(Vec3 pos) {
        fight.arena.moveTo(boss, pos);
        boss.aloft = true;
    }

    private void throwRock() {
        int id = rocksThrown++;
        Fighter fighter = fight.turns.pickFocus();
        if (fighter == null) return;

        Combatant combatant = fighter.activePartner();
        Vec3 pos;
        if (id % 2 == 1 && combatant != null) pos = combatant.entity.position();
        else pos = fight.trainers.getTrainerPos(fighter);
        if (pos == null) return;
        Vec3 staySpot = walls.findSpot(pos, MAX_NUDGE, rocks.stream().filter(Rock::stays).map(Rock::pos).toList());
        Vec3 spot = staySpot;
        if (staySpot == null) spot = new Vec3(pos.x, fight.arena.getFloorY(fight.wallCentre), pos.z);
        Rock rock = new Rock(id, fight.random.nextInt(STAYS_FLAG), spot, fight.tick + ROCK_FLY_TICKS, staySpot != null);
        rocks.add(rock);
        Vec3 mouth = boss.centre().add(boss.forward().scale(boss.halfWidth() + 1));
        sendPhase(ROCK_THROWN, mouth, spot.subtract(mouth), ROCK_RADIUS, ROCK_FLY_TICKS, id,
                rock.stays ? rock.seed + STAYS_FLAG : rock.seed);
        playSound(mouth, MegaFightSounds.getReleaseSound(move, true), 1, 0.8);
    }

    private void landRock(Rock rock) {
        rocks.remove(rock);
        addShot(action, rock.pos.add(0, 0.5, 0), ROCK_RADIUS, 1, TRAINER_DAMAGE, HIT_ONCE_TICKS).quiet = true;
        playSound(rock.pos, MegaFightSounds.getImpactSound(move, true), 1, 0.8);
        if (rock.stays) walls.addRock(rock.pos, rock.seed);
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        return rocks.stream().map(rock -> createRingMark(-(action.id * 64 + rock.id), rock.pos, rock.pos.y, ROCK_RADIUS,
                (int) (ROCK_FLY_TICKS - (rock.landsAt - fight.tick)), ROCK_FLY_TICKS)).toList();
    }

    @Override
    void cleanUp() {
        for (Rock rock : rocks) sendPhase(ROCK_BREAKS, rock.pos, Vec3.ZERO, ROCK_RADIUS, 0, rock.id, 0);
        rocks.clear();
        enterPhase(OFF);
        ActsShot.landBoss(fight, boss);
    }
}
