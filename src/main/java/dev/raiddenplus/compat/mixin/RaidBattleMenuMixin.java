package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleBackButton;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleGeneralActionSelection;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.compat.SvRaidBattleLayout;
import dev.raiddenplus.compat.SvRaidCheerClient;
import dev.raiddenplus.compat.SvRaidDensClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * In a raid den battle, rebuilds Cobblemon's action menu as Battle, Cheer and Run: Fight renamed, our Cheer
 * (compat.SvRaidCheerClient), and the menu's own Run, which gives the raid up and is greyed while other players are in. A Max den
 * gets Battle and Run only. The tiles go in one column at the right with Back beside the bottom one (compat.SvRaidBattleLayout):
 * each tile is drawn and hit-tested shifted from its own grid place, whatever tile it is. Only this class's own methods are
 * touched; Mega Showdown's overwrite is on BattleMoveSelection.
 * <p>
 * The tiles and Back are drawn in renderWidget ("method_48579" in the shipped jar, so both names are listed) through
 * BattleOptionTile.render and BattleBackButton.render, matched by owner and name because their descriptors hold GuiGraphics.
 */
@Mixin(value = BattleGeneralActionSelection.class, remap = false)
public class RaidBattleMenuMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void raid_den_plus$raidMenu(BattleGUI gui, SingleActionRequest request, CallbackInfo info) {
        if (!SvRaidBattleLayout.active()) return;
        List<BattleOptionTile> tiles = ((BattleGeneralActionSelection) (Object) this).getTiles();
        BattleOptionTile fight = null, run = null;
        for (BattleOptionTile tile : tiles) {
            if (tile.getResource().equals(BattleGUI.Companion.getFightResource())) fight = tile;
            if (tile.getResource().equals(BattleGUI.Companion.getRunResource()) || tile.getResource().equals(BattleGUI.Companion.getForfeitResource())) run = tile;
        }
        List<BattleOptionTile> raid = new ArrayList<>();
        if (fight != null) raid.add(new BattleOptionTile(gui, fight.getX(), fight.getY(), fight.getResource(),
                Component.translatable("raid_den_plus.sv_raid.battle"), fight.getOnClick()));
        // Max raids have no Cheer
        if (!SvRaidDensClient.max()) raid.add(SvRaidCheerClient.cheerTile(gui, request, 0, 0));
        if (run != null) raid.add(new BattleOptionTile(gui, run.getX(), run.getY(), run.getResource(), run.getText(),
                SvRaidCheerClient.othersHere() ? SvRaidCheerClient.RUN_BLOCKED : SvRaidCheerClient.RUN));
        tiles.clear();
        tiles.addAll(raid);
        SvRaidCheerClient.ask();
    }

    private static final String TILE = "Lcom/cobblemon/mod/common/client/gui/battle/widgets/BattleOptionTile;";
    private static final String BACK = "Lcom/cobblemon/mod/common/client/gui/battle/subscreen/BattleBackButton;";

    private float[] raid_den_plus$shift(BattleOptionTile tile) {
        List<BattleOptionTile> tiles = ((BattleGeneralActionSelection) (Object) this).getTiles();
        int i = tiles.indexOf(tile);
        if (i < 0) return new float[]{0, 0};
        return new float[]{SvRaidBattleLayout.tileX() - tile.getX(), SvRaidBattleLayout.tileY(i, tiles.size()) - tile.getY()};
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = {@At(value = "INVOKE", target = TILE + "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"),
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

    @WrapOperation(method = "mousePrimaryClicked", at = @At(value = "INVOKE", target = TILE + "mousePrimaryClicked(DD)Z"))
    private boolean raid_den_plus$clickTile(BattleOptionTile tile, double mx, double my, Operation<Boolean> original) {
        if (!SvRaidBattleLayout.active()) return original.call(tile, mx, my);
        float[] d = raid_den_plus$shift(tile);
        return original.call(tile, mx - d[0], my - d[1]);
    }

    @WrapOperation(method = {"renderWidget", "method_48579"}, at = {@At(value = "INVOKE", target = BACK + "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"),
            @At(value = "INVOKE", target = BACK + "method_25394(Lnet/minecraft/class_332;IIF)V")})
    private void raid_den_plus$drawBack(BattleBackButton back, GuiGraphics context, int mx, int my, float delta, Operation<Void> original) {
        if (!SvRaidBattleLayout.active()) {
            original.call(back, context, mx, my, delta);
            return;
        }
        float dx = SvRaidBattleLayout.menuBackX() - back.getX(), dy = SvRaidBattleLayout.menuBackY() - back.getY();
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
        return original.call(back, mx - (SvRaidBattleLayout.menuBackX() - back.getX()), my - (SvRaidBattleLayout.menuBackY() - back.getY()));
    }
}
