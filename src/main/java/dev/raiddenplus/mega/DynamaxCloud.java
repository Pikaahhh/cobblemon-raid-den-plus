package dev.raiddenplus.mega;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.LocatorAccess;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.DynamaxShow;
import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.WeakHashMap;

/**
 * Makes sure every Dynamaxed Pokémon gets Mega Showdown's red Dynamax clouds, the same way TeraCrown handles the Tera crown. Mega
 * Showdown's DynamaxCloudsLayer draws its clouds at the model's "clouds_loc" locator (only its Gigantamax models have one), else at
 * "head", and draws nothing when the model has neither. More than half of Cobblemon's species and forms have no "head" locator, so
 * whether a raid boss had clouds came down to its species. A locator on a part the current pose hides also drew them at zero size.
 * <p>Each time Cobblemon updates the locators of a Dynamaxed Pokémon (msd:dmax, or gmax on a Gigantamax form; see
 * mixin.DynamaxCloudLocatorMixin), the clouds' position is stored in the locator states as LOCATOR, and compat.mixin.MaxCloudsMixin
 * hands it to DynamaxCloudsLayer in place of its own choice:
 * <ul>
 * <li>the model's own "clouds_loc", else its own "head", as Mega Showdown would pick, as long as the part it is on is shown;</li>
 * <li>otherwise TeraCrownSpot's centred spot on the head, read from the baked model (the head bone, else the biggest cube near the
 *     top), placed exactly as a locator on that part would be; if the pose hides that part, the model's other spots are tried as
 *     for the crown (TeraCrown.shown);</li>
 * <li>otherwise Cobblemon's "top" locator (the top centre of the hitbox), so even an unreadable model gets clouds.</li>
 * </ul>
 * In a Max den compat.MaxGlow.clouds then levels the clouds over the model's real top. heal() also fixes a Pokémon whose synced
 * aspects say Dynamaxed while the client's copy (which Mega Showdown checks) doesn't, unless arena.DynamaxShow is holding it back.
 */
public final class DynamaxCloud {
    /** The clouds' locator in a Dynamaxed Pokémon's locator states. */
    public static final String LOCATOR = "raid_den_plus_dmax_clouds";
    /** The locators Mega Showdown looks for: its Gigantamax models' own, then the head. */
    private static final String OWN = "clouds_loc", HEAD = "head";
    private static final String DMAX = "msd:dmax", GMAX = "gmax";
    /** A locator scaled below this (its matrix's volume relative to the root's) is on a part the pose hides. */
    private static final float HIDDEN = 1e-3f;
    /** The model's own locator names (LocatorAccess). */
    private static final Map<PosableModel, Set<String>> NAMES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, Optional<TeraCrownSpot.Spot>> SPOTS = Collections.synchronizedMap(new WeakHashMap<>());
    /** What was last logged for each model, so it is only logged again when the placement changes. */
    private static final Map<PosableModel, String> LOGGED = Collections.synchronizedMap(new WeakHashMap<>());
    /** The reason and spot behind a model's last message for a TeraCrownSpot spot, so the message isn't rebuilt every frame. */
    private record Placing(String why, TeraCrownSpot.Spot spot) {
    }

    private static final Map<PosableModel, Placing> PLACING = Collections.synchronizedMap(new WeakHashMap<>());
    private static final String NO_OWN = "no \"clouds_loc\" or \"head\" locator";
    /** The messages and reasons for OWN and HEAD, made once. */
    private static final String OWN_USED = "its own \"" + OWN + "\" locator", HEAD_USED = "its own \"" + HEAD + "\" locator",
            OWN_HIDDEN = "its \"" + OWN + "\" locator is hidden in this pose", HEAD_HIDDEN = "its \"" + HEAD + "\" locator is hidden in this pose";
    /** Reused by updated() on the render thread. */
    private static final PoseStack STACK = new PoseStack();
    /** When each Pokémon's aspects were last fixed, in milliseconds. */
    private static final Map<Entity, Long> HEALED = Collections.synchronizedMap(new WeakHashMap<>());

    private DynamaxCloud() {
    }

    /** Whether Mega Showdown draws the Pokémon Dynamaxed (msd:dmax or gmax, as its PokemonRendererMixin checks), going by either the
     *  client's copy of it or the synced aspects. */
    public static boolean dynamaxed(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity mon)) return false;
        return has(mon.getPokemon().getAspects()) || has(mon.getAspects());
    }

    private static boolean has(@Nullable Set<String> aspects) {
        return aspects != null && (aspects.contains(DMAX) || aspects.contains(GMAX));
    }

    /** Called by DynamaxCloudLocatorMixin at the end of PosableModel.updateLocators; base is the pose stack Cobblemon worked its
     *  locators out from. */
    public static void updated(PosableModel model, @Nullable Entity entity, PosableState state, PoseStack base) {
        Map<String, MatrixWrapper> locators = state.getLocatorStates();
        if (!dynamaxed(entity)) {
            if (locators.containsKey(LOCATOR)) locators.remove(LOCATOR);
            return;
        }
        PokemonEntity mon = (PokemonEntity) entity;
        heal(mon);
        Set<String> names = NAMES.get(model);
        if (names == null) {
            names = names(model);
            if (names != null) NAMES.put(model, names);
            else names = Set.of();   // its locators aren't built yet; try again next time
        }
        String own = names.contains(OWN) ? OWN : names.contains(HEAD) ? HEAD : null;
        MatrixWrapper root = locators.get("root");
        MatrixWrapper at = own == null ? null : locators.get(own);
        if (at != null && shows(at.getMatrix(), root)) {
            put(locators, at.getMatrix());
            note(model, mon, own == OWN ? OWN_USED : HEAD_USED);
            return;
        }
        String why = own == null ? NO_OWN : own == OWN ? OWN_HIDDEN : HEAD_HIDDEN;
        TeraCrownSpot.Spot spot = spot(model, mon, state);
        if (spot != null) {
            spot = shown(model, spot);
            PoseStack stack = RenderSystem.isOnRenderThread() ? STACK : new PoseStack();
            stack.last().pose().set(base.last().pose());
            stack.last().normal().set(base.last().normal());
            for (ModelPart part : spot.path()) part.translateAndRotate(stack);
            stack.translate(spot.x() / 16f, spot.y() / 16f, spot.z() / 16f);
            stack.mulPose(spot.upright());
            stack.mulPose(TeraCrown.TURN);   // Cobblemon turns every locator this way
            put(locators, stack.last().pose());
            Placing last = PLACING.get(model);
            if (last == null || last.why() != why || last.spot() != spot) {
                note(model, mon, why + ", so on the " + spot.how() + " " + spot.bone() + " at (" + TeraCrown.round(spot.atRest().x) + ", "
                        + TeraCrown.round(spot.atRest().y) + ", " + TeraCrown.round(spot.atRest().z) + ") px");
                PLACING.put(model, new Placing(why, spot));
            }
            return;
        }
        MatrixWrapper top = locators.get("top");
        if (top != null) {
            put(locators, top.getMatrix());
            note(model, mon, why + " and no part to read, so on the top of its hitbox");
        } else {
            locators.remove(LOCATOR);
            note(model, mon, why + " and no top locator either: NO clouds");
        }
    }

    /** updateMatrix keeps its own copy of m. */
    private static void put(Map<String, MatrixWrapper> locators, Matrix4f m) {
        locators.computeIfAbsent(LOCATOR, k -> new MatrixWrapper()).updateMatrix(m);
    }

    /** Whether a locator's part is shown, judged by its scale against the root's so the model's own scale doesn't matter. */
    private static boolean shows(Matrix4f m, @Nullable MatrixWrapper root) {
        float d = Math.abs(m.determinant3x3());
        float r = root == null ? 0 : Math.abs(root.getMatrix().determinant3x3());
        return Float.isFinite(d) && (r > 0 ? d >= HIDDEN * r : d > 1e-9f);
    }

    /** The locators the model itself defines, not the ones Cobblemon adds to every model (root, top, middle and so on). */
    private static @Nullable Set<String> names(PosableModel model) {
        Set<String> out = new HashSet<>();
        try {
            collect(model.getLocatorAccess(), out);
        } catch (RuntimeException notBuilt) {
            return null;
        }
        return out;
    }

    private static void collect(@Nullable LocatorAccess access, Set<String> out) {
        if (access == null) return;
        out.addAll(access.getLocators().keySet());
        for (LocatorAccess child : access.getChildren()) collect(child, out);
    }

    /** TeraCrownSpot's centred head spot for the model, worked out once. */
    private static TeraCrownSpot.@Nullable Spot spot(PosableModel model, PokemonEntity mon, PosableState state) {
        Optional<TeraCrownSpot.Spot> found = SPOTS.get(model);
        if (found == null) {
            TeraCrownSpot.Spot spot = null;
            try {
                if ((Object) model.getRootPart() instanceof ModelPart root) spot = TeraCrown.decision(model, root, mon, state).spot();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read the model of {} to place its Dynamax clouds ({})", who(mon), e.toString());
            }
            found = Optional.ofNullable(spot);
            SPOTS.put(model, found);
        }
        return found.orElse(null);
    }

    /** The spot to use in this pose: the found one unless a part along its path is hidden, then the first of the model's other spots
     *  that is shown, else the last shown part on the path holds it (as TeraCrown.shown does). */
    private static TeraCrownSpot.Spot shown(PosableModel model, TeraCrownSpot.Spot spot) {
        if (TeraCrown.visible(spot.path())) return spot;
        List<TeraCrownSpot.Spot> others = TeraCrown.alternatives(model);
        for (TeraCrownSpot.Spot other : others) if (TeraCrown.visible(other.path())) return other;
        int shows = 0;
        while (shows < spot.path().length && TeraCrown.visible(spot.path()[shows])) shows++;
        return TeraCrownSpot.heldBy(spot, shows);
    }

    /** Makes the client's copy of the Pokémon Dynamaxed when its synced aspects are, by replaying Cobblemon's aspects update (Mega
     *  Showdown's PokemonClientDelegateMixin then copies them over). Mega Showdown's cloud check and MaxGlow both read that copy. */
    private static void heal(PokemonEntity mon) {
        // only fix the case that loses the clouds; a copy left Dynamaxed after the end is for Mega Showdown's own revert to sort out
        if (!has(mon.getAspects()) || has(mon.getPokemon().getAspects())) return;
        if (DynamaxShow.holding(mon)) return;   // the Dynamax show hands it over itself
        long now = System.currentTimeMillis();
        Long last = HEALED.get(mon);
        if (last != null && now - last < 1000) return;
        HEALED.put(mon, now);
        RaidDenPlus.LOGGER.debug("{} is Dynamaxed in its synced aspects but not on the client; "
                + "replaying the aspects update", who(mon));
        BattleAnims.replayAspects(mon);
    }

    private static void note(PosableModel model, PokemonEntity mon, String how) {
        PLACING.remove(model);   // the caller on a spot puts it back after
        if (how.equals(LOGGED.put(model, how))) return;
        RaidDenPlus.LOGGER.debug("Dynamax clouds for {}: {}", who(mon), how);
    }

    private static String who(PokemonEntity mon) {
        return mon.getPokemon().getSpecies().getName() + " " + mon.getPokemon().getForm().getName() + " " + new TreeSet<>(mon.getAspects());
    }
}
