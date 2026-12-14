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
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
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

/**
 * Puts the Tera crown on every Pokémon. Mega Showdown's TeraHatsLayer draws the type's crown at the model's "head" locator and draws
 * nothing when there is none, which is the case for about half of all species and forms (Aggron, Kingambit, most Megas and Gigantamax
 * forms). For such a model this class works out a stand-in each time Cobblemon updates the locators (mixin.TeraCrownLocatorMixin,
 * only while the Pokémon has an msd:tera_ aspect) and stores it in the locator states as LOCATOR, exactly as a locator on that bone
 * would be, with the crown's size applied. mixin.TeraCrownMixin hands it to TeraHatsLayer in place of "head". TeraCrownSpot picks the
 * spot, centred on the head, once per model. A model with its own "head" locator keeps it unless TeraCrownSpot finds it clearly off
 * the middle of the head or not following the head. Terapagos is left alone: Mega Showdown draws no crown on it.
 */
public final class TeraCrown {
    /** The stand-in locator's name in a Pokémon's locator states. */
    public static final String LOCATOR = "raid_den_plus_tera_head";
    /** The locator Mega Showdown's crown looks for. */
    public static final String MARKER = "head";
    /** Crown sizes for species where the size worked out from the model's cube looks wrong, by lower-case species name. Only used
     *  where the stand-in spot is drawn. */
    static final Map<String, Float> SIZES = Map.of("sephiredge", 1.0f, "azurill", 1.5f);
    /** No crown is drawn smaller than Mega Showdown's own size, however small the head it sits on. */
    static final float SMALLEST = 1.0f;
    /** Species whose own "head" locator passes the checks but leaves the crown half in the air in front of the face: centred instead. */
    static final Set<String> CENTRED = Set.of("basculin");
    /** Species whose crown sits that many px lower than the rule puts it (Muk's head slides about under its crown as it oozes). */
    static final Map<String, Float> LOWER = Map.of("muk", 1.5f, "rabsca", -39f);
    /** Species whose crown keeps the body's level instead of following the head's tilt: their head part leans far over or turns
     *  upside down in their poses (Dracovish's fish head, Hydreigon's middle head, fish swimming nose down), so a crown that
     *  followed it would lie on its side or hang under the head. */
    static final Set<String> LEVEL = Set.of("dracovish", "barboach", "cradily", "hydreigon", "lileep", "relicanth", "venomoth",
            "sharpedo", "slaking", "wishiwashi", "scatterbug");
    /** A texel under this alpha isn't drawn (Cobblemon's cutout). */
    private static final int SEEN = 26;
    private static final Map<PosableModel, Optional<TeraCrownSpot.Spot>> SPOTS = Collections.synchronizedMap(new WeakHashMap<>());
    /** A headless model's other spots (TeraCrownSpot.alternatives), for a pose that hides the part the crown is on; the one last used. */
    private static final Map<PosableModel, List<TeraCrownSpot.Spot>> ALTERNATIVES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, String> LAST_PART = Collections.synchronizedMap(new WeakHashMap<>());
    /** The model's parts as the game has them: Cobblemon's Bone children and the cubes through ModelPartCubesAccessor. */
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

    /** The Pokémon's Tera aspect (msd:tera_&lt;type&gt;) when Mega Showdown shows it Terastallized (never for Terapagos), else null. */
    public static @Nullable String aspect(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon)) return null;
        for (String aspect : pokemon.getAspects()) {
            if (aspect.startsWith("msd:tera_")) return "Terapagos".equals(pokemon.getPokemon().getSpecies().getName()) ? null : aspect;
        }
        return null;
    }

    /** Called at the end of PosableModel.updateLocators (mixin.TeraCrownLocatorMixin). base is the stack Cobblemon's own locators were
     *  worked out from, before the root part's transform, so the stand-in lands exactly where a locator on that part would. A model
     *  that keeps its own "head" locator gets none, and one left over from another form is removed. */
    public static void updated(PosableModel model, @Nullable Entity entity, PosableState state, PoseStack base) {
        if (aspect(entity) == null) return;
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
        String species = ((PokemonEntity) entity).getPokemon().getSpecies().getName().toLowerCase(Locale.ROOT);
        float size = SIZES.getOrDefault(species, Math.max(SMALLEST, spot.size()));
        PoseStack stack = new PoseStack();
        stack.last().pose().set(base.last().pose());
        stack.last().normal().set(base.last().normal());
        for (ModelPart part : spot.path()) part.translateAndRotate(stack);
        stack.translate(spot.x() / 16f, spot.y() / 16f, spot.z() / 16f);
        stack.mulPose(spot.upright());
        if (LEVEL.contains(species)) {
            Vector3f at = stack.last().pose().getTranslation(new Vector3f());
            stack.last().pose().set(base.last().pose()).setTranslation(at);
            stack.last().normal().set(base.last().normal());
        }
        stack.translate(0f, LOWER.getOrDefault(species, 0f) / 16f, 0f);
        stack.mulPose(Axis.ZP.rotationDegrees(180f));
        stack.scale(size, size, size);
        state.getLocatorStates().computeIfAbsent(LOCATOR, key -> new MatrixWrapper()).updateMatrix(new Matrix4f(stack.last().pose()));
    }

    /** PARTS plus the Pokémon's textures (its own and its layers'), so a see-through face isn't taken for part of the head. */
    static TeraCrownSpot.Parts drawn(@Nullable Entity entity, PosableState state) {
        List<int[][]> alphas = new ArrayList<>();
        if (entity instanceof PokemonEntity pokemon) {
            ResourceLocation species = pokemon.getPokemon().getSpecies().getResourceIdentifier();
            try {
                alpha(VaryingModelRepository.INSTANCE.getTexture(species, state), alphas);
                for (ModelLayer layer : VaryingModelRepository.INSTANCE.getLayers(species, state)) {
                    if (layer.getEnabled() && layer.getTexture() != null) alpha(layer.getTexture().invoke(state), alphas);
                }
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read the textures of {} for the Tera crown: {}", species, e.toString());
            }
        }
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
                    if (a[Math.floorMod((int) Math.floor(v * a.length), a.length)][Math.floorMod((int) Math.floor(u * a[0].length), a[0].length)] >= SEEN) return true;
                }
                return false;
            }
        };
    }

    /** A texture's alphas, [y][x]. */
    private static void alpha(@Nullable ResourceLocation texture, List<int[][]> out) {
        if (texture == null) return;
        Optional<Resource> found = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (found.isEmpty()) return;
        try (InputStream in = found.get().open(); NativeImage image = NativeImage.read(in)) {
            int[][] a = new int[image.getHeight()][image.getWidth()];
            for (int y = 0; y < a.length; y++) for (int x = 0; x < a[y].length; x++) a[y][x] = image.getPixelRGBA(x, y) >>> 24;
            out.add(a);
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {} for the Tera crown: {}", texture, e.toString());
        }
    }

    /** The spot to draw for this model (TeraCrownSpot.decide), or null to leave the crown to the model's own "head" locator, if any. */
    private static TeraCrownSpot.@Nullable Spot find(PosableModel model, @Nullable Entity entity, PosableState state) {
        String who = entity instanceof PokemonEntity pokemon ? pokemon.getPokemon().getSpecies().getName() + " " + pokemon.getPokemon().getForm().getName()
                + " " + new TreeSet<>(pokemon.getAspects()) : String.valueOf(entity);
        try {
            if (!((Object) model.getRootPart() instanceof ModelPart root)) return null;
            TeraCrownSpot.Decision decision = TeraCrownSpot.decide(root, drawn(entity, state));
            TeraCrownSpot.Spot spot = decision.spot();
            boolean centred = spot != null && entity instanceof PokemonEntity p && CENTRED.contains(p.getPokemon().getSpecies().getName().toLowerCase(Locale.ROOT));
            if (!decision.use() && !centred) {
                if (decision.marker() == null) RaidDenPlus.LOGGER.warn("{}: no \"head\" locator and no cubes to put the Tera crown on", who);
                return null;
            }
            RaidDenPlus.LOGGER.debug("{}: {}, so the Tera crown goes on the {} {} at ({}, {}, {}) px, size {}", who,
                    decision.why() != null ? decision.why() : "no \"head\" locator", spot.how(), spot.bone(), round(spot.x()), round(spot.y()),
                    round(spot.z()), round(spot.size()));
            return spot;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't work out where the Tera crown goes on {}: {}", who, e.toString());
            return null;
        }
    }

    /** The spot to use in this pose: the found one, unless a part on its path is hidden now (not visible or scaled to nothing), in
     *  which case the first of the model's other spots that shows. */
    private static TeraCrownSpot.Spot shown(PosableModel model, TeraCrownSpot.Spot spot, @Nullable Entity entity) {
        if (visible(spot.path())) return note(model, spot, entity);
        List<TeraCrownSpot.Spot> others = ALTERNATIVES.computeIfAbsent(model, m -> (Object) m.getRootPart() instanceof ModelPart root
                ? TeraCrownSpot.alternatives(root, PARTS) : List.of());
        for (TeraCrownSpot.Spot other : others) if (visible(other.path())) return note(model, other, entity);
        // no other spot shows: the last visible part on the path holds it
        int shows = 0;
        while (shows < spot.path().length && visible(spot.path()[shows])) shows++;
        return TeraCrownSpot.heldBy(spot, shows);
    }

    private static TeraCrownSpot.Spot note(PosableModel model, TeraCrownSpot.Spot spot, @Nullable Entity entity) {
        if (!spot.bone().equals(LAST_PART.put(model, spot.bone())) && entity instanceof PokemonEntity pokemon) {
            RaidDenPlus.LOGGER.debug("{}: Tera crown on {} ({} {}) at ({}, {}, {}) px in the root's frame, size {}", pokemon.getPokemon().getSpecies().getName(),
                    spot.bone(), spot.how(), spot.bone(), round(spot.atRest().x), round(spot.atRest().y), round(spot.atRest().z), round(spot.size()));
        }
        return spot;
    }

    static boolean visible(ModelPart[] path) {
        for (ModelPart part : path) if (!visible(part)) return false;
        return true;
    }

    static boolean visible(ModelPart part) {
        return part.visible && !part.skipDraw && Math.abs(part.xScale) >= 0.01f && Math.abs(part.yScale) >= 0.01f && Math.abs(part.zScale) >= 0.01f;
    }

    static String round(float f) {
        return String.format(Locale.ROOT, "%.2f", f);
    }
}
