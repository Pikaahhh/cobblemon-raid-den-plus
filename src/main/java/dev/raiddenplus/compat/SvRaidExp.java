package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.pokemon.experience.BattleExperienceSource;
import com.cobblemon.mod.common.api.pokemon.experience.SidemodExperienceSource;
import com.cobblemon.mod.common.api.tags.CobblemonItemTags;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class SvRaidExp {
    static void register() {
        CobblemonEvents.EXPERIENCE_GAINED_EVENT_PRE.subscribe(Priority.HIGHEST, event -> {
            if (!(event.getSource() instanceof BattleExperienceSource) || event.getExperience() <= 0) return Unit.INSTANCE;
            ServerPlayer owner = event.getPokemon().getOwnerPlayer();
            if (owner != null && owner.level().dimension().location().toString().equals(SvRaidWin.RAID_DIMENSION)
                    && !StandardDens.isInStandardDen(owner)) {
                event.setExperience(0);
                event.cancel();
            }
            return Unit.INSTANCE;
        });
    }

    static void giveToWinners(List<ServerPlayer> players, Pokemon boss, int stars) {
        for (ServerPlayer player : players) {
            try {
                giveExp(player, boss, stars);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't give {} their raid EXP", player.getName().getString(), e);
            }
        }
    }

    private static void giveExp(ServerPlayer player, Pokemon boss, int stars) {
        if (player.isRemoved() || player.hasDisconnected()) return;
        double multiplier = 1 + 0.25 * Math.max(0, stars - 1);
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            int exp = (int) Math.min(Integer.MAX_VALUE, Math.round(calculateExp(pokemon, boss) * multiplier));
            if (exp > 0) pokemon.addExperienceWithPlayer(player, new SidemodExperienceSource(RaidDenPlus.NAMESPACE), exp);
        }
    }

    private static int calculateExp(Pokemon pokemon, Pokemon boss) {
        double baseExp = boss.getForm().getBaseExperienceYield();
        double bossLevel = boss.getLevel();
        double ownLevel = pokemon.getLevel();
        double exp = baseExp * bossLevel / 5.0 * Math.pow((2 * bossLevel + 10) / (bossLevel + ownLevel + 10), 2.5) + 1;
        if (pokemon.heldItem().is(CobblemonItemTags.LUCKY_EGG)) exp *= Cobblemon.INSTANCE.getConfig().getLuckyEggMultiplier();
        return (int) Math.round(exp * Cobblemon.INSTANCE.getConfig().getExperienceMultiplier());
    }
}
