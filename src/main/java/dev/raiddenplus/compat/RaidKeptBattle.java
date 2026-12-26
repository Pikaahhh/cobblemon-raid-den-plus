package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.BattleMessagesAccessor;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.UUID;

/** Client side of RaidKnockouts. */
public final class RaidKeptBattle {
    private static @Nullable UUID keep;
    private static boolean kept;
    private static @Nullable UUID wentOn;

    private RaidKeptBattle() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RaidKnockouts.Keep.TYPE, (payload, context) -> {
            if (payload.on()) {
                keep = payload.battle();
                kept = false;
            } else if (payload.battle().equals(keep)) {
                if (kept()) letGo(payload.why());
                keep = null;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!kept()) return;
            String why = SvRaidHudClient.endsKept();
            if (why != null) letGo(why);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            if (kept()) letGo("disconnected");
            keep = null;
            kept = false;
        }));
    }

    public static boolean kept() {
        ClientBattle battle = kept ? CobblemonClient.INSTANCE.getBattle() : null;
        return battle != null && battle.getBattleId().equals(keep);
    }

    public static boolean wentOn(ClientBattle battle) {
        return battle.getBattleId().equals(wentOn);
    }

    public static @Nullable ClientBattle live() {
        return kept() ? null : CobblemonClient.INSTANCE.getBattle();
    }

    public static boolean fainted(String pnx) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        Minecraft mc = Minecraft.getInstance();
        if (battle == null || mc.player == null || SvRaidDensClient.type() == null && !MegaDuelClient.on()) return false;
        var slot = battle.getPokemonFromPNX(pnx);
        if (!slot.getFirst().getUuid().equals(mc.player.getUUID()) || slot.getSecond().getBattlePokemon() == null) return false;
        slot.getSecond().getBattlePokemon().setHpValue(0f);
        return true;
    }

    public static boolean ends() {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null || kept() || !battle.getBattleId().equals(keep) || SvRaidDensClient.type() == null && !MegaDuelClient.on())
            return false;
        kept = true;
        battle.setMustChoose(false);
        battle.setPendingActionRequests(new ArrayList<>());
        RaidDenPlus.LOGGER.debug("Battle {} kept while knocked out, {} line(s) in its log", shortened(battle), lines(battle));
        return true;
    }

    public static void starts(ClientBattle next) {
        if (!kept()) return;
        ClientBattle old = CobblemonClient.INSTANCE.getBattle();
        ((BattleMessagesAccessor) (Object) next.getMessages()).raid_den_plus$messages()
                .addAll(0, ((BattleMessagesAccessor) (Object) old.getMessages()).raid_den_plus$messages());
        RaidDenPlus.LOGGER.debug("Kept battle {} goes on as {} with its {} line(s)", shortened(old), shortened(next), lines(old));
        wentOn = next.getBattleId();
        keep = null;
        kept = false;
    }

    private static void letGo(String why) {
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        kept = false;
        keep = null;
        if (battle == null) return;
        RaidDenPlus.LOGGER.debug("Kept battle {} let go: {}", shortened(battle), why);
        CobblemonClient.INSTANCE.endBattle();
    }

    private static int lines(ClientBattle battle) {
        return ((BattleMessagesAccessor) (Object) battle.getMessages()).raid_den_plus$messages().size();
    }

    private static String shortened(ClientBattle battle) {
        return battle.getBattleId().toString().substring(0, 8);
    }
}
