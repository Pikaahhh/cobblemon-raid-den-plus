package dev.raiddenplus.mega;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.*;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.DynamaxShow;
import dev.raiddenplus.battleanim.BattleAnims;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.*;

public final class DynamaxCloud {
    public static final String LOCATOR = "raid_den_plus_dmax_clouds";
    private static final float HIDDEN_RATIO = 1e-3f;
    private static final Map<PosableModel, Set<String>> LOCATOR_NAMES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<PosableModel, Optional<TeraCrownSpot.Spot>> CLOUD_SPOTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Entity, Long> LAST_PASSED_ON = Collections.synchronizedMap(new WeakHashMap<>());

    public static boolean isDynamaxed(@Nullable Entity entity) {
        return entity instanceof PokemonEntity pokemon
                && (hasDynamaxAspect(pokemon.getPokemon().getAspects()) || hasDynamaxAspect(pokemon.getAspects()));
    }

    private static boolean hasDynamaxAspect(@Nullable Set<String> aspects) {
        return aspects != null && (aspects.contains("msd:dmax") || aspects.contains("gmax"));
    }

    public static void updateLocator(PosableModel model, @Nullable Entity entity, PosableState state, PoseStack basePose) {
        Map<String, MatrixWrapper> locators = state.getLocatorStates();
        if (!isDynamaxed(entity)) {
            locators.remove(LOCATOR);
            return;
        }

        PokemonEntity pokemon = (PokemonEntity) entity;
        passOnAspect(pokemon);
        Set<String> names = LOCATOR_NAMES.computeIfAbsent(model, DynamaxCloud::getLocatorNames);
        MatrixWrapper locator = null;
        if (names == null) locator = null;
        else if (names.contains("clouds_loc")) locator = locators.get("clouds_loc");
        else if (names.contains("head")) locator = locators.get("head");
        if (locator == null || !isShowing(locator.getMatrix(), locators.get("root"))) {
            TeraCrownSpot.Spot spot = CLOUD_SPOTS.computeIfAbsent(model, key -> findSpot(key, pokemon, state)).orElse(null);
            if (spot != null) {
                PoseStack poseStack = TeraCrown.createPose(TeraCrown.getVisibleSpot(model, spot), basePose);
                poseStack.mulPose(TeraCrown.HALF_TURN);
                setLocator(locators, poseStack.last().pose());
                return;
            }
            locator = locators.get("top");
        }
        if (locator != null) setLocator(locators, locator.getMatrix());
        else locators.remove(LOCATOR);
    }

    private static void setLocator(Map<String, MatrixWrapper> locators, Matrix4f matrix) {
        locators.computeIfAbsent(LOCATOR, key -> new MatrixWrapper()).updateMatrix(matrix);
    }

    // Some poses hide a locator by shrinking its bone to nothing
    private static boolean isShowing(Matrix4f matrix, @Nullable MatrixWrapper root) {
        float volume = Math.abs(matrix.determinant3x3());
        float rootVolume = root == null ? 0 : Math.abs(root.getMatrix().determinant3x3());
        return Float.isFinite(volume) && (rootVolume > 0 ? volume >= HIDDEN_RATIO * rootVolume : volume > 1e-9f);
    }

    private static @Nullable Set<String> getLocatorNames(PosableModel model) {
        Set<String> names = new HashSet<>();
        try {
            collectLocatorNames(model.getLocatorAccess(), names);
        } catch (RuntimeException e) {
            // The model hasn't been built yet but it'll get asked for again
            return null;
        }
        return names;
    }

    private static void collectLocatorNames(@Nullable LocatorAccess access, Set<String> names) {
        if (access == null) return;
        names.addAll(access.getLocators().keySet());
        for (LocatorAccess child : access.getChildren()) collectLocatorNames(child, names);
    }

    private static Optional<TeraCrownSpot.Spot> findSpot(PosableModel model, PokemonEntity pokemon, PosableState state) {
        try {
            if ((Object) model.getRootPart() instanceof ModelPart root) {
                return Optional.ofNullable(TeraCrown.getDecision(model, root, pokemon, state).spot());
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the model of {} to place its Dynamax clouds ({})", TeraCrown.describe(pokemon),
                    e.toString());
        }
        return Optional.empty();
    }

    // Sometimes only the entity gets the Dynamax aspect and its Pokemon doesn't
    private static void passOnAspect(PokemonEntity pokemon) {
        if (!hasDynamaxAspect(pokemon.getAspects()) || hasDynamaxAspect(pokemon.getPokemon().getAspects())
                || DynamaxShow.isHoldingAspects(pokemon)) {
            return;
        }
        long now = System.currentTimeMillis();
        Long lastPassedOn = LAST_PASSED_ON.get(pokemon);
        if (lastPassedOn != null && now - lastPassedOn < 1000) return;
        LAST_PASSED_ON.put(pokemon, now);
        BattleAnims.replayAspects(pokemon);
    }
}
