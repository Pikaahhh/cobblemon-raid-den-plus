package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.maxmove.MaxMoveFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Client side of the acts that are thrown or fired. */
public final class ActsShotClient {
    static final class Played {
        final HandFx.Use use;
        final double start;
        final int on;

        Played(String script, int num, int type, int on, double charge, double now) {
            this(script, num, type, on, charge, now, (long) (now * 1000) * 31 + num);
        }

        Played(String script, int num, int type, int on, double charge, double now, long seed) {
            use = new HandFx.Use(script, num, type, true, false, true, seed, HandFx.effect(script, num, false, true));
            use.charge = charge;
            if (charge <= 0) use.release = 0;
            this.on = on;
            start = now;
        }

        HandFx.Shot shot(double now, Vec3 at, Vec3 way, double radius, double life, double floor) {
            HandFx.Shot s = new HandFx.Shot(use.shots.size() + 1, now - start, new double[]{at.x, at.y, at.z},
                    new double[]{way.x, way.y, way.z}, radius, life, 0, floor, true);
            use.shots.add(s);
            return s;
        }

        boolean draw(double now, MaxMoveFx.Painter p) {
            Entity e = on < 0 || Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(on);
            if (on >= 0 && e == null || now - start > use.fx.length(use)) return false;
            if (e != null) {
                use.user = HandFxClient.body(e);
            } else {
                double[] at = use.shots.isEmpty() ? new double[3] : use.shots.getLast().from;
                use.user = new MaxMoveFx.Body(at[0], at[1], at[2], 1.8, 0.6);
            }
            p.clock = now - start;
            p.phase = 0;
            use.fx.draw(use, now - start, p);
            return true;
        }
    }

    private static final List<Played> PLAYED = new ArrayList<>();
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));

    private ActsShotClient() {
    }

    static void add() {
        view("curse", ActsShotClient::curse, () -> {
        });
        view("watershuriken", ActsShotClient::shuriken, () -> {
            phase = 0;
            water = null;
            SMALL.clear();
        });
        view("twister", ActsShotClient::twister, WINDS::clear);
        view("lusterpurge", ActsShotClient::luster, () -> {
            lit = 0;
            RINGS.clear();
        });
        view("rockblast", ActsShotClient::rock, () -> {
            FALLING.clear();
            ROCKS.clear();
            LANDING.clear();
        });
        HandFxClient.EXTRAS.add(new HandFxClient.Extra() {
            @Override
            public boolean on() {
                return !PLAYED.isEmpty() || !SMALL.isEmpty() || phase != 0 || lit != 0 || !RINGS.isEmpty() || !ROCKS.isEmpty()
                        || !LANDING.isEmpty();
            }

            @Override
            public void draw(double now, MaxMoveFx.Painter p) {
                winds(now);
                PLAYED.removeIf(each -> !each.draw(now, p));
                thrown(now, p);
                smalls(now, p);
                light(now, p);
                rocks(now, p);
                BUFFERS.endBatch();
            }
        });
    }

    private static void view(String move, Consumer<MegaFightNet.Fx> handle, Runnable clear) {
        BossActsClient.add(move, new BossActsClient.View() {
            @Override
            public void handle(MegaFightNet.Fx fx) {
                handle.accept(fx);
            }

            @Override
            public void clear() {
                PLAYED.clear();
                clear.run();
            }
        });
    }

    private static Vec3 at(MegaFightNet.Fx fx) {
        return new Vec3(fx.x(), fx.y(), fx.z());
    }

    private static Vec3 way(MegaFightNet.Fx fx) {
        return new Vec3(fx.dx(), fx.dy(), fx.dz());
    }

    private static double eased(double k) {
        k = Mth.clamp(k, 0, 1);
        return k * k * (3 - 2 * k);
    }

    private static Vec3 vec(double[] v) {
        return new Vec3(v[0], v[1], v[2]);
    }

    private static final int GHOST = 7;
    private static final int WATER = 10;
    private static final int DRAGON = 15;
    private static final int PSYCHIC = 13;
    private static final int ROCK = 5;
    private static @Nullable Played nail;

    private static void curse(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        switch (fx.target()) {
            case CurseAct.GATHER -> PLAYED.add(nail = new Played("curse", 174, GHOST, fx.user(), fx.ticks() / 20.0, now));
            case CurseAct.LAND -> {
                if (nail != null) nail.use.release = now - nail.start;
                nail = null;
            }
            case CurseAct.ON -> {
                Played p = new Played("curse", 174, GHOST, Math.round(fx.grow()), 0, now);
                PLAYED.add(p);
            }
            default -> {
            }
        }
    }

    private static int phase;
    private static int thrower = -1;
    private static double since, thrownAt, lineAt, lineFor;
    private static Vec3 lineFrom = Vec3.ZERO;
    private static Vec3 lineWay = Vec3.ZERO;
    private static @Nullable Played water;
    private static boolean broken;
    private static final double OFF = 0.4;
    private static final double TURNS = 0.45;
    private static final double RIDES = 69.7;
    private static final double TURNS_AT = 34.8;
    private static final double BLADES = 31.5;
    private static final String BONE = "shuriken";
    private static final double SPINS = 900;
    private static final double TIPS = 12;

    private record Small(Vec3 from, Vec3 way, double at, double lasts, Played water) {
    }

    private static final Map<Integer, Small> SMALL = new HashMap<>();

    private static void small(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        Small was = SMALL.remove(fx.flags());
        if (was != null) end(was.water, now);
        if (fx.ticks() <= 0) return;
        Vec3 from = at(fx);
        Vec3 way = way(fx).scale(20);
        Played p = new Played("watershuriken@small", 594, WATER, -1, 0, now, fx.flags() * 7919L);
        double lasts = fx.ticks() / 20.0;
        p.shot(now, from, way, fx.radius(), lasts, from.y - ShurikenAct.HIGH);
        PLAYED.add(p);
        SMALL.put(fx.flags(), new Small(from, way, now, lasts, p));
    }

    private static void shuriken(MegaFightNet.Fx fx) {
        if (fx.target() == ShurikenAct.SMALL) {
            small(fx);
            return;
        }
        double now = HandFxClient.now();
        int was = phase;
        phase = fx.target();
        thrower = fx.user();
        if (phase != was) since = now;
        if (phase == ShurikenAct.WIND) broken = false;
        if (phase != ShurikenAct.FLY && phase != ShurikenAct.HOME) {
            if (water != null) end(water, now);
            water = null;
            return;
        }
        if (was != ShurikenAct.FLY && was != ShurikenAct.HOME) thrownAt = now;
        lineAt = now;
        lineFrom = at(fx);
        lineWay = way(fx).scale(20);
        lineFor = fx.grow() / 20.0;
        if (water == null) {
            PLAYED.add(water = new Played("watershuriken@act", 594, WATER, fx.user(), 0, now));
        } else {
            end(water, now);
        }
        water.shot(now, lineFrom, lineWay, fx.radius(), Math.max(0.05, lineFor), lineFrom.y - ShurikenAct.HIGH);
    }

    private static void end(Played p, double now) {
        for (HandFx.Shot s : p.use.shots) {
            if (s.spent < 0 && s.at + s.life > now - p.start) s.spent = now - p.start;
        }
    }

    private static boolean off(double now) {
        return phase == ShurikenAct.FLY || phase == ShurikenAct.HOME || phase == ShurikenAct.CAUGHT && now - since < OFF;
    }

    public static float turned(PokemonEntity e) {
        if (phase < ShurikenAct.FLY || broken || e.getId() != thrower) return 0;
        double now = HandFxClient.now();
        return (float) (Math.PI * (phase == ShurikenAct.CAUGHT ? 1 - eased((now - since) / TURNS) : eased((now - thrownAt) / TURNS)));
    }

    public static double turnsAt(PokemonEntity e) {
        return TURNS_AT * scale(e);
    }

    private static double scale(PokemonEntity e) {
        Pokemon p = e.getPokemon();
        return p.getForm().getBaseScale() * p.getScaleModifier() / 16;
    }

    public static @Nullable ModelPart gone(PokemonEntity e) {
        if (phase == 0 || broken || e.getId() != thrower || !off(HandFxClient.now())) return null;
        return bone(e);
    }

    public static void hides(PosableState state) {
        if (phase == 0 || !(MegaFightAnims.entity(state) instanceof PokemonEntity e)) return;
        ModelPart part = gone(e);
        if (part != null) part.visible = false;
    }

    private static @Nullable ModelPart bone(PokemonEntity e) {
        PosableModel model = e.getDelegate() instanceof PosableState state ? state.getCurrentModel() : null;
        return model == null ? null : model.getRelevantPartsByName().get(BONE);
    }

    private static void thrown(double now, MaxMoveFx.Painter p) {
        Minecraft mc = Minecraft.getInstance();
        if (phase == 0 || broken || !off(now) || mc.level == null || !(mc.level.getEntity(thrower) instanceof PokemonEntity e)
                || !(e.getDelegate() instanceof PosableState state))
            return;
        ModelPart part = bone(e);
        if (part == null) return;
        double s = scale(e);
        double out = ShurikenAct.WIDE * 1.1 / (BLADES * s);
        double high = RIDES * s;
        Vec3 pos;
        Vec3 home = HandFxClient.body(e).feet() instanceof double[] f ? vec(f) : e.position();
        double grown;
        if (phase == ShurikenAct.CAUGHT) {
            double k = eased((now - since) / OFF);
            pos = home.add(0, Mth.lerp(k, ShurikenAct.HIGH, high), 0);
            grown = Mth.lerp(k, out, 1);
        } else {
            double k = eased((now - thrownAt) / OFF);
            pos = lineFrom.add(lineWay.scale(Math.min(now - lineAt, lineFor))).add(0, (high - ShurikenAct.HIGH) * (1 - k), 0);
            grown = Mth.lerp(k, 1, out);
        }
        PartPose was = part.storePose();
        boolean seen = part.visible;
        try {
            spins(part, e, state, p, pos, (float) (s * 16 * grown), now, Math.min(1, (now - thrownAt) / OFF));
        } catch (RuntimeException x) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Mega fight: Greninja's shuriken couldn't be drawn in the air, so it stays on it", x);
        } finally {
            part.loadPose(was);
            part.visible = seen;
        }
    }

    private static void smalls(double now, MaxMoveFx.Painter p) {
        Minecraft mc = Minecraft.getInstance();
        if (SMALL.isEmpty() || broken || mc.level == null || !(mc.level.getEntity(thrower) instanceof PokemonEntity e)
                || !(e.getDelegate() instanceof PosableState state))
            return;
        ModelPart part = bone(e);
        if (part == null) return;
        PartPose was = part.storePose();
        boolean seen = part.visible;
        try {
            for (Small each : SMALL.values()) {
                spins(part, e, state, p, each.from.add(each.way.scale(Math.min(now - each.at, each.lasts))),
                        (float) (ShurikenAct.SMALL_WIDE * 1.15 / BLADES * 16), now + each.at * 3, 1);
            }
        } catch (RuntimeException x) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Mega fight: Greninja's small shurikens couldn't be drawn", x);
        } finally {
            part.loadPose(was);
            part.visible = seen;
        }
    }

    private static void spins(ModelPart part, PokemonEntity e, PosableState state, MaxMoveFx.Painter p, Vec3 pos, float size, double now,
            double tips) {
        part.loadPose(PartPose.ZERO);
        part.visible = true;
        float[] mid = middle(part);
        PoseStack poses = new PoseStack();
        poses.translate(pos.x - p.eye[0], pos.y - p.eye[1], pos.z - p.eye[2]);
        poses.mulPose(Axis.YP.rotationDegrees((float) (now * 40 % 360)));
        poses.mulPose(Axis.XP.rotationDegrees((float) (TIPS * tips)));
        poses.mulPose(Axis.YP.rotationDegrees((float) (-now * SPINS % 360)));
        poses.scale(-size, -size, size);
        poses.translate(-mid[0], -mid[1], -mid[2]);
        RenderType type = RenderType
                .entityCutout(VaryingModelRepository.INSTANCE.getTexture(e.getPokemon().getSpecies().getResourceIdentifier(), state));
        part.render(poses, BUFFERS.getBuffer(type),
                LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(pos.x, pos.y + 1, pos.z)),
                OverlayTexture.NO_OVERLAY, -1);
    }

    private static float[] middle(ModelPart part) {
        float[] low = {1e9f, 1e9f, 1e9f};
        float[] high = {-1e9f, -1e9f, -1e9f};
        Vector3f v = new Vector3f();
        part.visit(new PoseStack(), (pose, path, index, cube) -> {
            for (int c = 0; c < 8; c++) {
                pose.pose()
                        .transformPosition(((c & 1) == 0 ? cube.minX : cube.maxX) / 16f, ((c & 2) == 0 ? cube.minY : cube.maxY) / 16f,
                                ((c & 4) == 0 ? cube.minZ : cube.maxZ) / 16f, v);
                for (int i = 0; i < 3; i++) {
                    low[i] = Math.min(low[i], v.get(i));
                    high[i] = Math.max(high[i], v.get(i));
                }
            }
        });
        return new float[]{(low[0] + high[0]) / 2, (low[1] + high[1]) / 2, (low[2] + high[2]) / 2};
    }

    private static final double WORD = 0.2;

    private static final class Wind {
        final Played played;
        final HandFx.Shot shot;
        final double floor;
        Vec3 from, to;
        double at;

        Wind(Played played, HandFx.Shot shot, Vec3 at, double now) {
            this.played = played;
            this.shot = shot;
            floor = at.y;
            from = to = at;
            this.at = now;
        }

        Vec3 now(double now) {
            return from.lerp(to, Mth.clamp((now - at) / WORD, 0, 1));
        }
    }

    private static final Map<Integer, Wind> WINDS = new HashMap<>();

    private static void twister(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        int which = fx.flags();
        switch (fx.target()) {
            case TwisterAct.SIGN -> {
                Played p = new Played("twister@sign", 239, DRAGON, -1, 0, now);
                p.shot(now, at(fx).add(0, 0.5, 0), Vec3.ZERO, fx.radius(), fx.ticks() / 20.0, fx.y());
                PLAYED.add(p);
            }
            case TwisterAct.STANDS -> {
                Wind w = WINDS.get(which);
                if (w == null) {
                    Played p = new Played("twister@act", 239, DRAGON, -1, 0, now);
                    Vec3 back = at(fx).subtract(way(fx).scale(4));
                    w = new Wind(p, p.shot(now, back.add(0, 0.5, 0), Vec3.ZERO, fx.radius(), fx.ticks() / 20.0 + 1, fx.y()), back, now);
                    PLAYED.add(p);
                    WINDS.put(which, w);
                }
                w.from = w.now(now);
                w.to = at(fx);
                w.at = now;
            }
            case TwisterAct.GONE -> {
                Wind w = WINDS.remove(which);
                if (w != null) w.shot.spent = now - w.played.start;
            }
            default -> {
            }
        }
    }

    private static void winds(double now) {
        for (Wind w : WINDS.values()) {
            Vec3 at = w.now(now);
            Vec3 way = w.to.subtract(w.from).scale(1 / WORD);
            if (way.length() > 4) way = Vec3.ZERO;
            double gone = now - w.played.start - w.shot.at;
            double[] from = w.shot.from;
            double[] vel = w.shot.vel;
            vel[0] = way.x;
            vel[1] = 0;
            vel[2] = way.z;
            from[0] = at.x - way.x * gone;
            from[1] = w.floor + 0.5;
            from[2] = at.z - way.z * gone;
        }
    }

    private record Ring(LusterLook.Place place, double gap, double at) {
    }

    private static final List<Ring> RINGS = new ArrayList<>();
    private static int lit;
    private static int user = -1;
    private static double litAt, litFor;
    private static final int ORDER = 33;
    private static final int ORDER_GLOW = 37;
    private static final double BALL = 2.2;

    private static void luster(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        if (fx.target() == LusterAct.RING) {
            MegaFightNet.State s = MegaFightClient.state;
            RINGS.add(new Ring(new LusterLook.Place(fx.x(), fx.y(), fx.z(), s.wallX(), s.wallZ(), s.wallRadius()), fx.grow(), now));
            return;
        }
        if (fx.target() == LusterAct.PURGE && Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getEntity(fx.user()) instanceof Entity e) {
            Vec3 at = ball(e);
            Played p = new Played("lusterpurge", 295, PSYCHIC, -1, 0, now);
            p.shot(now, at, Vec3.ZERO, 4.5, 0.4, at.y - 1.7);
            PLAYED.add(p);
        }
        lit = fx.target();
        litAt = now;
        litFor = Math.max(1, fx.ticks()) / 20.0;
        user = fx.user();
        if (lit == 0) RINGS.clear();
    }

    private static Vec3 ball(Entity e) {
        Vec3 ahead = Vec3.directionFromRotation(0, e.getYRot());
        return vec(HandFxClient.body(e).feet()).add(0, e.getBbHeight() * 0.5 + 0.4, 0).add(ahead.scale(e.getBbWidth() / 2 + BALL * 0.9));
    }

    private static void light(double now, MaxMoveFx.Painter p) {
        Minecraft mc = Minecraft.getInstance();
        RINGS.removeIf(r -> reach(r, now) > 2 * r.place.r() + LusterAct.THICK);
        Vec3 cam = vec(p.eye);
        double[] right = p.right;
        double[] up = p.up;
        if (!RINGS.isEmpty()) {
            List<Ring> rings = List.copyOf(RINGS);
            RaidRender.submit(ORDER, type(), out -> {
                LusterLook.Out pen = pen(out, cam);
                for (Ring r : rings) {
                    double k = (now - r.at) / (LusterAct.SIGN / 20.0);
                    if (k < 1) {
                        LusterLook.sign(pen, r.place, r.gap, k, now);
                    } else {
                        LusterLook.ring(pen, r.place, reach(r, now), r.gap, now);
                    }
                }
            });
            RaidRender.submit(ORDER_GLOW, type(), out -> {
                LusterLook.Out pen = pen(out, cam);
                for (Ring r : rings) {
                    if (now - r.at > LusterAct.SIGN / 20.0) LusterLook.sparks(pen, r.place, reach(r, now), r.gap, right, up, now);
                }
            });
        }
        if (lit != LusterAct.GATHER || mc.level == null || !(mc.level.getEntity(user) instanceof Entity e)) return;
        double k = Mth.clamp((now - litAt) / litFor, 0, 1);
        double size = (0.25 + 0.75 * Math.sqrt(k)) * BALL * (1 + 0.04 * Math.sin(now * 20));
        Vec3 at = ball(e);
        double[] mid = {at.x, at.y, at.z};
        RaidRender.submit(ORDER_GLOW, type(), out -> {
            LusterLook.Out pen = pen(out, cam);
            LusterLook.gather(pen, mid, size, right, up, now, k);
            LusterLook.ball(pen, mid, size, right, up, now);
        });
    }

    private static double reach(Ring r, double now) {
        return LusterAct.STARTS + Math.max(0, (now - r.at) * 20 - LusterAct.SIGN) * LusterAct.PACE;
    }

    private static RenderType type() {
        return RaidRender.texColor("ruin_core_blend", RaidDenPlus.id("textures/mega_fx/ruin_core.png"), RaidRender.Blend.TRANSLUCENT,
                false);
    }

    private static LusterLook.Out pen(VertexConsumer out, Vec3 cam) {
        float uv = 0.5f / 64;
        return (x, y, z, ax, ay, az, bx, by, bz, argb) -> {
            double cx = x - cam.x;
            double cy = y - cam.y;
            double cz = z - cam.z;
            out.addVertex((float) (cx - ax - bx), (float) (cy - ay - by), (float) (cz - az - bz)).setUv(uv, uv).setColor(argb);
            out.addVertex((float) (cx - ax + bx), (float) (cy - ay + by), (float) (cz - az + bz)).setUv(uv, uv).setColor(argb);
            out.addVertex((float) (cx + ax + bx), (float) (cy + ay + by), (float) (cz + az + bz)).setUv(uv, uv).setColor(argb);
            out.addVertex((float) (cx + ax - bx), (float) (cy + ay - by), (float) (cz + az - bz)).setUv(uv, uv).setColor(argb);
        };
    }

    private static final class Rock {
        final Played played;
        final Vec3 foot;
        final double from;
        double told;
        double seen = 1;

        Rock(Vec3 foot, int seed, double from) {
            played = new Played("rockblast@wall", 350, ROCK, -1, 0, from, seed);
            played.shot(from, foot, Vec3.ZERO, RockWalls.ROUND, 1.0E5, foot.y);
            this.foot = foot;
            this.from = told = from;
        }
    }

    private static final Map<Integer, Played> FALLING = new HashMap<>();
    private static final Map<Integer, Rock> ROCKS = new HashMap<>();
    private static final Map<Integer, Rock> LANDING = new HashMap<>();
    private static final double UNSAID = 3;
    private static final double LANDED = 1;
    private static final double THIN = 0.25;
    private static final double THINS = 6;
    private static final double STEPS = 4;
    private static double lastRocks;

    private static void rock(MegaFightNet.Fx fx) {
        double now = HandFxClient.now();
        int which = fx.flags();
        switch (fx.target()) {
            case RockBlastAct.ROCK -> {
                int more = Math.round(fx.grow());
                int seed = more % RockBlastAct.STAYS;
                Vec3 from = at(fx);
                Vec3 foot = from.add(way(fx));
                Vec3 mid = foot.add(0, BoulderShape.MIDDLE, 0);
                double life = fx.ticks() / 20.0;
                Played p = new Played("rockblast@act", 350, ROCK, -1, 0, now, seed);
                p.shot(now, from, mid.subtract(from).scale(1 / life), fx.radius(), life, foot.y);
                PLAYED.add(p);
                FALLING.put(which, p);
                if (more >= RockBlastAct.STAYS) {
                    LANDING.put(which, new Rock(foot, seed, now + life));
                } else {
                    LANDING.remove(which);
                }
            }
            case RockBlastAct.BREAKS -> {
                Played p = FALLING.remove(which);
                if (p != null) end(p, now);
                LANDING.remove(which);
            }
            case RockWalls.LIES -> {
                Rock r = ROCKS.get(which);
                if (r == null || r.foot.distanceToSqr(at(fx)) > 0.01) {
                    r = null;
                    for (var it = LANDING.values().iterator(); r == null && it.hasNext();) {
                        Rock l = it.next();
                        if (l.foot.distanceToSqr(at(fx)) > 0.01) continue;
                        r = l;
                        it.remove();
                    }
                    ROCKS.put(which, r = r != null ? r : new Rock(at(fx), Math.round(fx.grow()), now));
                }
                r.told = now;
            }
            case RockWalls.CRUMBLES -> {
                Rock r = ROCKS.get(which);
                if (r != null) end(r.played, now);
            }
            default -> {
            }
        }
    }

    private static void rocks(double now, MaxMoveFx.Painter p) {
        double passed = Mth.clamp(now - lastRocks, 0, 0.1);
        lastRocks = now;
        LANDING.values().removeIf(r -> now - r.from > LANDED);
        for (Rock r : LANDING.values()) {
            if (now >= r.from) r.played.draw(now, p);
        }
        if (ROCKS.isEmpty()) return;
        Entity me = Minecraft.getInstance().getCameraEntity();
        MaxMoveFx.Sink out = FxScript.sink;
        for (var it = ROCKS.values().iterator(); it.hasNext();) {
            Rock r = it.next();
            if (now < r.from) continue;
            if (now - r.told > UNSAID) end(r.played, now);
            boolean hides = me != null && hides(r.foot, vec(p.eye), me.getEyePosition());
            r.seen = Mth.clamp(r.seen + (hides ? -THINS : THINS) * passed, THIN, 1);
            int share = (int) Math.ceil(r.seen * STEPS - 1.0E-6);
            FxScript.sink = share >= STEPS ? out
                    : (q, uv, argb, glow) -> out.quad(q, uv, (argb >>> 24) * share / (int) STEPS << 24 | argb & 0xFFFFFF, glow);
            FxScript.thin = share < STEPS;
            try {
                if (!r.played.draw(now, p)) it.remove();
            } finally {
                FxScript.thin = false;
                FxScript.sink = out;
            }
        }
    }

    private static boolean hides(Vec3 foot, Vec3 eye, Vec3 at) {
        Vec3 way = at.subtract(eye);
        double flat = way.x * way.x + way.z * way.z;
        double k = flat < 1.0E-4 ? 0 : Mth.clamp(((foot.x - eye.x) * way.x + (foot.z - eye.z) * way.z) / flat, 0, 1);
        return Math.hypot(eye.x + way.x * k - foot.x, eye.z + way.z * k - foot.z) < RockWalls.ROUND
                && eye.y + way.y * k < foot.y + RockWalls.TALL + 0.5;
    }
}
