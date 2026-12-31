package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.entity.EmptyPokeBallClientDelegate;
import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity.CaptureState;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.github.yajatkaul.mega_showdown.render.renderTypes.MSDRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.battleanim.SendOutFx;
import dev.raiddenplus.compat.CatchCrystal.Layers;
import dev.raiddenplus.compat.CatchCrystal.Quad;
import dev.raiddenplus.compat.CatchCrystal.Tinted;
import dev.raiddenplus.mega.TeraCrystal;
import dev.raiddenplus.mega.TeraRim;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class CatchBall {
    static final MultiBufferSource INVISIBLE_BUFFERS = type -> NoVertices.INSTANCE;
    private static final Map<ResourceLocation, RenderType> RENDER_TYPES = new HashMap<>();

    final EmptyPokeBallEntity entity;
    private final EmptyPokeBallClientDelegate state;
    private List<Quad> currentQuads = List.of();
    private List<Quad> unbrokenQuads = List.of();
    private @Nullable CatchCrystal.Shape shape;

    CatchBall(ClientLevel level, PokeBall ballType) {
        entity = new EmptyPokeBallEntity(ballType, level, CobblemonEntities.EMPTY_POKEBALL);
        entity.setNoGravity(true);
        entity.setCaptureState(CaptureState.FALL);
        state = (EmptyPokeBallClientDelegate) entity.getDelegate();
    }

    void tick() {
        entity.tickCount++;
        state.tick(entity);
        entity.getSchedulingTracker().update(1 / 20f);
    }

    void moveTo(TeraCatchPlan.Ball target) {
        entity.setPos(target.pos().x, target.pos().y - TeraCatchPlan.BALL_RADIUS, target.pos().z);
        entity.xo = entity.xOld = entity.getX();
        entity.yo = entity.yOld = entity.getY();
        entity.zo = entity.zOld = entity.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(target.front().x, target.front().z));
        entity.setYRot(yaw);
        entity.yRotO = yaw;
    }

    Vec3 getLidPos() {
        MatrixWrapper beam = state.getLocatorStates().get("beam");
        if (beam == null) return entity.position();
        return beam.getOrigin();
    }

    void playBeamSound() {
        entity.level().playLocalSound(entity, CobblemonSounds.POKE_BALL_RECALL, entity.getSoundSource(), 0.6f, 1);
    }

    void playEffect(String part) { playEffect(part, entity.position()); }

    void playEffect(String part, Vec3 pos) {
        String ballName = entity.getPokeBall().getName().getPath().replace("_", "");
        if (!SendOutFx.playEffect(cobblemonId(ballName + "/" + part), pos)) SendOutFx.playEffect(cobblemonId("pokeball/" + part), pos);
    }

    private static ResourceLocation cobblemonId(String path) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", path);
    }

    void setPose(String name) {
        state.doLater(() -> {
            PosableModel model = state.getCurrentModel();
            Pose pose = model == null ? null : model.getPoses().get(name);
            if (pose != null) model.moveToPose(state, pose);
            return Unit.INSTANCE;
        });
    }

    void shake(int shakes) {
        if (entity.getCaptureState() != CaptureState.SHAKE) entity.setCaptureState(CaptureState.SHAKE);
        if (!entity.getPokeBall().getAncient()) {
            EntityDataAccessor<Boolean> shake = EmptyPokeBallEntity.Companion.getSHAKE();
            entity.getEntityData().set(shake, !entity.getEntityData().get(shake));
            return;
        }
        String hop;
        if (shakes <= 1) hop = "weirdhop";
        else if (shakes == 2) hop = "bighop";
        else hop = "midhop1";
        state.doLater(() -> {
            state.addFirstAnimation(Set.of("q.bedrock_stateful('ancient_poke_ball', '" + hop + "')"));
            return Unit.INSTANCE;
        });
    }

    MultiBufferSource recordQuads(Vec3 camera) {
        List<Quad> recorded = currentQuads = new ArrayList<>();
        return type -> new QuadRecorder(NoVertices.INSTANCE, camera, recorded);
    }

    void draw(MultiBufferSource buffers, Vec3 camera, float partial) {
        PoseStack pose = new PoseStack();
        pose.translate(entity.getX() - camera.x, entity.getY() - camera.y, entity.getZ() - camera.z);
        List<Quad> recorded = new ArrayList<>();
        getRenderer().render(entity, entity.getYRot(), partial, pose, type -> new QuadRecorder(buffers.getBuffer(type), camera, recorded),
                getLight());
        currentQuads = recorded;
    }

    void submit(int order, Vec3 camera) {
        List<Quad> quads = currentQuads;
        int light = getLight();
        RenderType type = RENDER_TYPES.computeIfAbsent(getRenderer().getTextureLocation(entity),
                texture -> AfterPack.wrapType(RenderType.entityCutoutNoCull(texture), false, AfterPack.EARLY, false, null));
        RaidRender.submit(order, type, consumer -> {
            for (Quad quad : quads) for (int k = 0; k < 4; k++) addCorner(consumer, quad, k, camera, 0xFFFFFFFF, light);
        });
    }

    private int getLight() {
        BlockPos blockPos = BlockPos.containing(entity.getX(), entity.getY() + TeraCatchPlan.BALL_RADIUS, entity.getZ());
        return LightTexture.pack(Math.max(10, entity.level().getBrightness(LightLayer.BLOCK, blockPos)),
                entity.level().getBrightness(LightLayer.SKY, blockPos));
    }

    private EntityRenderer<? super EmptyPokeBallEntity> getRenderer() {
        return Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
    }

    private static final class QuadRecorder extends RaidGlowConsumer {
        private final Vec3 camera;
        private final List<Quad> recorded;

        QuadRecorder(VertexConsumer base, Vec3 camera, List<Quad> recorded) {
            super(base, base, NO_LAYERS, NO_LAYERS, 0xFFFFFF);
            this.camera = camera;
            this.recorded = recorded;
        }

        @Override
        protected void drawGlow(float[] vertices) {
            Vec3[] corners = new Vec3[4];
            float[] u = new float[4], v = new float[4];
            for (int k = 0; k < 4; k++) {
                corners[k] = camera.add(vertices[k * 8], vertices[k * 8 + 1], vertices[k * 8 + 2]);
                u[k] = vertices[k * 8 + 3];
                v[k] = vertices[k * 8 + 4];
            }

            Quad quad = new Quad(corners, u, v, new Vec3(vertices[5], vertices[6], vertices[7]).normalize());
            // Flat parts have a front and a back in the same spot and we only need one of them
            for (int i = recorded.size() - 1; i >= Math.max(0, recorded.size() - 5); i--) {

                Quad other = recorded.get(i);
                if (other.normal().dot(quad.normal()) > -0.99 || other.getMiddle().distanceToSqr(quad.getMiddle()) > 1e-10) continue;
                if (quad.normal().dot(quad.getMiddle().subtract(camera)) < 0) recorded.set(i, quad);
                return;
            }
            recorded.add(quad);
        }
    }

    void submitCrystal(TeraCatchPlan plan, double frame, String teraType, int colour, Vec3 camera, int order) {
        if (frame < TeraCatchPlan.CRYSTAL_BURSTS) unbrokenQuads = currentQuads;
        if (unbrokenQuads.isEmpty()) return;

        if (shape == null) shape = new CatchCrystal.Shape(currentQuads, plan.getBall(frame).front());
        ResourceLocation texture = getRenderer().getTextureLocation(entity);
        String aspect = "msd:tera_" + teraType;
        RenderType ballType = TeraCrystal.getBallType(texture, aspect);
        RenderType crystalType = ballType == null ? MSDRenderTypes.pokemonShader(texture, aspect) : ballType;
        RenderType[] rimTypes = TeraRim.getRenderTypes(texture, aspect);
        Layers layers = new Layers();
        CatchCrystal.draw(plan, frame, shape, currentQuads, unbrokenQuads, camera, colour, layers);
        if (crystalType != null && !layers.crystalQuads().isEmpty()) {
            RaidRender.submit(order, crystalType, consumer -> addCrystalQuads(consumer, layers.crystalQuads(), camera));
        }
        if (rimTypes != null && !layers.outlineQuads().isEmpty()) {
            RaidRender.submit(order + 1, rimTypes[0], consumer -> addCrystalQuads(consumer, layers.outlineQuads(), camera));
            RaidRender.submit(order + 2, rimTypes[1], consumer -> {
                for (Tinted tinted : layers.glowQuads()) {
                    for (int k = 0; k < 4; k++) addCorner(consumer, tinted.quad(), k, camera, tinted.argb(), LightTexture.FULL_BRIGHT);
                }
            });
        }

        if (layers.dotQuads().isEmpty()) return;
        RenderType dotType = RaidRender.getTexColorType("tera_catch_dot", TeraCatchClient.getTexture("tera_catch/dot"),
                RaidRender.Blend.TRANSLUCENT, true);
        RaidRender.submit(order + 3, dotType, consumer -> {
            for (Tinted tinted : layers.dotQuads()) {
                for (int k = 0; k < 4; k++) {
                    Vec3 corner = tinted.quad().corners()[k].subtract(camera);
                    consumer.addVertex((float) corner.x, (float) corner.y, (float) corner.z)
                            .setUv(tinted.quad().u()[k], tinted.quad().v()[k]).setColor(tinted.argb());
                }
            }
        });
    }

    // Draws the crystal on the ball in the Tera catch. The shader reads the texture position out of the colour
    private static void addCrystalQuads(VertexConsumer consumer, List<Quad> quads, Vec3 camera) {
        for (Quad quad : quads) {
            for (int k = 0; k < 4; k++) addCorner(consumer, quad, k, camera, quad.packTexturePos(k), LightTexture.FULL_BRIGHT);
        }
    }

    private static void addCorner(VertexConsumer consumer, Quad quad, int k, Vec3 camera, int argb, int light) {
        Vec3 position = quad.corners()[k].subtract(camera);
        consumer.addVertex((float) position.x, (float) position.y, (float) position.z, argb, quad.u()[k], quad.v()[k],
                OverlayTexture.NO_OVERLAY, light, (float) quad.normal().x, (float) quad.normal().y, (float) quad.normal().z);
    }
}
