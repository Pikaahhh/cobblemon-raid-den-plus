package dev.raiddenplus.compat.mixin;

import dev.raiddenplus.compat.SvRaidDensClient;
import dev.raiddenplus.compat.SvRaidHandoff;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides Raid Dens' own action bar lines (message.cobblemonraiddens.*, such as "A powerful Alakazam has appeared!") in our
 *  Scarlet/Violet dens and during the raid hand-off and intro, where the games show no such line. Its error lines, which Raid Dens
 *  colours red (ComponentUtils.getErrorMessage), still show. */
@Mixin(Gui.class)
public class RaidActionBarMixin {
    @Inject(method = "setOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void raid_den_plus$noRaidDensLine(Component message, boolean animate, CallbackInfo info) {
        if (message == null || !(message.getContents() instanceof TranslatableContents t) || !t.getKey().startsWith("message.cobblemonraiddens.")) return;
        TextColor colour = message.getStyle().getColor();
        if (colour != null && colour.getValue() == ChatFormatting.RED.getColor()) return;
        if (SvRaidDensClient.type() != null || SvRaidHandoff.hidesRaidUi()) info.cancel();
    }
}
