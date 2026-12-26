package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** The fighters' shadows on a Mega arena's floor, in place of Minecraft's round ones there. */
final class ArenaShadows {
    private static final long REFRESH = 33;
    private static final int MOST = 12;
    private static final double STRENGTH = 0.62;

    private static final class Cast {
        final ArenaShadow shape = new ArenaShadow();
        long at;
        long seen;
    }

    private static final Map<Integer, Cast> CASTS = new HashMap<>();
    private static boolean failed, hidden;

    private ArenaShadows() {
    }

    static void register() {
        WorldRenderEvents.START.register(ctx -> {
            hidden = !failed && MegaArena.in(Minecraft.getInstance().level);
            if (hidden) Minecraft.getInstance().getEntityRenderDispatcher().setRenderShadow(false);
        });
        WorldRenderEvents.END.register(ctx -> {
            if (hidden) Minecraft.getInstance().getEntityRenderDispatcher().setRenderShadow(true);
            hidden = false;
        });
    }

    static void collect(WorldRenderContext ctx, MegaFlameWall.Place p) {
        Minecraft mc = Minecraft.getInstance();
        if (failed || mc.level == null) return;
        long now = Util.getMillis();
        float part = ctx.tickCounter().getGameTimeDeltaPartialTick(false);
        Vec3 cam = ctx.camera().getPosition();
        Vec3 fall = MegaArena.spot(Vec3.ZERO, -0.5, -0.87).scale(ArenaShadow.LIGHT_FALL);
        int count = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof PokemonEntity || e instanceof Player) || e.isInvisible() || e.isSpectator() || count >= MOST) continue;
            if (e == mc.getCameraEntity() && !ctx.camera().isDetached() || MegaEntranceClient.hides(e) || MegaDefeatClient.hides(e))
                continue;
            if (e.distanceToSqr(p.x(), p.y(), p.z()) > 48 * 48) continue;
            count++;
            Cast cast = CASTS.computeIfAbsent(e.getId(), k -> new Cast());
            cast.seen = now;
            if (now - cast.at >= REFRESH) {
                cast.at = now;
                Vec3 at = e.getPosition(part).subtract(p.x(), p.y(), p.z());
                try {
                    cast(mc.getEntityRenderDispatcher(), e, at, part, cast.shape, fall);
                } catch (RuntimeException x) {
                    failed = true;
                    RaidDenPlus.LOGGER.warn("Couldn't work out a shadow in a Mega arena; leaving them out", x);
                    return;
                }
            }
            RaidRender.submit(MegaFightFog.ORDER_SHADOW, MegaFlameWall.type(false),
                    out -> cast.shape.draw(MegaFlameWall.sink(out), cam.x - p.x(), cam.y - p.y(), cam.z - p.z(), STRENGTH));
        }
        CASTS.values().removeIf(c -> now - c.seen > 1000);
    }

    private static void cast(EntityRenderDispatcher renderer, Entity e, Vec3 at, float part, ArenaShadow shape, Vec3 fall) {
        shape.begin(at.x, 0, at.z, fall.x, fall.z);
        Faces faces = new Faces(shape);
        MultiBufferSource into = type -> body(type) ? faces : Nothing.INSTANCE;
        RaidRender.aside = into;
        try {
            renderer.render(e, at.x, at.y, at.z, e.getViewYRot(part), part, new PoseStack(), into, LightTexture.FULL_BRIGHT);
        } finally {
            RaidRender.aside = null;
        }
        shape.end();
    }

    private static boolean body(RenderType type) {
        return type.format() == DefaultVertexFormat.NEW_ENTITY && type.mode() == VertexFormat.Mode.QUADS;
    }

    private static final class Faces implements VertexConsumer {
        private final ArenaShadow shape;
        private final double[] face = new double[12];
        private int corner;

        Faces(ArenaShadow shape) {
            this.shape = shape;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            face[corner * 3] = x;
            face[corner * 3 + 1] = y;
            face[corner * 3 + 2] = z;
            if (++corner == 4) {
                corner = 0;
                shape.face(face);
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    private enum Nothing implements VertexConsumer {
        INSTANCE;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
