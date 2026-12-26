package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleGeneralActionSelection;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client side of the raid battle menu's Battle, Cheer and Run. */
public final class SvRaidCheerClient {
    private static final String KEY = "raid_den_plus.sv_raid.";
    public static final Function0<Unit> NO_CHEERS = () -> Unit.INSTANCE;
    static final ResourceLocation CHEER_TILE = RaidDenPlus.id("textures/gui/battle/battle_menu_cheer.png");
    private static int left = -1;
    private static boolean others;

    private SvRaidCheerClient() {
    }

    static void register() {
        Packets.onClient(SvRaidCheer.State.TYPE, SvRaidCheerClient::state);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            left = -1;
            others = false;
        });
    }

    private static void state(SvRaidCheer.State payload) {
        boolean changed = payload.left() != left || payload.others() != others;
        left = payload.left();
        others = payload.others();
        RaidCheerSelection.answered();
        Minecraft mc = Minecraft.getInstance();
        if (changed && mc.screen instanceof BattleGUI gui && gui.getCurrentActionSelection() instanceof BattleGeneralActionSelection menu) {
            gui.changeActionSelection(new BattleGeneralActionSelection(gui, menu.getRequest()));
        }
    }

    public static void ask() {
        if (PacketsClient.canSend(SvRaidCheer.Use.TYPE)) PacketDistributor.sendToServer(new SvRaidCheer.Use(-1));
    }

    static void use(int kind) {
        if (PacketsClient.canSend(SvRaidCheer.Use.TYPE)) PacketDistributor.sendToServer(new SvRaidCheer.Use(kind));
        RaidDenPlus.LOGGER.debug("Sent cheer {}", kind);
    }

    public static boolean othersHere() {
        return others;
    }

    public static BattleOptionTile cheerTile(BattleGUI gui, SingleActionRequest request, int x, int y) {
        Component label = left < 0 ? Component.translatable(KEY + "cheer") : Component.translatable(KEY + "cheer_left", left);
        Function0<Unit> click = left == 0 ? NO_CHEERS : () -> {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(CobblemonSounds.GUI_CLICK, 1f));
            gui.changeActionSelection(new RaidCheerSelection(gui, request));
            return Unit.INSTANCE;
        };
        return new BattleOptionTile(gui, x, y, CHEER_TILE, label.copy(), click);
    }

    public static String greyedReason(BattleOptionTile tile) {
        if (tile.getOnClick() == NO_CHEERS) return KEY + "no_cheers";
        return null;
    }
}
