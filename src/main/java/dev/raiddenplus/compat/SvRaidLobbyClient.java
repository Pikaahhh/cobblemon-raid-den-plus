package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.storage.StorePosition;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.gui.pc.PCGUIConfiguration;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.client.storage.ClientParty;
import com.cobblemon.mod.common.net.messages.server.storage.pc.UnlinkPlayerFromPCPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.Packets;
import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.screen.RaidInviteScreen;
import dev.raiddenplus.screen.RaidLobbyScreen;
import kotlin.Unit;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Client half of the Tera Raid lobby. */
public final class SvRaidLobbyClient {
    private static @Nullable SvRaidLobby.State state;
    private static int idle;
    private static final long DOUBLE_CLICK_MS = 400;
    private static @Nullable UUID lastClicked;
    private static long lastClickAt;

    public static void register() {
        Packets.onClient(SvRaidLobby.State.TYPE, SvRaidLobbyClient::received);
        Packets.onClient(SvRaidLobby.OpenPc.TYPE, SvRaidLobbyClient::openPc);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> state = null);
        SvRaidCheerClient.register();
    }

    public static @Nullable SvRaidLobby.State state() {
        return state;
    }

    public static void act(int action) {
        SvRaidLobby.State s = state;
        if (s == null || !PacketsClient.canSend(SvRaidLobby.Act.TYPE)) return;
        PacketDistributor.sendToServer(new SvRaidLobby.Act(s.lobby(), action));
    }

    public static void cancel() {
        act(SvRaidLobby.CANCEL);
        state = null;
        Minecraft mc = Minecraft.getInstance();
        if (onScreen(mc)) mc.setScreen(null);
    }

    private static boolean onScreen(Minecraft mc) {
        return mc.screen instanceof RaidLobbyScreen || mc.screen instanceof RaidInviteScreen;
    }

    private static void received(SvRaidLobby.State payload) {
        Minecraft mc = Minecraft.getInstance();
        if (payload.phase() == SvRaidLobby.CLOSED) {
            if (state != null && state.lobby().equals(payload.lobby())) {
                state = null;
                if (onScreen(mc)) mc.setScreen(null);
            }
            if (!payload.reason().isEmpty() && mc.player != null)
                mc.player.displayClientMessage(Component.translatable(payload.reason()), true);
            RaidDenPlus.LOGGER.debug("Raid lobby closed{}", payload.reason().isEmpty() ? "" : " (" + payload.reason() + ")");
            return;
        }
        boolean fresh = state == null || !state.lobby().equals(payload.lobby());
        state = payload;
        if (fresh) {
            RaidDenPlus.LOGGER.debug("Joined raid lobby {} ({} people and helpers, host: {})", payload.lobby(), payload.seats().size(),
                    payload.host());
            if (!(mc.screen instanceof RaidLobbyScreen)) mc.setScreen(new RaidLobbyScreen());
        }
    }

    private static void tick(Minecraft mc) {
        if (state == null || mc.player == null || mc.screen != null) {
            idle = 0;
            return;
        }
        if (++idle < 2) return;
        idle = 0;
        mc.setScreen(new RaidLobbyScreen());
    }

    private static void openPc(SvRaidLobby.OpenPc payload) {
        Minecraft mc = Minecraft.getInstance();
        ClientPC pc = CobblemonClient.INSTANCE.getStorage().getPcStores().get(payload.store());
        if (pc == null || pc.getBoxes().isEmpty()) {
            RaidDenPlus.LOGGER.warn("Can't open the raid lobby's PC: this client has no PC {}", payload.store());
            new UnlinkPlayerFromPCPacket().sendToServer();
            return;
        }
        ClientParty party = CobblemonClient.INSTANCE.getStorage().getParty();
        PCGUIConfiguration config = new PCGUIConfiguration(gui -> {
            gui.closeNormally(true);
            return Unit.INSTANCE;
        }, (gui, position, pokemon) -> {
            clicked(payload.lobby(), gui, position, pokemon);
            return Unit.INSTANCE;
        }, true, pokemon -> true);
        int box = Mth.clamp(CobblemonClient.INSTANCE.getLastPcBoxViewed(), 0, pc.getBoxes().size() - 1);
        PCGUI gui = new PCGUI(pc, party, config, box, new HashSet<>(), true);
        lastClicked = null;
        mc.setScreen(gui);
        if (payload.pick() == null) return;
        Pokemon pick = inParty(party.getSlots(), payload.pick());
        if (pick != null) {
            gui.setPreviewPokemon(pick, true);
        } else if ((pick = pc.findByUUID(payload.pick())) != null) {
            gui.setPreviewPokemon(pick, false);
        }
    }

    private static @Nullable Pokemon inParty(List<Pokemon> slots, UUID id) {
        for (Pokemon pokemon : slots) {
            if (pokemon != null && pokemon.getUuid().equals(id)) return pokemon;
        }
        return null;
    }

    private static void clicked(UUID lobby, PCGUI gui, StorePosition position, @Nullable Pokemon pokemon) {
        if (pokemon == null) return;
        long now = Util.getMillis();
        boolean twice = pokemon.getUuid().equals(lastClicked) && now - lastClickAt <= DOUBLE_CLICK_MS;
        lastClicked = pokemon.getUuid();
        lastClickAt = now;
        if (!twice) {
            gui.playSound(CobblemonSounds.PC_CLICK);
            return;
        }
        lastClicked = null;
        if (pokemon.getTetheringId() != null) return;
        if (PacketsClient.canSend(SvRaidLobby.Pick.TYPE)) PacketDistributor.sendToServer(new SvRaidLobby.Pick(lobby, pokemon.getUuid()));
        RaidDenPlus.LOGGER.debug("Picked {} in the raid lobby's PC", pokemon.getSpecies().getName());
        gui.closeNormally(true);
    }
}
