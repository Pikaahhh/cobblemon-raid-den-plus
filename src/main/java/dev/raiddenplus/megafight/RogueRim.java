package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.mega.TeraCrown;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

public final class RogueRim extends RaidGlowConsumer {
    private static final float[] RIM_OFFSETS = {0.0036f, 0.0095f, 0.019f};
    private static final float[] RIM_BRIGHTNESS = {0.72f, 0.1f, 0.05f};
    private static final int[] SHIMMER_COLOURS = {0xC6FF98, 0xFFF4CE, 0xFF9CE6, 0xFFF4CE};

    private static final Map<Integer, ResourceLocation> TEXTURES = new HashMap<>();
    private static float glowAmount;
    private static long lastFrameMillis;

    private final Vector3f cornerOrigin, feet; // Both measured from the camera
    private final float height;
    private final float pushBack;
    private final float time;
    private final float strength;
    private final float fadedDistance;
    private final float solidDistance;

    private RogueRim(VertexConsumer base, VertexConsumer light, float height, Vector3f cornerOrigin, Vector3f feet, float strength,
            float[] cameraFade) {
        super(base, light, NO_LAYERS, NO_LAYERS, 0xFFFFFF);
        this.height = height;
        this.cornerOrigin = cornerOrigin;
        this.feet = feet;
        this.strength = strength * cameraFade[2];
        fadedDistance = cameraFade[0];
        solidDistance = cameraFade[1];
        pushBack = 1 + 0.11f * height / Math.max(2, feet.length());
        time = Util.getMillis() % 1_000_000 / 1000f;
    }

    public static void rememberTexture(Entity entity, ResourceLocation texture) {
        if (!isBoss(entity) && !RogueMark.shouldGlow(entity)) return;
        if (TEXTURES.size() > 64) TEXTURES.clear();
        TEXTURES.put(entity.getId(), texture);
    }

    private static boolean isBoss(Entity entity) {
        return entity instanceof PokemonEntity
                && (entity == MegaFightClient.getBoss() || entity == MegaEntranceClient.getBoss() || MegaDuelClient.isBoss(entity));
    }

    public static VertexConsumer wrap(Entity entity, PoseStack pose, VertexConsumer base) {
        boolean isBoss = isBoss(entity);
        ResourceLocation texture = null;
        if (isBoss || hasGlowingMark(entity)) texture = TEXTURES.get(entity.getId());
        if (texture == null || entity.isInvisible() || ShaderPacks.isShadowPass()) return base;

        boolean isWhitedOut = IntroTextures.getWhiteness(entity) > 0;
        boolean isUnseen = RaidRender.glowOverride != null; // It's only being drawn for its shadow or to measure it
        if (!isBoss) {
            if (isWhitedOut || isUnseen) return base;
            return create(entity, pose, base, texture, 1);
        }
        long now = Util.getMillis();
        float change = Math.min(100, now - lastFrameMillis) / 500f;
        lastFrameMillis = now;
        glowAmount = Mth.clamp(glowAmount + (isWhitedOut || MegaFightClient.isBossBeaten() ? -change : change), 0, 1);
        if (glowAmount <= 0 || isUnseen) return base;
        return create(entity, pose, base, texture, glowAmount);
    }

    private static boolean hasGlowingMark(Entity entity) {
        return RogueMark.shouldGlow(entity) && RaidsConfig.rogueMarkGlow() && TeraCrown.getTeraAspect(entity) == null;
    }

    private static VertexConsumer create(Entity entity, PoseStack pose, VertexConsumer base, ResourceLocation texture, float strength) {
        Minecraft mc = Minecraft.getInstance();
        Vector3f feet = entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false))
                .subtract(mc.gameRenderer.getMainCamera().getPosition()).toVector3f();
        // Works out where the model's corners are measured from. If the pose is at its feet they count from the camera
        Vector3f origin = pose.last().pose().getTranslation(new Vector3f());
        boolean isFromCamera = origin.distanceSquared(feet) < origin.lengthSquared();
        float height = (float) Math.max(0.5, SvRaidIntroClient.getDrawnHeight(entity));
        VertexConsumer light = RaidRender.getGlowBuffers().getBuffer(SvRaidStageFx.glowType(IntroTextures.getLightTexture(texture)));
        return new RogueRim(base, light, height, isFromCamera ? new Vector3f() : feet, feet, strength,
                MegaFightFade.getFadeEdge(entity.getId()));
    }

    @Override
    protected void drawGlow(float[] quad) {
        float brightness = getCameraFade(quad);
        if (brightness < 0.02f) return;

        brightness *= strength;
        float middleX = (quad[0] + quad[8] + quad[16] + quad[24]) / 4 + cornerOrigin.x;
        float middleY = (quad[1] + quad[9] + quad[17] + quad[25]) / 4 + cornerOrigin.y;
        float middleZ = (quad[2] + quad[10] + quad[18] + quad[26]) / 4 + cornerOrigin.z;
        float distance = (float) Math.sqrt(middleX * middleX + middleY * middleY + middleZ * middleZ);
        float facing = (quad[5] * middleX + quad[6] * middleY + quad[7] * middleZ) / Math.max(1.0E-3f, distance);
        if (facing <= 0) {
            float edgeLight = (1 + facing) * (1 + facing) * (1 + facing) * 0.26f * brightness;
            if (edgeLight < 0.02f) return;
            for (int k = 0; k < 32; k += 8) {
                addCorner(quad[k], quad[k + 1], quad[k + 2], quad[k + 3], quad[k + 4], getShimmer(quad, k, edgeLight), 1);
            }
            return;
        }

        // The glowing rim around a Rogue Mega. The far side gets pushed out behind the body and you only see what sticks out
        computeEdges(quad);
        for (int i = 0; i < RIM_OFFSETS.length; i++) {
            growQuad(quad, i == 0 ? Math.max(RIM_OFFSETS[0] * height, 0.0011f * distance)
                    : Math.max(RIM_OFFSETS[i] * height, 0.0011f * distance * RIM_OFFSETS[i] / RIM_OFFSETS[0]));
            for (int k = 0; k < 4; k++) {
                int colour;
                if (i == 0) colour = getShimmer(quad, k * 8, RIM_BRIGHTNESS[0] * brightness);
                else colour = dim(0xEDB4FF, RIM_BRIGHTNESS[i] * brightness);
                addCorner(grownCorners[k * 3], grownCorners[k * 3 + 1], grownCorners[k * 3 + 2], quad[k * 8 + 3], quad[k * 8 + 4],
                        colour, pushBack);
            }
        }
    }

    private float getCameraFade(float[] quad) {
        if (strength < 0.02f) return 0;
        float x = quad[0] + cornerOrigin.x, y = quad[1] + cornerOrigin.y, z = quad[2] + cornerOrigin.z;
        float ax = quad[8] - quad[0], ay = quad[9] - quad[1], az = quad[10] - quad[2];
        float bx = quad[24] - quad[0], by = quad[25] - quad[1], bz = quad[26] - quad[2];
        float a = Mth.clamp(-(x * ax + y * ay + z * az) / Math.max(1.0E-6f, ax * ax + ay * ay + az * az), 0, 1);
        float b = Mth.clamp(-(x * bx + y * by + z * bz) / Math.max(1.0E-6f, bx * bx + by * by + bz * bz), 0, 1);
        x += ax * a + bx * b;
        y += ay * a + by * b;
        z += az * a + bz * b;
        float share = Mth.clamp((Mth.sqrt(x * x + y * y + z * z) - fadedDistance) / (solidDistance - fadedDistance), 0, 1);
        return share * share * (3 - 2 * share);
    }

    private int getShimmer(float[] quad, int corner, float brightness) {
        float x = quad[corner] + cornerOrigin.x - feet.x;
        float y = quad[corner + 1] + cornerOrigin.y - feet.y;
        float z = quad[corner + 2] + cornerOrigin.z - feet.z;
        float shimmer = Mth.frac(y / height * 1.6f + (x + z) / height * 0.9f + time * 0.12f) * SHIMMER_COLOURS.length;
        int i = Math.min(SHIMMER_COLOURS.length - 1, (int) shimmer);
        int a = SHIMMER_COLOURS[i];
        int b = SHIMMER_COLOURS[(i + 1) % SHIMMER_COLOURS.length];
        int rgb = 0;
        for (int shift = 16; shift >= 0; shift -= 8) rgb |= Math.round(Mth.lerp(shimmer - i, a >> shift & 255, b >> shift & 255)) << shift;
        return dim(rgb, brightness);
    }

    private static int dim(int rgb, float brightness) {
        return 0xFF000000
                | Math.round((rgb >> 16 & 255) * brightness) << 16
                | Math.round((rgb >> 8 & 255) * brightness) << 8
                | Math.round((rgb & 255) * brightness);
    }

    private void addCorner(float x, float y, float z, float u, float v, int colour, float scale) {
        glow.addVertex((x + cornerOrigin.x) * scale - cornerOrigin.x, (y + cornerOrigin.y) * scale - cornerOrigin.y,
                (z + cornerOrigin.z) * scale - cornerOrigin.z).setColor(colour).setUv(u, v);
    }
}
