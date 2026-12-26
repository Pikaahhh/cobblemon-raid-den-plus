package dev.raiddenplus.compat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.adventure.RaidNode;
import dev.raiddenplus.compat.StandardDens;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** An adventure raid's battles are against bosses of the same kind of den as the adventure itself. */
@Mixin(value = RaidNode.class, remap = false)
public abstract class StandardNodeMixin {
    @ModifyExpressionValue(method = "run", at = @At(value = "INVOKE", target = "Lcom/necro/raid/dens/common/raids/adventure/RaidNode;resolveBosses()Ljava/util/List;"))
    private List<ResourceLocation> raid_den_plus$sameKind(List<ResourceLocation> named, @Local(argsOnly = true) RaidSession raid) {
        return StandardDens.ofRaid(raid, named);
    }
}
