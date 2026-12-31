package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleGeneralActionSelection;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

public final class SvRaidCheerClient {
    private static final String LANG_PREFIX = "raid_den_plus.sv_raid.";
    public static final Function0<Unit> NO_CHEERS = () -> Unit.INSTANCE;
    static final ResourceLocation CHEER_TILE = RaidDenPlus.id("textures/gui/battle/battle_menu_cheer.png");
    private static int cheersLeft = -1;
    private static boolean hasAllies;

    static void register() {
        Packets.setClientHandler(SvRaidCheer.CheersLeftPacket.TYPE, SvRaidCheerClient::onState);
        LeftWorld.onLeave(() -> {
            cheersLeft = -1;
            hasAllies = false;
        });
    }

    private static void onState(SvRaidCheer.CheersLeftPacket payload) {
        boolean changed = payload.cheersLeft() != cheersLeft || payload.hasAllies() != hasAllies;
        cheersLeft = payload.cheersLeft();
        hasAllies = payload.hasAllies();
        RaidCheerSelection.stopWaiting();
        Minecraft mc = Minecraft.getInstance();
        if (changed && mc.screen instanceof BattleGUI gui && gui.getCurrentActionSelection() instanceof BattleGeneralActionSelection menu) {
            gui.changeActionSelection(new BattleGeneralActionSelection(gui, menu.getRequest()));
        }
    }

    public static void requestState() { sendCheer(-1); }

    static void sendCheer(int kind) {
        if (PacketsClient.canSend(SvRaidCheer.CheerPacket.TYPE)) PacketDistributor.sendToServer(new SvRaidCheer.CheerPacket(kind));
    }

    public static boolean hasAllies() { return hasAllies; }

    public static BattleOptionTile createCheerTile(BattleGUI gui, SingleActionRequest request, int x, int y) {
        MutableComponent label;
        if (cheersLeft < 0) label = Component.translatable(LANG_PREFIX + "cheer");
        else label = Component.translatable(LANG_PREFIX + "cheer_left", cheersLeft);
        Function0<Unit> click = NO_CHEERS;
        if (cheersLeft != 0) {
            click = () -> {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(CobblemonSounds.GUI_CLICK, 1f));
            gui.changeActionSelection(new RaidCheerSelection(gui, request));
            return Unit.INSTANCE;
        };
        }
        return new BattleOptionTile(gui, x, y, CHEER_TILE, label, click);
    }

    public static String getGreyedReason(BattleOptionTile tile) {
        if (tile.getOnClick() == NO_CHEERS) return LANG_PREFIX + "no_cheers";
        return null;
    }
}
