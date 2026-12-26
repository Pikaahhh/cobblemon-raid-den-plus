package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleBackButton;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleGeneralActionSelection;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.RaidRunButton;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import dev.raiddenplus.compat.SvRaidCheerClient;
import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** In a raid den battle, rebuilds Cobblemon's action menu as Battle, Cheer and Run. */
@Mixin(value = BattleGeneralActionSelection.class, remap = false)
public class RaidBattleMenuMixin {
    @Unique
    private RaidRunButton raid_den_plus$run;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$raidMenu(BattleGUI gui, SingleActionRequest request, CallbackInfo info) {
        if (!SvRaidBattleLayout.active()) return;
        List<BattleOptionTile> tiles = ((BattleGeneralActionSelection) (Object) this).getTiles();
        BattleOptionTile fight = null;
        boolean forfeit = false;
        for (BattleOptionTile tile : tiles) {
            if (tile.getResource().equals(BattleGUI.Companion.getFightResource())) fight = tile;
            if (tile.getResource().equals(BattleGUI.Companion.getForfeitResource())) forfeit = true;
        }
        List<BattleOptionTile> raid = new ArrayList<>();
        if (fight != null) {
            raid.add(new BattleOptionTile(gui, fight.getX(), fight.getY(), fight.getResource(),
                    Component.translatable("raid_den_plus.sv_raid.battle"), fight.getOnClick()));
        }
        boolean cheers = !SvRaidDensClient.max() && !MegaDuelClient.on();
        if (cheers) raid.add(SvRaidCheerClient.cheerTile(gui, request, 0, 0));
        tiles.clear();
        tiles.addAll(raid);
        raid_den_plus$run = new RaidRunButton(forfeit, SvRaidBattleLayout.tileX(), SvRaidBattleLayout.tileY(raid.size(), raid.size() + 1));
        if (!MegaDuelClient.on()) SvRaidCheerClient.ask();
    }

    private static final String TILE = "Lcom/cobblemon/mod/common/client/gui/battle/widgets/BattleOptionTile;";
    private static final String BACK = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleBackButton;";

    private float[] raid_den_plus$shift(BattleOptionTile tile) {
        List<BattleOptionTile> tiles = ((BattleGeneralActionSelection) (Object) this).getTiles();
        int i = tiles.indexOf(tile);
        if (i < 0) return new float[]{0, 0};
        return new float[]{SvRaidBattleLayout.tileX() - tile.getX(),
                SvRaidBattleLayout.tileY(i, tiles.size() + (raid_den_plus$run == null ? 0 : 1)) - tile.getY()};
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = {
            @At(value = "INVOKE", target = TILE + "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"),
            @At(value = "INVOKE", target = TILE + "method_25394(Lnet/minecraft/class_332;IIF)V")})
    private void raid_den_plus$drawTile(BattleOptionTile tile, GuiGraphics context, int mx, int my, float delta, Operation<Void> original) {
        if (!SvRaidBattleLayout.active()) {
            original.call(tile, context, mx, my, delta);
            return;
        }
        float[] d = raid_den_plus$shift(tile);
        context.pose().pushPose();
        context.pose().translate(d[0], d[1], 0);
        try {
            original.call(tile, context, Math.round(mx - d[0]), Math.round(my - d[1]), delta);
        } finally {
            context.pose().popPose();
        }
    }

    @Inject(method = {"renderWidget", "method_48579"}, at = @At("TAIL"))
    private void raid_den_plus$drawRun(GuiGraphics context, int mx, int my, float delta, CallbackInfo info) {
        if (raid_den_plus$run != null && SvRaidBattleLayout.active()) raid_den_plus$run.render(context, mx, my);
    }

    @Inject(method = "mousePrimaryClicked", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$clickRun(double mx, double my, CallbackInfoReturnable<Boolean> info) {
        if (raid_den_plus$run != null && SvRaidBattleLayout.active() && raid_den_plus$run.click(mx, my)) info.setReturnValue(true);
    }

    @WrapOperation(method = "mousePrimaryClicked", at = @At(value = "INVOKE", target = TILE + "mousePrimaryClicked(DD)Z"))
    private boolean raid_den_plus$clickTile(BattleOptionTile tile, double mx, double my, Operation<Boolean> original) {
        if (!SvRaidBattleLayout.active()) return original.call(tile, mx, my);
        float[] d = raid_den_plus$shift(tile);
        return original.call(tile, mx - d[0], my - d[1]);
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = {
            @At(value = "INVOKE", target = BACK + "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"),
            @At(value = "INVOKE", target = BACK + "method_25394(Lnet/minecraft/class_332;IIF)V")})
    private void raid_den_plus$drawBack(BattleBackButton back, GuiGraphics context, int mx, int my, float delta, Operation<Void> original) {
        if (!SvRaidBattleLayout.active()) {
            original.call(back, context, mx, my, delta);
            return;
        }
        float dx = SvRaidBattleLayout.menuBackX() - back.getX();
        float dy = SvRaidBattleLayout.menuBackY() - back.getY();
        context.pose().pushPose();
        context.pose().translate(dx, dy, 0);
        try {
            original.call(back, context, Math.round(mx - dx), Math.round(my - dy), delta);
        } finally {
            context.pose().popPose();
        }
    }

    @WrapOperation(method = "mousePrimaryClicked", at = @At(value = "INVOKE", target = BACK + "isHovered(DD)Z"))
    private boolean raid_den_plus$hitBack(BattleBackButton back, double mx, double my, Operation<Boolean> original) {
        if (!SvRaidBattleLayout.active()) return original.call(back, mx, my);
        return original.call(back, mx - (SvRaidBattleLayout.menuBackX() - back.getX()),
                my - (SvRaidBattleLayout.menuBackY() - back.getY()));
    }
}
