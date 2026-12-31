package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.compat.mixin.BattleMessagesAccessor;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class RaidKeptBattle {
    private static @Nullable UUID battleToKeep, continuedBattle;
    private static boolean keptOpen;

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RaidKnockouts.KeepBattlePacket.TYPE, (payload, context) -> {
            if (payload.keeping()) {
                battleToKeep = payload.battle();
                keptOpen = false;
            } else if (payload.battle().equals(battleToKeep)) stopKeeping();
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (isKeptOpen() && SvRaidHudClient.getKeptBattleEnd() != null) stopKeeping();
        });
        LeftWorld.onLeave(RaidKeptBattle::stopKeeping);
    }

    public static boolean isKeptOpen() {
        ClientBattle battle = keptOpen ? CobblemonClient.INSTANCE.getBattle() : null;
        return battle != null && battle.getBattleId().equals(battleToKeep);
    }

    public static boolean isContinued(ClientBattle battle) {
        return battle.getBattleId().equals(continuedBattle);
    }

    public static @Nullable ClientBattle getLiveBattle() {
        if (isKeptOpen()) return null;
        return CobblemonClient.INSTANCE.getBattle();
    }

    private static boolean isInRaid() {
        return SvRaidDensClient.getDenType() != null || MegaDuelClient.isActive();
    }

    public static boolean showFainted(String pnx) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        Minecraft mc = Minecraft.getInstance();
        if (battle == null || mc.player == null || !isInRaid()) return false;
        var slot = battle.getPokemonFromPNX(pnx);
        if (!slot.getFirst().getUuid().equals(mc.player.getUUID()) || slot.getSecond().getBattlePokemon() == null) return false;
        slot.getSecond().getBattlePokemon().setHpValue(0f);
        return true;
    }

    public static boolean keepOpen() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null || isKeptOpen() || !battle.getBattleId().equals(battleToKeep) || !isInRaid()) return false;
        keptOpen = true;
        battle.setMustChoose(false);
        battle.setPendingActionRequests(new ArrayList<>());
        return true;
    }

    public static void continueIn(ClientBattle next) {
        if (!isKeptOpen()) return;
        getMessages(next).addAll(0, getMessages(CobblemonClient.INSTANCE.getBattle()));
        continuedBattle = next.getBattleId();
        battleToKeep = null;
        keptOpen = false;
    }

    private static List<FormattedCharSequence> getMessages(ClientBattle battle) {
        return ((BattleMessagesAccessor) (Object) battle.getMessages()).raid_den_plus$messages();
    }

    private static void stopKeeping() {
        boolean wasKeptOpen = isKeptOpen();
        battleToKeep = null;
        keptOpen = false;
        if (wasKeptOpen) CobblemonClient.INSTANCE.endBattle();
    }
}
