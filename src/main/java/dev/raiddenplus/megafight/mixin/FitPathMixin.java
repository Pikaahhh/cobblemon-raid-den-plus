package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.pokemon.ai.OmniPathNodeMaker;
import dev.raiddenplus.megafight.MegaFightTags;
import net.minecraft.core.Direction;
import net.minecraft.world.level.pathfinder.*;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Without this big Pokemon walk into gaps they can't fit through
@Mixin(value = OmniPathNodeMaker.class, remap = false)
public abstract class FitPathMixin extends NodeEvaluator {
    @Inject(method = "findAcceptedNodeWalk(IIIIDLnet/minecraft/core/Direction;Lnet/minecraft/world/level/pathfinder/PathType;)Lnet/minecraft/world/level/pathfinder/Node;", at = @At("RETURN"), cancellable = true, require = 0)
    private void raid_den_plus$checkWidth(int x, int y, int z, int step, double floor, Direction direction, PathType type,
            CallbackInfoReturnable<Node> info) {
        Node node = info.getReturnValue();
        if (node == null || mob == null || !mob.getTags().contains(MegaFightTags.FIT_PATH)) return;
        float width = mob.getBbWidth();
        if (width <= 1) return;
        double halfWidth = (width - 0.1) / 2;
        double offset = (int) (width + 1) * 0.5;
        double centreX = node.x + offset, centreZ = node.z + offset;
        AABB box = new AABB(centreX - halfWidth, node.y + 0.55, centreZ - halfWidth, centreX + halfWidth,
                node.y + Math.max(mob.getBbHeight(), 0.65), centreZ + halfWidth);
        if (!mob.level().noCollision(mob, box)) info.setReturnValue(null);
    }
}
