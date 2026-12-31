package dev.raiddenplus.mega;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.AfterPack;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class TeraCrystal {
    private static final boolean USE_MEGA_SHOWDOWN_LOOK = Boolean.getBoolean("raid_den_plus.tera.msdCrystal");
    private static final String ASPECT_PREFIX = "msd:tera_";
    private static final float EXPOSURE = 0.15f;
    // Scarlet's colours, which go brighter than white until the exposure squeezes them into 0 to 1
    private static final Map<String, float[]> TYPE_GLOWS = Map.ofEntries(createGlow("bug", 6, 12, 4), createGlow("dark", 14, 4, 4),
            createGlow("dragon", 2, 10, 18), createGlow("electric", 13, 13, 1), createGlow("fairy", 16, 6, 16),
            createGlow("fighting", 20, 4, 2), createGlow("fire", 16, 4, 4), createGlow("flying", 2, 16, 16), createGlow("ghost", 4, 4, 50),
            createGlow("grass", 2, 16, 2), createGlow("ground", 20, 6, 4), createGlow("ice", 4, 12, 12), createGlow("normal", 10, 10, 10),
            createGlow("poison", 8, 2, 60), createGlow("psychic", 14, 2, 12), createGlow("rock", 18, 10, 4), createGlow("steel", 8, 10, 16),
            createGlow("stellar", 12, 12, 12), createGlow("water", 1, 6, 26));
    private static final Set<String> PALE_TYPES = Set.of("normal", "steel", "dark");
    private static final Map<Key, RenderType> RENDER_TYPES = new ConcurrentHashMap<>();
    public static volatile boolean broken;
    private static volatile float typeMix = 0.5f;
    private static volatile @Nullable ResourceLocation lastTexture;

    private record Key(ResourceLocation texture, String type, Kind kind) {}

    // Don't change the order, the shader uses the numbers
    private enum Kind {
        SOLID, LAYER, CROWN, RIM, HALO, LAYER_RIM, LAYER_HALO, BALL;

        boolean isRim() { return this == RIM || this == LAYER_RIM; }
        boolean isHalo() { return this == HALO || this == LAYER_HALO; }
    }

    private static Map.Entry<String, float[]> createGlow(String type, float r, float g, float b) {
        return Map.entry(type, new float[]{applyExposure(r), applyExposure(g), applyExposure(b)});
    }

    private static float applyExposure(float emission) {
        return Math.round((1 - (float) Math.exp(-EXPOSURE * emission)) * 1000) / 1000f;
    }

    public static @Nullable RenderType getRenderType(ResourceLocation texture, String aspect) {
        lastTexture = texture;
        return getOrCreate(texture, aspect, texture.getPath().startsWith("textures/tera_hat/") ? Kind.CROWN : Kind.SOLID);
    }

    static @Nullable RenderType getLayerType(ResourceLocation texture, String aspect) {
        return getOrCreate(texture, aspect, Kind.LAYER);
    }

    public static @Nullable RenderType getBallType(ResourceLocation texture, String aspect) {
        return getOrCreate(texture, aspect, Kind.BALL);
    }

    static @Nullable RenderType getRimType(String aspect) {
        return getOrCreate(lastTexture, aspect, Kind.RIM);
    }

    static @Nullable RenderType getHaloType(String aspect) {
        return getOrCreate(lastTexture, aspect, Kind.HALO);
    }

    static @Nullable RenderType getLayerRimType(ResourceLocation texture, String aspect) {
        return getOrCreate(texture, aspect, Kind.LAYER_RIM);
    }

    static @Nullable RenderType getLayerHaloType(ResourceLocation texture, String aspect) {
        return getOrCreate(texture, aspect, Kind.LAYER_HALO);
    }

    public static void registerDevCommand() {
        if (DevBuild.isDevBuild()) DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("teramix")
                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100)).executes(commandContext -> {
                    typeMix = IntegerArgumentType.getInteger(commandContext, "percent") / 100f;
                    return 1;
                }))));
    }

    static boolean isEnabled() { return !USE_MEGA_SHOWDOWN_LOOK && !broken; }

    private static @Nullable RenderType getOrCreate(@Nullable ResourceLocation texture, @Nullable String aspect, Kind kind) {
        if (!isEnabled() || texture == null || aspect == null || !aspect.startsWith(ASPECT_PREFIX)) return null;
        String type = aspect.substring(ASPECT_PREFIX.length());
        if (!TYPE_GLOWS.containsKey(type)) return null;
        try {
            return RENDER_TYPES.computeIfAbsent(new Key(texture, type, kind), TeraCrystal::create);
        } catch (RuntimeException e) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Couldn't create the Tera crystal render type, falling back to Mega Showdown's: {}", e.toString());
            return null;
        }
    }

    private static RenderType create(Key key) {
        ResourceLocation texture = key.texture;
        float[] glow = TYPE_GLOWS.get(key.type);
        boolean isRim = key.kind.isRim();
        boolean isHalo = key.kind.isHalo();
        boolean isBody = !isRim && !isHalo;
        String name = "raid_den_plus_tera_crystal_"
                + key.type + (key.kind == Kind.SOLID ? "" : "_" + key.kind.name().toLowerCase(Locale.ROOT));
        float keepsOwnLook;
        if (!texture.getPath().contains(TeraCrown.TERAPAGOS)) keepsOwnLook = 0;
        else if (texture.getPath().contains("translucent")) keepsOwnLook = 2;
        else keepsOwnLook = 1;
        RenderStateShard.TexturingStateShard uniforms = new RenderStateShard.TexturingStateShard(name, () -> {
            ShaderInstance shader = RaidRender.getTeraCrystalShader();
            if (shader == null) return;
            shader.safeGetUniform("Glow").set(glow[0], glow[1], glow[2]);
            shader.safeGetUniform("Clear").set(PALE_TYPES.contains(key.type) ? 1f : 0f);
            shader.safeGetUniform("Mode").set(key.kind.ordinal());
            shader.safeGetUniform("Stellar").set(key.type.equals("stellar") ? 1 : 0);
            shader.safeGetUniform("TypeMix").set(typeMix);
            shader.safeGetUniform("Keep").set(keepsOwnLook);
        }, () -> {});
        RenderStateShard.TransparencyStateShard transparency = RenderStateShard.TRANSLUCENT_TRANSPARENCY;
        if (isRim) transparency = RenderStateShard.NO_TRANSPARENCY;
        RenderStateShard.CullStateShard culling = RenderStateShard.NO_CULL;
        if (isBody && key.kind != Kind.CROWN) culling = RenderStateShard.CULL;
        RenderStateShard.WriteMaskStateShard writes = RenderStateShard.COLOR_DEPTH_WRITE;
        if (isHalo) writes = RenderStateShard.COLOR_WRITE;
        RenderType.CompositeState state = RenderType.CompositeState.builder().setShaderState(RaidRender.getTeraCrystalState())
                .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false)).setTexturingState(uniforms)
                .setTransparencyState(transparency).setCullState(culling).setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                .setWriteMaskState(writes).setLightmapState(RenderStateShard.LIGHTMAP).setOverlayState(RenderStateShard.OVERLAY)
                .createCompositeState(isBody);
        RenderType renderType = RenderType.create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, isBody,
                !isRim, state);
        int stage = AfterPack.BODY;
        if (isRim) stage = AfterPack.RIM;
        else if (isHalo) stage = AfterPack.HALO;
        RenderType shadow = isBody ? RenderType.entityCutoutNoCull(texture) : null;
        return AfterPack.wrapType(renderType, !isRim, stage, false, shadow);
    }
}
