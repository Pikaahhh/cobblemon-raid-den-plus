package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleBackButton;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleGeneralActionSelection;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = BattleGeneralActionSelection.class, remap = false)
public class RaidBattleMenuMixin {
    private static final String OPTION_TILE = "Lcom/cobblemon/mod/common/client/gui/battle/widgets/BattleOptionTile;";
    private static final String BACK_BUTTON = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleBackButton;";
    @Unique private RaidRunButton raid_den_plus$run;

    @Unique
    private static float[] raid_den_plus$getShift(BattleBackButton back) {
        return new float[]{SvRaidBattleLayout.getMenuBackX() - back.getX(), SvRaidBattleLayout.getMenuBackY() - back.getY()};
    }

    @Unique
    private static void raid_den_plus$drawMoved(GuiGraphics context, float[] shift, Runnable draw) {
        context.pose().pushPose();
        context.pose().translate(shift[0], shift[1], 0);
        try {
            draw.run();
        } finally {
            context.pose().popPose();
        }
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$raidMenu(BattleGUI gui, SingleActionRequest request, CallbackInfo info) {
        if (!SvRaidBattleLayout.isActive()) return;
        List<BattleOptionTile> tiles = ((BattleGeneralActionSelection) (Object) this).getTiles();
        boolean forfeit = tiles.stream().anyMatch(tile -> tile.getResource().equals(BattleGUI.Companion.getForfeitResource()));
        tiles.removeIf(tile -> !tile.getResource().equals(BattleGUI.Companion.getFightResource()));
        if (tiles.size() > 1) tiles.subList(0, tiles.size() - 1).clear();
        tiles.replaceAll(fight -> new BattleOptionTile(gui, fight.getX(), fight.getY(), fight.getResource(),
                Component.translatable("raid_den_plus.sv_raid.battle"), fight.getOnClick()));
        if (!SvRaidDensClient.isMax() && !MegaDuelClient.isActive()) tiles.add(SvRaidCheerClient.createCheerTile(gui, request, 0, 0));
        raid_den_plus$run = new RaidRunButton(forfeit, SvRaidBattleLayout.getTileX(),
                SvRaidBattleLayout.getTileY(tiles.size(), tiles.size() + 1));
        if (!MegaDuelClient.isActive()) SvRaidCheerClient.requestState();
    }

    @Unique
    private float[] raid_den_plus$getShift(BattleOptionTile tile) {
        List<BattleOptionTile> tiles = ((BattleGeneralActionSelection) (Object) this).getTiles();
        int index = tiles.indexOf(tile);
        if (index < 0) return new float[]{0, 0};
        return new float[]{SvRaidBattleLayout.getTileX() - tile.getX(),
                SvRaidBattleLayout.getTileY(index, tiles.size() + (raid_den_plus$run == null ? 0 : 1)) - tile.getY()};
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = {
            @At(value = "INVOKE", target = OPTION_TILE + "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"),
            @At(value = "INVOKE", target = OPTION_TILE + "method_25394(Lnet/minecraft/class_332;IIF)V")})
    private void raid_den_plus$drawTile(BattleOptionTile tile, GuiGraphics context, int mouseX, int mouseY, float delta,
            Operation<Void> original) {
        if (!SvRaidBattleLayout.isActive()) {
            original.call(tile, context, mouseX, mouseY, delta);
            return;
        }
        float[] shift = raid_den_plus$getShift(tile);
        raid_den_plus$drawMoved(context, shift, () -> original.call(tile, context, Math.round(mouseX - shift[0]),
                Math.round(mouseY - shift[1]), delta));
    }

    @Inject(method = {"renderWidget", "method_48579"}, at = @At("TAIL"))
    private void raid_den_plus$drawRun(GuiGraphics context, int mouseX, int mouseY, float delta, CallbackInfo info) {
        if (raid_den_plus$run != null && SvRaidBattleLayout.isActive()) raid_den_plus$run.render(context, mouseX, mouseY);
    }

    @Inject(method = "mousePrimaryClicked", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$clickRun(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> info) {
        if (raid_den_plus$run != null && SvRaidBattleLayout.isActive() && raid_den_plus$run.click(mouseX, mouseY)) {
            info.setReturnValue(true);
        }
    }

    @WrapOperation(method = "mousePrimaryClicked", at = @At(value = "INVOKE", target = OPTION_TILE + "mousePrimaryClicked(DD)Z"))
    private boolean raid_den_plus$clickTile(BattleOptionTile tile, double mouseX, double mouseY, Operation<Boolean> original) {
        if (!SvRaidBattleLayout.isActive()) return original.call(tile, mouseX, mouseY);
        float[] shift = raid_den_plus$getShift(tile);
        return original.call(tile, mouseX - shift[0], mouseY - shift[1]);
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = {
            @At(value = "INVOKE", target = BACK_BUTTON + "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"),
            @At(value = "INVOKE", target = BACK_BUTTON + "method_25394(Lnet/minecraft/class_332;IIF)V")})
    private void raid_den_plus$drawBack(BattleBackButton back, GuiGraphics context, int mouseX, int mouseY, float delta,
            Operation<Void> original) {
        if (!SvRaidBattleLayout.isActive()) {
            original.call(back, context, mouseX, mouseY, delta);
            return;
        }
        float[] shift = raid_den_plus$getShift(back);
        raid_den_plus$drawMoved(context, shift, () -> original.call(back, context, Math.round(mouseX - shift[0]),
                Math.round(mouseY - shift[1]), delta));
    }

    @WrapOperation(method = "mousePrimaryClicked", at = @At(value = "INVOKE", target = BACK_BUTTON + "isHovered(DD)Z"))
    private boolean raid_den_plus$hitBack(BattleBackButton back, double mouseX, double mouseY, Operation<Boolean> original) {
        if (!SvRaidBattleLayout.isActive()) return original.call(back, mouseX, mouseY);
        float[] shift = raid_den_plus$getShift(back);
        return original.call(back, mouseX - shift[0], mouseY - shift[1]);
    }
}
