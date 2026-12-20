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

/**
 * A faceted Tera crystal look in place of Mega Showdown's, whose tera_crystal_&lt;type&gt; shaders only tint the body and barely show on
 * near-grey types such as Steel and Dark. mixin.TeraCrystalMixin hands out these render types from MSDRenderTypes.pokemonShader, so
 * the body, its crown and every other caller get them. They all use one shader (shaders/core/tera_crystal) with the type's colours
 * passed as uniforms (Tint, Glow, Mode, Stellar), set as each render type is drawn. Variants: the see-through LAYER that
 * mega.TeraLayers draws model layers with, CROWN for the crown (textures/tera_hat/, keeps its own colours), and RIM and HALO for
 * mega.TeraRim's edge line and the light off it. -Draid_den_plus.tera.msdCrystal=true leaves Mega Showdown's own look.
 */
public final class TeraCrystal {
    static final boolean OFF = Boolean.getBoolean("raid_den_plus.tera.msdCrystal");
    /** The type colours, matching Mega Showdown's tera_crystal_&lt;type&gt;.fsh tints. */
    static final Map<String, float[]> TINTS = Map.ofEntries(
            Map.entry("bug", new float[] {0.60f, 0.80f, 0.20f}), Map.entry("dark", new float[] {0.30f, 0.30f, 0.30f}),
            Map.entry("dragon", new float[] {0.50f, 0.40f, 1.00f}), Map.entry("electric", new float[] {1.00f, 1.00f, 0.30f}),
            Map.entry("fairy", new float[] {1.00f, 0.60f, 0.90f}), Map.entry("fighting", new float[] {0.80f, 0.30f, 0.20f}),
            Map.entry("fire", new float[] {1.00f, 0.30f, 0.20f}), Map.entry("flying", new float[] {0.70f, 0.70f, 1.00f}),
            Map.entry("ghost", new float[] {0.60f, 0.50f, 0.90f}), Map.entry("grass", new float[] {0.30f, 1.00f, 0.40f}),
            Map.entry("ground", new float[] {0.80f, 0.65f, 0.40f}), Map.entry("ice", new float[] {0.60f, 0.90f, 1.00f}),
            Map.entry("normal", new float[] {0.90f, 0.90f, 0.90f}), Map.entry("poison", new float[] {0.70f, 0.30f, 0.80f}),
            Map.entry("psychic", new float[] {1.00f, 0.40f, 0.70f}), Map.entry("rock", new float[] {0.70f, 0.60f, 0.40f}),
            Map.entry("steel", new float[] {0.70f, 0.75f, 0.80f}), Map.entry("stellar", new float[] {1.00f, 1.00f, 1.00f}),
            Map.entry("water", new float[] {0.30f, 0.60f, 1.00f}));
    /** Scarlet/Violet's edge light for each type (EmissionColor in effect/materials/jewel_m00 for Normal to m17 for Fairy), brighter
     *  than white; EXPOSURE brings it into 0 to 1. The game's Dark is red. Stellar has none of its own: the shader draws a rainbow. */
    static final Map<String, float[]> EMISSION = Map.ofEntries(
            Map.entry("normal", new float[] {10, 10, 10}), Map.entry("fighting", new float[] {20, 4, 2}),
            Map.entry("flying", new float[] {2, 16, 16}), Map.entry("poison", new float[] {8, 2, 60}),
            Map.entry("ground", new float[] {20, 6, 4}), Map.entry("rock", new float[] {18, 10, 4}),
            Map.entry("bug", new float[] {6, 12, 4}), Map.entry("ghost", new float[] {4, 4, 50}),
            Map.entry("steel", new float[] {8, 10, 16}), Map.entry("fire", new float[] {16, 4, 4}),
            Map.entry("water", new float[] {1, 6, 26}), Map.entry("grass", new float[] {2, 16, 2}),
            Map.entry("electric", new float[] {13, 13, 1}), Map.entry("psychic", new float[] {14, 2, 12}),
            Map.entry("ice", new float[] {4, 12, 12}), Map.entry("dragon", new float[] {2, 10, 18}),
            Map.entry("dark", new float[] {14, 4, 4}), Map.entry("fairy", new float[] {16, 6, 16}),
            Map.entry("stellar", new float[] {12, 12, 12}));
    private static final float EXPOSURE = 0.15f;
    /** How far the body's colours are pulled to the type's light, 0 to 1 (the shader's TypeMix). */
    static volatile float typeMix = 0.5f;
    /** The variants, by index: the index is also the shader's Mode uniform. */
    private static final int SOLID = 0, LAYER = 1, CROWN = 2, RIM = 3, HALO = 4, LAYER_RIM = 5, LAYER_HALO = 6, BALL = 7;
    private static final String[] KINDS = {"", "_layer", "_crown", "_rim", "_halo", "_layer_rim", "_layer_halo", "_ball"};
    /** Render types made so far, by texture, then aspect, then variant. Looked up for every body, layer and crown drawn, so the key
     *  is never built as a string. */
    private static final Map<ResourceLocation, Map<String, RenderType[]>> TYPES = new ConcurrentHashMap<>();
    private static volatile boolean broken;
    /** The texture last asked for: the body or crown about to be drawn. */
    private static volatile @Nullable ResourceLocation last;

    private TeraCrystal() {
    }

    /** The crystal render type for a texture under a Tera aspect (msd:tera_&lt;type&gt;), or null to leave it to Mega Showdown. */
    public static @Nullable RenderType renderType(ResourceLocation texture, String aspect) {
        last = texture;
        return make(texture, aspect, texture.getPath().startsWith("textures/tera_hat/") ? CROWN : SOLID);
    }

    /** The see-through crystal for a model layer (mega.TeraLayers), keeping each texel's alpha; null leaves it to Mega Showdown. */
    public static @Nullable RenderType layerType(ResourceLocation texture, String aspect) {
        return make(texture, aspect, LAYER);
    }

    /**
     * The crystal on a Poké Ball (compat.CatchBall): the ball's own texture is faded so the type's colour fills it. Its vertex
     * colours say which facets it is cut into (CatchCrystal.Quad.place). Null leaves it to Mega Showdown.
     */
    public static @Nullable RenderType ballType(ResourceLocation texture, String aspect) {
        return make(texture, aspect, BALL);
    }

    /** The bright line round the body or crown whose render type was just asked for (mega.TeraRim), or null. */
    static @Nullable RenderType rimType(String aspect) {
        ResourceLocation texture = last;
        return texture == null ? null : make(texture, aspect, RIM);
    }

    /** The bright line round a see-through model layer, cut out at the layer's own faint alpha. */
    static @Nullable RenderType layerRimType(ResourceLocation texture, String aspect) {
        return make(texture, aspect, LAYER_RIM);
    }

    /** The light off a layer's line. */
    static @Nullable RenderType layerHaloType(ResourceLocation texture, String aspect) {
        return make(texture, aspect, LAYER_HALO);
    }

    /** The light off that line, or null. Its vertex colour sets how strong it is; it is alpha blended because added light washed out
     *  to white in daylight. */
    static @Nullable RenderType haloType(String aspect) {
        ResourceLocation texture = last;
        return texture == null ? null : make(texture, aspect, HALO);
    }

    /** Dev builds: /teramix &lt;0-100&gt; sets typeMix, to compare strengths. */
    public static void registerDev() {
        DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("teramix")
                .then(ClientCommandManager.argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
                    typeMix = IntegerArgumentType.getInteger(c, "percent") / 100f;
                    return 1;
                }))));
    }

    /** Whether this class's crystal is in use (else Mega Showdown's own). */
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
            made = TYPES.computeIfAbsent(texture, key -> new ConcurrentHashMap<>()).computeIfAbsent(aspect, key -> new RenderType[KINDS.length]);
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

    /** An entity render type (NEW_ENTITY vertices, depth tested): translucent, culled and writing depth for the body and a layer, the
     *  same but two-sided for the crown (with crumbling and the outline, like the body's own); opaque and two-sided for the rim;
     *  translucent, two-sided and writing no depth for the halo. The crown is two-sided because some crowns (Psychic's most of all) are
     *  built from flat plates with one face: culled, a plate seen from its back was gone and its edge line showed as a solid sheet. */
    private static RenderType create(ResourceLocation texture, String type, int kind) {
        float[] tint = TINTS.get(type), light = EMISSION.get(type);
        float[] glow = {glow(light[0]), glow(light[1]), glow(light[2])};
        int mode = kind;
        String name = type + KINDS[kind];
        int stellar = type.equals("stellar") ? 1 : 0;
        boolean rim = kind == RIM || kind == LAYER_RIM, halo = kind == HALO || kind == LAYER_HALO;
        RenderStateShard.TexturingStateShard uniforms = new RenderStateShard.TexturingStateShard("raid_den_plus_tera_crystal_" + name, () -> {
            ShaderInstance shader = RaidRender.teraCrystalShader();
            if (shader == null) return;
            shader.safeGetUniform("Tint").set(tint[0], tint[1], tint[2]);
            shader.safeGetUniform("Glow").set(glow[0], glow[1], glow[2]);
            shader.safeGetUniform("Mode").set(mode);
            shader.safeGetUniform("Stellar").set(stellar);
            shader.safeGetUniform("TypeMix").set(typeMix);
        }, () -> {});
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
        RenderType made = RenderType.create("raid_den_plus_tera_crystal_" + name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536,
                !rim && !halo, !rim, state);
        // with a shader pack the body casts a plain shadow, its line and light none
        return AfterPack.type(made, !rim, rim ? AfterPack.RIM : halo ? AfterPack.HALO : AfterPack.BODY, false,
                rim || halo ? null : RenderType.entityCutoutNoCull(texture));
    }

    private static float glow(float emission) {
        return Math.round((1 - (float) Math.exp(-EXPOSURE * emission)) * 1000) / 1000f;
    }
}
