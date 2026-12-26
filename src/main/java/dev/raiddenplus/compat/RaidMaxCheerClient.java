package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** A knocked out raider's menu in a Max raid. */
public final class RaidMaxCheerClient {
    private static boolean open;

    private RaidMaxCheerClient() {
    }

    static void register() {
        Packets.onClient(RaidMaxCheer.Menu.TYPE, payload -> {
            open = payload.open();
            RaidDenPlus.LOGGER.debug("Cheer menu {}", open ? "open" : "closed");
            if (!open) return;
            SvRaidCheerClient.ask();
            Minecraft mc = Minecraft.getInstance();
            ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
            if (!RaidKeptBattle.kept() || battle == null || mc.screen != null) return;
            battle.setMinimised(false);
            mc.setScreen(new BattleGUI());
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            if (open && !RaidKeptBattle.kept()) open = false;
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> open = false);
        RaidCheerFx.register();
    }

    public static boolean open() {
        return open && RaidKeptBattle.kept();
    }

    private static BattleOptionTile cheer(BattleGUI gui) {
        return new BattleOptionTile(gui, SvRaidBattleLayout.tileX(), SvRaidBattleLayout.tileY(0, 2), SvRaidCheerClient.CHEER_TILE,
                Component.translatable("raid_den_plus.sv_raid.cheer"), () -> {
                    open = false;
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(CobblemonSounds.GUI_CLICK, 1f));
                    if (PacketsClient.canSend(RaidMaxCheer.Press.TYPE)) PacketDistributor.sendToServer(new RaidMaxCheer.Press());
                    RaidDenPlus.LOGGER.debug("Cheer picked");
                    return Unit.INSTANCE;
                });
    }

    private static RaidRunButton run() {
        return RaidRunButton.again(SvRaidBattleLayout.tileX(), SvRaidBattleLayout.tileY(1, 2));
    }

    public static void render(BattleGUI gui, GuiGraphics context, int mouseX, int mouseY, float delta) {
        if (!open()) return;
        cheer(gui).render(context, mouseX, mouseY, delta);
        run().render(context, mouseX, mouseY);
    }

    public static boolean click(BattleGUI gui, double mouseX, double mouseY) {
        return open() && (run().click(mouseX, mouseY) || cheer(gui).mousePrimaryClicked(mouseX, mouseY));
    }
}
