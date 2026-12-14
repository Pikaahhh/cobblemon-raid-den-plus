package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

/**
 * The client side of a shared raid battle (RaidTurns): tracks what this player's locked battle menu is waiting for, so
 * RaidWaitHintMixin can show a waiting line under Cobblemon's battle hint while the battle isn't asking this player to choose.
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
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> waiting = RaidTurns.Wait.NONE);
    }

    public static @Nullable MutableComponent waitHint() {
        if (waiting != RaidTurns.Wait.PICKS) return null;
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null || battle.getMustChoose() || battle.getSpectating()) return null;
        return Component.translatable(WAITING);
    }
}
