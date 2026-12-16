package dev.raiddenplus.compat;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender.Blend;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleBinaryOperator;

/**
 * The Tera raid intro's effects, rebuilt from Scarlet and Violet's own (the ee326 intro's effect pack and the ee101 ball effects,
 * their textures baked down to Minecraft pixel size in textures/sv_raid_fx) and timed and placed from the game's timeline.
 * Everything sits in the world and is drawn with the camera's perspective, so near pieces move faster than far ones as in the game.
 * The game's camera-attached effects (c01_light2, c03_flash, c03_glass, c08_concentrated) are placed in front of the camera at the
 * game's distance.
 * <ul>
 * <li>Eye shot (frames 2-152, c01_light and c01_light2): soft rainbow bands (cpt_0_blur0606), star sheets and star dashes
 *     (cpt_0_dust0004, cpt_0_trail0003) as effects in the den's space at real depths behind the player's head, flowing from the far
 *     right to the near left (growing as they come on), the warp's colour behind them, the bands dimming from frame 100 as
 *     c01_light2 stops at 117.</li>
 * <li>Reveal (132-334, c02_light at the boss's middle, twice its size): the game's rainbow rays (cpt_1_circle0009) and outward flow
 *     (cpt_3_flow0604s) as wedges and streaks in the den's space fanning out from behind the boss at several depths and swinging
 *     towards the camera, white dashes and sparkles flying out of the boss past the camera, a white glow round the silhouette.</li>
 * <li>Break-out (332-402): c03_flash (the game's white flash, 0.2 m in front of the camera: full at 332, clear by 350) and c03_glass
 *     (2.5 m in front of the camera): crystal shards (cpt_3_color0004s opal faces, cpt_0_ice0002s bright rims) bursting out past the
 *     camera and spinning, bokeh rings (cpt_0_circle0701s) and four point sparkles (cpt_0_flash0008s).</li>
 * <li>The crown blazing (341-402): a small bloom in the Tera colour at the head with a white core and a four point flare, and the
 *     boss's body glitter. Not in the battle, where together with Mega Showdown's crown it would hide the body.</li>
 * <li>Last shot (792-852, c08_concentrated, 2 to 3 m in front of the camera): white speed lines (cpt_0_shock0006) in from the edges,
 *     new every two frames.</li>
 * </ul>
 * A Max raid's opening has Sword's zoom lines and the giant's shout instead of those before the line shot (opening, MaxRaidOpening).
 * The game's post effects (its chromatic aberration at the break-out and the radial blur in the last shot) aren't copied: nothing
 * draws over the whole screen but the game's own white flash.
 */
public final class SvRaidStageFx {
    /** What the intro shows this frame (SvRaidIntroClient.scene). frame: the game's frame (60 a second), -1 in the battle; eye: the
     *  player's eyes; boss: the boss's feet, its drawn height and width; tera: its Tera colour; pops: the line's Pokémon; open: a Max
     *  raid's opening's frame (MaxRaidOpening), -1 when it isn't on. */
    public record Scene(double frame, Vec3 eye, Vec3 boss, double bossH, double bossW, int tera, List<Pop> pops, double lens, double open) {
    }

    /** One of the line's Pokémon: its middle (lifted as the game's), size (blocks), its cut's frame and its ball's colour. */
    public record Pop(Vec3 centre, double size, double cut, int rgb) {
    }

    private SvRaidStageFx() {
    }

    // added or painted, position_tex_color, depth tested, no depth written (RaidRender.texColor)
    private static final Blend ADD = Blend.ADDITIVE;
    private static final Blend BLEND = Blend.TRANSLUCENT;
    private static final Map<String, RenderType> TYPES = new HashMap<>();
    /** Set when the intro's, the cheer's or the Dynamax energy's drawing has thrown: that one is turned off for the session. */
    private static boolean introFailed, cheerFailed, signalFailed;

    private static RenderType type(String texture, boolean add) {
        return TYPES.computeIfAbsent((add ? "add_" : "blend_") + texture, k -> RaidRender.texColor("sv_raid_stage_" + k,
                RaidDenPlus.id("textures/sv_raid_fx/" + texture + ".png"), add ? ADD : BLEND, false));
    }

    /** A Pokémon's glow (RaidGlowConsumer, mixin.RaidGlowDrawMixin): its light texture added, no lighting, no depth written. Added
     *  rather than painted, so the fainter halo shells don't darken the body. */
    public static RenderType glowType(ResourceLocation texture) {
        return TYPES.computeIfAbsent("glow " + texture, k -> RaidRender.texColor("sv_raid_stage_glow", texture, ADD, false));
    }

    /** The light this frame, per texture: quads (camera-relative x y z, u v and colour per corner), drawn in order of first use. */
    private static final class Batch {
        final Vec3 cam;
        final Vector3f right, up, fwd;
        final Map<String, List<float[]>> quads = new LinkedHashMap<>();

        Batch(Vec3 cam, Vector3f fwd, Vector3f up) {
            this.cam = cam;
            this.fwd = new Vector3f(fwd).normalize();
            this.right = new Vector3f(this.fwd).cross(up).normalize();
            this.up = new Vector3f(this.right).cross(this.fwd).normalize();
        }

        List<float[]> list(String texture, boolean add) {
            return quads.computeIfAbsent((add ? "+" : "~") + texture, k -> new ArrayList<>());
        }

        /** A quad from four world corners, uv each, one colour (argb). */
        void quad(String texture, boolean add, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float u0, float v0, float u1, float v1, int argb) {
            if ((argb >>> 24) == 0 || add && (argb & 0xFFFFFF) == 0) return;
            list(texture, add).add(new float[]{
                    (float) (a.x - cam.x), (float) (a.y - cam.y), (float) (a.z - cam.z), u0, v0,
                    (float) (b.x - cam.x), (float) (b.y - cam.y), (float) (b.z - cam.z), u0, v1,
                    (float) (c.x - cam.x), (float) (c.y - cam.y), (float) (c.z - cam.z), u1, v1,
                    (float) (d.x - cam.x), (float) (d.y - cam.y), (float) (d.z - cam.z), u1, v0, Float.intBitsToFloat(argb)});
        }

        /** Pixel art: every sprite and streak is drawn as square texels of one size, nearest sampled from its texture, in flat
         *  colours. screenRows > 0: texels on the screen's grid (that many down the screen, at the point's depth; for the camera's own
         *  layers), else worldTexel (Minecraft's 16 a block, for things in the den). */
        int screenRows = 0;
        /** White stays white in a Max den (else its Tera colours are turned to the den's red: MaxDenRenderer.tint). */
        boolean plain;
        double tan = Math.tan(Math.toRadians(35) / 2);
        /** The world texel when screenRows is 0 (WORLD_TEXEL; the eye shot's warp WARP_TEXEL). */
        double worldTexel = WORLD_TEXEL;

        double texel(Vec3 at) {
            if (screenRows <= 0) return worldTexel;
            double depth = Math.max(0.05, at.subtract(cam).dot(vec(fwd)));
            return 2 * depth * tan / screenRows;
        }

        /** One screen-square texel at p, side s. */
        void dot(boolean add, Vec3 p, double s, int argb) {
            Vec3 rx = vec(right).scale(s * 0.5), uy = vec(up).scale(s * 0.5);
            quad("white", add, p.subtract(rx).subtract(uy), p.subtract(rx).add(uy), p.add(rx).add(uy), p.add(rx).subtract(uy), 0, 0, 1, 1, argb);
        }

        /** A billboard facing the camera: centre, half sizes along the screen's right and up, turned by roll radians; drawn as texels
         *  (texture sampled per texel, runs of one colour merged). */
        void sprite(String texture, boolean add, Vec3 c, double hw, double hh, double roll, float u0, float v0, float u1, float v1, int argb) {
            Tex tx = tex(texture);
            double cs = Math.cos(roll), sn = Math.sin(roll);
            Vec3 ax = vec(right).scale(cs).add(vec(up).scale(sn)), ay = vec(up).scale(cs).subtract(vec(right).scale(sn));
            if (tx == null) {
                Vec3 rx = ax.scale(hw), uy = ay.scale(hh);
                quad(texture, add, c.subtract(rx).subtract(uy), c.subtract(rx).add(uy), c.add(rx).add(uy), c.add(rx).subtract(uy), u0, v0, u1, v1, argb);
                return;
            }
            double size = Math.max(texel(c), 2 * Math.max(hw, hh) / MAX_CELLS);
            int nx = Math.max(1, (int) Math.round(2 * hw / size)), ny = Math.max(1, (int) Math.round(2 * hh / size));
            double cw = size, ch = size, x0 = -nx * cw * 0.5, y0 = ny * ch * 0.5;
            for (int j = 0; j < ny; j++) {
                float v = (float) (v0 + (j + 0.5) / ny * (v1 - v0));
                int run = 0, runFrom = 0;
                for (int i = 0; i <= nx; i++) {
                    int col = 0;
                    if (i < nx) col = shade(tx.at(u0 + (i + 0.5) / nx * (u1 - u0), v), argb, add);
                    if (i == nx || col != run) {
                        if (run != 0) {
                            double xa = x0 + runFrom * cw, xb = x0 + i * cw, ya = y0 - j * ch, yb = y0 - (j + 1) * ch;
                            quad("white", add, c.add(ax.scale(xa)).add(ay.scale(yb)), c.add(ax.scale(xa)).add(ay.scale(ya)),
                                    c.add(ax.scale(xb)).add(ay.scale(ya)), c.add(ax.scale(xb)).add(ay.scale(yb)), 0, 0, 1, 1, run);
                        }
                        run = col;
                        runFrom = i;
                    }
                }
            }
        }

        /** A ribbon from a to e (world points), hw half wide, facing the camera about its length: the texture's u along it (u0 to u1,
         *  a to e), v across, as square texels (runs along it merged). */
        void ribbon(String texture, boolean add, Vec3 a, Vec3 e, double hw, float u0, float u1, int argb) {
            Tex tx = tex(texture);
            Vec3 along = e.subtract(a);
            double len = along.length();
            if (len < 1e-6) return;
            Vec3 dir = along.scale(1 / len), mid = a.add(e).scale(0.5);
            Vec3 side = dir.cross(mid.subtract(cam));
            side = side.lengthSqr() < 1e-12 ? vec(up) : side.normalize();
            double size = Math.max(texel(mid), Math.max(len, 2 * hw) / 160);
            int n = Math.max(1, (int) Math.round(len / size)), m = Math.max(1, (int) Math.round(2 * hw / size));
            double sa = len / n, sc = 2 * hw / m;
            for (int j = 0; j < m; j++) {
                float v = (float) ((j + 0.5) / m);
                Vec3 lo = a.add(side.scale(-hw + j * sc)), hi = a.add(side.scale(-hw + (j + 1) * sc));
                int run = 0, runFrom = 0;
                for (int i = 0; i <= n; i++) {
                    int col = 0;
                    if (i < n) col = tx == null ? argb : shade(tx.at(u0 + (i + 0.5) / n * (u1 - u0), v), argb, add);
                    if (i == n || col != run) {
                        if (run != 0) {
                            Vec3 xa = dir.scale(runFrom * sa), xb = dir.scale(i * sa);
                            quad("white", add, lo.add(xa), hi.add(xa), hi.add(xb), lo.add(xb), 0, 0, 1, 1, run);
                        }
                        run = col;
                        runFrom = i;
                    }
                }
            }
        }

        void sprite(String texture, boolean add, Vec3 c, double r, double roll, int argb) {
            sprite(texture, add, c, r, r, roll, 0, 0, 1, 1, argb);
        }

        /** A streak from a to b (world points), w wide, the texture's v along it (tail at a): a stepped line of screen-square texels. */
        void streak(String texture, boolean add, Vec3 a, Vec3 b, double w, int argb) {
            Tex tx = tex(texture);
            double s = texel(a.add(b).scale(0.5));
            double len = b.subtract(a).length();
            int n = Math.max(1, (int) Math.round(len / s));
            int m = Math.max(1, (int) Math.round(w / s));
            Vec3 along = b.subtract(a);
            Vec3 side = along.cross(a.add(b).scale(0.5).subtract(cam));
            side = side.lengthSqr() < 1e-12 ? vec(up) : side.normalize();
            for (int i = 0; i < n; i++) {
                double f = (i + 0.5) / n;
                int col = tx == null ? argb : shade(tx.at(0.5, f), argb, add);
                if (col == 0) continue;
                Vec3 p = a.add(along.scale(f));
                for (int k = 0; k < m; k++) dot(add, p.add(side.scale((k - (m - 1) * 0.5) * s)), s, col);
            }
        }

        void submit(RenderLevelStageEvent context, int order) {
            for (Map.Entry<String, List<float[]>> e : quads.entrySet()) {
                boolean add = e.getKey().charAt(0) == '+';
                List<float[]> list = e.getValue();
                RaidRender.submit(order++, type(e.getKey().substring(1), add), out -> {
                    for (float[] q : list) put(out, q, plain);
                });
            }
        }

        private static void put(VertexConsumer out, float[] q, boolean plain) {
            int c = Float.floatToRawIntBits(q[20]);
            if (!plain && SvRaidDensClient.max()) c = MaxDenRenderer.tint(c);
            for (int k = 0; k < 20; k += 5) out.addVertex(q[k], q[k + 1], q[k + 2]).setUv(q[k + 3], q[k + 4]).setColor(c);
        }
    }

    /** Minecraft's texel: 16 to a block. */
    static final double WORLD_TEXEL = 1 / 16.0;
    /** The most texels across a sprite (a bigger one gets bigger texels, so a screen-sized glow stays a few hundred quads). */
    static final int MAX_CELLS = 72;
    /** The screen grid of the camera's own layers: texels down the screen (720p: 6 screen pixels each). */
    static final int SCREEN_ROWS = 120;

    /** An effect texture in memory for per-texel sampling (ARGB, nearest, wrapping). */
    private record Tex(int w, int h, int[] px) {
        int at(double u, double v) {
            int x = Math.floorMod((int) Math.floor(u * w), w), y = Math.floorMod((int) Math.floor(v * h), h);
            return px[y * w + x];
        }
    }

    private static final Map<String, Tex> TEX = new HashMap<>();
    /** Textures that couldn't be read: drawn plain white, and not read again. */
    private static final Set<String> MISSING = new HashSet<>();

    private static @Nullable Tex tex(String name) {
        if (name.equals("white") || MISSING.contains(name)) return null;
        Tex t = TEX.get(name);
        if (t != null) return t;
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("textures/sv_raid_fx/" + name + ".png"));
             NativeImage image = NativeImage.read(in)) {
            int[] px = new int[image.getWidth() * image.getHeight()];
            // NativeImage gives ABGR: red and blue swapped for ARGB
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int abgr = image.getPixelRGBA(x, y);
                px[y * image.getWidth() + x] = abgr & 0xFF00FF00 | (abgr >> 16 & 0xFF) | (abgr & 0xFF) << 16;
            }
            t = new Tex(image.getWidth(), image.getHeight(), px);
            TEX.put(name, t);
            return t;
        } catch (IOException e) {
            MISSING.add(name);
            RaidDenPlus.LOGGER.warn("Couldn't read raid effect texture {}: {}", name, e.toString());
            return null;
        }
    }

    /** A texel's flat colour: the texture's (ARGB) times the tint, in 16 steps a channel (0: nothing to draw). */
    private static int shade(int texel, int tint, boolean add) {
        int tr = tint >> 16 & 255, tg = tint >> 8 & 255, tb = tint & 255;
        int r = (texel >> 16 & 255) * tr / 255, g = (texel >> 8 & 255) * tg / 255, b = (texel & 255) * tb / 255;
        if (add) {
            if (Math.max(r, Math.max(g, b)) < 12) return 0;
            return 0xFF000000 | step(r) << 16 | step(g) << 8 | step(b);
        }
        int a = (texel >>> 24) * (tint >>> 24) / 255;
        if (a < 12) return 0;
        return step(a) << 24 | step(r) << 16 | step(g) << 8 | step(b);
    }

    private static int step(int v) {
        return Math.min(255, Math.round(v / 17f) * 17);
    }

    /** A layer of the camera's own: a cols x rows image of flat colours (ARGB, 0 none) on the screen's grid at depth d, rows of one
     *  colour merged. */
    private static void layer(Batch b, boolean add, double d, double tan, double aspect, int cols, int rows, int[] img) {
        for (int y = 0; y < rows; y++) {
            int run = 0, from = 0;
            for (int x = 0; x <= cols; x++) {
                int col = x < cols ? img[y * cols + x] : 0;
                if (x == cols || col != run) {
                    if (run != 0) {
                        double xa = -1 + 2.0 * from / cols, xb = -1 + 2.0 * x / cols, ya = 1 - 2.0 * y / rows, yb = 1 - 2.0 * (y + 1) / rows;
                        screenQuad(b, "white", add, d, tan, aspect, xa, yb, xb, ya, 0, 0, 1, 1, run);
                    }
                    run = col;
                    from = x;
                }
            }
        }
    }

    private static Vec3 vec(Vector3f v) {
        return new Vec3(v.x(), v.y(), v.z());
    }

    // ---- numbers ----

    /** A steady random number in [0, 1) for particle i's k-th property (the same every frame). */
    static double rnd(int i, int k) {
        long h = (i * 0x9E3779B97F4A7C15L) ^ (k * 0xC2B2AE3D27D4EB4FL) ^ 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }

    private static int argb(int rgb, double bright) {
        double s = Math.max(0, Math.min(1, bright));
        int r = (int) Math.round((rgb >> 16 & 255) * s), g = (int) Math.round((rgb >> 8 & 255) * s), b = (int) Math.round((rgb & 255) * s);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int alpha(int rgb, double a) {
        return (int) Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | rgb & 0xFFFFFF;
    }

    private static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static double smooth(double u) {
        u = clamp01(u);
        return u * u * (3 - 2 * u);
    }

    // ---- drawing ----

    /** Each frame after the entities (SvRaidIntroClient's RaidRender collector). */
    static void submit(RenderLevelStageEvent context, Scene s) {
        if (introFailed || s == null) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            Camera camera = mc.gameRenderer.getMainCamera();
            Batch b = new Batch(context.getCamera().getPosition(), new Vector3f(camera.getLookVector()), new Vector3f(camera.getUpVector()));
            double fr = s.frame();
            double tan = Math.tan(Math.toRadians(Math.max(1, s.lens())) / 2);
            b.tan = tan;
            if (s.open() >= 0) {
                opening(b, s, s.open(), tan);
            } else if (fr >= 0) {
                // the camera's own layers on the screen's grid, things in the den at Minecraft's 16 texels a block
                b.screenRows = SCREEN_ROWS;
                if (fr < SvRaidIntroClient.FACE) eyeWarp(b, s, fr, tan);
                if (fr >= 132 && fr < 336) reveal(b, s, fr, tan);
                if (fr >= 331 && fr < 352) flash(b, fr, tan);
                if (fr >= 332 && fr < 404) shards(b, s, fr, tan);
                if (fr >= 792 && fr < 852) speedLines(b, fr, tan, 792, 9, 840, 852);
                b.screenRows = 0;
                if (fr >= 341 && fr < 402) crown(b, s, fr, 1 - smooth((fr - 380) / 22));
                // the line's Pokémon get Cobblemon's own send-out effects
            }
            b.submit(context, 40);
        } catch (RuntimeException e) {
            introFailed = true;
            RaidDenPlus.LOGGER.warn("Raid intro effects failed to draw and are turned off", e);
        }
    }

    /** A Max raid's opening (MaxRaidOpening, frame o): Sword's zoom lines in from the screen's edges, then the giant's shout. */
    private static void opening(Batch b, Scene s, double o, double tan) {
        b.plain = true;
        b.screenRows = SCREEN_ROWS;
        if (o >= MaxRaidOpening.ZOOM && o < MaxRaidOpening.ZOOM_END) speedLines(b, o, tan, MaxRaidOpening.ZOOM, 4, MaxRaidOpening.ZOOM_END - 6, MaxRaidOpening.ZOOM_END);
        if (o >= MaxRaidOpening.SHOUT && o < MaxRaidOpening.SHOUT_END) shout(b, s, o - MaxRaidOpening.SHOUT, tan);
    }

    /** The giant's shout, t frames in: two broken rings of wind opening from its mouth past the screen, on the screen's grid but as
     *  far off as the boss (the trainers stand in front of them), and streaks of it flying past the camera. */
    private static void shout(Batch b, Scene s, double t, double tan) {
        Vec3 fwd = vec(b.fwd), right = vec(b.right), up = vec(b.up), mouth = s.boss().add(0, s.bossH() * 0.72, 0), to = mouth.subtract(b.cam);
        double depth = to.dot(fwd), aspect = aspect();
        if (depth < 2) return;
        double sx = to.dot(right) / (depth * tan), sy = to.dot(up) / (depth * tan), d = Math.max(1, depth - s.bossW() * 0.5);
        int rows = SCREEN_ROWS, cols = (int) Math.round(rows * aspect);
        int[] img = new int[cols * rows];
        for (int k = 0; k < 2; k++) {
            double u = (t - 6 * k) / 24;
            if (u <= 0 || u >= 1) continue;
            double radius = 0.1 + 2.2 * (1 - (1 - u) * (1 - u)), thick = 0.05 + 0.08 * u;
            int edge = alpha(0xFFFFFF, step((int) (255 * (1 - u) * (k == 0 ? 0.75 : 0.5))) / 255.0);
            int body = alpha(0xFFFFFF, step((int) (255 * (1 - u) * (k == 0 ? 0.4 : 0.25))) / 255.0);
            for (int y = 0; y < rows; y++) {
                double dy = 1 - 2 * (y + 0.5) / rows - sy;
                for (int x = 0; x < cols; x++) {
                    double dx = (2 * (x + 0.5) / cols - 1) * aspect - sx, in = radius - Math.sqrt(dx * dx + dy * dy);
                    if (in < 0 || in > thick) continue;
                    // in gusts round the ring, some thin, some missing
                    double keep = rnd((int) ((Math.atan2(dy, dx) / (2 * Math.PI) + 0.5) * 44), 201 + k);
                    if (keep < 0.22 || in > thick * (0.35 + 0.65 * keep)) continue;
                    img[y * cols + x] = in < thick * 0.3 ? edge : body;
                }
            }
        }
        layer(b, false, d, tan, aspect, cols, rows, img);
        double h = s.bossH();
        for (int i = 0; i < 44; i++) {
            double q = (t - 8 * rnd(i, 211)) / 24;
            if (q <= 0 || q >= 1) continue;
            double a = rnd(i, 212) * Math.PI * 2, r1 = h * (0.25 + 1.1 * q), r0 = Math.max(h * 0.2, r1 - h * (0.12 + 0.3 * q));
            Vec3 dir = right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 tail = mouth.add(dir.scale(r0)).subtract(to.scale(0.1 + 0.62 * q)), head = mouth.add(dir.scale(r1)).subtract(to.scale(0.1 + 0.72 * q));
            b.streak("white", true, tail, head, 0, argb(0xFFFFFF, 0.85 * Math.sin(Math.PI * q)));
        }
    }

    /** A point on the camera's screen (x, y from -1 to 1 across and up) at depth d along its look. */
    private static Vec3 onScreen(Batch b, double d, double tan, double aspect, double x, double y) {
        return b.cam.add(vec(b.fwd).scale(d)).add(vec(b.right).scale(x * d * tan * aspect)).add(vec(b.up).scale(y * d * tan));
    }

    /** A quad on the screen at depth d from (x0, y0) to (x1, y1) (screen units), uv from (u0, v0) to (u1, v1). */
    private static void screenQuad(Batch b, String texture, boolean add, double d, double tan, double aspect, double x0, double y0, double x1, double y1,
                                   float u0, float v0, float u1, float v1, int argb) {
        b.quad(texture, add, onScreen(b, d, tan, aspect, x0, y0), onScreen(b, d, tan, aspect, x0, y1), onScreen(b, d, tan, aspect, x1, y1),
                onScreen(b, d, tan, aspect, x1, y0), u0, v1, u1, v0, argb);
    }


    /** Fades in from start over len frames. */
    private static double frIn(double fr, double start, double len) {
        return clamp01((fr - start) / len);
    }

    /** The screen's aspect (width over height). */
    private static double aspect() {
        Minecraft mc = Minecraft.getInstance();
        return Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
    }

    /**
     * The eye shot's warp (c01_light, a world effect behind the player, and c01_light2 on the camera), drawn in the den's own space
     * round the camera and the player's head: pastel bands of light (cpt_0_blur0606) as long ribbons, star dashes (cpt_0_trail0003),
     * drifting stars and soft glows, at depths from just behind the head to WARP_DEPTH further back. All of it flows from the far right
     * to the near left (FLOW_IN, FLOW_DOWN: across, down a little and towards the camera), so each piece grows as it comes on and near
     * ones cross the frame faster. The camera holds still, as the game's does, and the depths give the parallax. A few faint
     * c01_light2 bands sweep over the face. Behind it all is the warp's own colour in two flat steps, since the game doesn't show the
     * den here. Texels are WARP_TEXEL in world size, so nearer ones look bigger; Minecraft's own 1/16 at this 10 degree lens would make
     * the whole frame only 6-15 texels tall.
     */
    private static void eyeWarp(Batch b, Scene s, double fr, double tan) {
        double t = fr / 60.0;
        Vec3 fwd = vec(b.fwd), right = vec(b.right), up = vec(b.up);
        double face = s.eye().subtract(b.cam).dot(fwd);
        if (face < 0.3) return;
        double aspect = aspect();
        int rows0 = b.screenRows;
        double texel0 = b.worldTexel;
        b.screenRows = 0;
        b.worldTexel = WARP_TEXEL;
        // the back: WARP_DEPTH behind the face, or short of the den's wall or rock on the way
        double near = face + 0.45, back = face + WARP_DEPTH;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            for (double d = face + 0.3; d < back; d += 0.2) {
                BlockPos bp = BlockPos.containing(b.cam.add(fwd.scale(d)));
                if (!mc.level.getBlockState(bp).getCollisionShape(mc.level, bp).isEmpty()) {
                    back = Math.max(near + 0.6, d - 0.3);
                    break;
                }
            }
        }
        // the warp's colour behind it all, opaque (no depth written, so it's drawn first)
        double bh = back * tan * 1.3, bw = bh * aspect * 1.3;
        Vec3 bc = b.cam.add(fwd.scale(back));
        b.quad("white", false, bc.add(right.scale(-bw)), bc.add(right.scale(-bw)).add(up.scale(bh)), bc.add(right.scale(bw)).add(up.scale(bh)),
                bc.add(right.scale(bw)), 0, 0, 1, 1, 0xFF4A4468);
        b.quad("white", false, bc.add(right.scale(-bw)).add(up.scale(-bh)), bc.add(right.scale(-bw)), bc.add(right.scale(bw)),
                bc.add(right.scale(bw)).add(up.scale(-bh)), 0, 0, 1, 1, 0xFF3A3352);
        double span = back - near;
        // across x (blocks, + right) at a depth d (its depth where it crosses the frame's middle): deeper on the right, nearer and lower
        // on the left, never nearer than just behind the head
        DoubleBinaryOperator depthAt = (d, x) -> Math.max(near, d + FLOW_IN * x);
        // the bands (c01_light2 stops at 117, c01_light at 152): long ribbons, leading
        double bands = 1 - 0.55 * smooth((fr - 100) / 40);
        int[] tints = {0xFFFFFF, 0xC8F4F0, 0xD8C8FF, 0xFFE6B8, 0xB8E0FF, 0xFFC8E8, 0xE8FFE0, 0xFFFFFF, 0xC0B0F0, 0xFFF0C8};
        for (int i = 0; i < 30; i++) {
            double d = near + 0.3 + (span - 0.3) * rnd(i, 1), fh = d * tan, fw = fh * aspect;
            double len = fw * (1.4 + 1.2 * rnd(i, 2)), hw = fh * (0.06 + 0.14 * rnd(i, 3));
            double x0 = fw * 1.4, run = x0 * 2 + len, go = (t * fw * (0.55 + 0.5 * rnd(i, 4)) + rnd(i, 5) * run) % run;
            double xh = x0 - go, xt = xh + len, y = (rnd(i, 6) * 2.4 - 1.2) * fh + Math.sin(t * (0.5 + rnd(i, 7)) + i) * fh * 0.03;
            b.ribbon("band", true, warpAt(b, depthAt.applyAsDouble(d, xh), xh, y), warpAt(b, depthAt.applyAsDouble(d, xt), xt, y), hw, 0.25f, 0.75f,
                    argb(tints[i % tints.length], bands * (0.55 + 0.35 * rnd(i, 8))));
        }
        // c01_light2 (on the camera, 0.5 m ahead, to frame 117): a few faint bands sweeping over the face
        double over = frIn(fr, 30, 20) * (1 - smooth((fr - 105) / 12));
        for (int i = 0; i < 3 && over > 0; i++) {
            double d = Math.max(0.2, face * (0.45 + 0.15 * i)), fh = d * tan, fw = fh * aspect;
            double len = fw * 1.6, run = fw * 2 + len, go = (t * fw * (0.9 + 0.3 * i) + rnd(i, 21) * run) % run;
            double xh = fw - go, y = (rnd(i, 22) - 0.5) * fh * 1.4;
            b.ribbon("band", true, warpAt(b, d, xh, y), warpAt(b, d, xh + len, y), fh * (0.12 + 0.1 * rnd(i, 23)), 0.25f, 0.75f,
                    argb(tints[(i * 3) % tints.length], over * 0.22));
        }
        double show = 1 - smooth((fr - 146) / 6);
        // star dashes: short streaks along the flow, the near ones crossing faster and bigger
        int[] starCols = {0xFFF2A0, 0x9CF0FF, 0xFFB0E8, 0xFFFFFF, 0xFFE070};
        for (int i = 0; i < 140; i++) {
            double d = near + 0.2 + (span - 0.2) * rnd(i, 11), fh = d * tan, fw = fh * aspect;
            double speed = fw * (0.8 + 1.2 * rnd(i, 12)), len = speed * (0.05 + 0.06 * rnd(i, 15));
            double x0 = fw * 1.4, run = x0 * 2 + len, go = (t * speed + rnd(i, 13) * run) % run;
            double xh = x0 - go, xt = xh + len, y = (rnd(i, 14) * 2.3 - 1.15) * fh;
            double tw = show * (0.45 + 0.3 * Math.sin(t * 9 + i * 1.7));
            b.streak("white", true, warpAt(b, depthAt.applyAsDouble(d, xt), xt, y), warpAt(b, depthAt.applyAsDouble(d, xh), xh, y), WARP_TEXEL,
                    argb(starCols[i % starCols.length], tw));
        }
        // the star field: single texels drifting slower, twinkling
        for (int i = 0; i < 160; i++) {
            double d = near + 0.3 + (span - 0.3) * (0.3 + 0.7 * rnd(i, 31)), fh = d * tan, fw = fh * aspect;
            double x0 = fw * 1.4, run = x0 * 2, go = (t * fw * (0.25 + 0.3 * rnd(i, 32)) + rnd(i, 33) * run) % run, x = x0 - go;
            double tw = show * (0.25 + 0.25 * Math.sin(t * 7 + i * 2.3));
            b.dot(true, warpAt(b, depthAt.applyAsDouble(d, x), x, (rnd(i, 34) * 2.3 - 1.15) * fh), WARP_TEXEL, argb(starCols[(i + 2) % starCols.length], tw));
        }
        // soft glows far back, slow
        for (int i = 0; i < 5; i++) {
            double d = near + span * (0.75 + 0.25 * rnd(i, 41)), fh = d * tan, fw = fh * aspect;
            double x0 = fw * 1.6, run = x0 * 2, go = (t * fw * 0.15 + rnd(i, 42) * run) % run, x = x0 - go;
            b.sprite("glow", true, warpAt(b, depthAt.applyAsDouble(d, x), x, (rnd(i, 43) - 0.5) * fh * 1.6), fh * (0.35 + 0.3 * rnd(i, 44)), 0,
                    argb(tints[(i * 2 + 1) % tints.length], bands * 0.3));
        }
        b.screenRows = rows0;
        b.worldTexel = texel0;
    }

    /** A point of the eye shot's warp: depth d along the camera's look, x across and y up (blocks), lower on the left by FLOW_DOWN. */
    private static Vec3 warpAt(Batch b, double d, double x, double y) {
        return b.cam.add(vec(b.fwd).scale(d)).add(vec(b.right).scale(x)).add(vec(b.up).scale(y + FLOW_DOWN * x));
    }

    /** The eye shot's warp: its texel (blocks: square texels of one world size, nearer ones bigger), its depth past the face (blocks,
     *  short of a wall), and its flow's parts towards the camera and down for each block across. */
    static final double WARP_TEXEL = 1 / 112.0, WARP_DEPTH = 6, FLOW_IN = 0.45, FLOW_DOWN = 0.12;

    /**
     * The boss's reveal (c02_light at its middle, twice its size), drawn in the den's space round the boss: rainbow wedges (the game's
     * teal, lavender, pink, orange and gold) fanning out from behind its chest at several depths, their outer ends swung towards the
     * camera so they widen and pass it, whiter near the middle; thin flow streaks running out along them (cpt_3_flow0604s scrolled
     * outwards); a stepped white glow behind the silhouette; white dashes and sparkles flying out of it past the camera. The den shows
     * dark between them. Texels are one world size, REVEAL_TEXELS to the boss's height; at Minecraft's 16 a block the close shot would
     * be only 27 texels tall.
     */
    private static void reveal(Batch b, Scene s, double fr, double tan) {
        double t = (fr - 132) / 60.0;
        double h = s.bossH(), w = Math.max(0.6, s.bossW());
        Vec3 mid = s.boss().add(0, h * 0.5, 0);
        Vec3 view = mid.subtract(b.cam);
        double dist = view.length();
        if (dist < 1e-3) return;
        Vec3 v = view.scale(1 / dist), right = vec(b.right), up = vec(b.up);
        double fade = frIn(fr, 132, 8) * (1 - smooth((fr - 326) / 8));
        int rows0 = b.screenRows;
        double texel0 = b.worldTexel;
        b.screenRows = 0;
        b.worldTexel = h / REVEAL_TEXELS;
        if (fr >= SvRaidIntroClient.FACE - 1 && fr < 333) {
            double back = Math.max(w, h) * 0.5;   // behind the boss's middle, past its body
            double turn = t * 0.06;
            // the wedges: three widening steps from the middle out, whiter in
            for (int k = 0; k < 64; k++) {
                double a = rnd(k, 141) * Math.PI * 2 + turn * (0.6 + 0.8 * rnd(k, 142));
                Vec3 dir = right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                double z = back + h * 1.2 * rnd(k, 143), swing = 0.15 + 0.45 * rnd(k, 144);
                double rin = h * (0.25 + 0.2 * rnd(k, 145)), rout = h * (2.2 + 1.8 * rnd(k, 146));
                double w0 = h * (0.012 + 0.03 * rnd(k, 147));
                double pulse = 0.75 + 0.25 * Math.sin(t * (1.2 + 2 * rnd(k, 148)) + k);
                int rgb = BURST[k % BURST.length];
                for (int seg = 0; seg < 3; seg++) {
                    double ra = rin + (rout - rin) * seg / 3.0, rb = rin + (rout - rin) * (seg + 1) / 3.0;
                    Vec3 pa = mid.add(v.scale(z - ra * swing)).add(dir.scale(ra)), pb = mid.add(v.scale(z - rb * swing)).add(dir.scale(rb));
                    int col = mix(rgb, 0xFFFFFF, 0.55 - 0.25 * seg);
                    b.ribbon("white", true, pa, pb, w0 * (1 + 1.4 * seg), 0, 1, argb(col, fade * pulse * (0.42 - 0.08 * seg)));
                }
            }
            // the flow: thin streaks running out along rays
            for (int k = 0; k < 110; k++) {
                double a = rnd(k, 151) * Math.PI * 2 + turn;
                Vec3 dir = right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
                double z = back + h * rnd(k, 152), swing = 0.2 + 0.4 * rnd(k, 153);
                double q = (t * (0.5 + 0.6 * rnd(k, 154)) + rnd(k, 155)) % 1.0;
                double r1 = h * (0.3 + 3.2 * q), r0 = Math.max(h * 0.25, r1 - h * (0.25 + 0.5 * q));
                Vec3 pa = mid.add(v.scale(z - r0 * swing)).add(dir.scale(r0)), pb = mid.add(v.scale(z - r1 * swing)).add(dir.scale(r1));
                int col = mix(BURST[(k * 3) % BURST.length], 0xFFFFFF, 0.3 + 0.4 * rnd(k, 156));
                b.streak("white", true, pa, pb, b.worldTexel, argb(col, fade * Math.sin(Math.PI * q) * 0.7));
            }
            // the white glow behind the silhouette, stepped
            Vec3 core = mid.add(v.scale(back * 0.6));
            b.sprite("glow", true, core, h * 0.95, 0, argb(0xFFFFFF, fade * 0.55));
            b.sprite("glow", true, core, h * 0.55, 0, argb(0xFFFFFF, fade * 0.6));
        }
        // pixel dashes and sparkles flying out of it towards the camera
        double far = (dist + w * 0.6) * tan * 2.6;
        int[] tints = {0xFFFFFF, 0xFFFFFF, 0xFFE0A0, 0xA0F0FF, 0xFFB0E0};
        for (int i = 0; i < 90; i++) {
            double rate = 0.7 + 0.8 * rnd(i, 21);
            double q = (t * rate + rnd(i, 22)) % 1.0;
            double a = rnd(i, 23) * Math.PI * 2;
            Vec3 dir = right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            double r = h * 0.3 + q * far * 0.9;
            Vec3 at = mid.add(dir.scale(r)).subtract(v.scale(q * dist * 0.55));
            double len = (0.2 + 0.8 * q) * h * (0.5 + rnd(i, 24));
            double bright = fade * Math.sin(Math.PI * q) * 0.8;
            if (i % 5 == 4) b.sprite("sparkle", true, at, h * (0.04 + 0.06 * rnd(i, 25)), 0, argb(tints[i % tints.length], bright));
            else b.streak("white", true, at.subtract(dir.scale(len)), at, 0, argb(tints[i % tints.length], bright));
        }
        b.screenRows = rows0;
        b.worldTexel = texel0;
    }

    /** The reveal's texels to the boss's height (square, one world size: nearer ones bigger). */
    static final double REVEAL_TEXELS = 80;

    private static final int[] BURST = {0x48C8D8, 0x8C7CE0, 0xE888C0, 0xF0A050, 0xE8D070, 0x70D0A0, 0x60B0F0, 0xF07898};

    private static int mix(int a, int b, double u) {
        u = clamp01(u);
        int r = (int) Math.round((a >> 16 & 255) * (1 - u) + (b >> 16 & 255) * u);
        int g = (int) Math.round((a >> 8 & 255) * (1 - u) + (b >> 8 & 255) * u);
        int bl = (int) Math.round((a & 255) * (1 - u) + (b & 255) * u);
        return r << 16 | g << 8 | bl;
    }

    /** c03_flash: the game's white flash, 0.2 m in front of the camera (full at 332, clear by 350). */
    private static void flash(Batch b, double fr, double tan) {
        // up a frame early, so no frame shows the den between the reveal's burst and the white
        double a = fr < 332 ? fr - 331 : fr < 336 ? 1 : 1 - smooth((fr - 336) / 14);
        double d = 0.25;
        Vec3 c = b.cam.add(vec(b.fwd).scale(d));
        double hh = d * tan * 1.6, hw = hh * 2.2;
        b.sprite("white", false, c, hw, hh, 0, 0, 0, 1, 1, alpha(0xFFFFFF, a));
    }

    /** c03_glass: crystal shards from 2.5 m in front of the camera, bursting out past it, spinning. */
    private static void shards(Batch b, Scene s, double fr, double tan) {
        double t = (fr - 332) / 60.0;
        Vec3 right = vec(b.right), up = vec(b.up), fwd = vec(b.fwd);
        Vec3 origin = b.cam.add(fwd.scale(2.9));
        double fade = 1 - smooth((fr - 384) / 20);
        for (int i = 0; i < 46; i++) {
            double a = rnd(i, 31) * Math.PI * 2, out = 1.4 + 3.6 * rnd(i, 32), toward = 0.4 + 2.2 * rnd(i, 33);
            double start = rnd(i, 34) * 0.35;
            Vec3 dir = right.scale(Math.cos(a)).add(up.scale(Math.sin(a) * 0.75));
            Vec3 centre = origin.add(dir.scale(start + out * t)).subtract(fwd.scale(toward * t));
            double depth = centre.subtract(b.cam).dot(fwd);
            if (depth < 0.12) continue;
            // slivers, a few centimetres to a hand across (3 to 8% of the screen in the game)
            double size = 0.05 + 0.12 * rnd(i, 35);
            // its own frame, turning about a random axis
            double spin = (3 + 6 * rnd(i, 36)) * t + rnd(i, 37) * 6.28;
            Vec3 axis = new Vec3(rnd(i, 38) - 0.5, rnd(i, 39) - 0.5, rnd(i, 40) - 0.5).normalize();
            Vec3 ex = rotate(right, axis, spin), ey = rotate(up, axis, spin);
            Vec3[] p = new Vec3[5];
            for (int k = 0; k < 5; k++) {
                double ang = k * Math.PI * 2 / 5 + rnd(i, 41 + k) * 0.9, rad = size * (0.45 + 0.55 * rnd(i, 47 + k)) * (k % 2 == 0 ? 1.3 : 0.7);
                p[k] = centre.add(ex.scale(Math.cos(ang) * rad * 0.55)).add(ey.scale(Math.sin(ang) * rad * 2.0));
            }
            double light = fade * (0.6 + 0.4 * Math.abs(Math.sin(spin)));
            int col = alpha(i % 3 == 0 ? 0xC8B8FF : i % 3 == 1 ? 0x9CE8FF : 0xFFFFFF, 0.55 * fade);
            int rim = argb(0xFFFFFF, light);
            for (int k = 1; k < 4; k++) {
                // flat pieces with clean edges (pixel art: no texture gradients)
                b.quad("white", false, p[0], p[k], p[k + 1], p[k + 1], 0, 0, 1, 1, col);
                b.quad("white", true, p[0], p[k], p[k + 1], p[k + 1], 0, 0, 1, 1, argb(0xFFFFFF, light * 0.25));
            }
        }
        // bokeh rings and sparkles once the white has gone
        double after = frIn(fr, 340, 6) * (1 - smooth((fr - 390) / 14));
        // only a handful, small and soft, as in the game
        for (int i = 0; i < 4; i++) {
            Vec3 at = b.cam.add(fwd.scale(3 + 3 * rnd(i, 61))).add(right.scale((rnd(i, 62) * 2 - 1) * 2.6)).add(up.scale((rnd(i, 63) * 2 - 1) * 1.5));
            b.sprite("bokeh", true, at, 0.14 + 0.16 * rnd(i, 64), 0, argb(i == 0 ? mix(s.tera(), 0xFFFFFF, 0.5) : 0xFFFFFF, after * 0.3));
        }
        for (int i = 0; i < 34; i++) {
            Vec3 at = b.cam.add(fwd.scale(2 + 7 * rnd(i, 71))).add(right.scale((rnd(i, 72) * 2 - 1) * 3.5)).add(up.scale((rnd(i, 73) * 2 - 1) * 2));
            double tw = Math.max(0, Math.sin(t * (6 + 6 * rnd(i, 74)) + i));
            b.sprite("sparkle", true, at, 0.08 + 0.16 * rnd(i, 75), 0, argb(i % 3 == 0 ? s.tera() : 0xFFFFFF, after * tw));
        }
    }

    /** Turns v about the unit axis by angle (Rodrigues). */
    private static Vec3 rotate(Vec3 v, Vec3 axis, double angle) {
        double c = Math.cos(angle), sn = Math.sin(angle);
        return v.scale(c).add(axis.cross(v).scale(sn)).add(axis.scale(axis.dot(v) * (1 - c)));
    }

    /** The crown blazing in the Tera colour (from the break-out, and in the battle at strength), and the boss's body glitter. */
    private static void crown(Batch b, Scene s, double fr, double strength) {
        double h = s.bossH();
        // small and at the head, where Mega Showdown's crown sits: a bigger blaze over the head would hide the body along with the crown
        Vec3 crown = s.boss().add(0, h * 0.95, 0);
        double t = fr / 60.0;
        double breathe = 0.9 + 0.1 * Math.sin(t * 3.1);
        b.sprite("glow", true, crown, h * 0.2 * breathe, 0, argb(s.tera(), 0.4 * strength));
        b.sprite("glow", true, crown, h * 0.08, 0, argb(0xFFFFFF, 0.6 * strength));
        b.sprite("flare", true, crown, h * 0.3 * breathe, Math.sin(t * 0.7) * 0.15, argb(0xFFFFFF, 0.6 * strength));
        for (int i = 0; i < 10; i++) {
            double a = rnd(i, 81) * Math.PI * 2, r = s.bossW() * (0.35 + 0.5 * rnd(i, 82));
            Vec3 at = s.boss().add(Math.cos(a) * r, h * (0.1 + 1.0 * rnd(i, 83)), Math.sin(a) * r);
            double tw = Math.max(0, Math.sin(t * (2.5 + 3 * rnd(i, 84)) + i * 2.1));
            b.sprite("sparkle", true, at, h * (0.05 + 0.05 * rnd(i, 85)), 0, argb(i % 2 == 0 ? s.tera() : 0xFFFFFF, tw * strength));
        }
    }

    // ---- the raid cheer's light ----

    /** The cheer's pixel grid: texels down the screen (one size for all of its light), and where its light is drawn: this far behind the
     *  trainer (the backdrop, hidden by their body) and in front of them (the streaks, the ring, the sparkles), blocks. */
    private static final int CHEER_ROWS = 108;
    private static final double CHEER_BEHIND = 0.6, CHEER_BEFORE = 0.8;
    /** The kinds' colours (SvRaidCheer.ATTACK, DEFENCE, HEAL): the backdrop's (bk), the rings' (ring02) and the palest (shock). */
    private static final int[] CHEER_BACK = {0xE02A30, 0x2060F0, 0x12B08A}, CHEER_RING = {0xFF4848, 0x4878FF, 0x40F09A}, CHEER_PALE = {0xFFDAD4, 0xD4E4FF, 0xC8FFDC};
    /** The small bursts' rainbow streaks, from the middle out (cpt_1_circle0019s). */
    private static final int[] CHEER_RAINBOW = {0x8040E0, 0x3868FF, 0x30D0F0, 0x48F070, 0xE8E838, 0xFF8028, 0xFF3838};
    /** The particles' size over their life (t, size): the rays' and rings', and the backdrop's. */
    private static final double[] CHEER_GROW = {0, 0, 0.16, 0.39, 0.33, 0.69, 0.64, 0.9, 1, 1}, CHEER_GROW_BACK = {0, 0.33, 0.17, 0.63, 0.39, 0.84, 0.69, 0.95, 1, 1};

    /** A picture of light on the cheer's grid: how much red, green and blue each texel adds (0 to 1 and over), about the trainer's
     *  chest (cx, cy, texels from the screen's top left; ppb texels a block at the trainer). Angles anticlockwise from the right. */
    private static final class Light {
        final int cols, rows;
        final double ppb, cx, cy;
        final double[] px;

        Light(int cols, int rows, double ppb, double cx, double cy) {
            this.cols = cols;
            this.rows = rows;
            this.ppb = ppb;
            this.cx = cx;
            this.cy = cy;
            this.px = new double[cols * rows * 3];
        }

        void add(int x, int y, int rgb, double k) {
            if (x < 0 || y < 0 || x >= cols || y >= rows || k <= 0) return;
            int i = (y * cols + x) * 3;
            px[i] += (rgb >> 16 & 255) / 255.0 * k;
            px[i + 1] += (rgb >> 8 & 255) / 255.0 * k;
            px[i + 2] += (rgb & 255) / 255.0 * k;
        }

        /** A soft round glow r blocks out, in flat steps. */
        void glow(double r, int rgb, double k) {
            if (k <= 0.01) return;
            for (int y = 0; y < rows; y++)
                for (int x = 0; x < cols; x++) {
                    double d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy) / (r * ppb);
                    if (d < 1) add(x, y, rgb, Math.round(Math.min(0.8, Math.pow(1 - d, 1.25) * k * 1.3) * 16) / 16.0);
                }
        }

        /** A ring r blocks out: white-hot to half a width core, then its colour fading over soft more, both ways. */
        void ring(double r, double core, double soft, int pale, int rgb, double k) {
            if (k <= 0.01) return;
            for (int y = 0; y < rows; y++)
                for (int x = 0; x < cols; x++) {
                    double d = Math.abs(Math.hypot(x + 0.5 - cx, y + 0.5 - cy) / ppb - r) - core;
                    if (d >= soft) continue;
                    if (d < 0) add(x, y, 0xFFFFFF, k);
                    else {
                        double f = 1 - d / soft;
                        add(x, y, rgb, Math.round(f * k * 8) / 8.0);
                        if (f > 0.75) add(x, y, pale, k * 0.3);
                    }
                }
        }

        /** A streak out along angle a from r0 to r1 blocks, thick texels at its thickest (a third of the way out; pointed at the ends),
         *  its colours from the inner end to the outer. */
        void ray(double a, double r0, double r1, double thick, double k, int... colours) {
            if (k <= 0.02 || r1 <= r0) return;
            double c = Math.cos(a), sn = -Math.sin(a), len = (r1 - r0) * ppb;
            boolean flat = Math.abs(c) >= Math.abs(sn);
            int n = Math.max(1, (int) Math.round(len * Math.max(Math.abs(c), Math.abs(sn))));
            for (int i = 0; i <= n; i++) {
                double u = (i + 0.5) / (n + 1), r = r0 * ppb + len * u, taper = u < 0.35 ? u / 0.35 : (1 - u) / 0.65;
                int x = (int) Math.floor(cx + c * r), y = (int) Math.floor(cy + sn * r), w = Math.max(1, (int) Math.round(thick * taper));
                int rgb = colours[Math.min(colours.length - 1, (int) (u * colours.length))];
                for (int j = 0; j < w; j++) add(flat ? x : x + j - w / 2, flat ? y + j - w / 2 : y, rgb, k * (0.45 + 0.55 * taper));
            }
        }

        /** A four-pointed star, its arms n texels long. */
        void star(double bx, double by, int n, int rgb, double k) {
            if (k <= 0.05) return;
            int x = (int) Math.floor(cx + bx * ppb), y = (int) Math.floor(cy - by * ppb);
            add(x, y, 0xFFFFFF, k);
            for (int i = 1; i <= n; i++) {
                double f = k * (1 - (i - 1.0) / n);
                for (int s = -1; s <= 1; s += 2) {
                    add(x + s * i, y, rgb, f);
                    add(x, y + s * i, rgb, f);
                }
            }
            if (n >= 3) for (int s = 0; s < 4; s++) add(x + (s & 1) * 2 - 1, y + (s & 2) - 1, rgb, k * 0.6);
        }

        /** Its texels' flat colours (layer), in 16 steps a channel. */
        int[] image() {
            int[] out = new int[cols * rows];
            for (int i = 0; i < out.length; i++) {
                int r = step((int) Math.round(Math.min(1, px[i * 3]) * 255)), g = step((int) Math.round(Math.min(1, px[i * 3 + 1]) * 255)), b = step((int) Math.round(Math.min(1, px[i * 3 + 2]) * 255));
                if ((r | g | b) != 0) out[i] = 0xFF000000 | r << 16 | g << 8 | b;
            }
            return out;
        }
    }

    /** The piecewise straight line through (t, value) pairs. */
    private static double along(double t, double[] keys) {
        for (int i = 2; i < keys.length; i += 2)
            if (t <= keys[i]) return keys[i - 1] + (keys[i + 1] - keys[i - 1]) * clamp01((t - keys[i - 2]) / (keys[i] - keys[i - 2]));
        return keys[keys.length - 1];
    }

    /** The raid cheer's light round the cheering trainer, at the cheer's frame fr (SvRaidCheerShow), from the game's own effects
     *  (effect/battle_ej/ej_raid_cheer, ej_raid_cheer_soft / powerful / cheerful _TR02 at frames 60 and 76 and _TR01 at 114: their
     *  emitters' sizes, lives, size and fade curves and colours): a glow behind them, streaks and broken dashes flying out over them,
     *  then the ring opening in front with its spikes, stars and dust. Pixel art on one grid, the space round the trainer only. */
    static void cheer(RenderLevelStageEvent context, Vec3 feet, double fr, int kind, double lens) {
        if (cheerFailed || fr < 60 || fr > 160) return;
        try {
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            Batch b = new Batch(context.getCamera().getPosition(), new Vector3f(camera.getLookVector()), new Vector3f(camera.getUpVector()));
            Vec3 chest = feet.add(0, 1.3, 0).subtract(b.cam);
            double depth = chest.dot(vec(b.fwd)), tan = Math.tan(Math.toRadians(lens) / 2), aspect = aspect();
            if (depth < 0.6) return;
            int rows = CHEER_ROWS, cols = (int) Math.round(rows * aspect);
            double ppb = rows / (2 * depth * tan), cx = cols / 2.0 + chest.dot(vec(b.right)) * ppb, cy = rows / 2.0 - chest.dot(vec(b.up)) * ppb;
            Light back = new Light(cols, rows, ppb, cx, cy), front = new Light(cols, rows, ppb, cx, cy);
            cheerBurst(back, front, fr - 60, kind, 0);
            cheerBurst(back, front, fr - 76, kind, 1);
            cheerRing(back, front, fr - 114, kind);
            layer(b, true, depth + CHEER_BEHIND, tan, aspect, cols, rows, back.image());
            layer(b, true, Math.max(0.3, depth - CHEER_BEFORE), tan, aspect, cols, rows, front.image());
            b.submit(context, 40);
        } catch (RuntimeException e) {
            cheerFailed = true;
            RaidDenPlus.LOGGER.warn("Raid cheer effect failed to draw and is turned off", e);
        }
    }

    /** One of the first two bursts (_TR02, 30 frames, its size 0.78): the backdrop (3.5 m across), the streaks (3.2 m) and the dashes
     *  (2 m), q frames in. */
    private static void cheerBurst(Light back, Light front, double q, int kind, int seed) {
        if (q < 0 || q > 30) return;
        double t = q / 30, grow = along(t, CHEER_GROW);
        back.glow(1.58 * along(t, CHEER_GROW_BACK), CHEER_BACK[kind], Math.min(1, q / 3) * (1 - t * t) * 1.2);
        cheerRays(front, 1.45 * grow, along(t, new double[] {0, 0, 0.12, 1, 0.6, 1, 0.8, 0.35, 1, 0}), kind, seed);
        // the dashes: pieces of a ring with short bars across them
        double dash = 0.8 * Math.min(1, q / 2) * (1 - smooth((t - 0.6) / 0.4)), r = 0.9 * grow;
        for (int i = 0; i < 10; i++) {
            double a = (i + 0.2 + 0.6 * rnd(i, 400 + seed)) / 10 * Math.PI * 2, at = r * (0.92 + 0.16 * rnd(i, 402 + seed));
            for (int j = -2; j <= 2; j++) {
                double out = (0.03 + 0.05 * rnd(i * 5 + j, 404 + seed)) * (0.4 + 0.6 * grow), aj = a + j * 0.055;
                if (j != 0) front.ray(aj, at - out, at + out, 1, dash, CHEER_PALE[kind]);
            }
            for (int j = -8; j <= 8; j++) {
                double aj = a + j * 0.019;
                front.add((int) Math.floor(front.cx + Math.cos(aj) * at * front.ppb), (int) Math.floor(front.cy - Math.sin(aj) * at * front.ppb), CHEER_RING[kind], dash);
            }
        }
    }

    /** The prism emitter: 56 streaks of mixed lengths round a disc r blocks out, half of them rainbows, half the cheer's light. */
    private static void cheerRays(Light l, double r, double k, int kind, int seed) {
        for (int i = 0; i < 56; i++) {
            if (rnd(i / 2, 418 + seed) < 0.2) continue;   // gaps between its bunches
            double a = (i + 1.8 * rnd(i, 410 + seed)) / 56 * Math.PI * 2, in = r * (0.4 + 0.3 * rnd(i, 412 + seed)), out = r * (0.62 + 0.38 * Math.pow(rnd(i, 414 + seed), 0.7));
            if (i % 2 == 0) l.ray(a, in, out, 2.4, k * (0.55 + 0.45 * rnd(i, 416 + seed)), CHEER_RAINBOW);
            else l.ray(a, in, out, 2, k * (0.5 + 0.5 * rnd(i, 416 + seed)), CHEER_RING[kind], CHEER_PALE[kind], CHEER_PALE[kind], CHEER_RING[kind]);
        }
    }

    /** The last burst (_TR01, its size 1.2), q frames in: the backdrop and fainter streaks over 40 frames; the ring over 35 (ring01 the
     *  thick one, gone by 0.6 of it; ring02 the thin line left hanging); the spikes (shock) over 22; stars and dust (tubu, dust). */
    private static void cheerRing(Light back, Light front, double q, int kind) {
        if (q < 0 || q > 46) return;
        int ring = CHEER_RING[kind], pale = CHEER_PALE[kind];
        if (q < 40) {
            double t = q / 40;
            back.glow(2.44 * along(t, CHEER_GROW_BACK), CHEER_BACK[kind], Math.min(1, q / 3) * (1 - t * t * t) * 1.15);
            cheerRays(front, 1.81 * along(t, CHEER_GROW), 0.35 * frIn(q, 8, 4) * (1 - smooth((t - 0.55) / 0.35)), kind, 2);
        }
        double go = q < 35 ? along(q / 35, CHEER_GROW) : 1, r = 1.3 * go;
        double hot = frIn(q, 0.5, 1.5) * (1 - smooth((q - 11) / 10));
        front.ring(r, along(q, new double[] {0, 0.015, 4, 0.03, 7, 0.06, 11, 0.08, 16, 0.05, 20, 0.01}), 0.05 + 0.14 * clamp01(q / 8), pale, ring, hot);
        // the thin line left at the picture's edge, breaking up at the last
        double line = frIn(q, 8, 5) * (1 - smooth((q - 30) / 6));
        if (line > 0.02) {
            int n = (int) Math.ceil(Math.PI * 2 * r * front.ppb * 1.5), last = -1;
            for (int i = 0; i < n; i++) {
                double a = i * Math.PI * 2 / n;
                if (rnd((int) (a * 8), 420) < (q - 25) / 10) continue;
                int x = (int) Math.floor(front.cx + Math.cos(a) * r * front.ppb), y = (int) Math.floor(front.cy - Math.sin(a) * r * front.ppb), cell = y * 4096 + x;
                if (cell != last) front.add(x, y, pale, line * 0.75);
                last = cell;
            }
        }
        // the spikes: eight bunches of long pointed ones, out through the ring at the camera
        if (q < 22) {
            double k = frIn(q, 2.5, 1.5) * (1 - smooth((q - 12) / 9));
            for (int i = 0; i < 26; i++) {
                double a = (i % 8 + 0.25 + 0.4 * rnd(i % 8, 430)) / 8 * Math.PI * 2 + (rnd(i, 432) - 0.5) * 0.3, from = r * (0.88 + 0.3 * rnd(i, 434));
                front.ray(a, from, from + (0.16 + 0.42 * rnd(i, 436)) * Math.min(1, q / 7), 3, k, pale, 0xFFFFFF, pale, ring);
            }
            // two loose ones, slower, off to the sides
            for (int i = 0; i < 2; i++) front.ray(i == 0 ? Math.PI + 0.3 : -0.25, 0.5 + 0.03 * q, 0.95 + 0.04 * q, 4, k, ring, pale, pale, ring);
        }
        // the stars: big four-pointed ones, twinkling as they drift out
        for (int i = 0; i < 24; i++) {
            double from = 1 + 7 * rnd(i, 440), life = 14 + 24 * rnd(i, 441), u = (q - from) / life;
            if (u < 0 || u > 1) continue;
            double a = rnd(i, 442) * Math.PI * 2, d = (0.45 + 0.85 * rnd(i, 443)) * (0.75 + 0.35 * (1 - Math.pow(1 - u, 2)));
            double tw = Math.sin(u * Math.PI) * (0.65 + 0.35 * Math.sin(q * 0.9 + i * 2.1));
            front.star(Math.cos(a) * d * 1.25, Math.sin(a) * d, 2 + (int) (4 * rnd(i, 444) * Math.sin(u * Math.PI) + 0.5), i % 3 == 0 ? ring : 0xFFFFFF, tw);
        }
        // the dust: single texels, close round the trainer at first, carried out
        for (int i = 0; i < 130; i++) {
            double from = 5 * rnd(i, 450), life = 16 + 28 * rnd(i, 451), u = (q - from) / life;
            if (u < 0 || u > 1) continue;
            double a = rnd(i, 452) * Math.PI * 2, d = (0.15 + 1.35 * Math.sqrt(rnd(i, 453))) * (0.45 + 0.55 * (1 - Math.pow(1 - u, 2)));
            front.add((int) Math.floor(front.cx + Math.cos(a) * d * 1.15 * front.ppb), (int) Math.floor(front.cy - Math.sin(a) * d * front.ppb), i % 4 == 0 ? 0xFFFFC0 : i % 2 == 0 ? pale : ring,
                    Math.min(1, (1 - u) * 2.2) * (0.5 + 0.5 * rnd(i + 130 * (int) (q / 3), 454)));
        }
        // and what the ring throws off
        if (q > 6 && q < 24) for (int i = 0; i < 80; i++) {
            double a = (0.5 * (i % 4) + 0.35 + (rnd(i, 460) - 0.5) * 0.34) * Math.PI, d = r * (0.95 + 0.28 * rnd(i, 461));
            front.add((int) Math.floor(front.cx + Math.cos(a) * d * front.ppb), (int) Math.floor(front.cy - Math.sin(a) * d * front.ppb), pale, (1 - smooth((q - 14) / 10)) * (0.3 + 0.7 * rnd(i + 80 * (int) (q / 2), 462)));
        }
    }

    /** c08_concentrated: white speed lines in from the screen's edges, 2.6 m in front of the camera, new every two frames. */
    private static void speedLines(Batch b, double fr, double tan, double from, double in, double out, double to) {
        double fade = frIn(fr, from, in) * (1 - smooth((fr - out) / (to - out)));
        int step = (int) (fr / 2);
        double d = 2.6;
        Vec3 c = b.cam.add(vec(b.fwd).scale(d));
        double halfH = d * tan, halfW = halfH * 16 / 9.0, diag = Math.hypot(halfH, halfW);
        Vec3 right = vec(b.right), up = vec(b.up);
        for (int i = 0; i < 48; i++) {
            double a = rnd(step * 64 + i, 111) * Math.PI * 2;
            Vec3 dir = right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            // from just past the screen's edge in this direction, inwards
            double edge = Math.min(Math.abs(halfW / Math.max(1e-4, Math.abs(Math.cos(a)))), Math.abs(halfH / Math.max(1e-4, Math.abs(Math.sin(a)))));
            double inner = edge * (0.55 + 0.35 * rnd(step * 64 + i, 112));
            Vec3 a0 = c.add(dir.scale(Math.min(diag * 1.1, edge * 1.08))), a1 = c.add(dir.scale(inner));
            b.streak("speed", true, a0, a1, halfH * (0.006 + 0.01 * rnd(step * 64 + i, 113)), argb(0xFFFFFF, fade * (0.5 + 0.5 * rnd(step * 64 + i, 114))));
        }
    }

    // ---- a Max raid's Dynamax chance (compat.MaxSignalShow) ----

    /** Sword's Dynamax energy (eg_trainer_turn_action's emitters: deep crimson 0.78 0 0.26 and 0.82 0 0.31, crimson 1 0 0.35 to 0.43,
     *  pink 1 0.22 0.46, a hot red-orange 1 0.19 0 in the charge's cores), as flat pixel colours. */
    static final int SIGNAL_DEEP = 0xC70045, SIGNAL_CRIMSON = 0xFF005E, SIGNAL_PINK = 0xFF3875, SIGNAL_HOT = 0xFF3A10, SIGNAL_WHITE = 0xFFE8F0;
    /** Frames of the scene (eg_signal01.bseq, 60 a second): the fill round the trainer from 2, the charge into the band from 36, the
     *  flash at the band at 61, the end at 167. */
    static final double SIGNAL_FILL = 2, SIGNAL_CHARGE = 36, SIGNAL_FLASH = 61, SIGNAL_END = 167;

    /** The Dynamax energy round a Max raid's trainer whose chance it is, at the scene's frame fr: feet, the band's wrist (hand), the
     *  body's facing (yaw, degrees) and the trainer's size (scale, 1 a grown player). Pixel art in Minecraft's own texels, in the
     *  space round the trainer only (no whole-screen tint or flash):
     *  <ul>
     *  <li>the fill (eg_trainer_turn_action_fill: its flowing streams, from frame 2): streams of crimson rising round the trainer's
     *      feet and drawing in towards them as they rise, pink at their heads, fading in over 18 frames and out over the last 37;</li>
     *  <li>the charge (charge01 on the right hand, from 36: its ribbons, grains and a growing core): ribbons spiralling in to the band
     *      from up to 1.4 blocks off, white-pink heads and crimson tails, a crimson glow on the band growing with them;</li>
     *  <li>the flash (flash01 on the right hand, at 61: its rings, cross glint, fast glow and powder balls): a white-pink core, a
     *      four-pointed glint, two rings opening round the band (the thick one fast, the thin one slower) and sparks thrown out;</li>
     *  <li>after it the band keeps a small pulsing glow, a few motes rising off it, until the end.</li>
     *  </ul> */
    static void signal(RenderLevelStageEvent context, Vec3 feet, Vec3 hand, float yaw, double scale, double fr) {
        if (signalFailed || fr < 0 || fr > SIGNAL_END) return;
        try {
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            Batch b = new Batch(context.getCamera().getPosition(), new Vector3f(camera.getLookVector()), new Vector3f(camera.getUpVector()));
            b.plain = true;
            double t = WORLD_TEXEL, k = Math.max(0.6, scale);
            signalFill(b, feet, k, fr, t);
            signalCharge(b, hand, k, fr, t);
            signalFlash(b, hand, k, fr - SIGNAL_FLASH, t);
            if (fr >= SIGNAL_FLASH) {
                double end = 1 - smooth((fr - 145) / 22), pulse = 0.5 + 0.5 * Math.sin(fr * 0.35);
                b.sprite("glow", true, hand, (0.09 + 0.025 * pulse) * k, 0, argb(SIGNAL_CRIMSON, 0.85 * end));
                b.dot(true, hand, t, argb(SIGNAL_PINK, end));
                for (int i = 0; i < 8; i++) {
                    double life = 26 + 14 * rnd(i, 520), u = ((fr - SIGNAL_FLASH + i * 7) % life) / life;
                    Vec3 p = hand.add((rnd(i, 521) - 0.5) * 0.22 * k, u * 0.45 * k, (rnd(i, 522) - 0.5) * 0.22 * k);
                    b.dot(true, p, t, argb(i % 3 == 0 ? SIGNAL_WHITE : SIGNAL_PINK, end * Math.sin(u * Math.PI)));
                }
            }
            b.submit(context, 44);
        } catch (RuntimeException e) {
            signalFailed = true;
            RaidDenPlus.LOGGER.warn("Dynamax energy effect failed to draw and is turned off", e);
        }
    }

    private static void signalFill(Batch b, Vec3 feet, double k, double fr, double t) {
        double on = smooth((fr - SIGNAL_FILL) / 18) * (1 - smooth((fr - 130) / 37));
        if (on <= 0.01) return;
        double tall = 2.3 * k;
        for (int i = 0; i < 26; i++) {
            double a = (i + 0.6 * rnd(i, 500)) / 26 * Math.PI * 2, r0 = (0.55 + 0.45 * rnd(i, 501)) * k;
            double period = 38 + 30 * rnd(i, 502), u = ((fr - SIGNAL_FILL + period * rnd(i, 503)) % period) / period;
            double rise = u * tall;
            for (int j = 0; j < 9; j++) {
                double h = rise - j * t;
                if (h < 0) break;
                double r = r0 * (1 - 0.38 * h / tall), wob = Math.sin(fr * 0.18 + i * 1.7 + h * 3) * 0.05 * k;
                Vec3 p = feet.add(Math.cos(a) * r + Math.cos(a + 1.57) * wob, h, Math.sin(a) * r + Math.sin(a + 1.57) * wob);
                double fade = on * (1 - j / 9.0) * (1 - smooth((h / tall - 0.7) / 0.3));
                int c = j == 0 ? SIGNAL_PINK : j < 3 ? SIGNAL_CRIMSON : SIGNAL_DEEP;
                b.dot(true, p, t, argb(c, fade));
            }
        }
    }

    private static void signalCharge(Batch b, Vec3 hand, double k, double fr, double t) {
        if (fr < SIGNAL_CHARGE || fr > SIGNAL_FLASH + 14) return;
        double grow = smooth((fr - SIGNAL_CHARGE) / (SIGNAL_FLASH - SIGNAL_CHARGE)) * (1 - smooth((fr - SIGNAL_FLASH) / 6));
        b.sprite("glow", true, hand, (0.04 + 0.12 * grow) * k, 0, argb(SIGNAL_CRIMSON, 0.9 * grow + 0.1));
        b.sprite("glow", true, hand, (0.02 + 0.05 * grow) * k, 0, argb(SIGNAL_HOT, 0.8 * grow));
        for (int i = 0; i < 18; i++) {
            double start = SIGNAL_CHARGE + 16 * rnd(i, 510), life = 12 + 9 * rnd(i, 511), u = (fr - start) / life;
            if (u < 0 || u > 1.25) continue;
            double th = rnd(i, 512) * Math.PI * 2, ph = Math.acos(2 * rnd(i, 513) - 1) * 0.8, r0 = (0.8 + 0.6 * rnd(i, 514)) * k, spin = 2.4 + 1.2 * rnd(i, 515);
            for (int j = 0; j < 10; j++) {
                double uj = Math.min(1, u) - j * 0.035;
                if (uj < 0) break;
                double r = r0 * Math.pow(1 - uj, 1.3), a = th + spin * uj;
                Vec3 p = hand.add(Math.cos(a) * Math.sin(ph) * r, Math.cos(ph) * r * 0.8, Math.sin(a) * Math.sin(ph) * r);
                double fade = (1 - j / 10.0) * Math.min(1, u * 5) * (1 - smooth((u - 1) / 0.25));
                int c = j == 0 ? SIGNAL_WHITE : j < 3 ? SIGNAL_PINK : SIGNAL_CRIMSON;
                b.dot(true, p, t, argb(c, fade));
            }
        }
    }

    private static void signalFlash(Batch b, Vec3 hand, double k, double q, double t) {
        if (q < 0 || q > 40) return;
        if (q < 10) {
            double c = 1 - q / 10;
            b.sprite("glow", true, hand, (0.26 - 0.012 * q) * k, 0, argb(SIGNAL_PINK, c));
            b.sprite("glow", true, hand, 0.12 * k, 0, argb(SIGNAL_WHITE, c));
        }
        if (q < 20) b.sprite("flare", true, hand, (0.1 + 0.42 * (1 - q / 20)) * k, 0, argb(q < 6 ? SIGNAL_WHITE : SIGNAL_PINK, 1 - smooth((q - 8) / 12)));
        Vec3 right = vec(b.right), up = vec(b.up);
        if (q < 24) signalRing(b, hand, right, up, (0.08 + 0.55 * (1 - Math.pow(1 - q / 24, 3))) * k, 1, argb(SIGNAL_PINK, 1 - q / 24), t);
        if (q >= 2 && q < 32) signalRing(b, hand, right, up, (0.05 + 0.8 * (1 - Math.pow(1 - (q - 2) / 30, 2))) * k, 2, argb(SIGNAL_CRIMSON, 0.8 * (1 - (q - 2) / 30)), t);
        for (int i = 0; i < 20; i++) {
            double th = rnd(i, 530) * Math.PI * 2, ph = Math.acos(2 * rnd(i, 531) - 1), d = (0.15 + 0.55 * rnd(i, 532)) * (1 - Math.pow(1 - Math.min(1, q / 30), 2)) * k;
            Vec3 p = hand.add(Math.cos(th) * Math.sin(ph) * d, Math.cos(ph) * d - 0.0004 * q * q, Math.sin(th) * Math.sin(ph) * d);
            b.dot(true, p, t, argb(i % 2 == 0 ? SIGNAL_WHITE : SIGNAL_PINK, 1 - q / 36));
        }
    }

    /** A ring of texels round c facing the camera, radius r, every step-th texel. */
    private static void signalRing(Batch b, Vec3 c, Vec3 right, Vec3 up, double r, int step, int argb, double t) {
        int n = Math.max(8, (int) Math.ceil(Math.PI * 2 * r / t));
        for (int i = 0; i < n; i += step) {
            double a = i * Math.PI * 2 / n;
            b.dot(true, c.add(right.scale(Math.cos(a) * r)).add(up.scale(Math.sin(a) * r)), t, argb);
        }
    }
}
