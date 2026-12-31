package dev.raiddenplus.compat;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.context.CommandContext;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.maps.DenKind;
import dev.raiddenplus.solo.SoloEntities;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class WinRewards {
    private WinRewards() {}

    static void giveExp(ServerPlayer player, SvRaidWin.Win win) {
        if (win.expGiven) return;
        win.expGiven = true;
        SvRaidExp.giveToWinners(List.of(player), win.boss.getPokemon(), win.stars);
    }

    static void showRewards(ServerPlayer player, SvRaidWin.Win win) {
        SvRaidWin.recallQuietly(player, win);
        List<RewardItem> items = giveRewards(player, win);
        win.rewardsShownAt = SvRaidWin.tick;
        boolean caught = win.stage == SvRaidWin.Stage.CAUGHT || win.pokemonGiven;
        Pokemon shownPokemon;
        if (caught && win.reward != null) shownPokemon = win.reward;
        else shownPokemon = win.boss.getPokemon();
        win.stage = SvRaidWin.Stage.REWARDS;
        SoloEntities.remove(win.player, SvRaidWin.COPY_KEY);
        BattleHold.unlock(player);
        Component name;
        if (win.outside == null || caught) name = win.name;
        else name = win.outside.getBossName();
        String tera = win.outside == null ? win.tera : win.outside.getTypeCard();
        ServerPlayNetworking.send(player, new SvRaidWin.Rewards(name, win.stars, tera, items, false, caught,
                shownPokemon.getSpecies().getResourceIdentifier().toString(), List.copyOf(shownPokemon.getAspects())));
    }

    static List<RewardItem> giveRewards(ServerPlayer player, SvRaidWin.Win win) {
        SvRaidRewards.EarnedRewards loot = SvRaidRewards.EarnedRewards.NOTHING;
        if (!win.rewardsGiven) {
            Pokemon shownPokemon;
            if (win.outside != null && win.reward != null) shownPokemon = win.reward;
            else shownPokemon = win.boss.getPokemon();
            loot = SvRaidRewards.roll(player, win.raidBoss, win.stars, win.type, shownPokemon, win.isHost, win.isMax, win.outside != null);
            if (win.outside != null) loot = SvRaidRewards.putFirst(player, win.outside.getStone(), loot);
        }
        win.rewardsGiven = true;
        SvRaidRewards.give(player, win.stoneInHand ? loot.withoutFirst() : loot, win.outside != null);
        return loot.items();
    }

    static @Nullable Pokemon buildReward(@Nullable RaidBoss raidBoss, ServerPlayer player) {
        if (raidBoss == null) return null;
        try {
            return raidBoss.getRewardPokemon(player);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Raid Dens couldn't create {}'s reward Pokémon", player.getName().getString(), e);
            return null;
        }
    }

    static int getStars(@Nullable RaidBoss raidBoss) {
        if (raidBoss == null) return 1;
        return raidBoss.getTier().ordinal() + 1;
    }

    static String getTera(Pokemon pokemon) {
        try {
            return pokemon.getTeraType().showdownId();
        } catch (RuntimeException e) {
            return "normal";
        }
    }

    static int testShinyRolls(CommandContext<CommandSourceStack> context, int rolls) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) return 0;

        Set<RaidTier> testedTiers = new HashSet<>();
        for (ResourceLocation id : List.copyOf(CustomRaidRegistries.RAID_REGISTRY.getAll())) {
            RaidTier tier = SvRaidTiers.getTier(id);
            if (tier == null || !testedTiers.add(tier)) continue;
            CustomRaidRegistries.RAID_REGISTRY.requestRaidBoss(id).thenAccept(found -> context.getSource().getServer().execute(() -> {
                RaidBoss boss = found.orElse(null);
                int shinyCount = 0;
                for (int i = 0; boss != null && i < rolls; i++) {
                    Pokemon reward = buildReward(boss, player);
                    if (reward != null && reward.getShiny()) shinyCount++;
                }
                player.sendSystemMessage(Component.literal("Shiny rolls: " + tier + " " + id + ", set to 1 in "
                        + (boss == null ? "no boss" : boss.getShinyRate()) + ": " + shinyCount + " shiny of " + rolls));
            }));
        }
        return testedTiers.size();
    }

    static int previewRewards(CommandContext<CommandSourceStack> context, int stars, String type) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) return 0;
        DenKind kind = type.equalsIgnoreCase(MaxRaids.STELLAR) ? DenKind.MAX : DenKind.TERA;
        SvRaidRewards.EarnedRewards loot = SvRaidRewards.roll(player, kind, stars, type, null, true);
        ServerPlayNetworking.send(player, new SvRaidWin.Rewards(Component.translatable("cobblemon.species.magnezone.name"), stars, type,
                loot.items(), true, false, "cobblemon:magnezone", List.of()));
        return 1;
    }
}
