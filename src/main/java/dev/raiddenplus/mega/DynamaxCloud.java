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

/** Makes sure every Dynamaxed Pokémon gets Mega Showdown's red Dynamax clouds, the same way TeraCrown handles the Tera crown. */
public final class DynamaxCloud {
    public static final String LOCATOR = "raid_den_plus_dmax_clouds";
    private static final String OWN = "clouds_loc";
    private static final String HEAD = "head";
    private static final String DMAX = "msd:dmax";
    private static final String GMAX = "gmax";
    private static final float HIDDEN = 1e-3f;
    private static final Map<PosableModel, Set<String>> NAMES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, Optional<TeraCrownSpot.Spot>> SPOTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, String> LOGGED = Collections.synchronizedMap(new WeakHashMap<>());

    private record Placing(String why, TeraCrownSpot.Spot spot) {
    }

    private static final Map<PosableModel, Placing> PLACING = Collections.synchronizedMap(new WeakHashMap<>());
    private static final String NO_OWN = "no \"clouds_loc\" or \"head\" locator";
    private static final String OWN_USED = "its own \"" + OWN + "\" locator";
    private static final String HEAD_USED = "its own \"" + HEAD + "\" locator";
    private static final String OWN_HIDDEN = "its \"" + OWN + "\" locator is hidden in this pose";
    private static final String HEAD_HIDDEN = "its \"" + HEAD + "\" locator is hidden in this pose";
    private static final PoseStack STACK = new PoseStack();
    private static final Map<Entity, Long> HEALED = Collections.synchronizedMap(new WeakHashMap<>());

    private DynamaxCloud() {
    }

    public static boolean dynamaxed(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity mon)) return false;
        return has(mon.getPokemon().getAspects()) || has(mon.getAspects());
    }

    private static boolean has(@Nullable Set<String> aspects) {
        return aspects != null && (aspects.contains(DMAX) || aspects.contains(GMAX));
    }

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
            if (names != null) {
                NAMES.put(model, names);
            } else {
                names = Set.of();
            }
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
            for (ModelPart part : spot.path()) {
                part.translateAndRotate(stack);
            }
            stack.translate(spot.x() / 16f, spot.y() / 16f, spot.z() / 16f);
            stack.mulPose(spot.upright());
            stack.mulPose(TeraCrown.TURN);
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

    private static void put(Map<String, MatrixWrapper> locators, Matrix4f m) {
        locators.computeIfAbsent(LOCATOR, k -> new MatrixWrapper()).updateMatrix(m);
    }

    private static boolean shows(Matrix4f m, @Nullable MatrixWrapper root) {
        float d = Math.abs(m.determinant3x3());
        float r = root == null ? 0 : Math.abs(root.getMatrix().determinant3x3());
        return Float.isFinite(d) && (r > 0 ? d >= HIDDEN * r : d > 1e-9f);
    }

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
        for (LocatorAccess child : access.getChildren()) {
            collect(child, out);
        }
    }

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

    private static TeraCrownSpot.Spot shown(PosableModel model, TeraCrownSpot.Spot spot) {
        if (TeraCrown.visible(spot.path())) return spot;
        List<TeraCrownSpot.Spot> others = TeraCrown.alternatives(model);
        for (TeraCrownSpot.Spot other : others) {
            if (TeraCrown.visible(other.path())) return other;
        }
        int shows = 0;
        while (shows < spot.path().length && TeraCrown.visible(spot.path()[shows])) {
            shows++;
        }
        return TeraCrownSpot.heldBy(spot, shows);
    }

    private static void heal(PokemonEntity mon) {
        if (!has(mon.getAspects()) || has(mon.getPokemon().getAspects())) return;
        if (DynamaxShow.holding(mon)) return;
        long now = System.currentTimeMillis();
        Long last = HEALED.get(mon);
        if (last != null && now - last < 1000) return;
        HEALED.put(mon, now);
        RaidDenPlus.LOGGER.debug("{} is Dynamaxed in its synced aspects but not on the client; " + "replaying the aspects update",
                who(mon));
        BattleAnims.replayAspects(mon);
    }

    private static void note(PosableModel model, PokemonEntity mon, String how) {
        PLACING.remove(model);
        if (how.equals(LOGGED.put(model, how))) return;
        RaidDenPlus.LOGGER.debug("Dynamax clouds for {}: {}", who(mon), how);
    }

    private static String who(PokemonEntity mon) {
        return mon.getPokemon().getSpecies().getName() + " " + mon.getPokemon().getForm().getName() + " " + new TreeSet<>(mon.getAspects());
    }
}
