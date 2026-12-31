package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public enum MoveLocator {
    BEAK("toucannon", 0, 1.5f, -3, "toucannon", "body", "torso", "neck", "neck_bend", "head", "beak", "beak_top", "beak_bend", "beak_mid",
            "beak_tip"),
    SHELL("turtonator", 0, -12, 0, "turtonator", "body", "torso", "shell"),
            CHEST("lunala", 0, -7.5f, -6.9f, "lunala", "body", "torso", "chest"),
    HAND("hatterene", 0, 0, 11, "hatterene", "body", "body_bend_base", "body_bend", "torso", "head", "head_hair", "hat", "cone",
            "hat_arm_rotation", "hat_arm", "hat_arm_elbow", "hat_arm_bend", "hat_wrist", "hat_hand"),
    PALM_LEFT("kommoo", 0, 0, 0, "kommo_o", "body", "torso", "torso2", "torso3", "arm_left", "arm_left2", "hand_left"),
            PALM_RIGHT("kommoo", 0, 0, 0, "kommo_o", "body", "torso", "torso2", "torso3", "arm_right", "arm_right2", "hand_right");

    public final String locator = "raid_den_plus_" + name().toLowerCase(Locale.ROOT);
    private final String species;
    private final String[] bones;
    private final float x, y, z;

    MoveLocator(String species, float x, float y, float z, String... bones) {
        this.species = species;
        this.bones = bones;
        this.x = x / 16;
        this.y = y / 16;
        this.z = z / 16;
    }

    public static void updateLocators(PosableModel model, PosableState state, PoseStack poseStack) {
        String species = getSpecies(state);
        for (MoveLocator point : values()) {
            if (!point.species.equals(species) || !pushToBone(model, poseStack, point.bones)) continue;
            poseStack.translate(point.x, point.y, point.z);
            poseStack.mulPose(Axis.ZP.rotationDegrees(180));
            popToLocator(state, poseStack, point.locator);
        }
    }

    static @Nullable String getSpecies(PosableState state) {
        if (state.getEntity() instanceof PokemonEntity entity) return BodyActs.getSpeciesId(entity);
        return null;
    }

    static boolean pushToBone(PosableModel model, PoseStack poseStack, String... bones) {
        if (!((Object) model.getRootPart() instanceof ModelPart root)) return false;
        List<ModelPart> bonePath = new ArrayList<>(List.of(root));
        for (int i = 0; i < bones.length; i++) {
            if (bonePath.getLast().hasChild(bones[i])) bonePath.add(bonePath.getLast().getChild(bones[i]));
            else if (i > 0) return false;
        }
        poseStack.pushPose();
        bonePath.forEach(part -> part.translateAndRotate(poseStack));
        return true;
    }

    static void popToLocator(PosableState state, PoseStack poseStack, String locator) {
        state.getLocatorStates().computeIfAbsent(locator, name -> new MatrixWrapper()).updateMatrix(poseStack.last().pose());
        poseStack.popPose();
    }
}
