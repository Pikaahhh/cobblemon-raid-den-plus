package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;

import java.util.Locale;

/** Extra points on models for signature moves that need one. */
public enum OwnPoint {
    BEAK("toucannon", 0, 1.5f, -3, "body", "torso", "neck", "neck_bend", "head", "beak", "beak_top", "beak_bend", "beak_mid", "beak_tip"),
    SHELL("turtonator", 0, -12, 0, "body", "torso", "shell"), CHEST("lunala", 0, -7.5f, -6.9f, "body", "torso", "chest"),
    HAND("hatterene", 0, 0, 11, "body", "body_bend_base", "body_bend", "torso", "head", "head_hair", "hat", "cone", "hat_arm_rotation",
            "hat_arm", "hat_arm_elbow", "hat_arm_bend", "hat_wrist", "hat_hand"),
    PALM_LEFT("kommoo", "kommo_o", 0, 0, 0, "body", "torso", "torso2", "torso3", "arm_left", "arm_left2", "hand_left"),
    PALM_RIGHT("kommoo", "kommo_o", 0, 0, 0, "body", "torso", "torso2", "torso3", "arm_right", "arm_right2", "hand_right");

    public final String locator = "raid_den_plus_" + name().toLowerCase(Locale.ROOT);

    private final String species, topBone;
    private final String[] bones;
    private final float x, y, z;

    OwnPoint(String species, float x, float y, float z, String... bones) {
        this(species, species, x, y, z, bones);
    }

    OwnPoint(String species, String topBone, float x, float y, float z, String... bones) {
        this.species = species;
        this.topBone = topBone;
        this.bones = bones;
        this.x = x / 16;
        this.y = y / 16;
        this.z = z / 16;
    }

    public static void posed(PosableModel model, PosableState state, PoseStack stack) {
        if (!(state.getEntity() instanceof PokemonEntity e)) return;
        String species = e.getPokemon().getSpecies().getResourceIdentifier().getPath();
        for (OwnPoint point : values()) {
            if (point.species.equals(species)) point.pose(model, state, stack);
        }
    }

    private void pose(PosableModel model, PosableState state, PoseStack stack) {
        if (!((Object) model.getRootPart() instanceof ModelPart root)) return;
        ModelPart top = root.hasChild(topBone) ? root.getChild(topBone) : root;
        ModelPart part = top;
        for (String bone : bones) {
            if (!part.hasChild(bone)) return;
            part = part.getChild(bone);
        }
        stack.pushPose();
        root.translateAndRotate(stack);
        if (top != root) top.translateAndRotate(stack);
        part = top;
        for (String bone : bones) {
            part = part.getChild(bone);
            part.translateAndRotate(stack);
        }
        stack.translate(x, y, z);
        stack.mulPose(Axis.ZP.rotationDegrees(180));
        state.getLocatorStates().computeIfAbsent(locator, n -> new MatrixWrapper()).updateMatrix(stack.last().pose());
        stack.popPose();
    }
}
