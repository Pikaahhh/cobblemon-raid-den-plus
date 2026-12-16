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

/**
 * Client half of the Tera Raid lobby (SvRaidLobby). Holds the lobby the server last sent and keeps its screen
 * (screen.RaidLobbyScreen) up while there is one: it opens when a lobby is first sent (the crystal clicked, or HERE clicked in an
 * invite), comes back whenever nothing else is on screen (after Change Pokémon's PC closes, or a screen opened over it), and closes,
 * along with the Invite screen (screen.RaidInviteScreen), when the server closes the lobby (started, cancelled, the crystal gone; the
 * reason goes on the action bar).
 *
 * <p>Change Pokémon is Cobblemon's own PC screen with its party panel, opened view only on the server's OpenPc (openPc). It uses
 * Cobblemon's select override (PCGUIConfiguration), so a click on a slot never picks a Pokémon up; hovering still shows it in the
 * preview, and a double-click picks it for the raid and closes the PC. Any other PC opens the usual way.
 */
public final class SvRaidLobbyClient {
    private static @Nullable SvRaidLobby.State state;
    private static int idle;
    /** How close two clicks on the same Pokémon must be to count as a double-click. */
    private static final long DOUBLE_CLICK_MS = 400;
    private static @Nullable UUID lastClicked;
    private static long lastClickAt;

    public static void register() {
        Packets.onClient(SvRaidLobby.State.TYPE, payload -> received(payload));
        Packets.onClient(SvRaidLobby.OpenPc.TYPE, payload -> openPc(payload));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> SvRaidLobbyClient.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> state = null);
        SvRaidCheerClient.register();
    }

    /** The lobby on show, or null. */
    public static @Nullable SvRaidLobby.State state() {
        return state;
    }

    /** An option picked on the lobby's screen. */
    public static void act(int action) {
        SvRaidLobby.State s = state;
        if (s == null || !PacketsClient.canSend(SvRaidLobby.Act.TYPE)) return;
        PacketDistributor.sendToServer(new SvRaidLobby.Act(s.lobby(), action));
    }

    /** Cancel (or Back, Escape): the server closes it for everyone (host) or lets this player go; the screen goes at once. */
    public static void cancel() {
        act(SvRaidLobby.CANCEL);
        state = null;
        Minecraft mc = Minecraft.getInstance();
        if (onScreen(mc)) mc.setScreen(null);
    }

    /** Whether the lobby's screen or its Invite screen is up. */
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
            if (!payload.reason().isEmpty() && mc.player != null) mc.player.displayClientMessage(Component.translatable(payload.reason()), true);
            RaidDenPlus.LOGGER.debug("Raid lobby closed{}", payload.reason().isEmpty() ? "" : " (" + payload.reason() + ")");
            return;
        }
        boolean fresh = state == null || !state.lobby().equals(payload.lobby());
        state = payload;
        if (fresh) {
            RaidDenPlus.LOGGER.debug("Joined raid lobby {} ({} people and helpers, host: {})", payload.lobby(), payload.seats().size(), payload.host());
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

    /** Opens Cobblemon's PC screen view only, with the current pick in the preview until another is hovered. */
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
        if (pick != null) gui.setPreviewPokemon(pick, true);
        else if ((pick = pc.findByUUID(payload.pick())) != null) gui.setPreviewPokemon(pick, false);
    }

    private static @Nullable Pokemon inParty(List<Pokemon> slots, UUID id) {
        for (Pokemon pokemon : slots) if (pokemon != null && pokemon.getUuid().equals(id)) return pokemon;
        return null;
    }

    /** A click on a slot of the lobby's PC: a second click on the same Pokémon soon after picks it. */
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
        // a fainted Pokémon is fine (raiders are healed for the raid); one out in a pasture can't come
        if (pokemon.getTetheringId() != null) return;
        if (PacketsClient.canSend(SvRaidLobby.Pick.TYPE)) PacketDistributor.sendToServer(new SvRaidLobby.Pick(lobby, pokemon.getUuid()));
        RaidDenPlus.LOGGER.debug("Picked {} in the raid lobby's PC", pokemon.getSpecies().getName());
        gui.closeNormally(true);
    }
}
