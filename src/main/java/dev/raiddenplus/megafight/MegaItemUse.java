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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

public final class MegaItemUse {
    private static boolean isOpen;
    private static Screen partyScreen;

    private MegaItemUse() {}

    static void tick(Minecraft mc) {
        if (partyScreen != null && mc.screen != partyScreen) partyScreen = null;
        if (partyScreen != null && (!MegaFightClient.isActive() || MegaFightClient.getState().out())) mc.setScreen(null);
        boolean shouldBeOpen = MegaFightClient.isActive() && (mc.screen instanceof PartySelectGUI || mc.screen instanceof InventoryScreen
                || mc.screen instanceof CreativeModeInventoryScreen);
        if (shouldBeOpen == isOpen) return;
        isOpen = shouldBeOpen;
        if (MegaFightClient.isActive()) MegaFightClient.send(MegaFightNet.ITEMS, shouldBeOpen ? 1 : 0, 0, 0);
    }

    static void openInventory(Minecraft mc) {
        if (mc.player != null) mc.setScreen(new InventoryScreen(mc.player));
    }

    public static boolean closeOnItemsKey(int key, int scanCode) {
        if (!MegaFightClient.isActive() || !MegaFightClient.itemsKey.matches(key, scanCode)) return false;
        MegaFightClient.onItemsClosed();
        return true;
    }

    public static boolean useHeldItem(Minecraft mc) {
        return mc.player != null && (useItem(mc.player.getMainHandItem()) || useItem(mc.player.getOffhandItem()));
    }

    public static boolean useItem(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !MegaFightClient.isActive() || !MegaItems.isHealingItem(stack)) return false;

        MegaFightNet.State state = MegaFightClient.getState();
        if (state.out()) return true;
        Inventory inventory = mc.player.getInventory();
        int slot = IntStream.range(0, inventory.getContainerSize()).filter(i -> inventory.getItem(i) == stack).findFirst().orElse(-1);
        ClientParty party = PartyHud.getClientParty();
        if (slot < 0 || party == null) return true;
        if (state.waits().item() > 0) {
            MegaFightClient.playUiSound(MegaFightSounds.MOVE_DENIED, 1f);
            mc.player.displayClientMessage(Component.translatable("raid_den_plus.megafight.items.wait",
                    (int) Math.ceil(state.waits().item())), true);
            return true;
        }

        List<PartySelectPokemonDTO> entries = new ArrayList<>();
        List<Integer> partySlots = new ArrayList<>();
        for (int i = 0; i < state.party().size(); i++) {
            MegaFightNet.Member member = state.party().get(i);
            Pokemon pokemon = party.get(i);
            if (pokemon == null || member.maxHp() <= 0) continue;
            PartySelectPokemonDTO entry = new PartySelectPokemonDTO(pokemon, canUseOn(state, member, stack));
            entry.setCurrentHealth(member.fainted() ? 0 : member.hp());
            entry.setMaxHealth(member.maxHp());
            entries.add(entry);
            partySlots.add(i);
        }

        partyScreen = new PartySelectGUI(new PartySelectConfiguration(Component.translatable("cobblemon.ui.party"), entries,
                gui -> closeScreen(),
                gui -> closeScreen(), (gui, entry) -> {
                    int index = entries.indexOf(entry);
                    if (index >= 0) MegaFightClient.send(MegaFightNet.USE_ITEM, slot, partySlots.get(index), 0);
                    return closeScreen();
                }));
        mc.setScreen(partyScreen);
        return true;
    }

    private static Unit closeScreen() {
        Minecraft.getInstance().setScreen(null);
        return Unit.INSTANCE;
    }

    private static boolean canUseOn(MegaFightNet.State state, MegaFightNet.Member member, ItemStack stack) {
        return !member.above() && MegaItems.isRevive(stack) == member.fainted()
                && (member.fainted() || member.hp() < member.maxHp() || member.current() && state.partner().status() != 0);
    }
}
