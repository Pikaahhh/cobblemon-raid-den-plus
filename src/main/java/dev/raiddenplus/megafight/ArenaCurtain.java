package dev.raiddenplus.megafight;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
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

final class ArenaCurtain {
    static final int ORDER_FLAKES = 28;
    static final int ORDER_CURTAIN = 29;
    static final int ORDER_SPARK_LIGHT = 30;
    static final int ORDER_SPARKS = 31;
    static final double FPS = ZaFxSim.FPS;
    static final ResourceLocation TEXTURE = RaidDenPlus.id("textures/mega_fx/mega_area.png");

    private static final StaticArenaMesh SEA_MESH = new StaticArenaMesh();
    private static final StaticArenaMesh CURTAIN_MESH = new StaticArenaMesh();
    private static final StaticArenaMesh LINE_MESH = new StaticArenaMesh();

    record Place(double x, double y, double z, double radius, MegaArena look, boolean inRaidArena) {}

    private ArenaCurtain() {}

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MegaRaids.Inside.TYPE, (payload, context) -> MegaArena.setCurrent(payload.arena()));
        LeftWorld.onLeave(() -> MegaArena.setCurrent(""));
        RaidRender.init();
        RaidRender.addCollector(false, ArenaCurtain::drawArena);
        RaidRender.megaUniforms = ArenaCurtain::setUniforms;
    }

    static @Nullable Place findPlace(Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        MegaArena arena = MegaArena.getCurrent(mc.level);
        if (arena != null) {
            Vec3 centre = arena.getCentre(camera.x, camera.z);
            return new Place(centre.x, centre.y, centre.z, arena.radius, arena, true);
        }
        MegaFightNet.State state = MegaFightClient.state;
        if (state.active() && state.wall().radius() > 0) {
            return new Place(state.wall().x(), state.wall().y(), state.wall().z(), state.wall().radius(), MegaArena.ALL.get(0), false);
        }
        return null;
    }

    private static void setUniforms(ShaderInstance shader) {
        Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Place place = findPlace(cameraPos);
        if (place == null) return;
        shader.safeGetUniform("Arena").set((float) (place.x - cameraPos.x), (float) (place.y - cameraPos.y), (float) (place.z - cameraPos.z),
                (float) place.radius);
        shader.safeGetUniform("Lit").set(MegaFightFog.getBrightness());
        place.look.colours.forEach((name, colour) -> shader.safeGetUniform(name).set(colour[0], colour[1], colour[2]));
    }

    static RenderType getRenderType(boolean isAdditive) {
        String name = "mega_area_blend";
        RaidRender.Blend blend = RaidRender.Blend.TRANSLUCENT;
        if (isAdditive) {
            name = "mega_area_add";
            blend = RaidRender.Blend.LIGHTNING;
        }
        return RaidRender.getMegaAreaType(name, TEXTURE, blend, false);
    }

    static ArenaMesh.Sink createSink(VertexConsumer vertices) {
        return (x, y, z, u, v, colour) -> vertices.addVertex(x, y, z).setUv(u, v).setColor(colour);
    }

    // For parts of the curtain that never change. No alpha tells the shader to count from the centre of the arena
    static ArenaMesh.Sink createFixedSink(VertexConsumer vertices) {
        return (x, y, z, u, v, colour) -> vertices.addVertex(x, y, z).setUv(u, v).setColor(colour & 0xFFFFFF);
    }

    private static void drawArena(WorldRenderContext context) {
        Vec3 cameraPos = context.camera().getPosition();
        Place place = findPlace(cameraPos);
        if (place == null) return;

        float centreX = (float) (place.x - cameraPos.x);
        float floorY = (float) (place.y - cameraPos.y);
        float centreZ = (float) (place.z - cameraPos.z);
        double radius = place.radius;
        double frame = (Util.getMillis() % 3_600_000L) / 1000.0 * FPS;
        Vector3f upVector = new Vector3f(context.camera().getUpVector());
        Vector3f rightVector = new Vector3f(context.camera().getLookVector()).cross(upVector).normalize();
        float[] up = {upVector.x, upVector.y, upVector.z};
        float[] right = {rightVector.x, rightVector.y, rightVector.z};
        if (place.look.hasOpenSky) {
            SEA_MESH.submit(ORDER_CURTAIN, getRenderType(false), place, ArenaMesh::drawSea);
        } else {
            RaidRender.submit(ORDER_FLAKES, getRenderType(false),
                    vertices -> ArenaMesh.drawFlakes(createSink(vertices), centreX, floorY, centreZ, radius, frame, right, up));
            if (ArenaMesh.isOutside(centreX, centreZ, radius)) {
                RaidRender.submit(ORDER_CURTAIN, getRenderType(false),
                        vertices -> ArenaMesh.drawCurtain(createSink(vertices), centreX, floorY, centreZ, radius));
            } else {
                CURTAIN_MESH.submit(ORDER_CURTAIN, getRenderType(false), place, sink -> ArenaMesh.drawCurtain(sink, 0, 0, 0, radius));
            }
            LINE_MESH.submit(ORDER_CURTAIN, getRenderType(false), place, sink -> ArenaMesh.drawBaseLine(sink, radius));
        }

        ArenaMesh.Squares sparks = ArenaMesh.createSparks(centreX, floorY, centreZ, radius, frame);
        RaidRender.submit(ORDER_SPARK_LIGHT, getRenderType(true),
                vertices -> sparks.draw(createSink(vertices), right, up, ArenaMesh.SPARK_GLOW));
        RaidRender.submit(ORDER_SPARKS, getRenderType(false), vertices -> sparks.draw(createSink(vertices), right, up, ArenaMesh.SPARK));
        Entity boss;
        if (MegaFightClient.isActive()) boss = Minecraft.getInstance().level.getEntity(MegaFightClient.state.boss().entity());
        else boss = null;
        if (boss == null) return;
        Vec3 pos = boss.getPosition(context.tickCounter().getGameTimeDeltaPartialTick(false)).subtract(cameraPos);
        RaidRender.submit(ORDER_SPARKS, getRenderType(false),
                vertices -> ArenaMesh.drawSwirl(createSink(vertices), (float) pos.x, floorY, (float) pos.z, MegaFightFog.getHazeSize(boss),
                frame, right, up));
    }
}
