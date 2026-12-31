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
import com.necro.raid.dens.common.data.raid.*;
import com.necro.raid.dens.common.items.ModItems;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.maps.DenKind;
import dev.raiddenplus.megaden.MegaStones;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.util.*;
import java.util.function.Consumer;

public final class SvRaidRewards {
    private static volatile @Nullable SvRaidRewardTable teraTable, maxTable, megaTable;

    record EarnedRewards(List<RewardItem> items) {
        static final EarnedRewards NOTHING = new EarnedRewards(List.of());

        EarnedRewards withoutFirst() {
            if (items.isEmpty()) return this;
            List<RewardItem> remaining = new ArrayList<>(items);
            RewardItem first = remaining.removeFirst();
            if (first.count > 1) remaining.addFirst(new RewardItem(first.stack, first.count - 1));
            return new EarnedRewards(remaining);
        }
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerAboutToStartEvent.class, event -> load(event.getServer().getResourceManager()));
        // If there's no player then it's a /reload
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            if (event.getPlayer() == null) load(event.getPlayerList().getServer().getResourceManager());
        });
        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("svraid")
                .then(Commands.literal("rewards").then(Commands.argument("stars", IntegerArgumentType.integer(1, 7))
                        .executes(context -> WinRewards.previewRewards(context, getStars(context), "electric"))
                        .then(Commands.literal("max")
                                .executes(context -> WinRewards.previewRewards(context, getStars(context), MaxRaids.STELLAR)))))
                .then(createAveragesCommand("rewardtable", DenKind.TERA))
                .then(createAveragesCommand("maxrewardtable", DenKind.MAX))
                .then(createAveragesCommand("megarewardtable", DenKind.MEGA))));
    }

    static int getStars(CommandContext<CommandSourceStack> context) {
        return IntegerArgumentType.getInteger(context, "stars");
    }

    private static LiteralArgumentBuilder<CommandSourceStack> createAveragesCommand(String name, DenKind kind) {
        return Commands.literal(name)
                .then(Commands.argument("stars", IntegerArgumentType.integer(1, 7))
                        .executes(context -> logAverages(context, 10_000, kind))
                        .then(Commands.argument("rolls", IntegerArgumentType.integer(1, 1_000_000))
                                .executes(context -> logAverages(context, IntegerArgumentType.getInteger(context, "rolls"), kind))));
    }

    private static void load(ResourceManager resources) {
        loadFile(resources, "sv_raid/rewards.json", json -> {
            SvRaidRewardTable newTeraTable = SvRaidRewardTable.read(json);
            maxTable = SvRaidRewardTable.readMaxRaid(json);
            teraTable = newTeraTable;
        });
        loadFile(resources, "sv_raid/mega_rewards.json", json -> megaTable = SvRaidRewardTable.read(json));
    }

    private static void loadFile(ResourceManager resources, String path, Consumer<JsonObject> readTables) {
        try (Reader reader = resources.openAsReader(RaidDenPlus.id(path))) {
            readTables.accept(JsonParser.parseReader(reader).getAsJsonObject());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read {}, so its rewards stay as they were", path, e);
        }
    }

    private static @Nullable SvRaidRewardTable getTable(DenKind kind) {
        return switch (kind) {
            case MAX -> maxTable;
            case MEGA -> megaTable;
            default -> teraTable;
        };
    }

    static EarnedRewards roll(ServerPlayer player, @Nullable RaidBoss raidBoss, int stars, String teraType, @Nullable Pokemon boss,
            boolean isHost, boolean isMaxRaid, boolean isMegaRaid) {
        BossLootTable lootTable = raidBoss == null ? null : raidBoss.getLootTable();
        List<RewardItem> items;
        if (lootTable == null) items = List.of();
        else items = rollLootTable(player, raidBoss, teraType, isMaxRaid);
        if (lootTable != null && lootTable.replace()) {
            if (!items.isEmpty()) return new EarnedRewards(items);
            RaidDenPlus.LOGGER.warn("{}'s loot table gave nothing, so our own rewards instead", raidBoss.getId());
        }
        DenKind kind = DenKind.TERA;
        if (isMaxRaid) kind = DenKind.MAX;
        else if (isMegaRaid) kind = DenKind.MEGA;
        EarnedRewards ownRewards = roll(player, kind, stars, isMegaRaid ? "" : teraType, boss, isHost);
        if (items.isEmpty()) return ownRewards;
        return combine(items, ownRewards);
    }

    private static EarnedRewards combine(List<RewardItem> items, EarnedRewards extraRewards) {
        for (RewardItem reward : extraRewards.items()) addItem(items, reward.stack, reward.count);
        return new EarnedRewards(items);
    }

    private static void addItem(List<RewardItem> items, ItemStack stack, int count) {
        for (RewardItem reward : items) {
            if (!reward.isSameItem(stack)) continue;
            reward.count += count;
            return;
        }
        items.add(new RewardItem(stack, count));
    }

    private static List<RewardItem> rollLootTable(ServerPlayer player, RaidBoss raidBoss, String teraType, boolean isMaxRaid) {
        try {
            ItemStack pouch = new ItemStack(ModItems.RAID_POUCH.value());
            pouch.set(ModComponents.TIER_COMPONENT.value(), raidBoss.getTier());
            pouch.set(ModComponents.FEATURE_COMPONENT.value(), isMaxRaid ? "dynamax" : "tera");
            pouch.set(ModComponents.TYPE_COMPONENT.value(), getRaidType(teraType));
            if (raidBoss.getId() != null) pouch.set(ModComponents.BOSS_COMPONENT.value(), raidBoss.getId());
            pouch.set(ModComponents.BONUS_LOOT_COMPONENT.value(), false);
            pouch.set(ModComponents.ADVENTURE_COMPONENT.value(), false);
            List<RewardItem> items = new ArrayList<>();
            for (ItemStack stack : raidBoss.getLootTable().getRandomRewards(player.serverLevel(), pouch, player, false)) {
                if (!stack.isEmpty()) addItem(items, stack, stack.getCount());
            }
            items.sort(Comparator.comparingInt((RewardItem reward) -> reward.stack.getRarity().ordinal()).reversed());
            return items;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't roll {}'s loot table for {}, so only our own rewards", raidBoss.getId(),
                    player.getName().getString(), e);
            return List.of();
        }
    }

    private static RaidType getRaidType(String teraType) {
        try {
            return RaidType.valueOf(teraType.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return RaidType.NONE;
        }
    }

    static EarnedRewards roll(ServerPlayer player, DenKind kind, int stars, String teraType, @Nullable Pokemon boss, boolean isHost) {
        SvRaidRewardTable rewardTable = getTable(kind);
        if (rewardTable == null) {
            RaidDenPlus.LOGGER.error("No {} raid reward table loaded, so {} gets nothing", kind.getSerializedName(),
                    player.getName().getString());
            return EarnedRewards.NOTHING;
        }
        List<RewardItem> items = new ArrayList<>();
        rewardTable.roll(stars, createRewardBoss(teraType, boss), isHost, SvRaidRewards::isKnownItem,
                new Random(player.getRandom().nextLong())).forEach((id, count) -> {
            ItemStack stack = createStack(id);
            if (stack.isEmpty()) RaidDenPlus.LOGGER.warn("{} in the raid reward table is no item a raid can give", id);
            else items.add(new RewardItem(stack, count));
        });
        return new EarnedRewards(items);
    }

    private static boolean isKnownItem(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location != null && BuiltInRegistries.ITEM.containsKey(location);
    }

    private static ItemStack createStack(@Nullable String id) {
        if (id != null && isKnownItem(id)) return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(id)));
        return ItemStack.EMPTY;
    }

    private static SvRaidRewardTable.Boss createRewardBoss(String teraType, @Nullable Pokemon boss) {
        String type = teraType.toLowerCase(Locale.ROOT);
        if (boss == null) return new SvRaidRewardTable.Boss("attack", type, List.of());
        String stat = findHighestStat(boss.getForm().getEvYield());
        if (stat == null) stat = findHighestStat(boss.getForm().getBaseStats());
        List<SvRaidRewardTable.Drop> drops = new ArrayList<>();
        for (DropEntry drop : boss.getForm().getDrops().getEntries()) {
            if (!(drop instanceof ItemDropEntry itemDrop) || itemDrop.getComponents() != null) continue;
            ItemStack stack = createStack(itemDrop.getItem().toString());
            if (!stack.isEmpty() && !BlockedItems.isBlockedOrMegaStone(stack)) {
                drops.add(new SvRaidRewardTable.Drop(itemDrop.getItem().toString(), itemDrop.getPercentage()));
            }
        }
        return new SvRaidRewardTable.Boss(stat == null ? "attack" : stat, type, drops);
    }

    private static @Nullable String findHighestStat(Map<Stat, Integer> stats) {
        String highestStat = null;
        int highestValue = 0;
        for (Map.Entry<Stat, Integer> entry : stats.entrySet()) {
            if (entry.getValue() <= highestValue) continue;
            highestValue = entry.getValue();
            highestStat = entry.getKey().getIdentifier().getPath();
        }
        return highestStat;
    }

    static EarnedRewards putFirst(ServerPlayer player, @Nullable String megaStoneId, EarnedRewards rewards) {
        ItemStack stack = MegaStones.deserialize(megaStoneId, player.registryAccess());
        if (!stack.isEmpty()) return combine(new ArrayList<>(List.of(new RewardItem(stack, 1))), rewards);
        if (megaStoneId != null && !megaStoneId.isEmpty()) {
            RaidDenPlus.LOGGER.warn("There is no item {} to give as a raid's Mega Stone", megaStoneId);
        }
        return rewards;
    }

    static boolean putInHand(ServerPlayer player, @Nullable String megaStoneId) {
        ItemStack stack = MegaStones.deserialize(megaStoneId, player.registryAccess());
        if (stack.isEmpty() || player.isDeadOrDying()) return false;

        Inventory inventory = player.getInventory();
        ItemStack heldStack = inventory.items.get(inventory.selected);
        if (ItemStack.isSameItemSameComponents(heldStack, stack) && heldStack.getCount() < heldStack.getMaxStackSize()) {
            heldStack.grow(1);
        } else {
            if (!heldStack.isEmpty()) {
                int freeSlot = inventory.getFreeSlot();
                if (freeSlot < 0) return false;
                inventory.items.set(freeSlot, heldStack);
            }
            inventory.items.set(inventory.selected, stack);
        }

        inventory.setChanged();
        player.containerMenu.broadcastChanges();
        return true;
    }

    static void give(ServerPlayer player, EarnedRewards rewards, boolean isTheirs) {
        for (RewardItem reward : rewards.items()) {
            int maxStackSize = Math.max(1, reward.stack.getMaxStackSize());
            for (int remaining = reward.count; remaining > 0; remaining -= maxStackSize) {
                KeptItems.reward(player, reward.stack.copyWithCount(Math.min(remaining, maxStackSize)), isTheirs);
            }
        }
        player.containerMenu.broadcastChanges();
    }

    private static int logAverages(CommandContext<CommandSourceStack> context, int rolls, DenKind kind) {
        SvRaidRewardTable rewardTable = getTable(kind);
        if (rewardTable == null) return 0;

        int stars = getStars(context);
        String teraType = switch (kind) {
            case MAX -> MaxRaids.STELLAR;
            case MEGA -> "";
            default -> "electric";
        };
        Random random = new Random();
        Map<String, long[]> totals = new TreeMap<>();
        for (int i = 0; i < rolls; i++) {
            rewardTable.roll(stars, createRewardBoss(teraType, null), true, SvRaidRewards::isKnownItem, random).forEach((id, count) -> {
                long[] itemTotals = totals.computeIfAbsent(id, key -> new long[2]);
                itemTotals[0] += count;
                itemTotals[1]++;
            });
        }

        totals.forEach((id, itemTotals) -> RaidDenPlus.LOGGER.info("  {}: {} a raid, in {} % of raids", id,
                String.format(Locale.ROOT, "%.3f", itemTotals[0] / (double) rolls),
                String.format(Locale.ROOT, "%.1f", 100.0 * itemTotals[1] / rolls)));
        String summary = kind.getSerializedName() + " " + stars + " star rewards over " + rolls + " rolls: in the log";
        context.getSource().sendSuccess(() -> Component.literal(summary), false);
        return 1;
    }
}
