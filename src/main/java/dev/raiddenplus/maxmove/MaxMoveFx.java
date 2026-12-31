package dev.raiddenplus.maxmove;

import java.util.*;

public final class MaxMoveFx {
    // All the pictures for Max Moves. They're too tall for one texture so the pages sit next to each other
    public static final int CELL_SIZE = 32;
    public static final int CELLS_PER_ROW = 8;
    public static final int SHARED_ROWS = 32;
    public static final int ROWS = 768;
    public static final int ROWS_PER_PAGE = 128;
    public static final int ATLAS_WIDTH = CELL_SIZE * CELLS_PER_ROW;
    public static final int NAMED_CELLS = 64;
    private static final int TEXTURE_WIDTH = ATLAS_WIDTH * ((ROWS + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
    private static final int TEXTURE_HEIGHT = CELL_SIZE * ROWS_PER_PAGE;

    public static final int SOLID = 0;
    public static final int GLOW = 1;
    public static final int RING = 2;
    public static final int SHOCK = 3;
    public static final int FLASH = 4;
    public static final int SPARK = 5;
    public static final int PUFF = 6;
    public static final int DISC = 7;
    public static final int FIREBALL = 8;
    public static final int FLAME = 9;
    public static final int FIREPUFF = 10;
    public static final int BLOBS = 11;
    public static final int SPLASH = 12;
    public static final int SHARD = 13;
    public static final int STREAK = 14;
    public static final int CRACK = 15;
    public static final int BOLT = 16;
    public static final int BEAM = 17;
    public static final int WAVE = 18;
    public static final int DROP = 19;
    public static final int SWIRL = 20;
    public static final int WIND = 21;
    public static final int CLOUD = 22;
    public static final int HEX = 23;
    public static final int LEAF = 24;
    public static final int BUTTERFLY = 25;
    public static final int ROCK = 28;
    public static final int ICE = 29;
    public static final int STEEL = 30;
    public static final int BUBBLE = 31;
    public static final int STAR = 32;
    public static final int FIST = 33;
    public static final int WISP = 34;
    public static final int VORTEX = 35;
    public static final int PSYCHIC = 36;
    public static final int WING = 37;
    public static final int SPIKE = 38;
    public static final int CHAIR = 39;
    public static final int BOOT = 40;
    public static final int CUP = 41;
    public static final int POT = 42;
    public static final int POISON = 43;
    public static final int GRASS = 44;
    public static final int SAND = 45;
    public static final int HAIL = 46;
    public static final int RAYS = 47;
    public static final int SHIELD = 48;
    public static final int BURST = 49;
    public static final int STORM = 50;
    public static final int CAP = 51;
    public static final int POP = 52;
    public static final int SLUDGE = 53;
    public static final int POOL = 54;
    public static final int SPLAT = 55;
    public static final int GOO = 56;
    public static final int ICEBALL = 57;

    // The pictures that move. Which cell, how many frames, then frames a second (0 if it only plays once)
    private static final int[][] ANIMATED_CELLS = {{WAVE, 8, 12}, {BEAM, 8, 15}, {BUBBLE, 8, 10}, {POP, 4, 0}, {BLOBS, 8, 8}, {SLUDGE, 8, 8},
            {POOL, 8, 10}, {POISON, 8, 10}, {SPLAT, 8, 0}, {GOO, 8, 0}, {FLAME, 8, 14}, {FIREBALL, 8, 10}, {FIREPUFF, 8, 10}, {BOLT, 4, 20},
            {SPARK, 4, 12}, {WISP, 8, 10}, {SWIRL, 8, 12}, {VORTEX, 8, 10}, {PSYCHIC, 8, 10}, {WIND, 8, 12}, {CLOUD, 8, 10}, {STORM, 8, 6},
            {HEX, 8, 8}, {SHIELD, 8, 8}, {ICE, 8, 8}, {STEEL, 8, 8}, {SPIKE, 8, 10}, {RAYS, 8, 10}, {BURST, 4, 0}};
    private static final int[] EXTRA_FRAME_STARTS = new int[NAMED_CELLS];
    private static final int[] FRAME_COUNTS = new int[NAMED_CELLS];
    private static final int[] FRAME_RATES = new int[NAMED_CELLS];
    public static final int STILL = 1 << 16; // Added to a cell to keep it from animating

    public static final double HIDDEN_DISTANCE = 2.0;
    public static final double FADE_LENGTH = 1.0;
    static final double MAX_GLOW_SIZE = 0.18;
    static final double MIDDLE_HEIGHT = 0.5;
    static final double MIDDLE_SPAN = 0.25;
    static final double BUBBLE_POPS_AT = 0.72;

    static final double[] BLOCK_SHADES = {1.0, 0.5, 0.6, 0.8};
    static final int WHITE = 0xFFFFFF;
    static final int UNTINTED = 0xFFFFFFFF;

    static {
        int nextFrame = NAMED_CELLS;
        for (int[] animation : ANIMATED_CELLS) {
            EXTRA_FRAME_STARTS[animation[0]] = nextFrame;
            FRAME_COUNTS[animation[0]] = animation[1];
            FRAME_RATES[animation[0]] = animation[2];
            nextFrame += animation[1] - 1;
        }
    }

    private MaxMoveFx() {}

    static int getFrameCell(int cell, int frame) {
        cell &= ~STILL;
        int frameCount = cell < NAMED_CELLS ? FRAME_COUNTS[cell] : 0;
        frame = frameCount <= 1 ? 0 : Math.floorMod(frame, frameCount);
        return (frame == 0 ? cell : EXTRA_FRAME_STARTS[cell] + frame - 1) | STILL;
    }

    public interface Sink {
        void quad(double[] corners, float[] uv, int argb, boolean isGlowing);
    }

    // A Pokemon in the scene. reach is how far it sticks out towards the other one at 8 heights, NaN if there's nothing there
    public record Body(double x, double y, double z, double height, double width, double[] reach) {
        public Body(double x, double y, double z, double height, double width) {
            this(x, y, z, height, width, null);
        }

        public double[] atHeight(double heightShare) { return new double[]{x, y + height * heightShare, z}; }
        public double[] feet() { return new double[]{x, y, z}; }
        double[] feet(double up) { return feet(up, 0); }
        double[] feet(double up, double more) { return new double[]{x, y + up + more, z}; }

        double[] pointAround(double angle, double radius, double y) {
            return MaxMoveFx.pointAround(feet(), angle, radius, y);
        }

        public double getHalfWidth() { return Math.max(width * 0.5, getWidest(0, 1e9)); }

        private double getWidest(double from, double to) {
            double widest = Double.NEGATIVE_INFINITY;
            for (int i = 0; reach != null && i < reach.length; i++) if (i >= from && i <= to && reach[i] > widest) widest = reach[i];
            return widest;
        }

        public double getFrontReach(double heightShare, double span) {
            if (reach == null || reach.length == 0) return width * 0.5;
            int layerCount = reach.length;
            double halfSpan = Math.max(span, 1.0 / layerCount);
            double furthest = getWidest(Math.floor((heightShare - halfSpan) * layerCount),
                    Math.floor((heightShare + halfSpan) * layerCount));
            if (furthest == Double.NEGATIVE_INFINITY) furthest = getWidest(0, layerCount);
            return Math.max(furthest == Double.NEGATIVE_INFINITY ? width * 0.5 : furthest, width * 0.35);
        }
    }

    public static final class Scene {
        final Body user;
        final Body[] targets;
        final Body[] others;
        final boolean isHit;
        final long seed;
        final double[] forward;
        final double[] sideways;
        final double distance;

        public Scene(String move, Body user, Body[] targets, boolean isHit, long seed, double userYaw) {
            this(move, user, targets, new Body[0], isHit, seed, userYaw);
        }

        public Scene(String move, Body user, Body[] targets, Body[] others, boolean isHit, long seed, double userYaw) {
            this.user = user;
            this.targets = targets;
            this.others = others;
            this.isHit = isHit;
            this.seed = seed;
            double dx = getTarget().x - user.x, dz = getTarget().z - user.z;
            double length = Math.sqrt(dx * dx + dz * dz);
            distance = length;
            if (length < 0.5) {
                dx = -Math.sin(Math.toRadians(userYaw));
                dz = Math.cos(Math.toRadians(userYaw));
                length = Math.sqrt(dx * dx + dz * dz);
            }
            forward = new double[]{dx / length, 0, dz / length};
            sideways = new double[]{-forward[2], 0, forward[0]};
        }

        Body getTarget() {
            if (targets.length > 0) return targets[0];
            return user;
        }
        Body[] getStruck() {
            if (targets.length > 0) return targets;
            return new Body[]{user};
        }
        double getUserSize() { return Math.max(1.0, user.height); }
        double getTargetSize(Body body) { return Math.max(1.2, Math.max(body.height, user.height * 0.45)); }
        double hash(long salt, long i) { return MaxMoveFx.hash(seed + salt, i); }
        double randomAngle(long salt, long i) { return 2 * Math.PI * hash(salt, i); }
        double getSliceAngle(double i, double jitter, long salt, long id, int count) {
            return 2 * Math.PI * (i + jitter * hash(salt, id)) / count;
        }

        double getSliceAngle(int i, double jitter, long salt, int count) {
            return getSliceAngle(i, jitter, salt, i, count);
        }

        double[][] getUprightAxes(double halfSize, double angle) {
            return getTurnedAxes(sideways, up(1), halfSize, angle);
        }

        double[] getUprightPoint(double[] middle, double radius, double angle) {
            return add(middle, getUprightAxes(radius, angle)[0]);
        }

        // Gets a spot beside a Pokemon. An angle of 0 is the side facing the user
        double[] getPosBeside(Body body, double angle, double distance, double up) {
            return add(add(body.feet(up), mul(forward, -Math.cos(angle) * distance)), mul(sideways, Math.sin(angle) * distance));
        }

        public double[] getMoveStart(double margin) { return getMoveStart(margin, 0); }

        double[] getMoveStart(double margin, double span) {
            return getPosInFront(MIDDLE_HEIGHT, margin, 0, Math.max(span, MIDDLE_SPAN));
        }

        double[] getPosInFront(double heightShare, double margin, double right) {
            return getPosInFront(heightShare, margin, right, 0);
        }

        double[] getPosInFront(double heightShare, double margin, double right, double span) {
            double userSize = getUserSize();
            double distance = user.getFrontReach(heightShare, span) + margin * userSize;
            return new double[]{user.x + forward[0] * distance + sideways[0] * right * userSize, user.y + user.height * heightShare,
                    user.z + forward[2] * distance + sideways[2] * right * userSize};
        }
    }

    record Cue(String sound, double seconds, int condition) {
        static final int ALWAYS = 0;
        static final int HIT = 1;
        static final int MISS = -1;
    }

    // Where the camera goes for a shot. Yaw is degrees from the front, distance and heights are in Pokemon sizes
    record Pose(double yaw, double distance, double height, double lookHeight, double fov, double towardOther) {}

    record Shot(double start, double end, boolean onUser, Pose from, Pose to) {}

    // Sizes are always a share of the user or target, that way it fits any Pokemon
    public abstract static class Move {
        public final String id;
        public final String name;
        public final double length;
        final double attackStart;
        final double[] flinchTimes;
        final Cue[] cues;
        final Shot[] shots;

        Move(String name, double length, double attackStart, double[] flinchTimes, Shot[] shots, Cue... sounds) {
            this.id = name.toLowerCase(Locale.ROOT).replace(" ", "");
            this.name = name;
            this.length = length;
            this.attackStart = attackStart;
            this.flinchTimes = flinchTimes;
            this.shots = shots;
            List<Cue> allCues = new ArrayList<>(List.of(sounds));
            // Plays the hit sound a bit early because its loudest part is 0.1 seconds in
            if (flinchTimes.length > 0) allCues.add(new Cue("hit", Math.max(0, flinchTimes[0] - 0.1), Cue.HIT));
            allCues.sort(Comparator.comparingDouble(Cue::seconds));
            cues = allCues.toArray(new Cue[0]);
        }

        static Shot userShot(double start, double end, Pose from, Pose to) {
            return new Shot(start, end, true, from, to);
        }

        static Shot targetShot(double start, double end, Pose from, Pose to) {
            return new Shot(start, end, false, from, to);
        }

        static Shot endingShot(double start, double end) {
            return targetShot(start, end, createPose(14, 4.6, 1.75, 0.35, 64), createPose(6, 5.4, 2.15, 0.2, 64));
        }

        static Pose createPose(double yaw, double distance, double height, double lookHeight, double fov) {
            return createPose(yaw, distance, height, lookHeight, fov, 0);
        }

        static Pose createPose(double yaw, double distance, double height, double lookHeight, double fov, double towardOther) {
            return new Pose(yaw, distance, height, lookHeight, fov, towardOther);
        }

        static double[] flinchAt(double... seconds) { return seconds; }
        static Cue playAlways(String sound, double seconds) { return new Cue(sound, seconds, Cue.ALWAYS); }
        static Cue playOnHit(String sound, double seconds) { return new Cue(sound, seconds, Cue.HIT); }
        static Cue playOnMiss(String sound, double seconds) { return new Cue(sound, seconds, Cue.MISS); }

        abstract void drawUser(Scene scene, Painter painter, double t);

        void drawTarget(Scene scene, Painter painter, Body body, double t) {}

        final void draw(Scene scene, double t, Painter painter) {
            painter.clock = t;
            painter.phase = 0;
            drawUser(scene, painter, t);
            for (Body body : scene.getStruck()) drawTarget(scene, painter, body, t);
        }
    }

    public static class Painter {
        public final Sink sink;
        public final double[] cameraPos;
        public final double[] right, up;
        // phase is 0 to 1 and different for each piece or they'd all move in sync
        public double clock;
        public double phase;

        public Painter(Sink sink, double[] cameraPos, double[] right, double[] up) {
            this.sink = sink;
            this.cameraPos = cameraPos;
            this.right = right;
            this.up = up;
        }

        public int getAnimatedCell(int cell) {
            if ((cell & STILL) != 0 || cell >= NAMED_CELLS || FRAME_COUNTS[cell] <= 1 || FRAME_RATES[cell] <= 0) return cell;
            return getFrameCell(cell, (int) Math.floor(clock * FRAME_RATES[cell] + phase * FRAME_COUNTS[cell]));
        }

        public int getOneShotCell(int cell, double progress) {
            int frameCount = cell < NAMED_CELLS ? FRAME_COUNTS[cell] : 1;
            return getFrameCell(cell, Math.min(frameCount - 1, (int) Math.floor(clamp01(progress) * frameCount)));
        }

        public void drawSprite(int cell, double[] pos, double halfSize, int argb, boolean isGlowing) {
            drawCard(cell, pos, halfSize, halfSize, argb, isGlowing);
        }

        public void drawCard(int cell, double[] pos, double halfWidth, double halfHeight, int argb, boolean isGlowing) {
            if (halfWidth > 0 && halfHeight > 0) drawPlane(cell, pos, mul(right, halfWidth), mul(up, halfHeight), argb, isGlowing);
        }

        public void drawTurned(int cell, double[] pos, double halfSize, double angle, int argb, boolean isGlowing) {
            if (halfSize > 0) drawPlane(cell, pos, getTurnedAxes(right, up, halfSize, angle), argb, isGlowing);
        }

        public void drawFlat(int cell, double[] pos, double halfSize, double angle, int argb, boolean isGlowing) {
            double cos = Math.cos(angle), sin = Math.sin(angle);
            if (halfSize > 0) {
                drawPlane(cell, pos, new double[]{cos * halfSize, 0, sin * halfSize}, new double[]{-sin * halfSize, 0, cos * halfSize}, argb,
                        isGlowing);
            }
        }

        public void drawPillar(int cell, double[] base, double halfWidth, double height, int argb, boolean isGlowing) {
            if (halfWidth <= 0 || height <= 0) return;
            double dx = cameraPos[0] - base[0], dz = cameraPos[2] - base[2];
            double distance = Math.sqrt(dx * dx + dz * dz);
            double[] across = distance < 1e-6 ? right : new double[]{dz / distance, 0, -dx / distance};
            drawPlane(cell, MaxMoveFx.add(base, MaxMoveFx.up(height / 2)), mul(across, halfWidth), MaxMoveFx.up(height / 2), argb,
                    isGlowing);
        }

        public void drawRibbon(int cell, double[] from, double[] to, double halfWidth, int argb, boolean isGlowing) {
            double[] line = sub(to, from);
            double[] middle = mul(MaxMoveFx.add(from, to), 0.5);
            double[] across = cross(line, sub(cameraPos, middle));
            if (halfWidth <= 0 || lengthOf(line) < 1e-6) return;
            double length = lengthOf(across);
            drawPlane(cell, middle, mul(line, 0.5), length < 1e-6 ? right : mul(across, halfWidth / length), argb, isGlowing);
        }

        void drawPlane(int cell, double[] pos, double[][] axes, int argb, boolean isGlowing) {
            drawPlane(cell, pos, axes[0], axes[1], argb, isGlowing);
        }

        public void drawPlane(int cell, double[] pos, double[] halfAcross, double[] halfUp, int argb, boolean isGlowing) {
            if (argb >>> 24 >= 3) drawQuad(cell, pos, halfAcross, halfUp, argb, isGlowing);
        }

        public void drawBlock(int cell, double[] centre, double halfX, double halfY, double halfZ, double yaw, double pitch, int argb) {
            drawBlock(cell, centre, halfX, halfY, halfZ, yaw, pitch, argb, BLOCK_SHADES);
        }

        void drawBlock(int cell, double[] centre, double halfX, double halfY, double halfZ, double yaw, double pitch, int argb,
                double[] shades) {
            drawBox(cell, centre, halfX, halfY, halfZ, yaw, pitch, argb, shades, true);
        }

        void drawOutline(int cell, double[] centre, double halfX, double halfY, double halfZ, double yaw, double pitch, int argb) {
            drawBox(cell, centre, halfX, halfY, halfZ, yaw, pitch, argb, new double[]{1, 1, 1, 1}, false);
        }

        private void drawBox(int cell, double[] centre, double halfX, double halfY, double halfZ, double yaw, double pitch, int argb,
                double[] shades, boolean isNearSide) {
            if (argb >>> 24 < 3) return;

            double[][] axes = getTiltedAxes(yaw, pitch);
            double[][] halfAxes = {mul(axes[0], halfX), mul(axes[1], halfY), mul(axes[2], halfZ)};
            for (int face = 0; face < 6; face++) {
                int axis = face / 2;
                double[] toFace = face % 2 == 0 ? halfAxes[axis] : mul(halfAxes[axis], -1);
                double[] pos = MaxMoveFx.add(centre, toFace);
                double shade;
                if (axis == 1) shade = shades[face % 2];
                else if (axis == 0) shade = shades[2];
                else shade = shades[3];
                if (dot(toFace, sub(cameraPos, pos)) > 0 == isNearSide) {
                    drawQuad(cell, pos, halfAxes[(axis + 1) % 3], halfAxes[(axis + 2) % 3], darken(argb, shade), false);
                }
            }
        }

        void drawDome(int cell, double[] base, double radius, double height, double turn, int argb, boolean isGlowing) {
            if (radius <= 0 || height <= 0 || argb >>> 24 < 3) return;

            float[] uv = toCornerUvs(getUv(getAnimatedCell(cell)));
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 10; column++) {
                    double[] corners = new double[12];
                    for (int corner = 0; corner < 4; corner++) {
                        int right = 0;
                        if (corner == 1 || corner == 2) right = 1;
                        int top = corner / 2;
                        double angle = turn + 2 * Math.PI * (column + right) / 10;
                        double steepness = Math.PI / 2 * (row + top) / 3;
                        System.arraycopy(MaxMoveFx.pointAround(base, angle, radius * Math.cos(steepness),
                                base[1] + height * Math.sin(steepness)), 0, corners, corner * 3, 3);
                    }
                    sink.quad(corners, uv, argb, isGlowing);
                }
            }
        }

        public void drawQuad(int cell, double[] pos, double[] halfAcross, double[] halfUp, int argb, boolean isGlowing) {
            sink.quad(getCorners(pos, halfAcross, halfUp), toCornerUvs(getUv(getAnimatedCell(cell))), argb, isGlowing);
        }

        void drawAtlasPart(double[] corners, double x0, double y0, double x1, double y1, int argb, boolean isGlowing) {
            if (argb >>> 24 < 3) return;
            double pageEnd = Math.ceil(y0 / TEXTURE_HEIGHT + 1e-9) * TEXTURE_HEIGHT;
            if (pageEnd < y1) {
                double shareAbove = (pageEnd - y0) / (y1 - y0);
                double[] above = corners.clone();
                double[] below = corners.clone();
                for (int axis = 0; axis < 3; axis++) {
                    above[axis] = below[9 + axis] = corners[9 + axis] + (corners[axis] - corners[9 + axis]) * shareAbove;
                    above[3 + axis] = below[6 + axis] = corners[6 + axis] + (corners[3 + axis] - corners[6 + axis]) * shareAbove;
                }
                drawAtlasPart(above, x0, y0, x1, pageEnd, argb, isGlowing);
                drawAtlasPart(below, x0, pageEnd, x1, y1, argb, isGlowing);
                return;
            }
            sink.quad(corners, toCornerUvs(getUv(x0 + 0.02, y0 + 0.02, x1 - 0.02, y1 - 0.02)), argb, isGlowing);
        }

        public double getNearFade(double[] pos) {
            return clamp01((lengthOf(sub(pos, cameraPos)) - HIDDEN_DISTANCE) / FADE_LENGTH);
        }

        // A light right at the camera would fill the whole screen
        public double limitGlowSize(double[] pos, double halfSize) {
            return Math.min(halfSize, MAX_GLOW_SIZE * lengthOf(sub(pos, cameraPos)));
        }

        void drawGlow(double[] pos, double halfSize, int rgb, double alpha) {
            halfSize = limitGlowSize(pos, halfSize);
            drawLight(pos, halfSize * 0.8, rgb, alpha);
            MaxMoveKit.drawCorona(this, pos, halfSize * 1.25, clock, argb(mixRgb(rgb, WHITE, 0.3), toQuarters(alpha) * getNearFade(pos)));
        }

        void drawLight(double[] pos, double halfSize, int rgb, double alpha) {
            alpha *= getNearFade(pos);
            if (alpha <= 0.01) return;
            drawSprite(GLOW, pos, halfSize, argb(rgb, toQuarters(alpha) * 0.9), true);
            drawSprite(GLOW, pos, halfSize * 0.45, argb(mixRgb(rgb, WHITE, 0.6), toQuarters(alpha)), true);
        }

        void drawLightOn(Body body, double heightShare, double halfSize, int rgb, double alpha) {
            double[] pos = getPosInFront(body, heightShare, Math.min(0.5, halfSize / Math.max(0.3, body.height)));
            drawLight(pos, halfSize * getSizeRatio(body.atHeight(heightShare), pos), rgb, alpha);
        }

        double getSizeRatio(double[] from, double[] to) {
            return Math.min(1, lengthOf(sub(to, cameraPos)) / Math.max(1e-3, lengthOf(sub(from, cameraPos))));
        }

        double[] getPosInFront(Body body, double heightShare) { return getPosInFront(body, heightShare, 0); }

        double[] getPosInFront(Body body, double heightShare, double span) {
            double[] pos = body.atHeight(heightShare);
            double[] toEye = normalise(sub(cameraPos, pos));
            double reach = Math.max(body.width * 0.5, body.getFrontReach(heightShare, span));
            return MaxMoveFx.add(pos, mul(toEye, reach * (Math.abs(toEye[0]) + Math.abs(toEye[2])) + 0.1));
        }
    }

    // Where a picture is on the texture. Stays a little inside it or the one next to it shows
    static float[] getUv(int cell) {
        cell &= ~STILL;
        int x = cell % CELLS_PER_ROW * CELL_SIZE, y = cell / CELLS_PER_ROW * CELL_SIZE;
        return getUv(x + 0.02, y + 0.02, x + CELL_SIZE - 0.02, y + CELL_SIZE - 0.02);
    }

    private static float[] getUv(double x0, double y0, double x1, double y1) {
        double page = Math.floor(Math.min(y0, y1) / TEXTURE_HEIGHT);
        double x = page * ATLAS_WIDTH, y = page * TEXTURE_HEIGHT;
        return new float[]{(float) ((x + x0) / TEXTURE_WIDTH), (float) ((y0 - y) / TEXTURE_HEIGHT), (float) ((x + x1) / TEXTURE_WIDTH),
                (float) ((y1 - y) / TEXTURE_HEIGHT)};
    }

    static float[] toCornerUvs(float[] uv) {
        return new float[]{uv[0], uv[3], uv[2], uv[3], uv[2], uv[1], uv[0], uv[1]};
    }

    static double[] getCorners(double[] centre, double[] halfAcross, double[] halfUp) {
        return new double[]{centre[0] - halfAcross[0] - halfUp[0], centre[1] - halfAcross[1] - halfUp[1],
                centre[2] - halfAcross[2] - halfUp[2], centre[0] + halfAcross[0] - halfUp[0], centre[1] + halfAcross[1] - halfUp[1],
                centre[2] + halfAcross[2] - halfUp[2], centre[0] + halfAcross[0] + halfUp[0], centre[1] + halfAcross[1] + halfUp[1],
                centre[2] + halfAcross[2] + halfUp[2], centre[0] - halfAcross[0] + halfUp[0], centre[1] - halfAcross[1] + halfUp[1],
                centre[2] - halfAcross[2] + halfUp[2]};
    }

    public static void drawRising(Scene scene, Painter painter, double[] base, double radius, double height, int count, double life,
            double t, double start, double end, int cell, double halfSize, int[] colours, long salt) {
        drawRising(scene, painter, base, radius, height, count, life, t, start, end, cell, halfSize, colours, salt, 0.95);
    }

    static void drawRising(Scene scene, Painter painter, double[] base, double radius, double height, int count, double life, double t,
            double start, double end, int cell, double halfSize, int[] colours, long salt, double alpha) {
        if (t < start || t > end + life) return;
        for (int i = 0; i < count; i++) {
            double age = (t - (start + (end - start) * scene.hash(salt, i))) / life;
            if (age < 0 || age >= 1) continue;
            double angle = scene.randomAngle(salt + 1, i);
            double distance = radius * Math.sqrt(scene.hash(salt + 2, i));
            double[] pos = {base[0] + Math.cos(angle) * distance * (1 + 0.3 * age),
                    base[1] + height * age * (0.6 + 0.4 * scene.hash(salt + 3, i)), base[2] + Math.sin(angle) * distance * (1 + 0.3 * age)};
            int colour = colours[i % colours.length];
            painter.phase = scene.hash(salt + 4, i);
            if (cell != BUBBLE) painter.drawSprite(cell, pos, halfSize * (3 - Math.floor(age * 3)) / 3, argb(colour, alpha), true);
            else if (age < BUBBLE_POPS_AT) painter.drawSprite(cell, pos, halfSize, argb(colour, alpha), true);
            else painter.drawSprite(painter.getOneShotCell(POP, (age - BUBBLE_POPS_AT) / (1 - BUBBLE_POPS_AT)), pos, halfSize * 1.15,
                    argb(colour, 0.95), true);
        }
        painter.phase = 0;
    }

    static void drawBurst(Scene scene, Painter painter, double[] centre, double speed, double gravity, int count, double since, double life,
            int cell, double halfSize, int[] colours, boolean isGlowing, long salt) {
        if (since < 0 || since > life) return;
        for (int i = 0; i < count; i++) {
            double yaw = scene.randomAngle(salt, i), pitch = Math.asin(2 * scene.hash(salt + 1, i) - 1) * 0.85;
            double distance = speed * (0.55 + 0.45 * scene.hash(salt + 2, i)) * since * (1 - 0.35 * since / life);
            double[] pos = {centre[0] + Math.cos(pitch) * Math.cos(yaw) * distance,
                    centre[1] + Math.abs(Math.sin(pitch)) * distance - 0.5 * gravity * since * since,
                    centre[2] + Math.cos(pitch) * Math.sin(yaw) * distance};
            painter.phase = scene.hash(salt + 5, i);
            painter.drawTurned(cell, pos, halfSize * (0.6 + 0.4 * scene.hash(salt + 3, i)) * (3 - Math.floor(since / life * 3)) / 3,
                    Math.floor(scene.hash(salt + 4, i) * 4 + since * 6) * Math.PI / 2 * 0.5,
                    argb(colours[i % colours.length], isGlowing ? 0.9 : 1), isGlowing);
        }
        painter.phase = 0;
    }

    public static int argb(int rgb, double alpha) {
        return (int) Math.round(255 * clamp01(alpha)) << 24 | rgb & 0xFFFFFF;
    }

    static int white(double alpha) { return argb(WHITE, alpha); }

    static int multiplyAlpha(int argb, double multiplier) {
        return (int) Math.round((argb >>> 24) * clamp01(multiplier)) << 24 | argb & 0xFFFFFF;
    }

    static int darken(int argb, double k) {
        return argb & 0xFF000000 | (int) ((argb >> 16 & 255) * k) << 16 | (int) ((argb >> 8 & 255) * k) << 8 | (int) ((argb & 255) * k);
    }

    public static int mixRgb(int from, int to, double progress) {
        progress = clamp01(progress);
        int mixed = 0;
        for (int bits = 16; bits >= 0; bits -= 8) {
            mixed |= (int) Math.round((from >> bits & 255) * (1 - progress) + (to >> bits & 255) * progress) << bits;
        }
        return mixed;
    }

    // Quarters look more like Minecraft than a smooth fade
    public static double toQuarters(double x) { return Math.ceil(clamp01(x) * 4 - 1e-9) / 4; }

    static double fadeInOut(double time, double start, double end, double fadeIn, double fadeOut) {
        if (time < start || time > end) return 0;
        double shownIn = fadeIn <= 0 ? 1 : (time - start) / fadeIn;
        double leftToFade = fadeOut <= 0 ? 1 : (end - time) / fadeOut;
        return toQuarters(Math.min(shownIn, leftToFade));
    }

    static double getFlashStrength(double since, double in, double out) {
        if (since < in) return since / in;
        return 1 - (since - in) / out;
    }

    // How far through its life something is, from 0 to 1. It's -1 before it starts and after it's over
    static double getLifeProgress(double t, double born, double life) {
        double progress = (t - born) / life;
        if (progress < 0 || progress >= 1) return -1;
        return progress;
    }

    static double fraction(double x) { return x - Math.floor(x); }

    static int getLoopFrame(double t, double fps, int frameCount) {
        return Math.floorMod((int) Math.floor(t * fps), frameCount);
    }

    public static double clamp01(double x) { return Math.max(0, Math.min(1, x)); }

    public static double smooth(double x) {
        x = clamp01(x);
        return x * x * (3 - 2 * x);
    }

    static double smootherStep(double x) {
        x = clamp01(x);
        return x * x * x * (x * (6 * x - 15) + 10);
    }

    public static double easeOut(double x) { return 1 - easeIn(1 - clamp01(x)); }

    static double easeIn(double x) {
        x = clamp01(x);
        return x * x * x;
    }

    public static double lerp(double from, double to, double progress) {
        return from + (to - from) * progress;
    }

    static double[] lerp(double[] from, double[] to, double progress) {
        return add(from, mul(sub(to, from), progress));
    }

    static double interpolateKeys(double[][] keys, double progress) {
        if (progress <= keys[0][0]) return keys[0][1];
        for (int i = 1; i < keys.length; i++) {
            if (progress <= keys[i][0]) {
                return lerp(keys[i - 1][1], keys[i][1], (progress - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]));
            }
        }
        return keys[keys.length - 1][1];
    }

    // The same numbers always give the same result or things would jump around between frames
    public static double hash(long a, long b) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    public static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    public static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    public static double[] mul(double[] a, double k) { return new double[]{a[0] * k, a[1] * k, a[2] * k}; }
    public static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    public static double lengthOf(double[] a) { return Math.sqrt(dot(a, a)); }
    static double[] up(double h) { return new double[]{0, h, 0}; }

    static double[] pointAround(double[] middle, double angle, double radius, double y) {
        return new double[]{middle[0] + Math.cos(angle) * radius, y, middle[2] + Math.sin(angle) * radius};
    }

    static double[] getDirection(double yaw, double pitch) {
        return new double[]{Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch)};
    }

    public static double[] normalise(double[] a) {
        double length = lengthOf(a);
        if (length < 1e-9) return new double[]{0, 0, 1};
        return mul(a, 1 / length);
    }

    public static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] getCurvePoint(double[] from, double[] bend, double[] to, double progress) {
        double remaining = 1 - progress;
        return add(add(mul(from, remaining * remaining), mul(bend, 2 * remaining * progress)), mul(to, progress * progress));
    }

    static double[][] getTurnedAxes(double[] across, double[] upwards, double halfSize, double angle) {
        double cos = Math.cos(angle), sin = Math.sin(angle);
        return new double[][]{add(mul(across, cos * halfSize), mul(upwards, sin * halfSize)),
                add(mul(across, -sin * halfSize), mul(upwards, cos * halfSize))};
    }

    static double[][] getTiltedAxes(double yaw, double pitch) {
        double cos = Math.cos(pitch), sin = Math.sin(pitch);
        double[] ahead = {-Math.sin(yaw), 0, Math.cos(yaw)};
        return new double[][]{{Math.cos(yaw), 0, Math.sin(yaw)}, add(up(cos), mul(ahead, sin)), add(mul(ahead, cos), up(-sin))};
    }
}
