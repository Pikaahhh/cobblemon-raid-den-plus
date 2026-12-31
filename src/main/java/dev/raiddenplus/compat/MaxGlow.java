package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.mega.DynamaxPalette;
import dev.raiddenplus.megafight.MegaArena;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;

public final class MaxGlow extends RaidGlowConsumer {
    private static final int GLOW_COLOUR = 0xFF2A78;
    private static final int MIN_LIGHT = 12;
    private static final float[] LAYER_SIZES = {1, 2.3f, 4.2f, 7f};
    private static final float[] LAYER_BRIGHTNESS = {0.6f, 0.32f, 0.18f, 0.09f};
    private static final float CLOUD_HEIGHT = 1.72f;
    private static final float CLOUD_RADIUS = 1.6f;
    private static final float CLOUD_THICKNESS = 0.5f;
    private static final Map<Integer, ResourceLocation> TEXTURES = new HashMap<>();
    private static final Map<Integer, ModelTop> TOPS = new HashMap<>();

    // Models don't match their hitboxes so this goes off what actually gets drawn
    private static final class ModelTop {
        float x, z;
        float reach;
        float frameHeight = -1;
        float easedHeight = -1;
        float maxHeight = -1;
        long lastFrameTime;
    }

    private final float depthScale;
    private final float[] layerOffsets = new float[LAYER_SIZES.length];
    private final Vector3f poseOffset;
    private final Vector3f feet;
    private final int[] colours = new int[LAYER_SIZES.length];
    private final ModelTop top;

    private MaxGlow(VertexConsumer base, VertexConsumer glow, float glowSize, Vector3f poseOffset, ModelTop top, Vec3 feet, int rgb,
            float brightness) {
        super(base, glow, NO_LAYERS, NO_LAYERS, rgb);
        this.poseOffset = poseOffset;
        this.top = top;
        this.feet = feet.toVector3f();
        depthScale = 1 + (float) (glowSize * 70 / Math.max(2, feet.length()));
        float pulse = 0.9f + 0.1f * (float) Math.sin(Util.getMillis() / 1000.0 * 2.4);
        for (int i = 0; i < LAYER_SIZES.length; i++) {
            layerOffsets[i] = LAYER_SIZES[i] * glowSize;
            float layerBrightness = LAYER_BRIGHTNESS[i] * pulse * brightness;
            colours[i] = 0xFF;
            for (int shift = 16; shift >= 0; shift -= 8) {
                colours[i] = colours[i] << 8 | Math.round(Math.min(255, (rgb >> shift & 255) * layerBrightness));
            }
        }
    }

    static double getTopHeight(@Nullable Entity entity, double fallback) {
        ModelTop top = entity == null ? null : TOPS.get(entity.getId());
        if (top == null || top.maxHeight <= 0) return fallback;
        return top.maxHeight;
    }

    public static boolean isDynamaxed(Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon) || !pokemon.level().isClientSide()) return false;
        Set<String> aspects = pokemon.getPokemon().getAspects();
        return aspects.contains("msd:dmax") || aspects.contains("gmax");
    }

    static void rememberTexture(Entity entity, ResourceLocation texture) {
        if (!isDynamaxed(entity)) return;
        if (TEXTURES.size() > 256) {
            TEXTURES.clear();
            TOPS.clear();
        }
        TEXTURES.put(entity.getId(), texture);
    }

    public static @Nullable ResourceLocation getGlowTexture(Entity entity) {
        ResourceLocation texture = TEXTURES.get(entity.getId());
        if (texture == null || !isDynamaxed(entity) || BossGlow.getGlow(entity) != null) return null;
        return IntroTextures.getLightTexture(texture);
    }

    // Some shader packs make these too dark to see unless they get a bit of light
    public static int brightenLight(int light) {
        if (ShaderPacks.isPackOn() && (SvRaidDensClient.isMax() || MegaArena.isInArena(Minecraft.getInstance().level))) {
            return LightTexture.pack(Math.max(LightTexture.block(light), MIN_LIGHT), LightTexture.sky(light));
        }
        return light;
    }

    public static VertexConsumer create(Entity entity, PoseStack pose, VertexConsumer base, VertexConsumer glow) {
        double height = SvRaidIntroClient.getDrawnHeight(entity);
        Vec3 feet = getFeetOffset(entity);
        ModelTop top = TOPS.computeIfAbsent(entity.getId(), id -> new ModelTop());
        long now = System.nanoTime();
        // Smoothed out or the clouds would jump around with the animation
        if (top.frameHeight > 0) {
            float eased;
            if (top.easedHeight < 0) eased = 1;
            else eased = (float) (1 - Math.exp(-5 * Math.min(0.25, (now - top.lastFrameTime) / 1e9)));
            top.easedHeight += (top.frameHeight - top.easedHeight) * eased;
            top.maxHeight = Math.max(top.maxHeight, top.easedHeight);
        }

        top.lastFrameTime = now;
        top.frameHeight = -1;
        if (top.reach <= 0) top.reach = (float) (height * 0.3);
        float[] catchGlow = MaxCatchClient.getGlow(entity);
        Vector3f poseOffset = includesPosition(pose, feet) ? new Vector3f() : feet.toVector3f();
        int argb = GLOW_COLOUR;
        float brightness = 1f;
        if (catchGlow != null) {
            argb = (int) catchGlow[0];
            brightness = catchGlow[1];
        }
        return new MaxGlow(base, glow, (float) Math.max(0.02, height * 0.007), poseOffset, top, feet,
                DynamaxPalette.fromEntity(entity).shiftHue(argb), brightness);
    }

    private static Vec3 getFeetOffset(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        return entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)).subtract(mc.gameRenderer.getMainCamera().getPosition());
    }

    private static boolean includesPosition(PoseStack pose, Vec3 feet) {
        Vector3f posePos = pose.last().pose().getTranslation(new Vector3f());
        return posePos.distanceSquared((float) feet.x, (float) feet.y, (float) feet.z) < posePos.lengthSquared();
    }

    @Override
    protected void drawGlow(float[] vertices) {
        float reachSquared = top.reach * top.reach;
        for (int offset = 0; offset < 32; offset += 8) {
            float x = vertices[offset] + poseOffset.x - feet.x - top.x;
            float z = vertices[offset + 2] + poseOffset.z - feet.z - top.z;
            if (x * x + z * z < reachSquared) top.frameHeight = Math.max(top.frameHeight, vertices[offset + 1] + poseOffset.y - feet.y);
        }

        float middleX = (vertices[0] + vertices[8] + vertices[16] + vertices[24]) / 4 + poseOffset.x;
        float middleY = (vertices[1] + vertices[9] + vertices[17] + vertices[25]) / 4 + poseOffset.y;
        float middleZ = (vertices[2] + vertices[10] + vertices[18] + vertices[26]) / 4 + poseOffset.z;
        // Only the back is drawn since the front would cover the Pokemon
        if (vertices[5] * middleX + vertices[6] * middleY + vertices[7] * middleZ <= 0) return;
        computeEdges(vertices);
        for (int i = 0; i < LAYER_SIZES.length; i++) {
            growQuad(vertices, layerOffsets[i]);
            for (int k = 0; k < 4; k++) {
                glow.addVertex((grownCorners[k * 3] + poseOffset.x) * depthScale - poseOffset.x,
                        (grownCorners[k * 3 + 1] + poseOffset.y) * depthScale - poseOffset.y,
                        (grownCorners[k * 3 + 2] + poseOffset.z) * depthScale - poseOffset.z).setColor(colours[i])
                        .setUv(vertices[k * 8 + 3], vertices[k * 8 + 4]);
            }
        }
    }

    public static void placeClouds(PokemonEntity pokemon, PoseStack pose) {
        if (!isDynamaxed(pokemon)) return;

        var matrix = pose.last().pose();
        double height = SvRaidIntroClient.getDrawnHeight(pokemon);
        if (height < 0.5 || matrix.getScale(new Vector3f()).y < 1e-3f) return;
        Vec3 feet = getFeetOffset(pokemon);
        boolean hasPosition = includesPosition(pose, feet);
        Vector3f head = matrix.getTranslation(new Vector3f());
        float radius = (float) Math.max(height * 0.24, Math.min(height * 0.36, SvRaidIntroClient.getDrawnWidth(pokemon) * 0.42));
        float cloudScale = radius / CLOUD_RADIUS;
        ModelTop top = TOPS.computeIfAbsent(pokemon.getId(), id -> new ModelTop());
        top.x = head.x - (hasPosition ? (float) feet.x : 0);
        top.z = head.z - (hasPosition ? (float) feet.z : 0);
        top.reach = radius * 1.15f;
        float topHeight;
        if (top.maxHeight > 0) topHeight = Math.min(top.maxHeight, (float) (height * 1.4));
        else topHeight = (float) (height * 1.2);
        float cloudY = (hasPosition ? (float) feet.y : 0) + topHeight + CLOUD_THICKNESS / 2 * cloudScale + (float) (height * 0.1);
        boolean isUpsideDown = matrix.transformDirection(new Vector3f(0, -1, 0)).y > 0;
        boolean isMirrored = matrix.determinant3x3() < 0;
        matrix.identity().translate(head.x, cloudY - CLOUD_HEIGHT * cloudScale, head.z);
        if (isUpsideDown && !isMirrored) matrix.rotateX((float) Math.PI);
        else if (isMirrored) {
            int flipX = -1;
            int flipY = 1;
            if (isUpsideDown) {
                flipX = 1;
                flipY = -1;
            }
            matrix.scale(flipX, flipY, 1);
        }
        pose.last().normal().set(matrix);
        matrix.scale(cloudScale);
    }
}
