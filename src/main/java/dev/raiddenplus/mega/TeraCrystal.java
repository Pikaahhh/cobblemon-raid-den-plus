package dev.raiddenplus.mega;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.AfterPack;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.dev.DevClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The faceted crystal look of a Terastallized Pokémon. */
public final class TeraCrystal {
    static final boolean OFF = Boolean.getBoolean("raid_den_plus.tera.msdCrystal");
    static final Map<String, float[]> TINTS = Map.ofEntries(Map.entry("bug", new float[]{0.60f, 0.80f, 0.20f}),
            Map.entry("dark", new float[]{0.30f, 0.30f, 0.30f}), Map.entry("dragon", new float[]{0.50f, 0.40f, 1.00f}),
            Map.entry("electric", new float[]{1.00f, 1.00f, 0.30f}), Map.entry("fairy", new float[]{1.00f, 0.60f, 0.90f}),
            Map.entry("fighting", new float[]{0.80f, 0.30f, 0.20f}), Map.entry("fire", new float[]{1.00f, 0.30f, 0.20f}),
            Map.entry("flying", new float[]{0.70f, 0.70f, 1.00f}), Map.entry("ghost", new float[]{0.60f, 0.50f, 0.90f}),
            Map.entry("grass", new float[]{0.30f, 1.00f, 0.40f}), Map.entry("ground", new float[]{0.80f, 0.65f, 0.40f}),
            Map.entry("ice", new float[]{0.60f, 0.90f, 1.00f}), Map.entry("normal", new float[]{0.90f, 0.90f, 0.90f}),
            Map.entry("poison", new float[]{0.70f, 0.30f, 0.80f}), Map.entry("psychic", new float[]{1.00f, 0.40f, 0.70f}),
            Map.entry("rock", new float[]{0.70f, 0.60f, 0.40f}), Map.entry("steel", new float[]{0.70f, 0.75f, 0.80f}),
            Map.entry("stellar", new float[]{1.00f, 1.00f, 1.00f}), Map.entry("water", new float[]{0.30f, 0.60f, 1.00f}));
    static final Map<String, float[]> EMISSION = Map.ofEntries(Map.entry("normal", new float[]{10, 10, 10}),
            Map.entry("fighting", new float[]{20, 4, 2}), Map.entry("flying", new float[]{2, 16, 16}),
            Map.entry("poison", new float[]{8, 2, 60}), Map.entry("ground", new float[]{20, 6, 4}),
            Map.entry("rock", new float[]{18, 10, 4}), Map.entry("bug", new float[]{6, 12, 4}), Map.entry("ghost", new float[]{4, 4, 50}),
            Map.entry("steel", new float[]{8, 10, 16}), Map.entry("fire", new float[]{16, 4, 4}), Map.entry("water", new float[]{1, 6, 26}),
            Map.entry("grass", new float[]{2, 16, 2}), Map.entry("electric", new float[]{13, 13, 1}),
            Map.entry("psychic", new float[]{14, 2, 12}), Map.entry("ice", new float[]{4, 12, 12}),
            Map.entry("dragon", new float[]{2, 10, 18}), Map.entry("dark", new float[]{14, 4, 4}),
            Map.entry("fairy", new float[]{16, 6, 16}), Map.entry("stellar", new float[]{12, 12, 12}));
    private static final float EXPOSURE = 0.15f;
    static volatile float typeMix = 0.5f;
    private static final int SOLID = 0;
    private static final int LAYER = 1;
    private static final int CROWN = 2;
    private static final int RIM = 3;
    private static final int HALO = 4;
    private static final int LAYER_RIM = 5;
    private static final int LAYER_HALO = 6;
    private static final int BALL = 7;
    private static final String[] KINDS = {"", "_layer", "_crown", "_rim", "_halo", "_layer_rim", "_layer_halo", "_ball"};
    private static final Map<ResourceLocation, Map<String, RenderType[]>> TYPES = new ConcurrentHashMap<>();
    private static volatile boolean broken;
    private static volatile @Nullable ResourceLocation last;

    private TeraCrystal() {
    }

    public static @Nullable RenderType renderType(ResourceLocation texture, String aspect) {
        last = texture;
        return make(texture, aspect, texture.getPath().startsWith("textures/tera_hat/") ? CROWN : SOLID);
    }

    public static @Nullable RenderType layerType(ResourceLocation texture, String aspect) {
        return make(texture, aspect, LAYER);
    }

    public static @Nullable RenderType ballType(ResourceLocation texture, String aspect) {
        return make(texture, aspect, BALL);
    }

    static @Nullable RenderType rimType(String aspect) {
        ResourceLocation texture = last;
        return texture == null ? null : make(texture, aspect, RIM);
    }

    static @Nullable RenderType layerRimType(ResourceLocation texture, String aspect) {
        return make(texture, aspect, LAYER_RIM);
    }

    static @Nullable RenderType layerHaloType(ResourceLocation texture, String aspect) {
        return make(texture, aspect, LAYER_HALO);
    }

    static @Nullable RenderType haloType(String aspect) {
        ResourceLocation texture = last;
        return texture == null ? null : make(texture, aspect, HALO);
    }

    public static void registerDev() {
        DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("teramix")
                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
                    typeMix = IntegerArgumentType.getInteger(c, "percent") / 100f;
                    return 1;
                }))));
    }

    public static boolean on() {
        return !OFF && !broken;
    }

    private static @Nullable RenderType make(ResourceLocation texture, String aspect, int kind) {
        if (OFF || broken || aspect == null || !aspect.startsWith("msd:tera_")) return null;
        Map<String, RenderType[]> byAspect = TYPES.get(texture);
        RenderType[] made = byAspect == null ? null : byAspect.get(aspect);
        if (made != null && made[kind] != null) return made[kind];
        String type = aspect.substring("msd:tera_".length());
        if (!TINTS.containsKey(type)) return null;
        try {
            made = TYPES.computeIfAbsent(texture, key -> new ConcurrentHashMap<>())
                    .computeIfAbsent(aspect, key -> new RenderType[KINDS.length]);
            synchronized (made) {
                if (made[kind] == null) made[kind] = create(texture, type, kind);
                return made[kind];
            }
        } catch (RuntimeException e) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Couldn't create the Tera crystal render type, falling back to Mega Showdown's: {}", e.toString());
            return null;
        }
    }

    private static RenderType create(ResourceLocation texture, String type, int kind) {
        float[] tint = TINTS.get(type);
        float[] light = EMISSION.get(type);
        float[] glow = {glow(light[0]), glow(light[1]), glow(light[2])};
        int mode = kind;
        String name = type + KINDS[kind];
        int stellar = type.equals("stellar") ? 1 : 0;
        float keep = !texture.getPath().contains(TeraCrown.TERAPAGOS) ? 0 : texture.getPath().contains("translucent") ? 2 : 1;
        boolean rim = kind == RIM || kind == LAYER_RIM;
        boolean halo = kind == HALO || kind == LAYER_HALO;
        RenderStateShard.TexturingStateShard uniforms = new RenderStateShard.TexturingStateShard("raid_den_plus_tera_crystal_" + name,
                () -> {
                    ShaderInstance shader = RaidRender.teraCrystalShader();
                    if (shader == null) return;
                    shader.safeGetUniform("Tint").set(tint[0], tint[1], tint[2]);
                    shader.safeGetUniform("Glow").set(glow[0], glow[1], glow[2]);
                    shader.safeGetUniform("Mode").set(mode);
                    shader.safeGetUniform("Stellar").set(stellar);
                    shader.safeGetUniform("TypeMix").set(typeMix);
                    shader.safeGetUniform("Keep").set(keep);
                }, () -> {
                });
        RenderType.CompositeState state = RenderType.CompositeState.builder()
                .setShaderState(RaidRender.teraCrystalShaderState())
                .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                .setTexturingState(uniforms)
                .setTransparencyState(rim ? RenderStateShard.NO_TRANSPARENCY : RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                .setCullState(rim || halo || kind == CROWN ? RenderStateShard.NO_CULL : RenderStateShard.CULL)
                .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                .setWriteMaskState(halo ? RenderStateShard.COLOR_WRITE : RenderStateShard.COLOR_DEPTH_WRITE)
                .setLightmapState(RenderStateShard.LIGHTMAP)
                .setOverlayState(RenderStateShard.OVERLAY)
                .createCompositeState(!rim && !halo);
        RenderType made = RenderType.create("raid_den_plus_tera_crystal_" + name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                1536, !rim && !halo, !rim, state);
        return AfterPack.type(made, !rim, rim ? AfterPack.RIM : halo ? AfterPack.HALO : AfterPack.BODY, false,
                rim || halo ? null : RenderType.entityCutoutNoCull(texture));
    }

    private static float glow(float emission) {
        return Math.round((1 - (float) Math.exp(-EXPOSURE * emission)) * 1000) / 1000f;
    }
}
