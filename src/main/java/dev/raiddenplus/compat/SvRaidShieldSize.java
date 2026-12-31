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
import java.util.*;

// Works out how big the shield around a boss should be. Hitboxes are often way off so this measures the model
public final class SvRaidShieldSize {
    private static final long FIT_TICKS = 200;
    private static final double MAX_GROWTH = 1.25;
    private static final double EASE_SPEED = 2.0;
    private static final double CLEARANCE = 0.25;

    private static final class Body {
        SvRaidShieldFit currentFit = new SvRaidShieldFit();
        SvRaidShieldFit previousFit = new SvRaidShieldFit();
        long fitStartTick;
        long updatedAt;
        long lastMeasuredTick = -1;
        float scale;
        double radius;
        double middle;
        double shownRadius;
        double firstRadius;
        double nearestObstacle;
        boolean hasSphere;
        boolean isMeasured;
    }

    private static final Map<Integer, Body> BODIES = new HashMap<>();
    private static WeakReference<Level> measuredLevel = new WeakReference<>(null);
    private static @Nullable PokemonEntity measuredBoss;
    private static final Matrix4f TO_FEET = new Matrix4f();
    private static double trunkRadius;

    private static Body getBody(Entity boss) {
        if (boss.level() != measuredLevel.get() || BODIES.size() > 64) {
            BODIES.clear();
            measuredLevel = new WeakReference<>(boss.level());
        }
        return BODIES.computeIfAbsent(boss.getId(), id -> new Body());
    }

    public static void startMeasuring(PokemonEntity entity, PoseStack stack) {
        measuredBoss = null;
        if (entity.getOwnerUUID() != null || SvRaidDensClient.getDenType() == null && !SvRaidShieldClient.isShieldBoss(entity.getId())
                || !(entity.getDelegate() instanceof PokemonClientDelegate delegate)) {
            return;
        }
        // Don't measure while it's coming out of its ball or playing an animation
        if (entity.getBeamMode() != 0 || delegate.getActiveSendoutScale() < 0.999f || delegate.getPrimaryAnimation() != null) return;

        Body body = getBody(entity);
        long tick = entity.level().getGameTime();
        if (body.lastMeasuredTick >= 0 && Math.abs(tick - body.lastMeasuredTick) < 2) return;
        body.lastMeasuredTick = tick;
        float scale = entity.getPokemon().getForm().getBaseScale() * entity.getPokemon().getEffectiveScale() * entity.getScale();
        boolean isResized = Math.abs(scale - body.scale) > 0.01f;
        if (isResized || tick - body.fitStartTick >= FIT_TICKS) {
            body.previousFit = isResized ? new SvRaidShieldFit() : body.currentFit;
            body.currentFit = new SvRaidShieldFit();
            body.fitStartTick = tick;
        }

        if (isResized) body.scale = scale;
        measuredBoss = entity;
        TO_FEET.set(stack.last().pose()).invert();
    }

    public static void measureModel(@Nullable Object entity, PosableModel model, PoseStack stack) {
        if (measuredBoss != null && entity == measuredBoss) measure(model, stack, false);
    }

    public static void measureCrown(@Nullable Object entity, PosableModel model, PoseStack stack) {
        if (measuredBoss != null && entity == measuredBoss) measure(model, stack, true);
    }

    private static void measure(PosableModel model, PoseStack stack, boolean isCrown) {
        if (!((Object) model.getRootPart() instanceof ModelPart root)) return;
        stack.pushPose();
        trunkRadius = SvRaidIntroClient.getDrawnWidth(measuredBoss) * 0.6;
        try {
            measureCubes(root, stack, getBody(measuredBoss).currentFit, isCrown, new Vector3f());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't measure the raid boss for its shield: {}", e.toString());
            measuredBoss = null;
        } finally {
            stack.popPose();
        }
    }

    private static void measureCubes(ModelPart part, PoseStack stack, SvRaidShieldFit fit, boolean isCrown, Vector3f vector) {
        if (!part.visible) return;

        List<ModelPart.Cube> cubes = ((ModelPartCubesAccessor) (Object) part).raid_den_plus$cubes();
        Map<String, Bone> children = ((Bone) (Object) part).getChildren();
        if (cubes.isEmpty() && children.isEmpty()) return;
        if (Math.abs(part.xScale) < 0.01f && Math.abs(part.yScale) < 0.01f && Math.abs(part.zScale) < 0.01f) return;
        stack.pushPose();
        part.translateAndRotate(stack);
        if (!part.skipDraw && !cubes.isEmpty()) {
            Matrix4f matrix = new Matrix4f(TO_FEET).mul(stack.last().pose());
            for (ModelPart.Cube cube : cubes) {
                for (ModelPart.Polygon polygon : ((CubePolygonsAccessor) (Object) cube).raid_den_plus$polygons()) {
                    for (ModelPart.Vertex vertex : polygon.vertices) {
                        matrix.transformPosition(vertex.pos.x() / 16f, vertex.pos.y() / 16f, vertex.pos.z() / 16f, vector);
                        fit.add(vector.x, vector.y, vector.z, isCrown, trunkRadius);
                    }
                }
            }
        }

        for (Bone child : children.values()) {
            if ((Object) child instanceof ModelPart childPart) measureCubes(childPart, stack, fit, isCrown, vector);
        }
        stack.popPose();
    }

    static void resetSphere(@Nullable Entity boss) { if (boss != null) getBody(boss).hasSphere = false; }
    static double getRadius(Entity boss) { return updateSphere(boss).shownRadius; }
    static Vec3 getMiddle(Entity boss) { return boss.position().add(0, updateSphere(boss).middle, 0); }

    private static Body updateSphere(Entity boss) {
        Body body = getBody(boss);
        long now = System.nanoTime();
        double seconds = Math.min(0.1, Math.max(0, (now - body.updatedAt) / 1e9));
        if (body.hasSphere && seconds < 0.004) return body;

        body.updatedAt = now;
        SvRaidShieldFit fit = new SvRaidShieldFit();
        fit.add(body.previousFit);
        fit.add(body.currentFit);
        boolean isMeasured = !fit.isEmpty();
        if (!isMeasured) addHitbox(fit, boss);
        if (!body.hasSphere || isMeasured && !body.isMeasured) {
            SvRaidShieldFit.Sphere sphere = fit.fitSphere(findObstacles(boss));
            body.hasSphere = true;
            body.isMeasured = isMeasured;
            body.middle = sphere.middle();
            body.radius = body.shownRadius = body.firstRadius = sphere.radius();
            body.nearestObstacle = sphere.nearestObstacle();
            return body;
        }

        if (isMeasured) {
            body.radius = Math.max(body.radius, Math.min(fit.getMinRadius(body.middle),
                    Math.min(body.firstRadius * MAX_GROWTH, Math.max(body.firstRadius, body.nearestObstacle))));
        }
        body.shownRadius += (body.radius - body.shownRadius) * (1 - Math.exp(-seconds * EASE_SPEED));
        return body;
    }

    private static void addHitbox(SvRaidShieldFit fit, Entity boss) {
        double height = SvRaidIntroClient.getDrawnHeight(boss);
        double halfWidth = SvRaidIntroClient.getDrawnWidth(boss) * 0.6;
        fit.add(halfWidth, 0, 0, false, halfWidth);
        fit.add(halfWidth, height * 1.2, 0, false, halfWidth);
        fit.add(halfWidth * 0.5, height * 2.2, 0, true, halfWidth);
    }

    private static List<SvRaidShieldFit.KeptClear> findObstacles(Entity boss) {
        List<SvRaidShieldFit.KeptClear> obstacles = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return obstacles;
        for (PokemonEntity entity : mc.level.getEntitiesOfClass(PokemonEntity.class, boss.getBoundingBox().inflate(14, 6, 14))) {
            if (entity == boss || entity.isRemoved()) continue;
            double distance = Math.hypot(entity.getX() - boss.getX(), entity.getZ() - boss.getZ())
                    - SvRaidIntroClient.getDrawnWidth(entity) * 0.5 - CLEARANCE;
            double bottom = entity.getY() - boss.getY();
            if (distance > 0.5) {
                obstacles.add(new SvRaidShieldFit.KeptClear(distance, bottom, bottom + SvRaidIntroClient.getDrawnHeight(entity)));
            }
        }
        return obstacles;
    }
}
