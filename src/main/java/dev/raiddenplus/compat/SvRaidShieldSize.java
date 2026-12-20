package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Bone;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.CubePolygonsAccessor;
import dev.raiddenplus.compat.mixin.ModelPartCubesAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sizes the Tera shield's sphere to the boss as it is actually drawn, so the whole body and its Tera crown end up inside. In a
 * raid every visible cube of the posed model, and of Mega Showdown's crown on it, goes through the same matrices it is drawn
 * with (mixin.RaidShieldBodyMixin, RaidShieldModelMixin and RaidShieldCrownMixin, relative to PokemonRenderer.render's stack as
 * in battleanim.ModelFeet) and into a {@link SvRaidShieldFit}. Sampling runs every other tick while the boss isn't playing an
 * attack or other one-off animation, keeping the furthest reach over the last 10 to 20 seconds.
 * <p>
 * Once the shield is raised its size is held: it may grow for a wider idle pose, easing there and by at most {@link #MORE}, but
 * never shrinks until the next raise, so it doesn't pulse.
 */
public final class SvRaidShieldSize {
    /** Ticks a bucket of reach is kept before it becomes the older one; the most a held sphere grows; how fast it eases (per second). */
    private static final long BUCKET = 200;
    private static final double MORE = 1.25, EASE = 2.0;
    /** The gap (blocks) left to the raiders' Pokémon's sides. */
    private static final double CLEAR = 0.25;

    private static final class Body {
        SvRaidShieldFit now = new SvRaidShieldFit(), before = new SvRaidShieldFit();
        long since, tick = -1;
        float scale;
        // the held sphere
        double radius, middle, shownRadius, shownMiddle, first, near;
        boolean held, measured;
        long at;
    }

    private static final Map<Integer, Body> BODIES = new HashMap<>();
    private static WeakReference<Level> in = new WeakReference<>(null);
    /** The boss PokemonRenderer.render is drawing, and the inverse of its stack's matrix at the start (its feet, unturned). */
    private static @Nullable PokemonEntity drawing;
    private static final Matrix4f AT_FEET = new Matrix4f();
    /** How far from its upright axis its trunk goes (its hitbox, a little over). */
    private static double trunk;

    private SvRaidShieldSize() {
    }

    private static Body body(Entity boss) {
        if (boss.level() != in.get() || BODIES.size() > 64) {
            BODIES.clear();
            in = new WeakReference<>(boss.level());
        }
        return BODIES.computeIfAbsent(boss.getId(), id -> new Body());
    }

    // ------------------------------------------------------------------ measuring, as drawn

    /** mixin.RaidShieldBodyMixin, PokemonRenderer.render's start. */
    public static void start(PokemonEntity entity, PoseStack stack) {
        drawing = null;
        if (entity.getOwnerUUID() != null || SvRaidDensClient.type() == null && !SvRaidShieldClient.about(entity.getId())) return;
        if (!(entity.getDelegate() instanceof PokemonClientDelegate delegate)) return;
        if (entity.getBeamMode() != 0 || delegate.getActiveSendoutScale() < 0.999f || delegate.getPrimaryAnimation() != null) return;
        Body b = body(entity);
        long tick = entity.level().getGameTime();
        if (b.tick >= 0 && Math.abs(tick - b.tick) < 2) return;
        b.tick = tick;
        float scale = entity.getPokemon().getForm().getBaseScale() * entity.getPokemon().getEffectiveScale() * entity.getScale();
        if (Math.abs(scale - b.scale) > 0.01f) {
            b.scale = scale;
            b.now = new SvRaidShieldFit();
            b.before = new SvRaidShieldFit();
            b.since = tick;
        } else if (tick - b.since >= BUCKET) {
            b.before = b.now;
            b.now = new SvRaidShieldFit();
            b.since = tick;
        }
        b.now.frames++;
        drawing = entity;
        AT_FEET.set(stack.last().pose()).invert();
    }

    /** mixin.RaidShieldModelMixin, just before the posed model is drawn with this stack. */
    public static void model(@Nullable Object entity, PosableModel model, PoseStack stack) {
        if (drawing != null && entity == drawing) measure(model, stack, false);
    }

    /** mixin.RaidShieldCrownMixin, just before Mega Showdown's crown is drawn on this Pokémon with this stack. */
    public static void crown(@Nullable Object entity, PosableModel model, PoseStack stack) {
        if (drawing != null && entity == drawing) measure(model, stack, true);
    }

    private static void measure(PosableModel model, PoseStack stack, boolean crown) {
        if (!((Object) model.getRootPart() instanceof ModelPart root)) return;
        stack.pushPose();
        trunk = SvRaidIntroClient.drawnWidth(drawing) * 0.6;
        try {
            cubes(root, stack, body(drawing).now, crown, new Vector3f());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't measure the raid boss for its shield: {}", e.toString());
            drawing = null;
        } finally {
            stack.popPose();
        }
    }

    /** Every visible cube's corners under this part, walked the way ModelPart.render draws them. */
    private static void cubes(ModelPart part, PoseStack stack, SvRaidShieldFit fit, boolean crown, Vector3f v) {
        if (!part.visible) return;
        List<ModelPart.Cube> cubes = ((ModelPartCubesAccessor) (Object) part).raid_den_plus$cubes();
        Map<String, Bone> children = ((Bone) (Object) part).getChildren();
        if (cubes.isEmpty() && children.isEmpty()) return;
        if (Math.abs(part.xScale) < 0.01f && Math.abs(part.yScale) < 0.01f && Math.abs(part.zScale) < 0.01f) return;
        stack.pushPose();
        part.translateAndRotate(stack);
        if (!part.skipDraw && !cubes.isEmpty()) {
            Matrix4f m = new Matrix4f(AT_FEET).mul(stack.last().pose());
            for (ModelPart.Cube cube : cubes) {
                for (ModelPart.Polygon polygon : ((CubePolygonsAccessor) (Object) cube).raid_den_plus$polygons()) {
                    for (ModelPart.Vertex vertex : polygon.vertices) {
                        m.transformPosition(vertex.pos.x() / 16f, vertex.pos.y() / 16f, vertex.pos.z() / 16f, v);   // model units to blocks
                        fit.add(v.x, v.y, v.z, crown, trunk);
                    }
                }
            }
        }
        for (Bone child : children.values()) {
            if ((Object) child instanceof ModelPart c) cubes(c, stack, fit, crown, v);
        }
        stack.popPose();
    }

    // ------------------------------------------------------------------ the sphere

    /** The shield is going up round this entity: its size is worked out afresh and held from here. */
    static void raised(@Nullable Entity boss) {
        if (boss != null) body(boss).held = false;
    }

    static double radius(Entity boss) {
        return sphere(boss).shownRadius;
    }

    static Vec3 middle(Entity boss) {
        return boss.position().add(0, sphere(boss).shownMiddle, 0);
    }

    private static Body sphere(Entity boss) {
        Body b = body(boss);
        long now = System.nanoTime();
        double dt = Math.min(0.1, Math.max(0, (now - b.at) / 1e9));
        if (b.held && dt < 0.004) return b;   // asked again this frame
        b.at = now;
        SvRaidShieldFit fit = new SvRaidShieldFit();
        fit.add(b.before);
        fit.add(b.now);
        boolean measured = !fit.empty();
        if (!measured) hitbox(fit, boss);
        if (!b.held || measured && !b.measured) {
            double[] s = fit.sphere(keep(boss));
            b.held = true;
            b.measured = measured;
            b.middle = b.shownMiddle = s[0];
            b.radius = b.shownRadius = b.first = s[1];
            b.near = s[3];
            log(boss, fit, s, measured);
            return b;
        }
        if (measured) {
            // only grows, once the room round what's drawn is used up
            double needs = Math.min(fit.least(b.middle), Math.min(b.first * MORE, Math.max(b.first, b.near)));
            b.radius = Math.max(b.radius, needs);
        }
        b.shownRadius += (b.radius - b.shownRadius) * (1 - Math.exp(-dt * EASE));
        return b;
    }

    /** Not drawn yet: its hitbox, with room for a crown. */
    private static void hitbox(SvRaidShieldFit fit, Entity boss) {
        double h = SvRaidIntroClient.drawnHeight(boss), half = SvRaidIntroClient.drawnWidth(boss) * 0.6;
        fit.add(half, 0, 0, false, half);
        fit.add(half, h * 1.2, 0, false, half);
        fit.add(half * 0.5, h * 2.2, 0, true, half);
    }

    /** The other Pokémon round the boss (the raiders'). */
    private static List<SvRaidShieldFit.Keep> keep(Entity boss) {
        List<SvRaidShieldFit.Keep> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return out;
        for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, boss.getBoundingBox().inflate(14, 6, 14))) {
            if (e == boss || e.isRemoved()) continue;
            double flat = Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - SvRaidIntroClient.drawnWidth(e) * 0.5 - CLEAR;
            double low = e.getY() - boss.getY();
            if (flat > 0.5) out.add(new SvRaidShieldFit.Keep(flat, low, low + SvRaidIntroClient.drawnHeight(e)));
        }
        return out;
    }

    private static void log(Entity boss, SvRaidShieldFit fit, double[] s, boolean measured) {
        Vec3 c = boss.position().add(0, s[0], 0);
        RaidDenPlus.LOGGER.debug("Raid shield sphere: radius {}, centre {} ({} over the feet), boss top {}, crown top {}; {} ({} frames, {} out to the side, needs {} for all of it, nearest Pokémon {}); {}",
                f(s[1]), f(c.x) + " " + f(c.y) + " " + f(c.z), f(s[0]), f(fit.bodyTop), Double.isNaN(fit.crownTop) ? "none" : f(fit.crownTop),
                measured ? "measured as drawn" : "not drawn yet: from the hitbox", fit.frames, f(fit.wide), f(s[2]),
                Double.isInfinite(s[3]) ? "none" : f(s[3]),
                boss instanceof PokemonEntity p ? p.getPokemon().getSpecies().getName() + ", hitbox " + f(SvRaidIntroClient.drawnHeight(boss)) + " high" : boss.getId());
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
