package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.pokemon.ai.OmniPathNodeMaker;
import dev.raiddenplus.megafight.MegaFightTags;
import net.minecraft.core.Direction;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps big Pokémon from walking into gaps they can't fit through. */
@Mixin(value = OmniPathNodeMaker.class, remap = false)
public abstract class FitPathMixin extends NodeEvaluator {
    @Inject(method = "findAcceptedNodeWalk(IIIIDLnet/minecraft/core/Direction;Lnet/minecraft/world/level/pathfinder/PathType;)Lnet/minecraft/world/level/pathfinder/Node;", at = @At("RETURN"), cancellable = true, require = 0)
    private void raid_den_plus$fits(int x, int y, int z, int step, double floor, Direction direction, PathType type,
            CallbackInfoReturnable<Node> cir) {
        Node node = cir.getReturnValue();
        if (node == null || mob == null || !mob.getTags().contains(MegaFightTags.FIT_PATH)) return;
        float width = mob.getBbWidth();
        if (width <= 1) return;
        double half = (width - 0.1) / 2;
        double offset = (int) (width + 1) * 0.5;
        double cx = node.x + offset;
        double cz = node.z + offset;
        AABB box = new AABB(cx - half, node.y + 0.55, cz - half, cx + half, node.y + Math.max(mob.getBbHeight(), 0.65), cz + half);
        if (!mob.level().noCollision(mob, box)) cir.setReturnValue(null);
    }
}
