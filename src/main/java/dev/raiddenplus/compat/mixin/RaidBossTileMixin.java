package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides Cobblemon's info tile for the raid boss while our raid boss bar shows (SvRaidHudClient.hidesBossTile). The tile's
 *  animations still run, because they swap a new Pokémon into its slot. */
@Mixin(value = BattleOverlay.class, remap = false)
public abstract class RaidBossTileMixin {
    @Inject(method = "drawTile", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$hideRaidBossTile(GuiGraphics context, float tickDelta, ActiveClientBattlePokemon pokemon,
                                                    boolean left, int rank, PokedexEntryProgress dexState, boolean hasCommand,
                                                    boolean isHovered, boolean isCompact, CallbackInfo ci) {
        if (!left && SvRaidHudClient.hidesBossTile()) {
            pokemon.animate(tickDelta);
            ci.cancel();
        }
    }
}
