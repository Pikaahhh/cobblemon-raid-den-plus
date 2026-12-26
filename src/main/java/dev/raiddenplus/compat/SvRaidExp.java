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

import java.util.ArrayList;
import java.util.List;

/** Gives the whole team EXP when a raid in our dens is won. */
public final class SvRaidExp {
    static final double STAR_STEP = 0.25;

    private SvRaidExp() {
    }

    static void init() {
        CobblemonEvents.EXPERIENCE_GAINED_EVENT_PRE.subscribe(Priority.HIGHEST, event -> {
            if (!(event.getSource() instanceof BattleExperienceSource) || event.getExperience() <= 0) return Unit.INSTANCE;
            ServerPlayer owner = event.getPokemon().getOwnerPlayer();
            if (owner == null || !owner.level().dimension().location().toString().equals(SvRaidWin.RAID_DIMENSION)
                    || StandardDens.at(owner))
                return Unit.INSTANCE;
            RaidDenPlus.LOGGER.debug("{}'s {}: {} raid battle EXP dropped (the raid win gives the whole party its share)",
                    owner.getName().getString(), event.getPokemon().getSpecies().getName(), event.getExperience());
            event.setExperience(0);
            event.cancel();
            return Unit.INSTANCE;
        });
    }

    static void won(List<ServerPlayer> players, Pokemon boss, int stars) {
        for (ServerPlayer player : players) {
            try {
                give(player, boss, stars);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't give {} their raid EXP", player.getName().getString(), e);
            }
        }
    }

    private static void give(ServerPlayer player, Pokemon boss, int stars) {
        if (player.isRemoved() || player.hasDisconnected()) return;
        double times = 1 + STAR_STEP * Math.max(0, stars - 1);
        List<String> got = new ArrayList<>();
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            int exp = (int) Math.min(Integer.MAX_VALUE, Math.round(exp(pokemon, boss) * times));
            if (exp <= 0) continue;
            int added = pokemon.addExperienceWithPlayer(player, new SidemodExperienceSource(RaidDenPlus.NAMESPACE), exp)
                    .getExperienceAdded();
            got.add(pokemon.getSpecies().getName() + " " + exp + (added < exp ? " (" + added + " under the level cap)" : "")
                    + (pokemon.isFainted() ? " (fainted)" : ""));
        }
        RaidDenPlus.LOGGER.debug("{} won a {}-star raid against {} (Lv. {}), x{}: EXP to {}", player.getName().getString(), stars,
                boss.getSpecies().getName(), boss.getLevel(), times, got);
    }

    private static int exp(Pokemon pokemon, Pokemon boss) {
        double base = boss.getForm().getBaseExperienceYield();
        double opp = boss.getLevel();
        double own = pokemon.getLevel();
        double exp = base * opp / 5.0 * Math.pow((2 * opp + 10) / (opp + own + 10), 2.5) + 1;
        if (pokemon.heldItem().is(CobblemonItemTags.LUCKY_EGG)) exp *= Cobblemon.INSTANCE.getConfig().getLuckyEggMultiplier();
        return (int) Math.round(exp * Cobblemon.INSTANCE.getConfig().getExperienceMultiplier());
    }
}
