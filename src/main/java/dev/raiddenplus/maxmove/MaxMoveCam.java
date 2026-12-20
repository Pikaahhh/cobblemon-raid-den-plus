package dev.raiddenplus.maxmove;

import dev.raiddenplus.compat.RaidCamFrame;

import java.util.List;

/**
 * A Max Move's camera, cut shot by shot like Sword's. Each shot is anchored on the user or a target and eases from one {@link Pose}
 * to another. A pose's yaw is in degrees from the line between user and target, 0 on the side facing the other one. Its distance
 * and heights are in the anchor's size (ku or kt).
 * <p>A target's shot never stands further back than the middle towards the user, where the user would block it. The look-at point
 * moves towards the other Pokémon by at most TOWARD_MOST anchor sizes, so a small user still shows in a shot of a giant far away.
 * <p>The camera stays at least {@link #room} away from every Pokémon's box ({@link #clear}), and a giant that nearly fits the shot
 * is kept whole in it ({@link #fitGiant}). MaxMovesClient also keeps it out of blocks.
 */
public final class MaxMoveCam {
    public static final int USER = 0, TARGET = 1;
    /** The room kept round every Pokémon's box, in blocks: CLEAR plus ROOM_SIZE of its height or width, since wings, tails and heads
     *  stick out past the box, by several blocks on a giant. */
    public static final double CLEAR = 1.0, ROOM_SIZE = 0.15;
    /** The furthest the look-at point moves towards the other Pokémon, in anchor sizes. */
    public static final double TOWARD_MOST = 4;
    /** The lowest the camera may go above the lowest feet when it is moved, in blocks. */
    static final double FLOOR = 0.25;

    /** toward is the share of the way from the anchor to the other Pokémon the look-at point moves (0 is the anchor itself). */
    public record Pose(double yaw, double dist, double height, double look, double fov, double toward) {
    }

    /** A shot from t0 to t1 seconds, anchored on USER or TARGET, easing from one pose to the other. */
    public record Shot(double t0, double t1, int anchor, Pose from, Pose to) {
    }

    /** The camera this frame: position, look-at point and field of view. */
    public record View(double[] eye, double[] look, double fov) {
    }

    private MaxMoveCam() {
    }

    public static Shot shot(double t0, double t1, int anchor, Pose from, Pose to) {
        return new Shot(t0, t1, anchor, from, to);
    }

    public static Pose pose(double yaw, double dist, double height, double look, double fov) {
        return new Pose(yaw, dist, height, look, fov, 0);
    }

    public static Pose pose(double yaw, double dist, double height, double look, double fov, double toward) {
        return new Pose(yaw, dist, height, look, fov, toward);
    }

    /** The shot for the ending every move finishes on (MaxMoveKit.ending), from t0 to t1: back from the target and above it. */
    public static Shot ending(double t0, double t1) {
        return new Shot(t0, t1, TARGET, pose(14, 4.6, 1.75, 0.35, 64), pose(6, 5.4, 2.15, 0.2, 64));
    }

    /** The shot playing at t (the last one that has started), or null before the first. */
    public static Shot at(Shot[] shots, double t) {
        Shot on = null;
        for (Shot s : shots) if (t >= s.t0) on = s;
        return on;
    }

    /** The camera at t, after {@link #fitGiant} and {@link #clear}. */
    public static View view(Shot[] shots, MaxMoveFx.Scene s, double t) {
        View v = raw(shots, s, t);
        return v == null ? null : clear(fitGiant(shots, s, t, v), s);
    }

    /**
     * An anchor at least GIANT blocks tall is kept whole. The camera moves back at most FIT_MOST times its distance, and a shot
     * showing less than FIT_FROM of the giant's height is a close-up and left alone.
     */
    public static final double GIANT = 4, FIT_MOST = 1.8, FIT_FROM = 0.7;
    /** The screen's aspect ratio, set by MaxMovesClient each frame. */
    public static double aspect = 16.0 / 9.0;

    /**
     * Pulls the camera straight back until the giant it is anchored on is whole in the picture. Returns the same view when the
     * anchor is under GIANT or already whole, when the shot is a close-up, or when FIT_MOST isn't far enough.
     */
    public static View fitGiant(Shot[] shots, MaxMoveFx.Scene s, double t, View v) {
        Shot shot = at(shots, t);
        if (shot == null || v == null) return v;
        MaxMoveFx.Body b = shot.anchor == USER ? s.user : s.target();
        if (b.h() < GIANT) return v;
        RaidCamFrame.Body body = new RaidCamFrame.Body(new RaidCamFrame.V(b.x(), b.y(), b.z()), b.h(), b.half() * 2);
        List<RaidCamFrame.Body> of = List.of(body);
        RaidCamFrame.V look = new RaidCamFrame.V(v.look()[0], v.look()[1], v.look()[2]), eye = new RaidCamFrame.V(v.eye()[0], v.eye()[1], v.eye()[2]);
        if (RaidCamFrame.fits(eye, look, v.fov(), of, aspect) || seen(eye, look, v.fov(), body) < FIT_FROM) return v;
        double floor = Double.MAX_VALUE;
        for (MaxMoveFx.Body o : bodies(s)) floor = Math.min(floor, o.y());
        floor += FLOOR;
        RaidCamFrame.V out = eye.sub(look);
        for (double k = 1.04; k <= FIT_MOST + 1e-9; k *= 1.04) {
            RaidCamFrame.V at = look.add(out.scale(k));
            if (at.y() < floor) at = at.withY(floor);
            if (RaidCamFrame.fits(at, look, v.fov(), of, aspect)) return new View(new double[]{at.x(), at.y(), at.z()}, v.look(), v.fov());
        }
        return v;
    }

    /** The share of a body's height in the picture, sampled up its middle. */
    private static double seen(RaidCamFrame.V eye, RaidCamFrame.V look, double fov, RaidCamFrame.Body b) {
        int in = 0;
        for (int i = 0; i <= 20; i++) {
            double[] p = RaidCamFrame.onScreen(eye, look, fov, aspect, b.at(i / 20.0));
            if (p[0] >= 0 && p[0] <= 1 && p[1] >= 0 && p[1] <= 1) in++;
        }
        return in / 21.0;
    }

    /** The camera at t exactly as the shot places it, without keeping clear of anything. */
    public static View raw(Shot[] shots, MaxMoveFx.Scene s, double t) {
        Shot shot = at(shots, t);
        if (shot == null) return null;
        double k = MaxMoveFx.smoother((t - shot.t0) / Math.max(1e-3, shot.t1 - shot.t0));
        Pose a = shot.from, b = shot.to;
        Pose p = new Pose(MaxMoveFx.lerp(a.yaw, b.yaw, k), MaxMoveFx.lerp(a.dist, b.dist, k), MaxMoveFx.lerp(a.height, b.height, k),
                MaxMoveFx.lerp(a.look, b.look, k), MaxMoveFx.lerp(a.fov, b.fov, k), MaxMoveFx.lerp(a.toward, b.toward, k));
        return place(shot.anchor, p, s);
    }

    /** A pose placed in the world. */
    public static View place(int anchor, Pose p, MaxMoveFx.Scene s) {
        MaxMoveFx.Body b = anchor == USER ? s.user : s.target();
        double k = anchor == USER ? s.ku() : s.kt(b);
        // the axis towards the other Pokémon: the user's forward, or from the target back to the user
        double[] axis = anchor == USER ? s.fwd : new double[]{-s.fwd[0], 0, -s.fwd[2]};
        // positive yaw turns from the axis towards the user's right (s.side), for either anchor
        double yaw = Math.toRadians(p.yaw);
        if (anchor == TARGET && s.dist > 0) {
            // never further back than the middle towards the user, or a giant user would block the shot; swing out to the side instead
            double limit = Math.max(0.3 * s.dist, 0.6 * s.dist - s.user.w() / 2), reach = p.dist * k;
            if (reach * Math.cos(yaw) > limit) yaw = Math.copySign(Math.acos(Math.min(1, limit / reach)), p.yaw == 0 ? 1 : p.yaw);
        }
        double c = Math.cos(yaw), sn = Math.sin(yaw);
        double[] dir = {axis[0] * c + s.side[0] * sn, 0, axis[2] * c + s.side[2] * sn};
        // stand back by however far the drawn model reaches past its box, since effects at its front are drawn that much further out
        // (MaxMoveFx.Scene.atFront)
        double dist = p.dist * k + (b.half() - b.w() * 0.5);
        double[] eye = {b.x() + dir[0] * dist, b.y() + p.height * k, b.z() + dir[2] * dist};
        double shift = Math.min(s.dist, TOWARD_MOST * k) * p.toward;
        double[] look = {b.x() + axis[0] * shift, b.y() + p.look * k, b.z() + axis[2] * shift};
        return new View(eye, look, p.fov);
    }

    /** The room kept round a Pokémon's box, in blocks. */
    public static double room(MaxMoveFx.Body b) {
        return CLEAR + ROOM_SIZE * Math.max(b.h(), b.w());
    }

    /** Every Pokémon in the scene: the user, its targets and the others nearby. */
    public static MaxMoveFx.Body[] bodies(MaxMoveFx.Scene s) {
        MaxMoveFx.Body[] all = new MaxMoveFx.Body[1 + s.targets.length + s.others.length];
        all[0] = s.user;
        System.arraycopy(s.targets, 0, all, 1, s.targets.length);
        System.arraycopy(s.others, 0, all, 1 + s.targets.length, s.others.length);
        return all;
    }

    /** The first Pokémon whose room contains the point, or null. */
    public static MaxMoveFx.Body inside(double[] at, MaxMoveFx.Scene s) {
        for (MaxMoveFx.Body b : bodies(s)) {
            double m = room(b), hw = b.half() + m;
            if (Math.abs(at[0] - b.x()) < hw && Math.abs(at[2] - b.z()) < hw && at[1] > b.y() - m && at[1] < b.y() + b.h() + m) return b;
        }
        return null;
    }

    /** The view with its camera moved out of every Pokémon's room ({@link #clearEye}), or the same view if it already is. */
    public static View clear(View v, MaxMoveFx.Scene s) {
        double[] eye = clearEye(v.eye(), v.look(), s, true);
        return eye == v.eye() ? v : new View(eye, v.look(), v.fov());
    }

    /**
     * Moves the camera along its own line (from the look-at point out through the camera) until it is out of every Pokémon's room:
     * <ul>
     * <li>back, further out along the line, keeping the same centre of view and taking in more: when the look-at point is inside
     *     that room too, or when going back is not much longer than going in;</li>
     * <li>in, towards the look-at point, when the camera has only just entered the room of a Pokémon it isn't looking at (going in
     *     is less than IN_SHORTER of going back) and that leaves it at least IN_LEAST of its distance out. Without this, a giant boss
     *     behind a front-on shot of the user would push the camera right through to the boss's far side.</li>
     * </ul>
     * When moved back, the camera is kept FLOOR above the lowest feet so an upward shot doesn't go underground. With back false it
     * only moves in, for a camera the client has already pulled in short of a block. Returns the same array when already clear.
     */
    public static double[] clearEye(double[] eye, double[] look, MaxMoveFx.Scene s, boolean back) {
        if (inside(eye, s) == null) return eye;
        double floor = Double.MAX_VALUE;
        for (MaxMoveFx.Body b : bodies(s)) floor = Math.min(floor, b.y());
        floor += FLOOR;
        double[] at = eye;
        for (int pass = 0; pass < 4; pass++) {
            double[] d = MaxMoveFx.sub(at, look);
            double len = MaxMoveFx.len(d);
            if (len < 1e-6) return eye;
            d = MaxMoveFx.mul(d, 1 / len);
            // the stretch of the line round the camera that is inside any room, joining overlapping rooms
            double a = len, z = len;
            boolean grew = true;
            while (grew) {
                grew = false;
                for (MaxMoveFx.Body b : bodies(s)) {
                    double[] span = span(b, look, d);
                    if (span == null || span[0] >= z || span[1] <= a) continue;
                    if (span[0] < a - 1e-9 || span[1] > z + 1e-9) {
                        a = Math.min(a, span[0]);
                        z = Math.max(z, span[1]);
                        grew = true;
                    }
                }
            }
            if (a >= len && z <= len) return at;
            double to;
            boolean canIn = a > Math.max(IN_LEAST_BLOCKS, IN_LEAST * len);
            if (canIn && (!back || len - a < IN_SHORTER * (z - len))) to = a - 0.02;
            else if (back) to = z + 0.02;
            else return a > 0.3 ? MaxMoveFx.add(look, MaxMoveFx.mul(d, a - 0.02)) : at;
            double[] next = MaxMoveFx.add(look, MaxMoveFx.mul(d, to));
            if (next[1] < floor) next[1] = floor;
            if (inside(next, s) == null) return next;
            at = next;
        }
        return at;
    }

    /** The camera only moves in when that leaves it at least IN_LEAST of its distance and IN_LEAST_BLOCKS blocks out, and the move is
     *  less than IN_SHORTER of the way back. */
    static final double IN_LEAST = 0.35, IN_LEAST_BLOCKS = 1.0, IN_SHORTER = 0.6;

    /** The range of u where the line look + u d is inside a Pokémon's room, as {from, to}, or null if it misses. */
    static double[] span(MaxMoveFx.Body b, double[] look, double[] d) {
        double m = room(b), hw = b.half() + m;
        double[] lo = {b.x() - hw, b.y() - m, b.z() - hw}, hi = {b.x() + hw, b.y() + b.h() + m, b.z() + hw};
        double from = -1e9, to = 1e9;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-9) {
                if (look[i] <= lo[i] || look[i] >= hi[i]) return null;
                continue;
            }
            double u0 = (lo[i] - look[i]) / d[i], u1 = (hi[i] - look[i]) / d[i];
            from = Math.max(from, Math.min(u0, u1));
            to = Math.min(to, Math.max(u0, u1));
        }
        return from < to ? new double[]{from, to} : null;
    }
}
