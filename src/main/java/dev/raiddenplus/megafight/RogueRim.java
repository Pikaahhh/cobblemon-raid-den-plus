package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.RaidGlowConsumer;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidStageFx;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.mega.TeraCrown;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/** The pale light along a Rogue Mega's edges. */
public final class RogueRim extends RaidGlowConsumer {
    private static final float[] OUT = {0.0036f, 0.0095f, 0.019f};
    private static final float[] BRIGHT = {0.72f, 0.1f, 0.05f};
    private static final float FAR = 0.0011f;
    private static final float BEHIND = 0.11f;
    private static final float SIDE = 0.26f;
    private static final int[] SHIMMER = {0xC6FF98, 0xFFF4CE, 0xFF9CE6, 0xFFF4CE};
    private static final int BEYOND = 0xEDB4FF;
    private static final float FADE = 500;

    private static final Map<Integer, ResourceLocation> TEXTURES = new HashMap<>();
    private static float shown;
    private static long last;

    private final float height, ox, oy, oz, away, time, strength, none, whole;
    private final Vector3f feet;

    private RogueRim(VertexConsumer base, VertexConsumer light, float height, Vector3f from, Vector3f feet, float strength, float[] thins) {
        super(base, light, NONE, NONE, 0xFFFFFF);
        this.height = height;
        this.feet = feet;
        this.strength = strength * thins[2];
        none = thins[0];
        whole = thins[1];
        ox = from.x;
        oy = from.y;
        oz = from.z;
        away = 1 + BEHIND * height / Math.max(2, feet.length());
        time = Util.getMillis() % 1_000_000 / 1000f;
    }

    public static void saw(Entity entity, ResourceLocation texture) {
        if (!boss(entity) && !RogueMark.glows(entity)) return;
        if (TEXTURES.size() > 64) TEXTURES.clear();
        TEXTURES.put(entity.getId(), texture);
    }

    private static boolean boss(Entity entity) {
        return entity instanceof PokemonEntity
                && (entity == MegaFightClient.boss() || entity == MegaEntranceClient.boss() || MegaDuelClient.isBoss(entity));
    }

    public static VertexConsumer wrap(Entity entity, PoseStack pose, VertexConsumer base) {
        boolean boss = boss(entity);
        ResourceLocation texture = boss || marked(entity) ? TEXTURES.get(entity.getId()) : null;
        if (texture == null || entity.isInvisible() || ShaderPacks.shadowPass()) return base;
        if (!boss) return SvRaidIntroClient.whiteness(entity) > 0 ? base : of(entity, pose, base, texture, 1);
        long now = Util.getMillis();
        boolean on = !MegaFightClient.bossBeaten() && SvRaidIntroClient.whiteness(entity) <= 0;
        float step = Math.min(100, now - last) / FADE;
        last = now;
        shown = Mth.clamp(shown + (on ? step : -step), 0, 1);
        return shown <= 0 ? base : of(entity, pose, base, texture, shown);
    }

    private static boolean marked(Entity entity) {
        return RogueMark.glows(entity) && RaidsConfig.rogueMarkGlow() && TeraCrown.aspect(entity) == null;
    }

    private static VertexConsumer of(Entity entity, PoseStack pose, VertexConsumer base, ResourceLocation texture, float strength) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 feet = entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false))
                .subtract(mc.gameRenderer.getMainCamera().getPosition());
        Vector3f o = pose.last().pose().getTranslation(new Vector3f());
        boolean camera = o.distanceSquared((float) feet.x, (float) feet.y, (float) feet.z) < o.lengthSquared();
        float height = (float) Math.max(0.5, SvRaidIntroClient.drawnHeight(entity));
        VertexConsumer light = RaidRender.glowBuffers().getBuffer(SvRaidStageFx.glowType(SvRaidIntroClient.lightTexture(texture)));
        return new RogueRim(base, light, height, camera ? new Vector3f() : feet.toVector3f(), feet.toVector3f(), strength,
                MegaFightFade.edge(entity.getId()));
    }

    @Override
    protected void emit(float[] q) {
        float lit = near(q);
        if (lit < 0.02f) return;
        lit *= strength;
        float nx = q[5];
        float ny = q[6];
        float nz = q[7];
        float mx = (q[0] + q[8] + q[16] + q[24]) / 4 + ox;
        float my = (q[1] + q[9] + q[17] + q[25]) / 4 + oy;
        float mz = (q[2] + q[10] + q[18] + q[26]) / 4 + oz;
        float off = (float) Math.sqrt(mx * mx + my * my + mz * mz);
        float facing = (nx * mx + ny * my + nz * mz) / Math.max(1.0E-3f, off);
        if (facing <= 0) {
            float side = (float) Math.pow(1 + facing, 3) * SIDE * lit;
            if (side < 0.02f) return;
            for (int k = 0; k < 32; k += 8) {
                put(q[k], q[k + 1], q[k + 2], q[k + 3], q[k + 4], colour(q, k, side), 1);
            }
            return;
        }
        edges(q);
        for (int i = 0; i < OUT.length; i++) {
            grow(q, i == 0 ? Math.max(OUT[0] * height, FAR * off) : Math.max(OUT[i] * height, FAR * off * OUT[i] / OUT[0]));
            for (int k = 0; k < 4; k++) {
                put(at[k * 3], at[k * 3 + 1], at[k * 3 + 2], q[k * 8 + 3], q[k * 8 + 4],
                        i == 0 ? colour(q, k * 8, BRIGHT[0] * lit) : times(BEYOND, BRIGHT[i] * lit), away);
            }
        }
    }

    private float near(float[] q) {
        if (strength < 0.02f) return 0;
        float x = q[0] + ox;
        float y = q[1] + oy;
        float z = q[2] + oz;
        float ax = q[8] - q[0];
        float ay = q[9] - q[1];
        float az = q[10] - q[2];
        float bx = q[24] - q[0];
        float by = q[25] - q[1];
        float bz = q[26] - q[2];
        float a = Mth.clamp(-(x * ax + y * ay + z * az) / Math.max(1.0E-6f, ax * ax + ay * ay + az * az), 0, 1);
        float b = Mth.clamp(-(x * bx + y * by + z * bz) / Math.max(1.0E-6f, bx * bx + by * by + bz * bz), 0, 1);
        x += ax * a + bx * b;
        y += ay * a + by * b;
        z += az * a + bz * b;
        float k = Mth.clamp((Mth.sqrt(x * x + y * y + z * z) - none) / (whole - none), 0, 1);
        return k * k * (3 - 2 * k);
    }

    private int colour(float[] q, int k, float s) {
        float x = q[k] + ox - feet.x;
        float y = q[k + 1] + oy - feet.y;
        float z = q[k + 2] + oz - feet.z;
        float p = (y / height * 1.6f + (x + z) / height * 0.9f + time * 0.12f) % 1f * SHIMMER.length;
        if (p < 0) p += SHIMMER.length;
        int i = Math.min(SHIMMER.length - 1, (int) p);
        int a = SHIMMER[i];
        int b = SHIMMER[(i + 1) % SHIMMER.length];
        float t = p - i;
        int r = Math.round(Mth.lerp(t, a >> 16 & 255, b >> 16 & 255));
        int g = Math.round(Mth.lerp(t, a >> 8 & 255, b >> 8 & 255));
        int l = Math.round(Mth.lerp(t, a & 255, b & 255));
        return times(r << 16 | g << 8 | l, s);
    }

    private static int times(int rgb, float s) {
        return 0xFF000000 | Math.round((rgb >> 16 & 255) * s) << 16 | Math.round((rgb >> 8 & 255) * s) << 8 | Math.round((rgb & 255) * s);
    }

    private void put(float x, float y, float z, float u, float v, int c, float far) {
        glow.addVertex((x + ox) * far - ox, (y + oy) * far - oy, (z + oz) * far - oz, c, u, v, OverlayTexture.NO_OVERLAY, 0xF000F0, 0, 1,
                0);
    }
}
