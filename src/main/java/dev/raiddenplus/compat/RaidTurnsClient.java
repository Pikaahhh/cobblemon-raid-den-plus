package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.battle.SingleActionRequest;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public final class RaidTurnsClient {
    private static int waitState;

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RaidTurns.Wait.TYPE, (payload, context) -> waitState = payload.state());
        ClientPlayNetworking.registerGlobalReceiver(RaidTurns.MenuCheck.TYPE, (payload, context) -> ClientPlayNetworking
                .send(new RaidTurns.MenuAnswer(payload.battle(), isMenuLost(payload.battle()), "")));
        LeftWorld.onLeave(() -> waitState = RaidTurns.Wait.NONE);
    }

    private static boolean isMenuLost(UUID battleId) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        return battle == null || !battle.getBattleId().equals(battleId) || !battle.getMustChoose()
                || battle.getFirstUnansweredRequest() == null;
    }

    public static SingleActionRequest getCurrentRequest(SingleActionRequest request) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null || request == null || SvRaidDensClient.getDenType() == null && !MegaDuelClient.isActive()) return request;
        List<SingleActionRequest> pending = battle.getPendingActionRequests();
        if (pending.contains(request)) return request;
        return pending.stream().filter(other -> other.getResponse() == null && other.getActivePokemon() == request.getActivePokemon())
                .findFirst().orElse(request);
    }

    public static @Nullable MutableComponent getWaitHint() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (waitState != RaidTurns.Wait.PICKS || battle == null || battle.getMustChoose() || battle.getSpectating()) return null;
        return Component.translatable("raid_den_plus.raid.waiting_picks");
    }
}
