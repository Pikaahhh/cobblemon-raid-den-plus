package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.gui.pc.PCGUIConfiguration;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.client.storage.ClientParty;
import com.cobblemon.mod.common.net.messages.server.storage.pc.UnlinkPlayerFromPCPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.LeftWorld;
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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.UUID;

public final class SvRaidLobbyClient {
    private static final long NOTE_MS = 5000;
    private static final long DOUBLE_CLICK_MS = 400;
    private static @Nullable SvRaidLobby.State state;
    private static int ticksWithoutScreen;
    private static int levelCap;
    private static @Nullable Component note;
    private static long noteEndsAt;
    private static long lastClickAt;
    private static @Nullable UUID lastClickedId;
    private static @Nullable PCGUIConfiguration pickerConfig;

    public static void register() {
        Packets.setClientHandler(SvRaidLobby.State.TYPE, SvRaidLobbyClient::onState);
        Packets.setClientHandler(SvRaidLobby.NotePacket.TYPE, payload -> showNote(payload.message()));
        Packets.setClientHandler(SvRaidLobby.OpenPc.TYPE, SvRaidLobbyClient::openPc);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        LeftWorld.onLeave(() -> state = null);
        SvRaidCheerClient.register();
    }

    public static @Nullable SvRaidLobby.State getState() { return state; }

    private static void showNote(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (state == null) {
            if (mc.player != null) mc.player.displayClientMessage(message, true);
            return;
        }
        note = message;
        noteEndsAt = 0;
        if (mc.screen instanceof RaidInviteScreen && state.phase() == SvRaidLobby.PHASE_CHOOSING) mc.setScreen(new RaidLobbyScreen());
    }

    public static @Nullable Component getNote() {
        long now = Util.getMillis();
        if (note != null && noteEndsAt == 0) noteEndsAt = now + NOTE_MS;
        if (note != null && now < noteEndsAt) return note;
        note = null;
        if (state == null || state.blockingCap() == 0) return null;
        return Component.translatable("raid_den_plus.level_cap.all", state.blockingCap());
    }

    public static void sendAction(int action) {
        if (state != null && PacketsClient.canSend(SvRaidLobby.LobbyActionPacket.TYPE)) {
            PacketDistributor.sendToServer(new SvRaidLobby.LobbyActionPacket(state.lobbyId(), action));
        }
    }

    public static void cancelLobby() {
        sendAction(SvRaidLobby.ACTION_CANCEL);
        close(Minecraft.getInstance());
    }

    private static void close(Minecraft mc) {
        state = null;
        if (mc.screen instanceof RaidLobbyScreen || mc.screen instanceof RaidInviteScreen) mc.setScreen(null);
    }

    private static void onState(SvRaidLobby.State payload) {
        Minecraft mc = Minecraft.getInstance();
        boolean isSameLobby = state != null && state.lobbyId().equals(payload.lobbyId());
        if (payload.phase() == SvRaidLobby.PHASE_CLOSED) {
            if (isSameLobby) close(mc);
            if (!payload.reason().isEmpty() && mc.player != null) {
                mc.player.displayClientMessage(Component.translatable(payload.reason()), true);
            }
            return;
        }
        state = payload;
        if (isSameLobby) return;
        note = null;
        if (!(mc.screen instanceof RaidLobbyScreen)) mc.setScreen(new RaidLobbyScreen());
    }

    private static void tick(Minecraft mc) {
        if (state == null || mc.player == null || mc.screen != null) ticksWithoutScreen = 0;
        else ticksWithoutScreen++;
        if (ticksWithoutScreen < 2) return;
        ticksWithoutScreen = 0;
        mc.setScreen(new RaidLobbyScreen());
    }

    private static void openPc(SvRaidLobby.OpenPc payload) {
        ClientPC pc = CobblemonClient.INSTANCE.getStorage().getPcStores().get(payload.pcId());
        if (pc == null || pc.getBoxes().isEmpty()) {
            RaidDenPlus.LOGGER.warn("Can't open the raid lobby's PC: this client has no PC {}", payload.pcId());
            new UnlinkPlayerFromPCPacket().sendToServer();
            return;
        }

        pickerConfig = new PCGUIConfiguration(gui -> {
            gui.closeNormally(true);
            return Unit.INSTANCE;
        }, (gui, position, pokemon) -> {
            onPokemonClicked(payload.lobbyId(), gui, pokemon);
            return Unit.INSTANCE;
        }, true, pokemon -> true);

        levelCap = payload.levelCap();
        lastClickedId = null;
        ClientParty party = CobblemonClient.INSTANCE.getStorage().getParty();
        int box = Mth.clamp(CobblemonClient.INSTANCE.getLastPcBoxViewed(), 0, pc.getBoxes().size() - 1);
        PCGUI gui = new PCGUI(pc, party, pickerConfig, box, new HashSet<>(), true);
        Minecraft.getInstance().setScreen(gui);
        if (payload.pickedId() == null) return;
        Pokemon inParty = party.findByUUID(payload.pickedId());
        Pokemon picked = inParty == null ? pc.findByUUID(payload.pickedId()) : inParty;
        if (picked != null) gui.setPreviewPokemon(picked, inParty != null);
    }

    public static boolean isAboveCap(PCGUI gui, @Nullable Pokemon pokemon) {
        return pokemon != null && gui.getConfiguration() == pickerConfig && LevelCap.isAboveCap(levelCap, pokemon.getLevel());
    }

    private static void onPokemonClicked(UUID lobbyId, PCGUI gui, @Nullable Pokemon pokemon) {
        if (pokemon == null) return;
        long now = Util.getMillis();
        boolean isDoubleClick = pokemon.getUuid().equals(lastClickedId) && now - lastClickAt <= DOUBLE_CLICK_MS;
        lastClickedId = isDoubleClick ? null : pokemon.getUuid();
        lastClickAt = now;
        if (!isDoubleClick) gui.playSound(CobblemonSounds.PC_CLICK);
        if (!isDoubleClick || pokemon.getTetheringId() != null) return;
        if (PacketsClient.canSend(SvRaidLobby.Pick.TYPE)) PacketDistributor.sendToServer(new SvRaidLobby.Pick(lobbyId, pokemon.getUuid()));
        gui.closeNormally(true);
    }
}
