package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.*;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.BakedMesh;
import dev.raiddenplus.compat.NoVertices;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

final class ArenaShadows {
    private static final long REFRESH_MS = 33;
    private static final int MAX_SHADOWS = 12;
    private static final int STAGGER_MS = 20; // Otherwise they'd all land on the same frame
    private static final double STRENGTH = 0.62;

    private static final class Cast {
        final ArenaShadow shape = new ArenaShadow();
        final BakedMesh mesh = new BakedMesh(true);
        final int delay = STAGGER_MS * next++;
        long lastRefresh;
        long lastSeen;
    }

    private static final Map<Integer, Cast> CASTS = new HashMap<>();
    private static int next;
    private static boolean failed;
    private static boolean hidesVanilla;

    private ArenaShadows() {}

    static void register() {
        WorldRenderEvents.START.register(context -> {
            hidesVanilla = MegaArena.isInArena(Minecraft.getInstance().level);
            // Give the next arena another go
            failed &= hidesVanilla;
            if (hidesVanilla && !failed) Minecraft.getInstance().getEntityRenderDispatcher().setRenderShadow(false);
        });
        WorldRenderEvents.END.register(context -> {
            if (hidesVanilla) Minecraft.getInstance().getEntityRenderDispatcher().setRenderShadow(true);
            hidesVanilla = false;
        });
    }

    static void collect(WorldRenderContext context, ArenaCurtain.Place place) {
        Minecraft mc = Minecraft.getInstance();
        if (failed || mc.level == null) return;

        long now = Util.getMillis();
        float partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
        Vec3 lightOffset = MegaArena.getSpot(Vec3.ZERO, -0.5, -0.87).scale(ArenaShadow.LIGHT_SLOPE);
        int count = 0;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof PokemonEntity || entity instanceof Player) || entity.isInvisible() || entity.isSpectator()
                    || count >= MAX_SHADOWS) {
                continue;
            }
            if (entity == mc.getCameraEntity() && !context.camera().isDetached() || MegaEntranceClient.shouldHide(entity)
                    || MegaDefeatClient.shouldHide(entity)) {
                continue;
            }
            if (entity.distanceToSqr(place.x(), place.y(), place.z()) > 48 * 48) continue;
            count++;
            Cast cast = CASTS.computeIfAbsent(entity.getId(), key -> new Cast());
            cast.lastSeen = now;
            long refreshIndex = (now + cast.delay) / REFRESH_MS;
            boolean isDue = refreshIndex != cast.lastRefresh;
            if (isDue) {
                cast.lastRefresh = refreshIndex;
                Vec3 pos = entity.getPosition(partialTick).subtract(place.x(), place.y(), place.z());
                try {
                    castShadow(mc.getEntityRenderDispatcher(), entity, pos, partialTick, cast.shape, lightOffset);
                } catch (RuntimeException e) {
                    failed = true;
                    RaidDenPlus.LOGGER.warn("Couldn't work out a shadow in a Mega arena; leaving them out", e);
                    return;
                }
            }
            if (isDue || cast.mesh.isEmpty()) {
                cast.mesh.rebuild(consumer -> cast.shape.draw(ArenaCurtain.createFixedSink(consumer), STRENGTH));
            }
            RaidRender.submit(MegaFightFog.ORDER_SHADOW, ArenaCurtain.getRenderType(false), cast.mesh, 0, 0, 0);
        }
        CASTS.values().removeIf(cast -> now - cast.lastSeen > 1000);
    }

    private static void castShadow(EntityRenderDispatcher renderer, Entity entity, Vec3 pos, float partialTick, ArenaShadow shape,
            Vec3 lightOffset) {
        shape.begin(pos.x, 0, pos.z, lightOffset.x, lightOffset.z);
        Faces faces = new Faces(shape);
        MultiBufferSource buffers = type -> isBodyType(type) ? faces : NoVertices.INSTANCE;
        RaidRender.glowOverride = buffers;
        try {
            renderer.render(entity, pos.x, pos.y, pos.z, entity.getViewYRot(partialTick), partialTick, new PoseStack(), buffers,
                    LightTexture.FULL_BRIGHT);
        } finally {
            RaidRender.glowOverride = null;
        }
        shape.finish();
    }

    private static boolean isBodyType(RenderType type) {
        return type.format() == DefaultVertexFormat.NEW_ENTITY && type.mode() == VertexFormat.Mode.QUADS;
    }

    private static final class Faces implements VertexConsumer {
        private final ArenaShadow shape;
        private final double[] face = new double[12];
        private int corner;

        Faces(ArenaShadow shape) { this.shape = shape; }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            face[corner * 3] = x;
            face[corner * 3 + 1] = y;
            face[corner * 3 + 2] = z;
            if (++corner == 4) {
                corner = 0;
                shape.addFace(face);
            }
            return this;
        }

        // Models send whole corners at once but we only need the position
        @Override
        public void addVertex(float x, float y, float z, int colour, float u, float v, int overlay, int light, float nx, float ny,
                float nz) {
            addVertex(x, y, z);
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
