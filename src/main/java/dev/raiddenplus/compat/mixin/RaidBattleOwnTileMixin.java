package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;

/** In a raid den battle, moves the player's own Pokémon tile (Cobblemon's, left side) to the bottom left as in Scarlet and Violet
 *  (compat.SvRaidBattleLayout). The boss's tile is handled by RaidBossTileMixin. */
@Mixin(value = BattleOverlay.class, remap = false)
public class RaidBattleOwnTileMixin {
    @WrapMethod(method = "drawTile")
    private void raid_den_plus$ownBottomLeft(GuiGraphics context, float partialTicks, ActiveClientBattlePokemon pokemon, boolean left, int rank,
                                                 PokedexEntryProgress dex, boolean hasCommand, boolean hovered, boolean compact, Operation<Void> original) {
        if (!left || !SvRaidBattleLayout.active()) {
            original.call(context, partialTicks, pokemon, left, rank, dex, hasCommand, hovered, compact);
            return;
        }
        context.pose().pushPose();
        context.pose().translate(0f, SvRaidBattleLayout.ownDy(), 0f);
        try {
            original.call(context, partialTicks, pokemon, left, rank, dex, hasCommand, hovered, compact);
        } finally {
            context.pose().popPose();
        }
    }
}
