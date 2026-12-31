package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

final class PinsAct extends BeamAct {
    static final int AIM = 1;
    static final int FIRE = 2;
    static final int PIN_FLIES = 8;
    static final int PIN_STUCK = 9;

    static final int FLY_UP_TICKS = 14;
    static final int MAX_FLY_TICKS = 260;
    private static final int AIM_TICKS = 30;

    private static final int PINS_PER_VOLLEY = 5;
    private static final int VOLLEYS = 3;
    private static final int PIN_COUNT = PINS_PER_VOLLEY * VOLLEYS;

    private static final int VOLLEY_GAP_TICKS = 64;
    private static final int REST_TICKS = 16;
    private static final int PIN_DELAY_TICKS = 3;

    static final double SPEED = 0.36;
    static final double TURN_DEGREES = 12;
    static final double SHAKE_OFF_DISTANCE = 4.5;
    static final double RADIUS = 0.7;
    static final double CHEST_HEIGHT = 1;
    private static final double TRAINER_DAMAGE = 11;
    private static final double PARTNER_DAMAGE_SCALE = 1.2;
    private static final double FAN_DEGREES = 62;

    private static final class Pin {
        int id;
        int age;
        int flyUpTicks;
        Fighter target;
        Shot shot;
        Vec3 pos;
        Vec3 direction;
        boolean lost;
    }

    private final List<Pin> pins = new ArrayList<>();
    private int pinsFired;
    private int restTicks;

    PinsAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER_DAMAGE_SCALE);
        startBigMove();
        fight.packets.sendPose(boss, "pinmissile_brace", -1);
        playChargeSound(move);
        beginPhase(AIM, bossPos(), RADIUS, AIM_TICKS);
    }

    @Override
    boolean step() {
        boss.stand(findTargetPos(), 0.05, fight.tick);
        if (phase == AIM) {
            if (phaseTicks < AIM_TICKS) return false;
            enterPhase(FIRE);
            logMove(move);
            return false;
        }
        if (pinsFired < PIN_COUNT && phaseTicks == 1 + pinsFired / PINS_PER_VOLLEY * VOLLEY_GAP_TICKS) {
            for (int i = 0; i < PINS_PER_VOLLEY; i++) firePin();
        }
        for (Pin pin : List.copyOf(pins)) movePin(pin);
        return pinsFired >= PIN_COUNT && pins.isEmpty() && ++restTicks >= REST_TICKS && finish();
    }

    private void firePin() {
        int id = pinsFired++;
        int volleyIndex = id % PINS_PER_VOLLEY;
        List<Fighter> targets = fight.fighters.values().stream().filter(fighter -> fight.trainers.getTrainerPos(fighter) != null).toList();
        if (targets.isEmpty()) return;

        double fanAngle = FAN_DEGREES * (2.0 * volleyIndex / (PINS_PER_VOLLEY - 1) - 1);
        Vec3 side = rotate(boss.forward(), fanAngle < 0 ? 90 : -90);
        Pin pin = new Pin();
        pin.id = id;
        pin.flyUpTicks = FLY_UP_TICKS + volleyIndex * PIN_DELAY_TICKS;
        pin.target = targets.get(id % targets.size());
        pin.pos = bossPos().add(0, boss.entity.getBbHeight() * 0.9, 0).add(side.scale(boss.halfWidth() * 0.4));
        pin.direction = side.scale(Math.tan(Math.toRadians(Math.abs(fanAngle)))).add(0, 1, 0).normalize();
        pin.shot = addAreaShot(createAction(move, PARTNER_DAMAGE_SCALE, MoveAction.Placement.FLYING), pin.pos, RADIUS, TRAINER_DAMAGE,
                MAX_FLY_TICKS + 60, 0, null);
        pin.shot.pos = pin.pos;
        pin.shot.pushScale = 0.3;
        pins.add(pin);
        if (volleyIndex == 0) {
            fight.packets.sendPose(boss, "pinmissile_fire", MegaFightAnims.RELEASE_PHYSICAL);
            playSound(pin.pos, MegaFightSounds.getReleaseSound(move, true), 1, 0.8);
        }
        sendPin(pin);
    }

    private void movePin(Pin pin) {
        pin.age++;
        Vec3 feet = fight.trainers.getTrainerPos(pin.target);
        if (!pin.lost && (feet == null || pin.age > MAX_FLY_TICKS)) loseTarget(pin, pin.pos.add(pin.direction.scale(6)));
        if (!pin.lost && pin.age > pin.flyUpTicks) {
            Vec3 chestPos = feet.add(0, CHEST_HEIGHT, 0);
            pin.direction = turnTowards(pin.direction, chestPos.subtract(pin.pos), TURN_DEGREES);
            if (fight.tick < pin.target.invulnerableUntil && pin.pos.distanceTo(chestPos) <= SHAKE_OFF_DISTANCE) loseTarget(pin, feet);
        }

        Vec3 nextPos = pin.pos.add(pin.direction.scale(SPEED));
        Vec3 blockedAt = fight.solids.isEmpty() ? null : fight.solids.findHit(pin.pos, nextPos);
        pin.pos = blockedAt == null ? nextPos : blockedAt;
        pin.shot.pos = pin.pos;
        boolean hit = !pin.lost && (!pin.shot.hitTrainers.isEmpty() || !pin.shot.action.trainersHit.isEmpty());
        boolean hitGround = pin.pos.y <= floorY + 0.1;
        if (hit || blockedAt != null || hitGround) {
            pins.remove(pin);
            stickPin(pin, hitGround);
        } else {
            sendPin(pin);
        }
    }

    private void stickPin(Pin pin, boolean hitGround) {
        endShot(pin.shot);
        sendPhase(PIN_STUCK, pin.pos, pin.direction, RADIUS, 0, pin.id, hitGround ? 1 : 0);
    }

    private void loseTarget(Pin pin, Vec3 landingPos) {
        pin.lost = true;
        endShot(pin.shot);
        pin.direction = directionOr(new Vec3(landingPos.x, floorY - 0.3, landingPos.z).subtract(pin.pos), 0.01, new Vec3(0, -1, 0));
        if (pin.direction.y > -0.12) pin.direction = new Vec3(pin.direction.x, -0.12, pin.direction.z).normalize();
    }

    static Vec3 turnTowards(Vec3 direction, Vec3 wanted, double maxDegrees) {
        if (wanted.lengthSqr() < 1.0E-6) return direction;
        wanted = wanted.normalize();
        double angle = Math.acos(Math.clamp(direction.dot(wanted), -1, 1));
        double maxRadians = Math.toRadians(maxDegrees);
        if (angle <= maxRadians) return wanted;
        Vec3 sideways = directionOr(wanted.subtract(direction.scale(direction.dot(wanted))), 1.0E-6,
                new Vec3(-direction.z, 0, direction.x));
        return direction.scale(Math.cos(maxRadians)).add(sideways.scale(Math.sin(maxRadians))).normalize();
    }

    private void sendPin(Pin pin) {
        sendPhase(PIN_FLIES, pin.pos, pin.direction.scale(SPEED * 20), RADIUS, 20, pin.id, 0);
    }

    @Override
    void cleanUp() {
        pins.forEach(pin -> stickPin(pin, false));
        pins.clear();
        sendOff();
    }
}
