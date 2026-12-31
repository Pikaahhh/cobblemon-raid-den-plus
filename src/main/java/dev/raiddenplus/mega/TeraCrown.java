package dev.raiddenplus.mega;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.ModelLayer;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Bone;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.ModelPartCubesAccessor;
import dev.raiddenplus.screen.PokemonIcons;
import net.minecraft.Util;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class TeraCrown {
    public static final String LOCATOR = "raid_den_plus_tera_head";
    public static final String HEAD_LOCATOR = "head";
    public static final String TERAPAGOS = "terapagos";
    private static final int MIN_ALPHA = 26;
    private static final Map<String, Float> SIZES = Map.of("sephiredge", 1.0f, "azurill", 1.5f);
    private static final Map<String, Float> LOWERED_PIXELS = Map.of("muk", 1.5f, "rabsca", -39f);
    private static final Set<String> ALWAYS_USE_SPOT = Set.of("basculin");
    // The crown stays straight up on these instead of tilting with the head
    private static final Set<String> KEPT_UPRIGHT = Set.of("dracovish", "barboach", "cradily", "hydreigon", "lileep", "relicanth",
            "venomoth", "sharpedo", "slaking", "wishiwashi", "scatterbug");
    static final Quaternionf HALF_TURN = Axis.ZP.rotationDegrees(180f);

    private static final Map<PosableModel, Optional<TeraCrownSpot.Spot>> SPOTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, List<TeraCrownSpot.Spot>> ALTERNATIVES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, PreloadedSpots> PRELOADED = Collections.synchronizedMap(new WeakHashMap<>());
    public static @Nullable Entity crownEntity;

    private record PreloadedSpots(List<ResourceLocation> textures, @Nullable CompletableFuture<TeraCrownSpot.Decision> decision,
            @Nullable CompletableFuture<List<TeraCrownSpot.Spot>> alternatives) {}

    private record Textures(ResourceLocation species, List<ResourceLocation> locations, @Nullable RuntimeException error) {}

    // A model's cubes and all of its textures, for finding where the crown sits. A pixel counts if any of them has it
    private record Parts(List<int[][]> alphas) implements TeraCrownSpot.Parts {
        @Override
        public List<ModelPart.Cube> getCubes(ModelPart part) {
            return ((ModelPartCubesAccessor) (Object) part).raid_den_plus$cubes();
        }

        @Override
        public Map<String, ModelPart> getChildren(ModelPart part) {
            Map<String, ModelPart> children = new LinkedHashMap<>();
            ((Bone) (Object) part).getChildren().forEach((name, child) -> {
                if ((Object) child instanceof ModelPart childPart) children.put(name, childPart);
            });
            return children;
        }

        @Override
        public boolean isVisible(float u, float v) {
            return alphas.isEmpty() || alphas.stream().anyMatch(rows -> {
                int[] row = rows[Math.floorMod((int) Math.floor(v * rows.length), rows.length)];
                return row[Math.floorMod((int) Math.floor(u * row.length), row.length)] >= MIN_ALPHA;
            });
        }
    }

    public static @Nullable String getTeraAspect(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon)) return null;
        for (String aspect : pokemon.getAspects()) if (aspect.startsWith("msd:tera_")) return aspect;
        return null;
    }

    // Ogerpon and Terapagos change form instead of getting a crown
    public static boolean hasNoCrown(@Nullable Entity entity) {
        return isSpecies(entity, "ogerpon") || isSpecies(entity, TERAPAGOS);
    }

    public static boolean isSpecies(@Nullable Entity entity, String name) {
        return entity instanceof PokemonEntity pokemon && name.equals(pokemon.getPokemon().getSpecies().getResourceIdentifier().getPath());
    }

    public static void updateLocator(PosableModel model, @Nullable Entity entity, PosableState state, PoseStack basePose) {
        if (!(entity instanceof PokemonEntity pokemon) || hasNoCrown(entity)) return;
        if (getTeraAspect(entity) == null) {
            if (pokemon.isBattling()) preload(model, pokemon, state);
            return;
        }

        String species = pokemon.getPokemon().getSpecies().getName().toLowerCase(Locale.ROOT);
        TeraCrownSpot.Spot spot = SPOTS.computeIfAbsent(model, key -> Optional.ofNullable(findSpot(key, pokemon, species, state)))
                .orElse(null);
        if (spot == null) {
            state.getLocatorStates().remove(LOCATOR);
            return;
        }
        spot = getVisibleSpot(model, spot);
        PoseStack poseStack = createPose(spot, basePose);
        if (KEPT_UPRIGHT.contains(species)) {
            Vector3f pos = poseStack.last().pose().getTranslation(new Vector3f());
            poseStack.last().pose().set(basePose.last().pose()).setTranslation(pos);
            poseStack.last().normal().set(basePose.last().normal());
        }

        float size = SIZES.getOrDefault(species, Math.max(1f, spot.size()));
        poseStack.translate(0f, LOWERED_PIXELS.getOrDefault(species, 0f) / 16f, 0f);
        poseStack.mulPose(HALF_TURN);
        poseStack.scale(size, size, size);
        state.getLocatorStates().computeIfAbsent(LOCATOR, key -> new MatrixWrapper()).updateMatrix(poseStack.last().pose());
    }

    static PoseStack createPose(TeraCrownSpot.Spot spot, PoseStack basePose) {
        PoseStack poseStack = new PoseStack();
        poseStack.last().pose().set(basePose.last().pose());
        poseStack.last().normal().set(basePose.last().normal());
        for (ModelPart part : spot.path()) part.translateAndRotate(poseStack);
        poseStack.translate(spot.x() / 16f, spot.y() / 16f, spot.z() / 16f);
        poseStack.mulPose(spot.rotation());
        return poseStack;
    }

    public static MatrixWrapper scaled(MatrixWrapper matrix, float scale) {
        MatrixWrapper scaled = new MatrixWrapper();
        scaled.getMatrix().set(matrix.getMatrix()).scale(scale);
        return scaled;
    }

    // Loads in the background or the game would freeze when it Terastallizes
    private static void preload(PosableModel model, PokemonEntity pokemon, PosableState state) {
        if (PRELOADED.containsKey(model) || !((Object) model.getRootPart() instanceof ModelPart root)) return;
        Textures textures = getTextures(pokemon, state);
        PRELOADED.put(model, textures.error != null ? new PreloadedSpots(List.of(), null, null)
                : new PreloadedSpots(textures.locations, CompletableFuture.supplyAsync(() ->
                TeraCrownSpot.decide(root, new Parts(readAllAlphas(textures))), Util.backgroundExecutor()),
                CompletableFuture.supplyAsync(() -> TeraCrownSpot.findAlternatives(root, new Parts(List.of())),
                Util.backgroundExecutor())));
    }

    private static <T> @Nullable T getIfDone(@Nullable CompletableFuture<T> future) {
        if (future == null || !future.isDone() && future.cancel(false)) return null;
        try {
            return future.join();
        } catch (RuntimeException e) {
            return null;
        }
    }

    static TeraCrownSpot.Decision getDecision(PosableModel model, ModelPart root, PokemonEntity pokemon, PosableState state) {
        Textures textures = getTextures(pokemon, state);
        PreloadedSpots preloaded = PRELOADED.get(model);
        TeraCrownSpot.Decision decision = null;
        if (preloaded != null && textures.error == null && preloaded.textures.equals(textures.locations)) {
            decision = getIfDone(preloaded.decision);
        }
        if (decision != null) return decision;
        return TeraCrownSpot.decide(root, new Parts(readAllAlphas(textures)));
    }

    private static List<TeraCrownSpot.Spot> getAlternatives(PosableModel model) {
        PreloadedSpots preloaded = PRELOADED.get(model);
        List<TeraCrownSpot.Spot> alternatives = null;
        if (preloaded != null) alternatives = getIfDone(preloaded.alternatives);
        if (alternatives != null) return alternatives;
        if ((Object) model.getRootPart() instanceof ModelPart root) {
            return TeraCrownSpot.findAlternatives(root, new Parts(List.of()));
        }
        return List.of();
    }

    private static Textures getTextures(PokemonEntity pokemon, PosableState state) {
        ResourceLocation species = pokemon.getPokemon().getSpecies().getResourceIdentifier();
        List<ResourceLocation> locations = new ArrayList<>();
        try {
            ResourceLocation baseTexture = VaryingModelRepository.INSTANCE.getTexture(species, state);
            if (baseTexture != null) locations.add(baseTexture);
            for (ModelLayer layer : VaryingModelRepository.INSTANCE.getLayers(species, state)) {
                ResourceLocation texture = null;
                if (layer.getEnabled() && layer.getTexture() != null) texture = layer.getTexture().invoke(state);
                if (texture != null) locations.add(texture);
            }
        } catch (RuntimeException e) {
            return new Textures(species, locations, e);
        }
        return new Textures(species, locations, null);
    }

    private static List<int[][]> readAllAlphas(Textures textures) {
        List<int[][]> alphas = new ArrayList<>();
        RuntimeException error = textures.error;
        try {
            for (ResourceLocation texture : textures.locations) addAlphas(texture, alphas);
        } catch (RuntimeException e) {
            error = e;
        }
        if (error != null) {
            RaidDenPlus.LOGGER.warn("Couldn't read the textures of {} for the Tera crown: {}", textures.species, error.toString());
        }
        return alphas;
    }

    private static void addAlphas(ResourceLocation texture, List<int[][]> alphas) {
        try (NativeImage image = PokemonIcons.readImage(texture)) {
            if (image == null) return;
            int[][] alphaRows = new int[image.getHeight()][image.getWidth()];
            for (int y = 0; y < alphaRows.length; y++) {
                for (int x = 0; x < alphaRows[y].length; x++) alphaRows[y][x] = image.getPixelRGBA(x, y) >>> 24;
            }
            alphas.add(alphaRows);
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {} for the Tera crown: {}", texture, e.toString());
        }
    }

    private static TeraCrownSpot.@Nullable Spot findSpot(PosableModel model, PokemonEntity pokemon, String species, PosableState state) {
        try {
            if (!((Object) model.getRootPart() instanceof ModelPart root)) return null;
            TeraCrownSpot.Decision decision = getDecision(model, root, pokemon, state);
            if (decision.useSpot() || decision.spot() != null && ALWAYS_USE_SPOT.contains(species)) return decision.spot();
            if (!decision.hasHeadLocator()) {
                RaidDenPlus.LOGGER.warn("{}: no \"head\" locator and no cubes to put the Tera crown on", describe(pokemon));
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't work out where the Tera crown goes on {}: {}", describe(pokemon), e.toString());
        }
        return null;
    }

    static String describe(PokemonEntity pokemon) {
        return pokemon.getPokemon().getSpecies().getName() + " " + pokemon.getPokemon().getForm().getName() + " "
                + new TreeSet<>(pokemon.getAspects());
    }

    static TeraCrownSpot.Spot getVisibleSpot(PosableModel model, TeraCrownSpot.Spot spot) {
        int visibleCount = countVisibleParts(spot.path());
        if (visibleCount == spot.path().length) return spot;
        for (TeraCrownSpot.Spot other : ALTERNATIVES.computeIfAbsent(model, TeraCrown::getAlternatives)) {
            if (countVisibleParts(other.path()) == other.path().length) return other;
        }
        return TeraCrownSpot.attachToAncestor(spot, visibleCount);
    }

    private static int countVisibleParts(ModelPart[] path) {
        int count = 0;
        while (count < path.length && isVisible(path[count])) count++;
        return count;
    }

    private static boolean isVisible(ModelPart part) {
        return part.visible && !part.skipDraw && Math.abs(part.xScale) >= 0.01f && Math.abs(part.yScale) >= 0.01f
                && Math.abs(part.zScale) >= 0.01f;
    }
}
