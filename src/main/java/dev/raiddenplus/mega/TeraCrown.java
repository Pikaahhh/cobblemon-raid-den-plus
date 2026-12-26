package dev.raiddenplus.mega;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.ModelLayer;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Bone;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.ModelPartCubesAccessor;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Puts the Tera crown on every Pokémon. */
public final class TeraCrown {
    public static @Nullable Entity crownEntity;

    public static final String TERAPAGOS = "terapagos";

    public static final String LOCATOR = "raid_den_plus_tera_head";
    public static final String MARKER = "head";
    static final Map<String, Float> SIZES = Map.of("sephiredge", 1.0f, "azurill", 1.5f);
    static final float SMALLEST = 1.0f;
    static final Set<String> CENTRED = Set.of("basculin");
    static final Map<String, Float> LOWER = Map.of("muk", 1.5f, "rabsca", -39f);
    static final Set<String> LEVEL = Set.of("dracovish", "barboach", "cradily", "hydreigon", "lileep", "relicanth", "venomoth", "sharpedo",
            "slaking", "wishiwashi", "scatterbug");
    private static final int SEEN = 26;
    private static final Map<PosableModel, Optional<TeraCrownSpot.Spot>> SPOTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, List<TeraCrownSpot.Spot>> ALTERNATIVES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, String> LAST_PART = Collections.synchronizedMap(new WeakHashMap<>());

    private record Early(List<ResourceLocation> textures, @Nullable CompletableFuture<TeraCrownSpot.Decision> decision,
            @Nullable CompletableFuture<List<TeraCrownSpot.Spot>> alternatives) {
    }

    private static final Map<PosableModel, Early> EARLY = Collections.synchronizedMap(new WeakHashMap<>());

    private record Textures(@Nullable ResourceLocation species, List<ResourceLocation> list, @Nullable RuntimeException failed) {
    }

    private static final Map<String, String> LOWER_NAMES = new ConcurrentHashMap<>();
    private static final PoseStack STACK = new PoseStack();
    private static final Vector3f AT = new Vector3f();
    private static final MatrixWrapper RAID_SIZED = new MatrixWrapper();
    static final Quaternionf TURN = Axis.ZP.rotationDegrees(180f);
    static final TeraCrownSpot.Parts PARTS = new TeraCrownSpot.Parts() {
        @Override
        public List<ModelPart.Cube> cubes(ModelPart part) {
            return ((ModelPartCubesAccessor) (Object) part).raid_den_plus$cubes();
        }

        @Override
        public Map<String, ModelPart> children(ModelPart part) {
            Map<String, ModelPart> out = new LinkedHashMap<>();
            for (Map.Entry<String, Bone> child : ((Bone) (Object) part).getChildren().entrySet()) {
                if ((Object) child.getValue() instanceof ModelPart p) out.put(child.getKey(), p);
            }
            return out;
        }
    };

    private TeraCrown() {
    }

    public static @Nullable String aspect(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon)) return null;
        for (String aspect : pokemon.getAspects()) {
            if (aspect.startsWith("msd:tera_")) return aspect;
        }
        return null;
    }

    public static boolean bare(@Nullable Entity entity) {
        return species(entity, "ogerpon") || species(entity, TERAPAGOS);
    }

    public static boolean species(@Nullable Entity entity, String name) {
        return entity instanceof PokemonEntity pokemon && name.equals(pokemon.getPokemon().getSpecies().getResourceIdentifier().getPath());
    }

    public static void updated(PosableModel model, @Nullable Entity entity, PosableState state, PoseStack base) {
        if (bare(entity)) return;
        if (aspect(entity) == null) {
            warm(model, entity, state);
            return;
        }
        Optional<TeraCrownSpot.Spot> found = SPOTS.get(model);
        if (found == null) {
            found = Optional.ofNullable(find(model, entity, state));
            SPOTS.put(model, found);
        }
        if (found.isEmpty()) {
            state.getLocatorStates().remove(LOCATOR);
            return;
        }
        TeraCrownSpot.Spot spot = shown(model, found.get(), entity);
        String species = LOWER_NAMES.computeIfAbsent(((PokemonEntity) entity).getPokemon().getSpecies().getName(),
                name -> name.toLowerCase(Locale.ROOT));
        Float own = SIZES.get(species);
        float size = own != null ? own : Math.max(SMALLEST, spot.size());
        boolean main = RenderSystem.isOnRenderThread();
        PoseStack stack = main ? STACK : new PoseStack();
        stack.last().pose().set(base.last().pose());
        stack.last().normal().set(base.last().normal());
        for (ModelPart part : spot.path()) {
            part.translateAndRotate(stack);
        }
        stack.translate(spot.x() / 16f, spot.y() / 16f, spot.z() / 16f);
        stack.mulPose(spot.upright());
        if (LEVEL.contains(species)) {
            Vector3f at = stack.last().pose().getTranslation(main ? AT : new Vector3f());
            stack.last().pose().set(base.last().pose()).setTranslation(at);
            stack.last().normal().set(base.last().normal());
        }
        Float lower = LOWER.get(species);
        stack.translate(0f, (lower != null ? lower : 0f) / 16f, 0f);
        stack.mulPose(TURN);
        stack.scale(size, size, size);
        state.getLocatorStates().computeIfAbsent(LOCATOR, key -> new MatrixWrapper()).updateMatrix(stack.last().pose());
    }

    public static MatrixWrapper scaled(MatrixWrapper at, float scale) {
        MatrixWrapper scaled = RenderSystem.isOnRenderThread() ? RAID_SIZED : new MatrixWrapper();
        scaled.getMatrix().set(at.getMatrix()).scale(scale);
        return scaled;
    }

    private static void warm(PosableModel model, @Nullable Entity entity, PosableState state) {
        if (!(entity instanceof PokemonEntity pokemon) || !pokemon.isBattling() || EARLY.containsKey(model)) return;
        if (!((Object) model.getRootPart() instanceof ModelPart root)) return;
        Textures textures;
        try {
            textures = textures(pokemon, state);
        } catch (RuntimeException e) {
            textures = null;
        }
        if (textures == null || textures.failed() != null) {
            EARLY.put(model, new Early(List.of(), null, null));
            return;
        }
        Textures read = textures;
        EARLY.put(model,
                new Early(read.list(),
                        CompletableFuture.supplyAsync(() -> TeraCrownSpot.decide(root, drawn(alphas(read))), Util.backgroundExecutor()),
                        CompletableFuture.supplyAsync(() -> TeraCrownSpot.alternatives(root, PARTS), Util.backgroundExecutor())));
    }

    private static <T> @Nullable T early(@Nullable CompletableFuture<T> read) {
        if (read == null) return null;
        if (!read.isDone()) {
            read.cancel(false);
            return null;
        }
        try {
            return read.join();
        } catch (RuntimeException failed) {
            return null;
        }
    }

    static TeraCrownSpot.Decision decision(PosableModel model, ModelPart root, @Nullable Entity entity, PosableState state) {
        Textures textures = textures(entity, state);
        Early early = EARLY.get(model);
        if (early != null && textures.failed() == null && early.textures().equals(textures.list())) {
            TeraCrownSpot.Decision decision = early(early.decision());
            if (decision != null) return decision;
        }
        return TeraCrownSpot.decide(root, drawn(alphas(textures)));
    }

    static List<TeraCrownSpot.Spot> alternatives(PosableModel model) {
        return ALTERNATIVES.computeIfAbsent(model, m -> {
            Early early = EARLY.get(m);
            List<TeraCrownSpot.Spot> read = early == null ? null : early(early.alternatives());
            if (read != null) return read;
            return (Object) m.getRootPart() instanceof ModelPart root ? TeraCrownSpot.alternatives(root, PARTS) : List.of();
        });
    }

    private static Textures textures(@Nullable Entity entity, PosableState state) {
        List<ResourceLocation> list = new ArrayList<>();
        if (!(entity instanceof PokemonEntity pokemon)) return new Textures(null, list, null);
        ResourceLocation species = pokemon.getPokemon().getSpecies().getResourceIdentifier();
        try {
            ResourceLocation own = VaryingModelRepository.INSTANCE.getTexture(species, state);
            if (own != null) list.add(own);
            for (ModelLayer layer : VaryingModelRepository.INSTANCE.getLayers(species, state)) {
                if (!layer.getEnabled() || layer.getTexture() == null) continue;
                ResourceLocation texture = layer.getTexture().invoke(state);
                if (texture != null) list.add(texture);
            }
        } catch (RuntimeException e) {
            return new Textures(species, list, e);
        }
        return new Textures(species, list, null);
    }

    private static List<int[][]> alphas(Textures textures) {
        List<int[][]> alphas = new ArrayList<>();
        RuntimeException failed = textures.failed();
        try {
            for (ResourceLocation texture : textures.list()) {
                alpha(texture, alphas);
            }
        } catch (RuntimeException e) {
            failed = e;
        }
        if (failed != null) {
            RaidDenPlus.LOGGER.warn("Couldn't read the textures of {} for the Tera crown: {}", textures.species(), failed.toString());
        }
        return alphas;
    }

    private static TeraCrownSpot.Parts drawn(List<int[][]> alphas) {
        return new TeraCrownSpot.Parts() {
            @Override
            public List<ModelPart.Cube> cubes(ModelPart part) {
                return PARTS.cubes(part);
            }

            @Override
            public Map<String, ModelPart> children(ModelPart part) {
                return PARTS.children(part);
            }

            @Override
            public boolean seen(float u, float v) {
                if (alphas.isEmpty()) return true;
                for (int[][] a : alphas) {
                    if (a[Math.floorMod((int) Math.floor(v * a.length), a.length)][Math.floorMod((int) Math.floor(u * a[0].length),
                            a[0].length)] >= SEEN)
                        return true;
                }
                return false;
            }
        };
    }

    private static void alpha(ResourceLocation texture, List<int[][]> out) {
        Optional<Resource> found = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (found.isEmpty()) return;
        try (InputStream in = found.get().open(); NativeImage image = NativeImage.read(in)) {
            int[][] a = new int[image.getHeight()][image.getWidth()];
            for (int y = 0; y < a.length; y++) {
                for (int x = 0; x < a[y].length; x++) {
                    a[y][x] = image.getPixelRGBA(x, y) >>> 24;
                }
            }
            out.add(a);
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {} for the Tera crown: {}", texture, e.toString());
        }
    }

    private static TeraCrownSpot.@Nullable Spot find(PosableModel model, @Nullable Entity entity, PosableState state) {
        String who = entity instanceof PokemonEntity pokemon
                ? pokemon.getPokemon().getSpecies().getName() + " " + pokemon.getPokemon().getForm().getName() + " "
                        + new TreeSet<>(pokemon.getAspects())
                : String.valueOf(entity);
        try {
            if (!((Object) model.getRootPart() instanceof ModelPart root)) return null;
            TeraCrownSpot.Decision decision = decision(model, root, entity, state);
            TeraCrownSpot.Spot spot = decision.spot();
            boolean centred = spot != null && entity instanceof PokemonEntity p
                    && CENTRED.contains(p.getPokemon().getSpecies().getName().toLowerCase(Locale.ROOT));
            if (!decision.use() && !centred) {
                if (decision.marker() == null) {
                    RaidDenPlus.LOGGER.warn("{}: no \"head\" locator and no cubes to put the Tera crown on", who);
                }
                return null;
            }
            RaidDenPlus.LOGGER.debug("{}: {}, so the Tera crown goes on the {} {} at ({}, {}, {}) px, size {}", who,
                    decision.why() != null ? decision.why() : "no \"head\" locator", spot.how(), spot.bone(), round(spot.x()),
                    round(spot.y()), round(spot.z()), round(spot.size()));
            return spot;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't work out where the Tera crown goes on {}: {}", who, e.toString());
            return null;
        }
    }

    private static TeraCrownSpot.Spot shown(PosableModel model, TeraCrownSpot.Spot spot, @Nullable Entity entity) {
        if (visible(spot.path())) return note(model, spot, entity);
        List<TeraCrownSpot.Spot> others = alternatives(model);
        for (TeraCrownSpot.Spot other : others) {
            if (visible(other.path())) return note(model, other, entity);
        }
        int shows = 0;
        while (shows < spot.path().length && visible(spot.path()[shows])) {
            shows++;
        }
        return TeraCrownSpot.heldBy(spot, shows);
    }

    private static TeraCrownSpot.Spot note(PosableModel model, TeraCrownSpot.Spot spot, @Nullable Entity entity) {
        if (!spot.bone().equals(LAST_PART.put(model, spot.bone())) && entity instanceof PokemonEntity pokemon) {
            RaidDenPlus.LOGGER.debug("{}: Tera crown on {} ({} {}) at ({}, {}, {}) px in the root's frame, size {}",
                    pokemon.getPokemon().getSpecies().getName(), spot.bone(), spot.how(), spot.bone(), round(spot.atRest().x),
                    round(spot.atRest().y), round(spot.atRest().z), round(spot.size()));
        }
        return spot;
    }

    static boolean visible(ModelPart[] path) {
        for (ModelPart part : path) {
            if (!visible(part)) return false;
        }
        return true;
    }

    static boolean visible(ModelPart part) {
        return part.visible && !part.skipDraw && Math.abs(part.xScale) >= 0.01f && Math.abs(part.yScale) >= 0.01f
                && Math.abs(part.zScale) >= 0.01f;
    }

    static String round(float f) {
        return String.format(Locale.ROOT, "%.2f", f);
    }
}
