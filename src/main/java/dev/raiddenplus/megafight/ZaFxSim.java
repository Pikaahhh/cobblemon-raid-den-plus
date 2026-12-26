package dev.raiddenplus.megafight;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Works out one of the fight's particle effects at a point in time. */
final class ZaFxSim {
    static final double FPS = 30;
    static final int MAX_EVENTS = 120;
    static final int MAX_PARTICLES = 200;
    static final int MAX_MESH_PARTICLES = 6;
    static final double NEAR_EYE = 1.5;
    static final double NEAR_FADE = 1.0;
    static final double NEAR_REACH = 0.6;
    static final double NEAR_FADE_ADD = 3.0;
    static final double GLOW_MOST = 0.25;
    static final float MIN_ALPHA = 0.02f;

    static final double TEXEL = 1.0 / 16;
    static final double SPLIT_OVER = 1.4;
    static final double MIN_PIECE = 2 * TEXEL;
    static final double STREAK_ASPECT = 3;
    static final double CHUNK = 0.42;
    static final double CHUNK_FILL = 0.9;
    static final double CHUNK_JITTER = 0.18;
    static final double COVER = 0.3;
    static final double FULL_COVER = 0.7;
    static final int CHUNKS_MOST = 40;
    static final int MESH_CHUNKS_MOST = 120;
    static final int CHUNKS_PER_PARTICLE = 160;
    static final double MESH_CHUNK_OVER = 4;
    static final double MIN_DENSITY = 10;
    static final double MESH_ADD_CHUNK_OVER = 2.5;
    static final double MESH_CHUNK = 0.25;
    static final double ADD_MOST = 0.75;
    static final double GLOW_SHRINK = 0.4;
    static final double GLOW_CORE = 0.75;
    static final float CHUNK_TINT_KEEP = 0.7f;
    static final float ADD_FLOOR = 0.8f;
    static final float HARD_ALPHA = 0.5f;
    static final float SOFT_ALPHA = 0.18f;
    static final String CHUNK_TEX = "rdp_chunk";
    static final String ORB_TEX = "rdp_orb";
    static final double ORB_FILL = 0.9;
    static final double ORB_MOST = 1.0;
    static final int CHUNK_FRAMES = 4;

    record Anchor(double[] origin, double[] left, double[] up, double[] fwd, double scale) {
        double[] world(double[] local) {
            return new double[]{origin[0] + scale * (left[0] * local[0] + up[0] * local[1] + fwd[0] * local[2]),
                    origin[1] + scale * (left[1] * local[0] + up[1] * local[1] + fwd[1] * local[2]),
                    origin[2] + scale * (left[2] * local[0] + up[2] * local[1] + fwd[2] * local[2])};
        }

        double[] dir(double[] local) {
            return new double[]{scale * (left[0] * local[0] + up[0] * local[1] + fwd[0] * local[2]),
                    scale * (left[1] * local[0] + up[1] * local[1] + fwd[1] * local[2]),
                    scale * (left[2] * local[0] + up[2] * local[1] + fwd[2] * local[2])};
        }
    }

    interface Track {
        Anchor at(double seconds);

        default boolean follows() {
            return false;
        }

        default boolean carries() {
            return false;
        }
    }

    interface Out {
        void quad(String tex, boolean add, double[] p, float[] uv, int argb);
    }

    record Eye(double[] pos, double[] right, double[] up) {
    }

    private ZaFxSim() {
    }

    static double length(ZaFxData.Set set, double stop) {
        double most = 0;
        for (ZaFxData.Emitter e : set.emitters()) {
            double end = e.em()[0] != 0 ? e.em()[1] + e.em()[2] : (stop >= 0 ? stop * FPS : 10 * FPS);
            if (stop >= 0) end = Math.min(end, stop * FPS);
            most = Math.max(most, end + e.life() + e.lifeRand());
        }
        return most / FPS;
    }

    static void play(ZaFxData.Set set, Track track, double t, double stop, long seed, double[] rot, float fade, Eye eye, Out out) {
        double frame = t * FPS;
        double stopFrame = stop >= 0 ? stop * FPS : Double.MAX_VALUE;
        int index = 0;
        for (ZaFxData.Emitter e : set.emitters()) {
            emitter(e, index++, track, frame, stopFrame, seed, rot, fade, eye, out);
        }
    }

    private static void emitter(ZaFxData.Emitter e, int index, Track track, double frame, double stopFrame, long seed, double[] phaseRot,
            float fade, Eye eye, Out out) {
        float[] em = e.em();
        boolean once = em[0] != 0;
        double start = em[1];
        double end = once ? start + Math.max(1, em[2]) : Double.MAX_VALUE;
        end = Math.min(end, stopFrame);
        int step = Math.max(1, Math.round(em[4]));
        double rate = Math.max(0, em[3]);
        int drawn = 0;
        int most = e.prim() != null ? MAX_MESH_PARTICLES : MAX_PARTICLES;
        long es = seed * 31 + index * 0x9E3779B9L;
        int maxLife = e.life() + e.lifeRand();
        int firstK = (int) Math.max(0, Math.floor((frame - maxLife - start) / step) - 1);
        for (int k = firstK; k < MAX_EVENTS + firstK && drawn < most; k++) {
            double born = start + (double) k * step + (em[5] > 0 ? Math.floor(hash(es, k, 7) * em[5]) : 0);
            if (born >= end || born > frame) break;
            int count = (int) Math.floor(rate) + (hash(es, k, 3) < rate - Math.floor(rate) ? 1 : 0);
            for (int j = 0; j < count && drawn < most; j++) {
                long ps = es * 1_000_003L + k * 977L + j;
                int life = e.life() + (e.lifeRand() > 0 ? (int) Math.floor(hash(ps, 1, 0) * (e.lifeRand() + 1)) : 0);
                double age = frame - born;
                if (age < 0 || age >= life) continue;
                Anchor a = track.at(track.follows() || (once && track.carries()) ? frame / FPS : born / FPS);
                if (particle(e, ps, j, count, age, age / life, a, phaseRot, fade, eye, out)) drawn++;
            }
        }
    }

    private static boolean particle(ZaFxData.Emitter e, long ps, int j, int count, double age, double u, Anchor a, double[] phaseRot,
            float fade, Eye eye, Out out) {
        float alpha = key1(e.alp(), u) * fade;
        if (alpha < MIN_ALPHA) return false;
        double[] p0 = volume(e.sh(), ps, j, count);
        for (int i = 0; i < 3; i++) {
            p0[i] += e.tr()[i] + e.trr()[i] * (2 * hash(ps, 20 + i, 0) - 1);
        }
        float[] v = e.v();
        double[] out0 = norm(p0);
        if (len(p0) < 1e-6) out0 = randomDir(ps, 30);
        double[] dir = norm(new double[]{v[2], v[3], v[4]});
        if (v[5] > 0) dir = spread(dir, Math.toRadians(v[5]), ps);
        double rand = 1 - Math.max(0, Math.min(1, v[6])) * hash(ps, 33, 0);
        double[] vel = {(out0[0] * v[0] + dir[0] * v[1]) * rand, (out0[1] * v[0] + dir[1] * v[1]) * rand,
                (out0[2] * v[0] + dir[2] * v[1]) * rand};
        double air = e.air();
        double travel = air >= 0.999 ? age : (1 - Math.pow(air, age)) / (1 - air);
        double[] pos = new double[3];
        double[] velNow = new double[3];
        double slow = air >= 0.999 ? 1 : Math.pow(air, age);
        for (int i = 0; i < 3; i++) {
            pos[i] = p0[i] + vel[i] * travel + 0.5 * e.grav()[i] * age * age;
            velNow[i] = vel[i] * slow + e.grav()[i] * age;
        }
        double[] er = {e.er()[0], e.er()[1], e.er()[2]};
        pos = rotate(rotate(pos, er), phaseRot);
        velNow = rotate(rotate(velNow, er), phaseRot);
        double[] centre = a.world(pos);
        float[] sc = e.sc();
        double shrink = 1 - e.scr()[0] * hash(ps, 40, 0);
        float[] sk = e.sca().length > 0 ? key3(e.sca(), u) : new float[]{1, 1, 1};
        double sx = sc[0] * shrink * sk[0];
        double sy = sc[1] * shrink * sk[1];
        double sz = sc[2] * shrink * sk[2];
        if (Math.abs(sx) + Math.abs(sy) + Math.abs(sz) < 1e-4) return false;
        double reach = a.scale() * Math.max(Math.abs(sx), Math.max(Math.abs(sy), Math.abs(sz))) * NEAR_REACH;
        double edge = len(sub(centre, eye.pos())) - reach;
        double near = Math.max(0, Math.min(1, (edge - NEAR_EYE) / (e.add() ? NEAR_FADE_ADD : NEAR_FADE)));
        if (alpha * near < MIN_ALPHA) return false;
        float[] r = e.rot();
        double[] prot = new double[3];
        for (int i = 0; i < 3; i++) {
            prot[i] = r[i] + r[3 + i] * (2 * hash(ps, 50 + i, 0) - 1) + (r[6 + i] + r[9 + i] * (2 * hash(ps, 60 + i, 0) - 1)) * age;
        }
        Look look = new Look(e, ps, colour(e.col(), ps, u), alpha, (float) near, eye, out);
        float[] uv = uvRect(e, ps, age, u);
        if (e.prim() != null) {
            ZaFxData.Prim m = ZaFxData.prim(e.prim());
            if (m == null) return false;
            mesh(look, m, centre, meshAxes(e.billboard(), a, centre, velNow, prot, er, phaseRot, eye), new double[]{sx, sy, sz}, uv);
            return true;
        }
        double k = a.scale();
        switch (e.billboard()) {
            case 2 -> {
                double dx = eye.pos()[0] - centre[0];
                double dz = eye.pos()[2] - centre[2];
                double n = Math.hypot(dx, dz);
                double[] across = n < 1e-6 ? eye.right() : new double[]{dz / n, 0, -dx / n};
                look.piece(centre, mul(across, k * sx / 2), mul(a.up(), k * sy / 2), uv, true);
            }
            case 3, 4 -> {
                double[] ax = rotate(rotate(rotate(new double[]{sx / 2, 0, 0}, prot), er), phaseRot);
                double[] bx = rotate(
                        rotate(rotate(e.billboard() == 3 ? new double[]{0, sy / 2, 0} : new double[]{0, 0, (sz != 0 ? sz : sy) / 2}, prot),
                                er),
                        phaseRot);
                look.piece(centre, a.dir(ax), a.dir(bx), uv);
            }
            case 5, 6 -> {
                double[] d = a.dir(velNow);
                double dl = len(d);
                if (dl < 1e-6) d = a.dir(new double[]{0, 1, 0});
                d = norm(d);
                double[] across = cross(d, sub(eye.pos(), centre));
                double n = len(across);
                across = n < 1e-6 ? eye.right() : mul(across, 1 / n);
                look.piece(centre, mul(across, k * sx / 2), mul(d, k * sy / 2), uv);
            }
            case 0, 1 -> {
                double ang = prot[2];
                double cs = Math.cos(ang);
                double sn = Math.sin(ang);
                double most = GLOW_MOST * len(sub(centre, eye.pos()));
                double hx = Math.min(k * Math.abs(sx) / 2, most);
                double hy = Math.min(k * Math.abs(sy) / 2, most);
                double[] ax = add(mul(eye.right(), cs * hx), mul(eye.up(), sn * hx));
                double[] bx = add(mul(eye.right(), -sn * hy), mul(eye.up(), cs * hy));
                look.piece(centre, ax, bx, uv, true);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static float[] uvRect(ZaFxData.Emitter e, long ps, double age, double u) {
        int frames = e.divU() * e.divV();
        if (frames > 1) {
            int f;
            int[] t = e.frames();
            if (t.length > 0) {
                f = switch (e.frameMode()) {
                    case 1 -> t[Math.min(t.length - 1, (int) Math.floor(u * t.length))];
                    case 2 -> t[Math.min(t.length - 1, (int) Math.floor(age / e.frameRate()))];
                    case 4 -> t[(int) ((Math.floor(hash(ps, 71, 0) * t.length) + Math.floor(age / e.frameRate())) % t.length)];
                    default -> t[(int) (Math.floor(age / e.frameRate()) % t.length)];
                };
            } else if (e.randomFrame()) {
                f = (int) Math.floor(hash(ps, 70, 0) * frames);
            } else {
                f = 0;
            }
            f = Math.floorMod(f, frames);
            float cu = f % e.divU();
            float cv = f / e.divU();
            return new float[]{cu / e.divU(), cv / e.divV(), (cu + 1) / e.divU(), (cv + 1) / e.divV()};
        }
        float[] s = e.uv();
        float u0 = (float) (s[2] + s[0] * age);
        float v0 = (float) (s[3] + s[1] * age);
        return new float[]{u0, v0, u0 + s[4], v0 + s[5]};
    }

    record Texels(int w, int h, int[] argb) {
        float[] sample(double u0, double v0, double u1, double v1) {
            int x0 = (int) Math.floor(Math.min(u0, u1) * w);
            int x1 = (int) Math.ceil(Math.max(u0, u1) * w) - 1;
            int y0 = (int) Math.floor(Math.min(v0, v1) * h);
            int y1 = (int) Math.ceil(Math.max(v0, v1) * h) - 1;
            if (x1 < x0) x0 = x1 = (int) Math.floor((u0 + u1) / 2 * w);
            if (y1 < y0) y0 = y1 = (int) Math.floor((v0 + v1) / 2 * h);
            double a = 0;
            double r = 0;
            double g = 0;
            double b = 0;
            int n = 0;
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    int c = argb[Math.floorMod(y, h) * w + Math.floorMod(x, w)];
                    double al = (c >>> 24) / 255.0;
                    a += al;
                    r += al * (c >> 16 & 255);
                    g += al * (c >> 8 & 255);
                    b += al * (c & 255);
                    n++;
                }
            }
            if (a <= 0) return new float[]{0, 1, 1, 1};
            return new float[]{(float) (a / n), (float) (r / a / 255), (float) (g / a / 255), (float) (b / a / 255)};
        }
    }

    static volatile Function<String, Texels> TEXELS = name -> null;
    private static final Map<String, Optional<Texels>> TEXEL_CACHE = new ConcurrentHashMap<>();

    static Texels texels(String name) {
        return TEXEL_CACHE.computeIfAbsent(name, n -> {
            try {
                return Optional.ofNullable(TEXELS.apply(n));
            } catch (RuntimeException ex) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    static void clearTexels() {
        TEXEL_CACHE.clear();
    }

    static float hardAlpha(float a) {
        return a >= HARD_ALPHA ? 1f : a >= SOFT_ALPHA ? 0.5f : 0f;
    }

    static float quarterAlpha(float a) {
        return (float) Math.ceil(Math.max(0, Math.min(1, a)) * 4 - 1e-6) / 4f;
    }

    static double chunkSize(float a) {
        return a >= 0.7f ? 1 : a >= 0.4f ? 0.75 : a >= SOFT_ALPHA ? 0.5 : 0;
    }

    static float[] lift(float[] c) {
        float most = Math.max(c[0], Math.max(c[1], c[2]));
        if (most >= ADD_FLOOR) return c;
        if (most < 1e-3f) return new float[]{ADD_FLOOR, ADD_FLOOR, ADD_FLOOR};
        float k = ADD_FLOOR / most;
        return new float[]{c[0] * k, c[1] * k, c[2] * k};
    }

    static double snap(double size) {
        double step = size < 1 ? TEXEL : 2 * TEXEL;
        return Math.max(TEXEL, Math.round(size / step) * step);
    }

    static final class Look {
        final ZaFxData.Emitter e;
        final long ps;
        final float[] rgb;
        final float alpha, near;
        final Eye eye;
        final Out out;
        int chunks;

        Look(ZaFxData.Emitter e, long ps, float[] rgb, float alpha, float near, Eye eye, Out out) {
            this.e = e;
            this.ps = ps;
            this.rgb = rgb;
            this.alpha = alpha;
            this.near = near;
            this.eye = eye;
            this.out = out;
        }

        void piece(double[] at, double[] a, double[] b, float[] uv) {
            piece(at, a, b, uv, false);
        }

        void piece(double[] at, double[] a, double[] b, float[] uv, boolean faceCam) {
            double la = 2 * len(a);
            double lb = 2 * len(b);
            double size = Math.max(la, lb);
            if (size < 1e-5) return;
            Texels tx = texels(e.tex());
            double spanU = Math.abs(uv[2] - uv[0]);
            double spanV = Math.abs(uv[3] - uv[1]);
            boolean tiled = spanU > 1.01 || spanV > 1.01;
            double k = 1;
            if (size < MIN_PIECE) k = MIN_PIECE / size;
            if (k != 1) {
                a = mul(a, k);
                b = mul(b, k);
                la *= k;
                lb *= k;
                size *= k;
            }
            if (size > SPLIT_OVER && e.add() && !tiled && e.divU() * e.divV() == 1 && faceCam) {
                double g = Math.min(GLOW_CORE, size * GLOW_SHRINK) / size;
                a = mul(a, g);
                b = mul(b, g);
                la *= g;
                lb *= g;
                size *= g;
            }
            boolean streak = Math.max(la, lb) >= STREAK_ASPECT * Math.max(1e-6, Math.min(la, lb));
            if (size <= SPLIT_OVER || tx == null || tiled || streak) {
                double na = snap(la) / Math.max(1e-6, la);
                double nb = snap(lb) / Math.max(1e-6, lb);
                single(at, mul(a, na), mul(b, nb), uv, size);
                return;
            }
            mosaic(tx, at, a, b, la, lb, uv);
        }

        private void single(double[] at, double[] a, double[] b, float[] uv, double size) {
            boolean add = e.add() && size <= ADD_MOST;
            float al = add ? quarterAlpha(alpha * Math.min(1.5f, e.glow())) : hardAlpha(alpha);
            al *= near;
            if (al < MIN_ALPHA) return;
            float[] c = e.add() && !add ? lift(rgb) : rgb;
            double[] p = corners(at, a, b);
            out.quad(e.tex(), add, p, new float[]{uv[0], uv[3], uv[2], uv[3], uv[2], uv[1], uv[0], uv[1]}, argb(c, al));
        }

        private void mosaic(Texels tx, double[] at, double[] a, double[] b, double la, double lb, float[] uv) {
            double grow = chunkSize(alpha);
            if (grow <= 0 || near < MIN_ALPHA) return;
            int na = Math.max(1, (int) Math.round(la / CHUNK));
            int nb = Math.max(1, (int) Math.round(lb / CHUNK));
            if (na * nb > CHUNKS_MOST) {
                double f = Math.sqrt(CHUNKS_MOST / (double) (na * nb));
                na = Math.max(1, (int) Math.floor(na * f));
                nb = Math.max(1, (int) Math.floor(nb * f));
            }
            double cell = Math.min(la / na, lb / nb);
            double[] ua = norm(a);
            double[] ub = norm(b);
            for (int i = 0; i < na; i++) {
                for (int j = 0; j < nb; j++) {
                    double s0 = i / (double) na;
                    double s1 = (i + 1) / (double) na;
                    double t0 = j / (double) nb;
                    double t1 = (j + 1) / (double) nb;
                    float[] smp = tx.sample(uv[0] + (uv[2] - uv[0]) * s0, uv[3] + (uv[1] - uv[3]) * t0, uv[0] + (uv[2] - uv[0]) * s1,
                            uv[3] + (uv[1] - uv[3]) * t1);
                    if (smp[0] < COVER) continue;
                    long cs = ps * 131 + i * 977L + j;
                    double jit = cell * CHUNK_JITTER;
                    double s = (s0 + s1) - 1;
                    double t = (t0 + t1) - 1;
                    double[] c = add(at, add(mul(a, s), mul(b, t)));
                    c = add(c, add(mul(ua, jit * (2 * hash(cs, 1, 0) - 1)), mul(ub, jit * (2 * hash(cs, 2, 0) - 1))));
                    double half = snap(cell * CHUNK_FILL * grow * (smp[0] >= FULL_COVER ? 1 : 0.75)) / 2;
                    chunk(c, mul(ua, half), mul(ub, half), new float[]{smp[1], smp[2], smp[3]}, cs);
                }
            }
        }

        void chunk(double[] at, double[] a, double[] b, float[] tint, long cs) {
            if (chunks >= CHUNKS_PER_PARTICLE) return;
            chunks++;
            float[] base = e.add() ? lift(rgb) : rgb;
            float most = Math.max(1e-3f, Math.max(tint[0], Math.max(tint[1], tint[2])));
            float keep = CHUNK_TINT_KEEP + (1 - CHUNK_TINT_KEEP) * most;
            float[] c = {base[0] * tint[0] / most * keep, base[1] * tint[1] / most * keep, base[2] * tint[2] / most * keep};
            int f = (int) Math.floor(hash(cs, 3, 0) * CHUNK_FRAMES);
            int turn = (int) Math.floor(hash(cs, 4, 0) * 4);
            for (int q = 0; q < turn; q++) {
                double[] na = b;
                double[] nb = mul(a, -1);
                a = na;
                b = nb;
            }
            float u0 = f / (float) CHUNK_FRAMES;
            float u1 = (f + 1) / (float) CHUNK_FRAMES;
            out.quad(CHUNK_TEX, false, corners(at, a, b), new float[]{u0, 1, u1, 1, u1, 0, u0, 0}, argb(c, near));
        }
    }

    static double[] corners(double[] at, double[] a, double[] b) {
        return new double[]{at[0] - a[0] - b[0], at[1] - a[1] - b[1], at[2] - a[2] - b[2], at[0] + a[0] - b[0], at[1] + a[1] - b[1],
                at[2] + a[2] - b[2], at[0] + a[0] + b[0], at[1] + a[1] + b[1], at[2] + a[2] + b[2], at[0] - a[0] + b[0],
                at[1] - a[1] + b[1], at[2] - a[2] + b[2]};
    }

    private static double[][] meshAxes(int bb, Anchor a, double[] centre, double[] vel, double[] prot, double[] er, double[] phaseRot,
            Eye eye) {
        double k = a.scale();
        switch (bb) {
            case 3, 4 -> {
                double[] x = a.dir(rotate(rotate(rotate(new double[]{1, 0, 0}, prot), er), phaseRot));
                double[] y = a.dir(rotate(rotate(rotate(new double[]{0, 1, 0}, prot), er), phaseRot));
                double[] z = a.dir(rotate(rotate(rotate(new double[]{0, 0, 1}, prot), er), phaseRot));
                return bb == 3 ? new double[][]{x, y, z} : new double[][]{x, mul(z, -1), y};
            }
            case 5, 6 -> {
                double[] y = a.dir(vel);
                y = len(y) < 1e-9 ? a.up() : norm(y);
                double[] x = norm(cross(y, bb == 5 ? norm(sub(eye.pos(), centre)) : a.fwd()));
                if (len(x) < 1e-6) x = eye.right();
                double[] z = cross(x, y);
                return new double[][]{mul(x, k), mul(y, k), mul(z, k)};
            }
            default -> {
                double[] z = norm(sub(eye.pos(), centre));
                double[] x = norm(cross(new double[]{0, 1, 0}, z));
                if (len(x) < 1e-6) x = eye.right();
                double[] y = cross(z, x);
                double c = Math.cos(prot[2]);
                double sn = Math.sin(prot[2]);
                double[] x2 = add(mul(x, c), mul(y, sn));
                double[] y2 = add(mul(x, -sn), mul(y, c));
                return new double[][]{mul(x2, k), mul(y2, k), mul(z, k)};
            }
        }
    }

    private static void mesh(Look look, ZaFxData.Prim m, double[] centre, double[][] axes, double[] size, float[] rect) {
        ZaFxData.Emitter e = look.e;
        float[] pos = m.pos();
        float[] uvs = m.uv();
        int verts = pos.length / 3;
        double[][] w = new double[verts][];
        float[][] t = new float[verts][];
        boolean frames = e.divU() * e.divV() > 1;
        float du = rect[2] - rect[0];
        float dv = rect[3] - rect[1];
        double[] x = axes[0];
        double[] y = axes[1];
        double[] z = axes[2];
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int i = 0; i < verts; i++) {
            double vx = pos[i * 3] * size[0];
            double vy = pos[i * 3 + 1] * size[1];
            double vz = pos[i * 3 + 2] * size[2];
            w[i] = new double[]{centre[0] + x[0] * vx + y[0] * vy + z[0] * vz, centre[1] + x[1] * vx + y[1] * vy + z[1] * vz,
                    centre[2] + x[2] * vx + y[2] * vy + z[2] * vz};
            for (int k = 0; k < 3; k++) {
                lo[k] = Math.min(lo[k], w[i][k]);
                hi[k] = Math.max(hi[k], w[i][k]);
            }
            float u = uvs.length > i * 2 + 1 ? uvs[i * 2] : 0;
            float v = uvs.length > i * 2 + 1 ? 1 - uvs[i * 2 + 1] : 0;
            if (frames) {
                u = rect[0] + Math.max(0, Math.min(1, u)) * du;
                v = rect[1] + Math.max(0, Math.min(1, v)) * dv;
            } else {
                u = rect[0] + u * du;
                v = rect[1] + v * dv;
            }
            t[i] = new float[]{u, v};
        }
        double extent = len(sub(hi, lo));
        boolean add = e.add() && extent <= ADD_MOST;
        if (e.prim() != null && e.prim().contains("sphere")) {
            double r = 0;
            for (int i = 0; i < verts; i++) {
                r = Math.max(r, len(sub(w[i], centre)));
            }
            r = snap(2 * r * ORB_FILL) / 2;
            if (r <= 0 || r > ORB_MOST || look.alpha < HARD_ALPHA) return;
            float al = (r * 2 <= ADD_MOST && e.add() ? quarterAlpha(look.alpha) : hardAlpha(look.alpha)) * look.near;
            if (al < MIN_ALPHA) return;
            boolean glow = e.add() && r * 2 <= ADD_MOST;
            look.out.quad(ORB_TEX, glow, corners(centre, mul(look.eye.right(), r), mul(look.eye.up(), r)),
                    new float[]{0, 1, 1, 1, 1, 0, 0, 0}, argb(e.add() && !glow ? lift(look.rgb) : look.rgb, al));
            return;
        }
        Texels tx = texels(e.tex());
        int[] tris = m.tris();
        float[] alpha = m.alpha();
        double stretched = 0;
        boolean[] chunked = new boolean[tris.length / 3];
        double[] area = new double[tris.length / 3];
        if (tx != null && extent > (e.add() ? MESH_ADD_CHUNK_OVER : MESH_CHUNK_OVER)) {
            for (int i = 0, n = 0; i + 2 < tris.length; i += 3, n++) {
                int i0 = tris[i];
                int i1 = tris[i + 1];
                int i2 = tris[i + 2];
                if (i0 >= verts || i1 >= verts || i2 >= verts) continue;
                double ar = 0.5 * len(cross(sub(w[i1], w[i0]), sub(w[i2], w[i0])));
                double uvArea = 0.5
                        * Math.abs((t[i1][0] - t[i0][0]) * (t[i2][1] - t[i0][1]) - (t[i2][0] - t[i0][0]) * (t[i1][1] - t[i0][1])) * tx.w()
                        * tx.h();
                area[n] = ar;
                if (ar > 1e-6 && uvArea / ar < MIN_DENSITY * MIN_DENSITY) {
                    chunked[n] = true;
                    stretched += ar;
                }
            }
        }
        double spacing = Math.max(CHUNK, Math.sqrt(stretched / MESH_CHUNKS_MOST));
        double cellArea = spacing * spacing;
        float keyA = look.alpha;
        for (int i = 0, n = 0; i + 2 < tris.length; i += 3, n++) {
            int i0 = tris[i];
            int i1 = tris[i + 1];
            int i2 = tris[i + 2];
            if (i0 >= verts || i1 >= verts || i2 >= verts) continue;
            float va = alpha == null ? 1 : Math.max(0, Math.min(1, (alpha[i0] + alpha[i1] + alpha[i2]) / 3f));
            float a = keyA * va;
            if (chunked[n]) {
                double grow = chunkSize(a);
                if (grow <= 0) continue;
                double want = area[n] / cellArea;
                int count = (int) Math.floor(want) + (hash(look.ps, 900 + n, 1) < want - Math.floor(want) ? 1 : 0);
                for (int c = 0; c < count; c++) {
                    long cs = look.ps * 7919 + n * 131L + c;
                    double r1 = hash(cs, 5, 0);
                    double r2 = hash(cs, 6, 0);
                    if (r1 + r2 > 1) {
                        r1 = 1 - r1;
                        r2 = 1 - r2;
                    }
                    double r0 = 1 - r1 - r2;
                    double[] p = {w[i0][0] * r0 + w[i1][0] * r1 + w[i2][0] * r2, w[i0][1] * r0 + w[i1][1] * r1 + w[i2][1] * r2,
                            w[i0][2] * r0 + w[i1][2] * r1 + w[i2][2] * r2};
                    double u = t[i0][0] * r0 + t[i1][0] * r1 + t[i2][0] * r2;
                    double v = t[i0][1] * r0 + t[i1][1] * r1 + t[i2][1] * r2;
                    double hu = 0.5 / tx.w();
                    double hv = 0.5 / tx.h();
                    float[] smp = tx.sample(u - hu, v - hv, u + hu, v + hv);
                    if (smp[0] < COVER) continue;
                    double half = snap(MESH_CHUNK * grow) / 2;
                    look.chunk(p, mul(look.eye.right(), half), mul(look.eye.up(), half), new float[]{smp[1], smp[2], smp[3]}, cs);
                }
                continue;
            }
            float al = add ? quarterAlpha(a * Math.min(1.5f, e.glow())) : hardAlpha(a);
            al *= look.near;
            if (al < MIN_ALPHA) continue;
            int c = argb(e.add() && !add ? lift(look.rgb) : look.rgb, al);
            double[] p = {w[i0][0], w[i0][1], w[i0][2], w[i1][0], w[i1][1], w[i1][2], w[i2][0], w[i2][1], w[i2][2], w[i2][0], w[i2][1],
                    w[i2][2]};
            look.out.quad(e.tex(), add, p, new float[]{t[i0][0], t[i0][1], t[i1][0], t[i1][1], t[i2][0], t[i2][1], t[i2][0], t[i2][1]}, c);
        }
    }

    private static double[] volume(float[] sh, long ps, int j, int count) {
        int type = (int) sh[0];
        double rx = sh[1];
        double ry = sh[2];
        double rz = sh[3];
        double sweep = sh[6] > 1e-4 ? sh[6] : Math.PI * 2;
        double from = sh[5];
        boolean even = type == 2 || type == 5 || type == 6 || type == 13;
        double h = even ? (j + 0.5) / Math.max(1, count) : hash(ps, 80, 0);
        double ang = from + h * sweep;
        return switch (type) {
            case 1, 2 -> new double[]{rx * Math.cos(ang), 0, rz * Math.sin(ang)};
            case 3 -> {
                double rr = Math.sqrt(hash(ps, 81, 0));
                yield new double[]{rx * rr * Math.cos(ang), 0, rz * rr * Math.sin(ang)};
            }
            case 4, 5, 6, 15 -> {
                double[] d = even ? evenSphere(j, count) : randomDir(ps, 82);
                yield new double[]{d[0] * rx, d[1] * ry, d[2] * rz};
            }
            case 7 -> {
                double[] d = randomDir(ps, 82);
                double rr = Math.cbrt(hash(ps, 83, 0));
                yield new double[]{d[0] * rx * rr, d[1] * ry * rr, d[2] * rz * rr};
            }
            case 8, 9 -> {
                double rr = type == 9 ? Math.sqrt(hash(ps, 81, 0)) : 1;
                yield new double[]{rx * rr * Math.cos(ang), ry * (2 * hash(ps, 84, 0) - 1), rz * rr * Math.sin(ang)};
            }
            case 10, 11, 14 -> new double[]{rx * (2 * hash(ps, 85, 0) - 1), type == 14 ? 0 : ry * (2 * hash(ps, 86, 0) - 1),
                    rz * (2 * hash(ps, 87, 0) - 1)};
            case 12, 13 -> new double[]{0, 0, sh[8] * (h - 0.5)};
            default -> new double[]{0, 0, 0};
        };
    }

    private static double[] evenSphere(int j, int count) {
        double y = 1 - 2 * (j + 0.5) / Math.max(1, count);
        double r = Math.sqrt(Math.max(0, 1 - y * y));
        double a = j * 2.399963;
        return new double[]{r * Math.cos(a), y, r * Math.sin(a)};
    }

    private static double[] randomDir(long ps, int salt) {
        double y = 2 * hash(ps, salt, 1) - 1;
        double a = 2 * Math.PI * hash(ps, salt, 2);
        double r = Math.sqrt(Math.max(0, 1 - y * y));
        return new double[]{r * Math.cos(a), y, r * Math.sin(a)};
    }

    private static double[] spread(double[] d, double angle, long ps) {
        double[] side = Math.abs(d[1]) < 0.9 ? norm(cross(d, new double[]{0, 1, 0})) : norm(cross(d, new double[]{1, 0, 0}));
        double[] up = cross(side, d);
        double off = angle * Math.sqrt(hash(ps, 90, 0));
        double around = 2 * Math.PI * hash(ps, 91, 0);
        double s = Math.sin(off);
        return norm(add(mul(d, Math.cos(off)), add(mul(side, s * Math.cos(around)), mul(up, s * Math.sin(around)))));
    }

    static double[] rotate(double[] p, double[] r) {
        if (r == null) return p;
        double x = p[0];
        double y = p[1];
        double z = p[2];
        if (r[0] != 0) {
            double c = Math.cos(r[0]);
            double s = Math.sin(r[0]);
            double ny = y * c - z * s;
            double nz = y * s + z * c;
            y = ny;
            z = nz;
        }
        if (r[1] != 0) {
            double c = Math.cos(r[1]);
            double s = Math.sin(r[1]);
            double nx = x * c + z * s;
            double nz = -x * s + z * c;
            x = nx;
            z = nz;
        }
        if (r[2] != 0) {
            double c = Math.cos(r[2]);
            double s = Math.sin(r[2]);
            double nx = x * c - y * s;
            double ny = x * s + y * c;
            x = nx;
            y = ny;
        }
        return new double[]{x, y, z};
    }

    private static float key1(float[][] keys, double u) {
        if (keys.length == 0) return 1;
        if (u <= keys[0][0] || keys.length == 1) return keys[0][1];
        for (int i = 1; i < keys.length; i++) {
            if (u <= keys[i][0]) {
                double k = (u - keys[i - 1][0]) / Math.max(1e-6, keys[i][0] - keys[i - 1][0]);
                return (float) (keys[i - 1][1] + (keys[i][1] - keys[i - 1][1]) * k);
            }
        }
        return keys[keys.length - 1][1];
    }

    static float[] colour(float[][] keys, long ps, double u) {
        if (keys.length > 1) {
            boolean random = true;
            for (float[] k : keys) {
                random &= k[0] == keys[0][0];
            }
            if (random) {
                float[] k = keys[(int) Math.floor(hash(ps, 95, 0) * keys.length)];
                return new float[]{k[1], k[2], k[3]};
            }
        }
        return key3(keys, u);
    }

    private static float[] key3(float[][] keys, double u) {
        if (keys.length == 0) return new float[]{1, 1, 1};
        if (u <= keys[0][0] || keys.length == 1) return new float[]{keys[0][1], keys[0][2], keys[0][3]};
        for (int i = 1; i < keys.length; i++) {
            if (u <= keys[i][0]) {
                float k = (float) ((u - keys[i - 1][0]) / Math.max(1e-6, keys[i][0] - keys[i - 1][0]));
                float[] a = keys[i - 1];
                float[] b = keys[i];
                return new float[]{a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k, a[3] + (b[3] - a[3]) * k};
            }
        }
        float[] l = keys[keys.length - 1];
        return new float[]{l[1], l[2], l[3]};
    }

    static int argb(float[] rgb, float a) {
        int r = clamp255(rgb[0]);
        int g = clamp255(rgb[1]);
        int b = clamp255(rgb[2]);
        int al = clamp255(a);
        return al << 24 | r << 16 | g << 8 | b;
    }

    private static int clamp255(float x) {
        return Math.max(0, Math.min(255, Math.round(x * 255)));
    }

    static double hash(long a, long b, long c) {
        long h = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + c * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static double[] sub(double[] a, double[] b) {
        return new double[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    static double[] mul(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k, a[2] * k};
    }

    static double len(double[] a) {
        return Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
    }

    static double[] norm(double[] a) {
        double n = len(a);
        return n < 1e-9 ? new double[]{0, 0, 1} : mul(a, 1 / n);
    }

    static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
}
