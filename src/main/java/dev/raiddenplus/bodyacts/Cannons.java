package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.mojang.blaze3d.vertex.PoseStack;

public final class Cannons {
    public static final String LEFT = "raid_den_plus_cannon_left";
    public static final String RIGHT = "raid_den_plus_cannon_right";
    private static final String[] LEFT_BONES = getBonePath("left_pipeline", "pipeline_claws");
    private static final String[] RIGHT_BONES = getBonePath("right_pipeline", "pipeline_claws2");

    private Cannons() {}

    private static String[] getBonePath(String pipe, String lastBone) {
        String joint = pipe + "_rotation";
        return new String[]{"volcanion", "body", "torso", "torso_front", "pipeline", pipe, joint, pipe + "2", joint + "2", pipe + "3",
                joint + "3", pipe + "4", joint + "4", lastBone};
    }

    public static void markCannons(PosableModel model, PosableState state, PoseStack stack) {
        if (!"volcanion".equals(MoveLocator.getSpecies(state))) return;
        if (MoveLocator.pushToBone(model, stack, LEFT_BONES)) MoveLocator.popToLocator(state, stack, LEFT);
        if (MoveLocator.pushToBone(model, stack, RIGHT_BONES)) MoveLocator.popToLocator(state, stack, RIGHT);
    }
}
