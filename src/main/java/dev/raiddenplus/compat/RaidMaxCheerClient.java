package dev.raiddenplus.compat;

import dev.raiddenplus.LeftWorld;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.widgets.BattleOptionTile;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public final class RaidMaxCheerClient {
    private static boolean menuOpen;

    static void register() {
        Packets.setClientHandler(RaidMaxCheer.Menu.TYPE, payload -> {
            menuOpen = payload.open();
            if (!menuOpen) return;
            SvRaidCheerClient.requestState();
            ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
            if (!RaidKeptBattle.isKeptOpen() || battle == null || Minecraft.getInstance().screen != null) return;
            battle.setMinimised(false);
            Minecraft.getInstance().setScreen(new BattleGUI());
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> menuOpen = isMenuOpen());
        LeftWorld.onLeave(() -> menuOpen = false);
        RaidCheerFx.register();
    }

    public static boolean isMenuOpen() { return menuOpen && RaidKeptBattle.isKeptOpen(); }

    private static BattleOptionTile createCheerTile(BattleGUI gui) {
        return new BattleOptionTile(gui, SvRaidBattleLayout.getTileX(), SvRaidBattleLayout.getTileY(0, 2), SvRaidCheerClient.CHEER_TILE,
                Component.translatable("raid_den_plus.sv_raid.cheer"), () -> {
                    menuOpen = false;
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(CobblemonSounds.GUI_CLICK, 1f));
                    if (PacketsClient.canSend(RaidMaxCheer.Press.TYPE)) PacketDistributor.sendToServer(new RaidMaxCheer.Press());
                    return Unit.INSTANCE;
                });
    }

    private static RaidRunButton createRunButton() {
        return RaidRunButton.createLikeLast(SvRaidBattleLayout.getTileX(), SvRaidBattleLayout.getTileY(1, 2));
    }

    public static void render(BattleGUI gui, GuiGraphics context, int mouseX, int mouseY, float delta) {
        if (!isMenuOpen()) return;
        createCheerTile(gui).render(context, mouseX, mouseY, delta);
        createRunButton().render(context, mouseX, mouseY);
    }

    public static boolean click(BattleGUI gui, double mouseX, double mouseY) {
        return isMenuOpen() && (createRunButton().click(mouseX, mouseY) || createCheerTile(gui).mousePrimaryClicked(mouseX, mouseY));
    }
}
