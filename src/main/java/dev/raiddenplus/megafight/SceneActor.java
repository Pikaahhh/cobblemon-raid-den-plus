package dev.raiddenplus.megafight;

import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleMotions;

// Gets baked once at the start because how a part swings depends on the frame before it
abstract class SceneActor {
    static final int HIP_X = 0;
    static final int HIP_Z = 1;
    static final int UP = 2;
    static final int LEAN = 3;
    static final int TWIST = 4;
    static final int SIDE = 5;
    static final int HEAD = 6;
    static final int RIGHT_ARM = 9;
    static final int LEFT_ARM = 12;
    static final int WATCH = 15;
    static final int FEET = 18;

    static final double FOOT_DISTANCE = 1.9;
    private static final int CAPE = 16;
    private static final int CAPE_SWING = 17;
    private static final int PART_COUNT = 26;
    private static final int STEPS_PER_FRAME = 2;
    static final double STEP_SECONDS = 1.0 / (EntranceScene.FPS * STEPS_PER_FRAME);

    private final int startFrame;
    private final long seed;
    private final double movementScale;
    private final double hipTurnShare;
    private final float[][] bakedParts;
    final boolean mirrored;

    SceneActor(int startFrame, int endFrame, boolean mirrored, long seed, double movementScale, double hipTurnShare) {
        this.startFrame = startFrame;
        this.mirrored = mirrored;
        this.seed = seed;
        this.movementScale = movementScale;
        this.hipTurnShare = hipTurnShare;
        bakedParts = new float[(endFrame - startFrame) * STEPS_PER_FRAME + 1][PART_COUNT];
    }

    // Where every part of their body should be at this frame. startParts is only there to fill in on the first one
    abstract void pose(double frame, double breath, double[] targets, double[] startParts);

    abstract void placeFeet(double frame, BattleMotions.BodyPose body);

    void bake(double[] springSpeeds, double[] springDamping, double breath, double breathsPerSecond) {
        int springCount = springSpeeds.length;
        double[] targets = new double[PART_COUNT];
        double[] current = new double[springCount];
        double[] velocities = new double[springCount];
        double cape = 8;
        double capeVelocity = 0;
        double swing = 0;
        double swingVelocity = 0;
        double previousHipVelocity = 0;
        for (int i = 0; i < bakedParts.length; i++) {
            breath += STEP_SECONDS * 2 * Math.PI * breathsPerSecond;
            pose(startFrame + (double) i / STEPS_PER_FRAME, Math.sin(breath), targets, i == 0 ? current : null);
            for (int j = 0; j < springCount; j++) {
                velocities[j] += (springSpeeds[j] * springSpeeds[j] * (targets[j] - current[j])
                        - 2 * springDamping[j] * springSpeeds[j] * velocities[j]) * STEP_SECONDS;
                current[j] += velocities[j] * STEP_SECONDS;
            }
            double hipPush = (velocities[HIP_Z] - previousHipVelocity) / STEP_SECONDS * 0.012;
            previousHipVelocity = velocities[HIP_Z];
            capeVelocity += (70 * (Math.max(4, 7 - 0.8 * Math.max(0, current[LEAN])) - cape) - 5.5 * capeVelocity - hipPush * 900)
                    * STEP_SECONDS;
            cape += capeVelocity * STEP_SECONDS;
            // The cape would go into their back
            if (cape < 3) {
                cape = 3;
                capeVelocity = Math.max(0, capeVelocity);
            }
            swingVelocity += (55 * (-0.07 * velocities[TWIST] - swing) - 5 * swingVelocity) * STEP_SECONDS;
            swing += swingVelocity * STEP_SECONDS;
            targets[CAPE] = cape;
            targets[CAPE_SWING] = swing;
            for (int j = 0; j < PART_COUNT; j++) bakedParts[i][j] = (float) (j < springCount ? current[j] : targets[j]);
        }
    }

    void addSway(double frame, double breath, double[][] sways, double[] targets) {
        for (double[] sway : sways) targets[(int) sway[0]] += sway[1] * getDrift(frame, sway[2], (int) sway[3]) + sway[4] * breath;
    }

    double getDrift(double frame, double frequency, int driftIndex) {
        double x = frame / EntranceScene.FPS * frequency * 2 + driftIndex * 17.3;
        long i = (long) Math.floor(x);
        double blend = x - i;
        blend = blend * blend * blend * (blend * (blend * 6 - 15) + 10);
        return EntranceScene.mix(EntranceScene.hash(i, seed + driftIndex), EntranceScene.hash(i + 1, seed + driftIndex), blend) * 2 - 1;
    }

    double readPart(double frame, int part) {
        double x = Math.max(0, Math.min(bakedParts.length - 1.001, (frame - startFrame) * STEPS_PER_FRAME));
        int i = (int) x;
        return bakedParts[i][part] + (bakedParts[i + 1][part] - bakedParts[i][part]) * (x - i);
    }

    BattleMotions.BodyPose getBody(double frame, double yaw, double pitch) {
        BattleMotions.BodyPose body = new BattleMotions.BodyPose();
        double watchShare = readPart(frame, WATCH);
        body.feetPlanted = 1;
        body.hipX = readPart(frame, HIP_X);
        body.hipZ = readPart(frame, HIP_Z);
        body.upperBodyY = readPart(frame, UP);
        body.lean = readPart(frame, LEAN) * movementScale;
        body.twist = readPart(frame, TWIST) * movementScale;
        body.sideLean = readPart(frame, SIDE) * movementScale;
        body.hipTurn = readPart(frame + 2, TWIST) * movementScale * hipTurnShare;
        body.headPitch = readPart(frame, HEAD) + watchShare * pitch - body.lean * 0.4;
        body.headYaw = readPart(frame, HEAD + 1) + watchShare * (mirrored ? -yaw : yaw);
        body.headRoll = readPart(frame, HEAD + 2) - body.sideLean * 0.5;
        for (int i = 0; i < 2; i++) {
            double[] arm = i == 0 ? body.rightArm : body.leftArm;
            int part = i == 0 ? RIGHT_ARM : LEFT_ARM;
            arm[0] = readPart(frame, part) - body.lean;
            arm[1] = readPart(frame, part + 1);
            arm[2] = readPart(frame, part + 2) - body.sideLean;
        }

        placeFeet(frame, body);
        if (mirrored) mirror(body);
        return body;
    }

    private static void mirror(BattleMotions.BodyPose body) {
        body.hipX = -body.hipX;
        body.twist = -body.twist;
        body.sideLean = -body.sideLean;
        body.hipTurn = -body.hipTurn;
        body.headYaw = -body.headYaw;
        body.headRoll = -body.headRoll;
        for (int i = 0; i < 3; i++) {
            double rightArm = body.rightArm[i];
            double sign = i == 0 ? 1 : -1;
            body.rightArm[i] = sign * body.leftArm[i];
            body.leftArm[i] = sign * rightArm;
        }

        double rightX = body.rightFootX, rightZ = body.rightFootZ;
        double rightUp = body.rightFootLift;
        double rightTurn = body.rightFootTurn;
        body.rightFootX = -body.leftFootX;
        body.rightFootZ = body.leftFootZ;
        body.rightFootLift = body.leftFootLift;
        body.rightFootTurn = body.leftFootTurn;
        body.leftFootX = -rightX;
        body.leftFootZ = rightZ;
        body.leftFootLift = rightUp;
        body.leftFootTurn = rightTurn;
    }

    double[] getCape(double frame) {
        return new double[]{readPart(frame, CAPE), mirrored ? -readPart(frame, CAPE_SWING) : readPart(frame, CAPE_SWING)};
    }

    static final class Cue implements BattleAnims.ScenePose {
        private final SceneActor actor;
        private double givenFrame;
        private double yaw, pitch;
        private long givenAtNanos;
        private float facing;

        Cue(SceneActor actor) { this.actor = actor; }

        void update(double frame, double yaw, double pitch, float facing) {
            this.givenFrame = frame;
            this.yaw = yaw;
            this.pitch = pitch;
            this.facing = facing;
            givenAtNanos = System.nanoTime();
        }

        private double getFrame() {
            return givenFrame + Math.min(1, (System.nanoTime() - givenAtNanos) / 1e9) * EntranceScene.FPS;
        }

        @Override public BattleMotions.BodyPose body() { return actor.getBody(getFrame(), yaw, pitch); }
        @Override public float facing() { return facing; }
        @Override public double[] cape() { return actor.getCape(getFrame()); }
    }
}
