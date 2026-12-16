package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.drop.DropEntry;
import com.cobblemon.mod.common.api.drop.ItemDropEntry;
import com.cobblemon.mod.common.api.pokemon.stats.Stat;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.necro.raid.dens.common.components.ModComponents;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.items.ModItems;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.TreeMap;

/**
 * Rewards for a won raid in our dens, replacing Raid Dens' raid pouch: Scarlet/Violet's for a Tera raid, Sword/Shield's for a Max
 * raid. They are rolled by star from data/raid_den_plus/sv_raid/rewards.json (SvRaidRewardTable), which is read at server start and
 * on /reload. A boss whose file names a Raid Dens loot_table (our 7 star legendaries' raid_den_plus:raid/legendary/tera and max, or
 * any pack's) gives that table's items instead, rolled as Raid Dens rolls a raid pouch (fromTable). SvRaidWin rolls once for each
 * player. Items go into the inventory, and whatever doesn't fit is dropped at the player's feet. Dev builds add commands to preview
 * a roll and to average many rolls.
 */
public final class SvRaidRewards {
    private static volatile @Nullable SvRaidRewardTable table, maxTable;

    /** One player's rewards, as the item rows of the reward card, in order. */
    record Got(List<RewardItem> items) {
        static final Got NOTHING = new Got(List.of());

        @Override
        public String toString() {
            List<String> rows = new ArrayList<>();
            for (RewardItem row : items) rows.add(BuiltInRegistries.ITEM.getKey(row.stack.getItem()) + " x" + row.count);
            return rows.toString();
        }
    }

    private SvRaidRewards() {
    }

    /** Called from SvRaidWin.register. */
    static void init() {
        // before the worlds load, and again after each /reload
        NeoForge.EVENT_BUS.addListener(ServerAboutToStartEvent.class, event -> load(event.getServer().getResourceManager()));
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            if (event.getPlayer() == null) load(event.getPlayerList().getServer().getResourceManager());
        });
        DevCommands.register(dev -> dev.then(Commands.literal("svraid")
                        .then(Commands.literal("rewards").then(Commands.argument("stars", IntegerArgumentType.integer(1, 7))
                                .executes(ctx -> SvRaidWin.preview(ctx, IntegerArgumentType.getInteger(ctx, "stars"), "electric"))
                                .then(Commands.literal("max").executes(ctx -> SvRaidWin.preview(ctx, IntegerArgumentType.getInteger(ctx, "stars"), MaxRaids.STELLAR)))))
                        .then(table("rewardtable", false))
                        .then(table("maxrewardtable", true))));
    }

    /** rewardtable <stars> [rolls]: the averages of many rolls, in the log. */
    private static LiteralArgumentBuilder<CommandSourceStack> table(String name, boolean max) {
        return Commands.literal(name).then(Commands.argument("stars", IntegerArgumentType.integer(1, 7))
                .executes(ctx -> averages(ctx, 10_000, max))
                .then(Commands.argument("rolls", IntegerArgumentType.integer(1, 1_000_000))
                        .executes(ctx -> averages(ctx, IntegerArgumentType.getInteger(ctx, "rolls"), max))));
    }

    private static void load(ResourceManager resources) {
        Optional<Resource> resource = resources.getResource(RaidDenPlus.id("sv_raid/rewards.json"));
        if (resource.isEmpty()) {
            RaidDenPlus.LOGGER.error("sv_raid/rewards.json is missing");
            return;
        }
        try (Reader reader = resource.get().openAsReader()) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            SvRaidRewardTable tera = SvRaidRewardTable.of(json), max = SvRaidRewardTable.max(json);
            table = tera;
            maxTable = max;
            RaidDenPlus.LOGGER.debug("Loaded the raid reward tables");
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read sv_raid/rewards.json{}", table == null ? "" : "; the last one is kept", e);
        }
    }

    /** Rolls one player's rewards for a won raid without giving them: from the boss file's loot_table when it has one (fromTable),
     *  otherwise from our tables (roll). */
    static Got roll(ServerPlayer player, @Nullable RaidBoss raidBoss, int stars, String tera, @Nullable Pokemon boss, boolean host, boolean max) {
        Got own = raidBoss == null || raidBoss.getLootTable() == null ? null : fromTable(player, raidBoss, tera, max);
        return own != null ? own : roll(player, stars, tera, boss, host, max);
    }

    /**
     * One player's rewards from a boss file's loot_table, rolled as Raid Dens rolls its raid pouch: the table gets a pouch with the
     * raid's stars, feature (tera or dynamax, as the den was), Tera type and boss, so Raid Dens' loot functions and conditions (its
     * Tera Shards, Max Mushrooms, raid_pouch_condition) work in it. Rows of the same item are added together, and rarer items come
     * first. Null when the table can't be rolled or gives nothing (such as a table that doesn't exist), so our own tables are used.
     */
    private static @Nullable Got fromTable(ServerPlayer player, RaidBoss raidBoss, String tera, boolean max) {
        try {
            ItemStack pouch = new ItemStack(ModItems.RAID_POUCH.value());
            pouch.set(ModComponents.TIER_COMPONENT.value(), raidBoss.getTier());
            pouch.set(ModComponents.FEATURE_COMPONENT.value(), max ? "dynamax" : "tera");
            pouch.set(ModComponents.TYPE_COMPONENT.value(), raidType(tera));
            if (raidBoss.getId() != null) pouch.set(ModComponents.BOSS_COMPONENT.value(), raidBoss.getId());
            pouch.set(ModComponents.BONUS_LOOT_COMPONENT.value(), false);
            pouch.set(ModComponents.ADVENTURE_COMPONENT.value(), false);
            List<RewardItem> items = new ArrayList<>();
            for (ItemStack stack : raidBoss.getLootTable().getRandomRewards(player.serverLevel(), pouch, player, false)) {
                if (stack.isEmpty()) continue;
                RewardItem same = null;
                for (RewardItem row : items) if (row.is(stack)) same = row;
                if (same != null) same.count += stack.getCount();
                else items.add(new RewardItem(stack, stack.getCount()));
            }
            if (items.isEmpty()) {
                RaidDenPlus.LOGGER.warn("{}'s loot table gave nothing, so our own rewards instead", raidBoss.getId());
                return null;
            }
            items.sort(Comparator.comparingInt((RewardItem row) -> row.stack.getRarity().ordinal()).reversed());
            return new Got(items);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't roll {}'s loot table for {}, so our own rewards instead", raidBoss.getId(), player.getName().getString(), e);
            return null;
        }
    }

    /** Raid Dens' RaidType for a Tera type name ("fire", "stellar"), or None. */
    private static RaidType raidType(String tera) {
        try {
            return RaidType.valueOf(tera.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return RaidType.NONE;
        }
    }

    /** Rolls one player's rewards from our tables without giving them. boss is null for a preview; host is whether they hosted the
     *  raid; max whether it was a Max raid (a 6 star Tera raid's boss is Tera Stellar too, so the Tera type alone doesn't tell). */
    static Got roll(ServerPlayer player, int stars, String tera, @Nullable Pokemon boss, boolean host, boolean max) {
        SvRaidRewardTable t = max ? maxTable : table;
        if (t == null) {
            RaidDenPlus.LOGGER.error("No raid reward table loaded, so {} gets nothing", player.getName().getString());
            return Got.NOTHING;
        }
        SvRaidRewardTable.Roll roll = t.roll(stars, boss(tera, boss), host, SvRaidRewards::known, new Random(player.getRandom().nextLong()));
        List<RewardItem> items = new ArrayList<>();
        for (Map.Entry<String, Integer> e : roll.items().entrySet()) {
            ResourceLocation id = ResourceLocation.tryParse(e.getKey());
            Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
            ItemStack stack = new ItemStack(item);
            if (stack.isEmpty()) RaidDenPlus.LOGGER.warn("{} in the raid reward table is no item a raid can give", e.getKey());
            else items.add(new RewardItem(stack, e.getValue()));
        }
        return new Got(items);
    }

    private static boolean known(String id) {
        ResourceLocation at = ResourceLocation.tryParse(id);
        return at != null && BuiltInRegistries.ITEM.containsKey(at);
    }

    /**
     * What the reward table needs about the boss: the stat it gives the most EVs in (or else its highest base stat), and its drops,
     * leaving out blocked items and anything with extra components.
     */
    private static SvRaidRewardTable.Boss boss(String tera, @Nullable Pokemon boss) {
        String type = tera.toLowerCase(Locale.ROOT);
        if (boss == null) return new SvRaidRewardTable.Boss("attack", type, List.of());
        String stat = best(boss.getForm().getEvYield());
        if (stat == null) stat = best(boss.getForm().getBaseStats());
        List<SvRaidRewardTable.Drop> drops = new ArrayList<>();
        for (DropEntry each : boss.getForm().getDrops().getEntries()) {
            if (!(each instanceof ItemDropEntry item) || item.getComponents() != null || !known(item.getItem().toString())) continue;
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(item.getItem()));
            if (!stack.isEmpty() && !BlockedItems.isBlocked(stack) && !BlockedItems.isStopped(stack)) drops.add(new SvRaidRewardTable.Drop(item.getItem().toString(), item.getPercentage()));
        }
        return new SvRaidRewardTable.Boss(stat == null ? "attack" : stat, type, drops);
    }

    private static @Nullable String best(Map<Stat, Integer> stats) {
        String at = null;
        int most = 0;
        for (Map.Entry<Stat, Integer> e : stats.entrySet()) {
            if (e.getValue() <= most) continue;
            most = e.getValue();
            at = e.getKey().getIdentifier().getPath();
        }
        return at;
    }

    /** Gives the rewards: into the inventory, with whatever doesn't fit dropped at their feet. */
    static void give(ServerPlayer player, Got got) {
        for (RewardItem row : got.items()) {
            int left = row.count, max = Math.max(1, row.stack.getMaxStackSize());
            while (left > 0) {
                ItemStack stack = row.stack.copyWithCount(Math.min(left, max));
                left -= stack.getCount();
                if (!player.getInventory().add(stack) && !stack.isEmpty()) player.drop(stack, false);
            }
        }
        player.containerMenu.broadcastChanges();
    }

    private static int averages(CommandContext<CommandSourceStack> ctx, int rolls, boolean max) {
        SvRaidRewardTable t = max ? maxTable : table;
        if (t == null) return 0;
        int stars = IntegerArgumentType.getInteger(ctx, "stars");
        Random random = new Random();
        Map<String, long[]> seen = new TreeMap<>();   // total count, and how many raids gave it
        for (int i = 0; i < rolls; i++) {
            SvRaidRewardTable.Roll roll = t.roll(stars, boss(max ? MaxRaids.STELLAR : "electric", null), true, SvRaidRewards::known, random);
            roll.items().forEach((id, n) -> {
                long[] s = seen.computeIfAbsent(id, k -> new long[2]);
                s[0] += n;
                s[1]++;
            });
        }
        RaidDenPlus.LOGGER.debug("{} star(s), {} rolls:", stars, rolls);
        seen.forEach((id, s) -> RaidDenPlus.LOGGER.debug("  {}: {} a raid, in {} % of raids", id, String.format(Locale.ROOT, "%.3f", s[0] / (double) rolls),
                String.format(Locale.ROOT, "%.1f", 100.0 * s[1] / rolls)));
        ctx.getSource().sendSuccess(() -> Component.literal((max ? "Max " : "") + stars + " star rewards over " + rolls + " rolls: in the log"), false);
        return 1;
    }
}
