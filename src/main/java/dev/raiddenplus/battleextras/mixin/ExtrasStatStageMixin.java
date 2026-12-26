package dev.raiddenplus.battleextras.mixin;

import com.cobblemon.mod.common.client.battle.ActiveClientBattlePokemon;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import dev.raiddenplus.battleextras.BattleExtrasLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Moves Battle Extras' stat list, status icons and screens to where our raid tiles are. */
@Pseudo
@Mixin(targets = "name.modid.client.StatStageRenderer", remap = false)
public class ExtrasStatStageMixin {
    private static final String STATS = "Lname/modid/client/StatStageRenderer;renderStats";
    private static final String STATUS = "Lname/modid/client/StatStageRenderer;renderVolatileStatus";
    private static final String SCREENS = "Lname/modid/client/StatStageRenderer;renderScreenOverlays";

    @ModifyArg(method = "render", index = 4, require = 0, at = @At(value = "INVOKE", target = STATS, ordinal = 0))
    private static int raid_den_plus$ownStats(int y) {
        return BattleExtrasLayout.own() ? BattleExtrasLayout.ownY(y) : y;
    }

    @ModifyArg(method = "render", index = 3, require = 0, at = @At(value = "INVOKE", target = STATS, ordinal = 1))
    private static int raid_den_plus$bossStatsX(int x) {
        return BattleExtrasLayout.boss() ? BattleExtrasLayout.bossStatsX() : x;
    }

    @ModifyArg(method = "render", index = 4, require = 0, at = @At(value = "INVOKE", target = STATS, ordinal = 1))
    private static int raid_den_plus$bossStatsY(int y) {
        return BattleExtrasLayout.boss() ? BattleExtrasLayout.bossStatsY() : y;
    }

    @ModifyArg(method = "render", index = 4, require = 0, at = @At(value = "INVOKE", target = STATUS, ordinal = 0))
    private static int raid_den_plus$ownStatus(int y) {
        return BattleExtrasLayout.own() ? BattleExtrasLayout.ownY(y) : y;
    }

    @ModifyArg(method = "render", index = 3, require = 0, at = @At(value = "INVOKE", target = STATUS, ordinal = 1))
    private static int raid_den_plus$bossStatusX(int x) {
        return BattleExtrasLayout.boss() ? BattleExtrasLayout.bossStatusX() : x;
    }

    @ModifyArg(method = "render", index = 4, require = 0, at = @At(value = "INVOKE", target = STATUS, ordinal = 1))
    private static int raid_den_plus$bossStatusY(int y) {
        return BattleExtrasLayout.boss() ? BattleExtrasLayout.bossStatusY() : y;
    }

    @ModifyArg(method = "render", index = 4, require = 0, at = @At(value = "INVOKE", target = SCREENS, ordinal = 0))
    private static int raid_den_plus$ownScreens(int y) {
        return BattleExtrasLayout.own() ? BattleExtrasLayout.ownY(y) : y;
    }

    @ModifyArg(method = "render", index = 10, require = 0, at = @At(value = "INVOKE", target = SCREENS, ordinal = 0))
    private static int raid_den_plus$ownScreenTypes(int y) {
        return BattleExtrasLayout.own() ? BattleExtrasLayout.ownY(y) : y;
    }

    @ModifyArg(method = "render", index = 4, require = 0, at = @At(value = "INVOKE", target = SCREENS, ordinal = 1))
    private static int raid_den_plus$bossScreens(int y) {
        return BattleExtrasLayout.boss() ? BattleExtrasLayout.NOWHERE : y;
    }

    @ModifyArg(method = "render", index = 10, require = 0, at = @At(value = "INVOKE", target = SCREENS, ordinal = 1))
    private static int raid_den_plus$bossScreenTypes(int y) {
        return BattleExtrasLayout.boss() ? BattleExtrasLayout.NOWHERE : y;
    }

    @Inject(method = "renderTopTileClassicStatsStrip", at = @At("HEAD"), require = 0)
    private static void raid_den_plus$bossStrip(GuiGraphics gui, Minecraft mc, ClientBattle battle, ActiveClientBattlePokemon pokemon,
            Map<String, Integer> stats, boolean left, int slot, boolean compact, float opacity, CallbackInfo ci) {
        if (!left && BattleExtrasLayout.boss()) BattleExtrasLayout.bossStatsDrawn();
    }
}
