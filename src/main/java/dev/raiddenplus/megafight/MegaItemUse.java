package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.callback.PartySelectPokemonDTO;
import com.cobblemon.mod.common.client.gui.interact.partyselect.PartySelectConfiguration;
import com.cobblemon.mod.common.client.gui.interact.partyselect.PartySelectGUI;
import com.cobblemon.mod.common.client.storage.ClientParty;
import com.cobblemon.mod.common.pokemon.Pokemon;
import kotlin.Unit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Healing items in a Mega fight, used as anywhere else. */
public final class MegaItemUse {
    private static boolean open;
    private static Screen page;

    private MegaItemUse() {
    }

    static void tick(Minecraft mc) {
        if (page != null && mc.screen != page) page = null;
        if (page != null && (!MegaFightClient.active() || MegaFightClient.state().out())) mc.setScreen(null);
        boolean now = MegaFightClient.active() && (mc.screen instanceof PartySelectGUI || mc.screen instanceof InventoryScreen
                || mc.screen instanceof CreativeModeInventoryScreen);
        if (now == open) return;
        open = now;
        if (MegaFightClient.active()) MegaFightClient.send(MegaFightNet.ITEMS, now ? 1 : 0, 0, 0);
    }

    static void inventory(Minecraft mc) {
        if (mc.player != null) mc.setScreen(new InventoryScreen(mc.player));
    }

    public static boolean shuts(int key, int scan) {
        if (!MegaFightClient.active() || !MegaFightClient.items.matches(key, scan)) return false;
        MegaFightClient.itemsClosed();
        return true;
    }

    public static boolean hand(Minecraft mc) {
        if (mc.player == null || !MegaFightClient.active()) return false;
        for (InteractionHand hand : InteractionHand.values()) {
            if (use(mc.player.getItemInHand(hand))) return true;
        }
        return false;
    }

    public static boolean use(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !MegaFightClient.active() || !MegaItems.heals(stack)) return false;
        MegaFightNet.State state = MegaFightClient.state();
        if (state.out()) return true;
        int slot = slot(mc.player.getInventory(), stack);
        ClientParty party = MegaFightHud.clientParty();
        if (slot < 0 || party == null) return true;
        if (state.itemWait() > 0) {
            MegaFightClient.ui(MegaFightSounds.MOVE_DENIED, 1f);
            mc.player.displayClientMessage(Component.translatable("raid_den_plus.megafight.items.wait", (int) Math.ceil(state.itemWait())),
                    true);
            return true;
        }
        List<PartySelectPokemonDTO> shown = new ArrayList<>();
        List<Integer> members = new ArrayList<>();
        for (int i = 0; i < state.party().size(); i++) {
            MegaFightNet.Member m = state.party().get(i);
            Pokemon pokemon = party.get(i);
            if (pokemon == null || m.maxHp() <= 0) continue;
            PartySelectPokemonDTO one = new PartySelectPokemonDTO(pokemon, fits(state, m, stack));
            one.setCurrentHealth(m.fainted() ? 0 : m.hp());
            one.setMaxHealth(m.maxHp());
            shown.add(one);
            members.add(i);
        }
        page = new PartySelectGUI(new PartySelectConfiguration(Component.translatable("cobblemon.ui.party"), shown, gui -> shut(),
                gui -> shut(), (gui, one) -> {
                    int at = shown.indexOf(one);
                    if (at >= 0) MegaFightClient.send(MegaFightNet.USE_ITEM, slot, members.get(at), 0);
                    return shut();
                }));
        mc.setScreen(page);
        return true;
    }

    private static Unit shut() {
        Minecraft.getInstance().setScreen(null);
        return Unit.INSTANCE;
    }

    private static int slot(Inventory inventory, ItemStack stack) {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i) == stack) return i;
        }
        return -1;
    }

    private static boolean fits(MegaFightNet.State state, MegaFightNet.Member m, ItemStack stack) {
        return !m.above() && MegaItems.revives(stack) == m.fainted()
                && (m.fainted() || m.hp() < m.maxHp() || m.current() && state.status() != 0);
    }
}
