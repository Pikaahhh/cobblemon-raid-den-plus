package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;

/** Where the muzzles of the two arms on Volcanion's back are. */
public final class Cannons {
    public static final String LEFT = "raid_den_plus_cannon_left";
    public static final String RIGHT = "raid_den_plus_cannon_right";
    private static final String SPECIES = "volcanion";
    private static final String[] LEFT_BONES = bones("left", "pipeline_claws");
    private static final String[] RIGHT_BONES = bones("right", "pipeline_claws2");

    private Cannons() {
    }

    public static void posed(PosableModel model, PosableState state, PoseStack stack) {
        if (!(state.getEntity() instanceof PokemonEntity e)
                || !e.getPokemon().getSpecies().getResourceIdentifier().getPath().equals(SPECIES))
            return;
        if (!((Object) model.getRootPart() instanceof ModelPart root)) return;
        point(root, LEFT_BONES, LEFT, state, stack);
        point(root, RIGHT_BONES, RIGHT, state, stack);
    }

    private static String[] bones(String side, String muzzle) {
        String pipe = side + "_pipeline";
        String joint = side + "_pipeline_rotation";
        return new String[]{"body", "torso", "torso_front", "pipeline", pipe, joint, pipe + "2", joint + "2", pipe + "3", joint + "3",
                pipe + "4", joint + "4", muzzle};
    }

    private static void point(ModelPart root, String[] bones, String name, PosableState state, PoseStack stack) {
        ModelPart top = root.hasChild(SPECIES) ? root.getChild(SPECIES) : root;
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
        state.getLocatorStates().computeIfAbsent(name, n -> new MatrixWrapper()).updateMatrix(stack.last().pose());
        stack.popPose();
    }
}
