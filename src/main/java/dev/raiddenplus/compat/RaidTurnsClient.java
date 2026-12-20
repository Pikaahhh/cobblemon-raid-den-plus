package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.client.gui.battle.subscreen.BattleActionSelection;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Client side of a shared raid battle (RaidTurns). Tracks what this player's locked battle menu is waiting for, so
 * RaidWaitHintMixin can show a waiting line. It also answers the server when asked whether the move menu is still there,
 * and keeps picks matched to the battle's current request (mixin.RaidPickMenuMixin).
 */
public final class RaidTurnsClient {
    static final String WAITING = "raid_den_plus.raid.waiting_picks";
    private static volatile int waiting;

    private RaidTurnsClient() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RaidTurns.Wait.TYPE, (payload, context) -> {
            waiting = payload.state();
            RaidDenPlus.LOGGER.debug("Raid battle menu: {}", payload.state() == RaidTurns.Wait.PICKS ? "waiting for the others" : "not waiting");
        });
        ClientPlayNetworking.registerGlobalReceiver(RaidTurns.MenuAsk.TYPE, (payload, context) -> {
            String lost = lost(payload.battle());
            RaidDenPlus.LOGGER.debug("Raid battle menu check: {}", lost.isEmpty() ? "it's here (" + menu() + ")" : "lost, " + lost);
            ClientPlayNetworking.send(new RaidTurns.MenuTold(payload.battle(), !lost.isEmpty(), lost.isEmpty() ? menu() : lost));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> waiting = RaidTurns.Wait.NONE);
    }

    /** Why this player can't pick in this battle, or "" when their menu is open or only hidden. */
    private static String lost(UUID id) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null) return "no battle on this client";
        if (!battle.getBattleId().equals(id)) return "this client is in battle " + shortened(battle.getBattleId());
        if (!battle.getMustChoose()) return "the battle isn't asking here";
        return battle.getFirstUnansweredRequest() == null ? "no request to answer here" : "";
    }

    private static String menu() {
        if (!(Minecraft.getInstance().screen instanceof BattleGUI gui)) return "the battle screen is closed";
        BattleActionSelection open = gui.getCurrentActionSelection();
        return open == null ? "no menu drawn yet" : open.getClass().getSimpleName();
    }

    /**
     * The request a pick should answer. If the given one is out of date, the battle's current request for the same Pokémon
     * is used.
     */
    public static SingleActionRequest current(SingleActionRequest request) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null || request == null || SvRaidDensClient.type() == null) return request;
        SingleActionRequest now = current(battle.getPendingActionRequests(), request);
        if (now != request) RaidDenPlus.LOGGER.debug("Raid pick came from an outdated menu, moved to the current request");
        return now;
    }

    static SingleActionRequest current(List<SingleActionRequest> pending, SingleActionRequest request) {
        for (SingleActionRequest each : pending) if (each == request) return request;
        for (SingleActionRequest each : pending) {
            if (each.getResponse() == null && each.getActivePokemon() == request.getActivePokemon()) return each;
        }
        return request;
    }

    /** Logs a pick (mixin.RaidPickSentMixin). Cobblemon sends the turn once every request has its answer. */
    public static void picked(ClientBattle battle) {
        if (SvRaidDensClient.type() == null) return;
        int open = 0;
        for (SingleActionRequest each : battle.getPendingActionRequests()) if (each.getResponse() == null) open++;
        RaidDenPlus.LOGGER.debug("Raid pick in battle {}: {}, {}", shortened(battle.getBattleId()),
                battle.getPendingActionRequests().stream().map(each -> RaidTurns.said(each.getResponse())).toList(),
                open == 0 ? "sent" : "NOT sent, " + open + " request(s) still to answer");
    }

    private static String shortened(UUID id) {
        return id.toString().substring(0, 8);
    }

    public static @Nullable MutableComponent waitHint() {
        if (waiting != RaidTurns.Wait.PICKS) return null;
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null || battle.getMustChoose() || battle.getSpectating()) return null;
        return Component.translatable(WAITING);
    }
}
