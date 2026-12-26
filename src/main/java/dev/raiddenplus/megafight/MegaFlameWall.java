package dev.raiddenplus.megafight;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** The curtain of light round a Rogue Mega fight, with what drifts about it. */
final class MegaFlameWall {
    static final int ORDER_FLAKES = 28;
    static final int ORDER_CURTAIN = 29;
    static final int ORDER_SPARK_LIGHT = 30;
    static final int ORDER_SPARKS = 31;
    static final double FPS = ZaFxSim.FPS;
    static final ResourceLocation TEXTURE = RaidDenPlus.id("textures/mega_fx/mega_area.png");

    record Place(double x, double y, double z, double radius, MegaArena look, boolean arena) {
    }

    private MegaFlameWall() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MegaRaids.Inside.TYPE, (payload, context) -> MegaArena.here(payload.arena()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MegaArena.here(""));
        RaidRender.init();
        RaidRender.collect(false, MegaFlameWall::submit);
        RaidRender.megaUniforms = MegaFlameWall::uniforms;
    }

    static @Nullable Place place(Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        MegaArena here = MegaArena.here(mc.level);
        if (here != null) {
            Vec3 m = here.middleBy(camera.x, camera.z);
            return new Place(m.x, m.y, m.z, here.radius, here, true);
        }
        MegaFightNet.State s = MegaFightClient.state;
        return s.active() && s.wallRadius() > 0 ? new Place(s.wallX(), s.wallY(), s.wallZ(), s.wallRadius(), MegaArena.ALL.get(0), false)
                : null;
    }

    private static void uniforms(ShaderInstance shader) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Place p = place(cam);
        if (p == null) return;
        shader.safeGetUniform("Arena").set((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z), (float) p.radius);
        shader.safeGetUniform("Lit").set(MegaFightFog.lit());
        p.look.colours.forEach((name, c) -> shader.safeGetUniform(name).set(c[0], c[1], c[2]));
    }

    static RenderType type(boolean add) {
        return RaidRender.megaArea(add ? "mega_area_add" : "mega_area_blend", TEXTURE,
                add ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, false);
    }

    static ArenaMesh.Sink sink(VertexConsumer out) {
        return (x, y, z, u, v, c) -> out.addVertex(x, y, z).setUv(u, v).setColor(c);
    }

    private static void submit(WorldRenderContext ctx) {
        Vec3 cam = ctx.camera().getPosition();
        Place p = place(cam);
        if (p == null) return;
        float ox = (float) (p.x - cam.x);
        float oy = (float) (p.y - cam.y);
        float oz = (float) (p.z - cam.z);
        double r = p.radius;
        double frame = (Util.getMillis() % 3_600_000L) / 1000.0 * FPS;
        Vector3f u = new Vector3f(ctx.camera().getUpVector());
        Vector3f s = new Vector3f(ctx.camera().getLookVector()).cross(u).normalize();
        float[] up = {u.x, u.y, u.z};
        float[] right = {s.x, s.y, s.z};
        if (p.look.open) {
            RaidRender.submit(ORDER_CURTAIN, type(false), out -> ArenaMesh.sea(sink(out), ox, oy, oz));
        } else {
            RaidRender.submit(ORDER_FLAKES, type(false), out -> ArenaMesh.flakes(sink(out), ox, oy, oz, r, frame, right, up));
            RaidRender.submit(ORDER_CURTAIN, type(false), out -> {
                ArenaMesh.curtain(sink(out), ox, oy, oz, r);
                ArenaMesh.line(sink(out), ox, oy, oz, r);
            });
        }
        RaidRender.submit(ORDER_SPARK_LIGHT, type(true), out -> ArenaMesh.sparks(sink(out), ox, oy, oz, r, frame, right, up, true));
        RaidRender.submit(ORDER_SPARKS, type(false), out -> ArenaMesh.sparks(sink(out), ox, oy, oz, r, frame, right, up, false));
        Entity boss = MegaFightClient.active() ? Minecraft.getInstance().level.getEntity(MegaFightClient.state.boss()) : null;
        if (boss == null) return;
        Vec3 at = boss.getPosition(ctx.tickCounter().getGameTimeDeltaPartialTick(false)).subtract(cam);
        RaidRender.submit(ORDER_SPARKS, type(false),
                out -> ArenaMesh.swirl(sink(out), (float) at.x, oy, (float) at.z, MegaFightFog.size(boss), frame, right, up));
    }
}
