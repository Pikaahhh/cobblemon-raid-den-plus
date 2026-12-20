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
import dev.raiddenplus.mega.TeraCrystal;
import dev.raiddenplus.mega.TeraRim;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The ball in the Tera Raid catch: Cobblemon's own EmptyPokeBallEntity, kept on this client and never added to the level.
 * TeraCatchClient moves it and tells it when to open, shake and click, and Cobblemon's renderer, animations, sounds and
 * particles do the rest.
 */
final class CatchBall {
    private final EmptyPokeBallEntity ball;
    private final EmptyPokeBallClientDelegate state;
    private final boolean ancient;
    /** The ball's quads as drawn this frame, and as they were just before the crystal broke. */
    private List<CatchCrystal.Quad> quads = List.of(), whole = List.of();
    private @Nullable CatchCrystal.Shape shape;

    CatchBall(ClientLevel level, PokeBall kind) {
        ball = new EmptyPokeBallEntity(kind, level, CobblemonEntities.EMPTY_POKEBALL);
        ball.setNoGravity(true);
        ball.setCaptureState(CaptureState.FALL);   // keeps it level instead of tumbling
        state = (EmptyPokeBallClientDelegate) ball.getDelegate();
        ancient = kind.getAncient();
    }

    /** Does what the entity's own tick does for its animations, without moving it. */
    void tick() {
        ball.tickCount++;
        state.tick(ball);
        ball.getSchedulingTracker().update(1 / 20f);
    }

    /** Moves the ball for this frame. */
    void place(TeraCatchPlan.Ball at) {
        ball.setPos(at.at().x, at.at().y - TeraCatchPlan.BALL, at.at().z);
        ball.xo = ball.xOld = ball.getX();
        ball.yo = ball.yOld = ball.getY();
        ball.zo = ball.zOld = ball.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(at.front().x, at.front().z));
        ball.setYRot(yaw);
        ball.yRotO = yaw;
    }

    void open() {
        to("open");
    }

    /** Plays the sound of Cobblemon's recall beam. */
    void beam() {
        sound(CobblemonSounds.POKE_BALL_RECALL, 0.6f);
    }

    /** The entity Cobblemon's beam comes from. */
    EmptyPokeBallEntity entity() {
        return ball;
    }

    /** Where Cobblemon starts the beam. */
    Vec3 lid() {
        MatrixWrapper at = state.getLocatorStates().get("beam");
        return at == null ? ball.position() : at.getOrigin();
    }

    /**
     * Plays one of Cobblemon's effects for this kind of ball (such as ballsparkle), or the Poké Ball's if it has none of
     * its own.
     */
    void effect(String part, Vec3 at) {
        if (!SendOutFx.effect(cobblemon(ball.getPokeBall().getName().getPath().replace("_", "") + "/" + part), at)) SendOutFx.effect(cobblemon("pokeball/" + part), at);
    }

    void effect(String part) {
        effect(part, ball.position());
    }

    private static ResourceLocation cobblemon(String path) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", path);
    }

    void shut() {
        to("shut");
    }

    private void to(String name) {
        state.doLater(() -> {
            PosableModel model = state.getCurrentModel();
            Pose pose = model == null ? null : model.getPoses().get(name);
            if (pose != null) model.moveToPose(state, pose);
            return Unit.INSTANCE;
        });
    }

    /** A critical catch shivers as it lands, any other bounces. */
    void land(boolean critical) {
        ball.setCaptureState(critical ? CaptureState.CRITICAL : CaptureState.SHAKE);
    }

    /** Plays one shake. Ancient balls hop instead, and which hop depends on the number of shakes, as in Cobblemon. */
    void shake(int shakes) {
        if (ball.getCaptureState() != CaptureState.SHAKE) ball.setCaptureState(CaptureState.SHAKE);
        if (!ancient) {
            ball.getEntityData().set(EmptyPokeBallEntity.Companion.getSHAKE(), !ball.getEntityData().get(EmptyPokeBallEntity.Companion.getSHAKE()));
            return;
        }
        String hop = shakes <= 1 ? "weirdhop" : shakes == 2 ? "bighop" : "midhop1";
        state.doLater(() -> {
            state.addFirstAnimation(Set.of("q.bedrock_stateful('ancient_poke_ball', '" + hop + "')"));
            return Unit.INSTANCE;
        });
    }

    void click() {
        ball.setCaptureState(CaptureState.CAPTURED);
    }

    void breakOpen() {
        ball.setCaptureState(CaptureState.BROKEN_FREE);
    }

    void gone() {
        ball.discard();
    }

    private void sound(SoundEvent sound, float volume) {
        ball.level().playLocalSound(ball, sound, ball.getSoundSource(), volume, 1);
    }

    /** Discards every vertex, for a ball that is only being captured. */
    static final MultiBufferSource UNSEEN = type -> NoVertices.INSTANCE;
    /** The ball's render type while it is in space, by texture. */
    private static final Map<ResourceLocation, RenderType> IN_SPACE = new HashMap<>();

    /** Buffers that only capture the ball's quads, for submit. */
    MultiBufferSource kept(Vec3 cam) {
        List<CatchCrystal.Quad> drawn = quads = new ArrayList<>();
        return type -> new Kept(NoVertices.INSTANCE, cam, drawn);
    }

    /** Queues the ball last drawn or captured. */
    void submit(int order, Vec3 cam) {
        List<CatchCrystal.Quad> all = quads;
        int light = light();
        RaidRender.submit(order, IN_SPACE.computeIfAbsent(renderer().getTextureLocation(ball), t -> AfterPack.type(RenderType.entityCutoutNoCull(t), false, AfterPack.EARLY, false, null)),
                out -> all.forEach(q -> {
                    for (int k = 0; k < 4; k++) corner(out, q, k, cam, 0xFFFFFFFF, light);
                }));
    }

    private int light() {
        BlockPos in = BlockPos.containing(ball.getX(), ball.getY() + TeraCatchPlan.BALL, ball.getZ());
        return LightTexture.pack(Math.max(10, ball.level().getBrightness(LightLayer.BLOCK, in)), ball.level().getBrightness(LightLayer.SKY, in));
    }

    /** Draws the ball and captures its quads for the crystal. */
    void draw(MultiBufferSource buffers, Vec3 cam, float partial) {
        int light = light();
        PoseStack pose = new PoseStack();
        pose.translate(ball.getX() - cam.x, ball.getY() - cam.y, ball.getZ() - cam.z);
        List<CatchCrystal.Quad> drawn = new ArrayList<>();
        renderer().render(ball, ball.getYRot(), partial, pose, type -> new Kept(buffers.getBuffer(type), cam, drawn), light);
        quads = drawn;
    }

    private EntityRenderer<? super EmptyPokeBallEntity> renderer() {
        return Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(ball);
    }

    /** Passes vertices on and captures each whole quad. */
    private static final class Kept extends RaidGlowConsumer {
        private final Vec3 cam;
        private final List<CatchCrystal.Quad> to;

        Kept(VertexConsumer base, Vec3 cam, List<CatchCrystal.Quad> to) {
            super(base, base, NONE, NONE, 0xFFFFFF);
            this.cam = cam;
            this.to = to;
        }

        @Override
        protected void emit(float[] q) {
            Vec3[] p = new Vec3[4];
            float[] u = new float[4], v = new float[4];
            for (int k = 0; k < 4; k++) {
                p[k] = cam.add(q[k * 8], q[k * 8 + 1], q[k * 8 + 2]);
                u[k] = q[k * 8 + 3];
                v[k] = q[k * 8 + 4];
            }
            CatchCrystal.Quad quad = new CatchCrystal.Quad(p, u, v, new Vec3(q[5], q[6], q[7]).normalize());
            // a flat part such as the button has its front and back in the same place, so only the one facing the camera is kept
            for (int i = to.size() - 1; i >= Math.max(0, to.size() - 5); i--) {
                CatchCrystal.Quad o = to.get(i);
                if (o.n().dot(quad.n()) > -0.99 || o.middle().distanceToSqr(quad.middle()) > 1e-10) continue;
                if (quad.n().dot(quad.middle().subtract(cam)) < 0) to.set(i, quad);
                return;
            }
            to.add(quad);
        }
    }

    /** Queues the Tera crystal round the ball just drawn, with its outline, glow and glints, starting at the given order. */
    void crystal(TeraCatchPlan plan, double f, String tera, int colour, Vec3 cam, int order) {
        if (f < TeraCatchPlan.BURST) whole = quads;
        if (whole.isEmpty()) return;
        if (shape == null) shape = new CatchCrystal.Shape(quads, plan.ball(f).front());
        ResourceLocation texture = renderer().getTextureLocation(ball);
        String aspect = "msd:tera_" + tera;
        RenderType own = TeraCrystal.ballType(texture, aspect), body = own != null ? own : MSDRenderTypes.pokemonShader(texture, aspect);
        RenderType[] edge = TeraRim.types(texture, aspect);
        List<CatchCrystal.Quad> skin = new ArrayList<>(), line = new ArrayList<>(), light = new ArrayList<>();
        List<Integer> strength = new ArrayList<>();
        Map<String, List<Painted>> painted = new LinkedHashMap<>();
        CatchCrystal.draw(plan, f, shape, quads, whole, cam, colour, new CatchCrystal.Out() {
            @Override
            public void crystal(CatchCrystal.Quad q) {
                skin.add(q);
            }

            @Override
            public void line(CatchCrystal.Quad q) {
                line.add(q);
            }

            @Override
            public void light(CatchCrystal.Quad q, int s) {
                light.add(q);
                strength.add(s);
            }

            @Override
            public void paint(String picture, CatchCrystal.Quad q, int argb) {
                painted.computeIfAbsent(picture, k -> new ArrayList<>()).add(new Painted(q, argb));
            }
        });
        if (body != null && !skin.isEmpty()) RaidRender.submit(order, body, out -> skin.forEach(q -> entity(out, q, cam, -1)));
        if (edge != null && !line.isEmpty()) {
            RaidRender.submit(order + 1, edge[0], out -> line.forEach(q -> entity(out, q, cam, 0xFFFFFFFF)));
            RaidRender.submit(order + 2, edge[1], out -> {
                for (int i = 0; i < light.size(); i++) entity(out, light.get(i), cam, 0xFF000000 | strength.get(i) * 0x10101);
            });
        }
        int[] next = {order + 3};
        painted.forEach((picture, all) -> RaidRender.submit(next[0]++, RaidRender.texColor("tera_catch_" + picture.substring(picture.indexOf('/') + 1), TeraCatchClient.texture(picture),
                RaidRender.Blend.TRANSLUCENT, true), out -> {
            for (Painted a : all) {
                for (int k = 0; k < 4; k++) {
                    Vec3 p = a.q.p()[k].subtract(cam);
                    out.addVertex((float) p.x, (float) p.y, (float) p.z).setUv(a.q.u()[k], a.q.v()[k]).setColor(a.argb);
                }
            }
        }));
    }

    private record Painted(CatchCrystal.Quad q, int argb) {
    }

    /** An argb of -1 uses each corner's place on its side of the ball (Quad.place). */
    private static void entity(VertexConsumer out, CatchCrystal.Quad q, Vec3 cam, int argb) {
        for (int k = 0; k < 4; k++) corner(out, q, k, cam, argb == -1 ? q.place(k) : argb, LightTexture.FULL_BRIGHT);
    }

    private static void corner(VertexConsumer out, CatchCrystal.Quad q, int k, Vec3 cam, int argb, int light) {
        Vec3 p = q.p()[k].subtract(cam);
        out.addVertex((float) p.x, (float) p.y, (float) p.z, argb, q.u()[k], q.v()[k], OverlayTexture.NO_OVERLAY, light, (float) q.n().x, (float) q.n().y, (float) q.n().z);
    }
}
