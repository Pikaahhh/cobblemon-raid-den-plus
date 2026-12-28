package dev.raiddenplus.compat;

import com.mojang.serialization.Codec;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a player gets inside a raid den, saved until they're out of it, as anything on a den's floor is cleared with it. */
public final class KeptItems extends SavedData {
    private static final Codec<Map<UUID, List<ItemStack>>> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, ItemStack.CODEC.listOf());
    private static final SavedData.Factory<KeptItems> TYPE = new SavedData.Factory<>(KeptItems::new, KeptItems::load, null);
    private static final String FILE = "raid_den_plus_kept_items";

    private final Map<UUID, List<ItemStack>> kept = new HashMap<>();

    static void register() {
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> back(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> back(player));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> back(handler.getPlayer()));
    }

    private static KeptItems of(ServerPlayer player) {
        return player.server.overworld().getDataStorage().computeIfAbsent(TYPE, FILE);
    }

    static void reward(ServerPlayer player, ItemStack stack, boolean theirs) {
        if (!SvRaidReturn.inRaid(player.level())) {
            hand(player, stack, theirs);
        } else if (!stack.isEmpty()) {
            KeptItems items = of(player);
            List<ItemStack> mine = items.kept.computeIfAbsent(player.getUUID(), id -> new ArrayList<>());
            while (!stack.isEmpty()) {
                mine.add(stack.split(stack.getMaxStackSize()));
            }
            items.setDirty();
        }
    }

    static void give(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty() || player.getInventory().add(stack) || stack.isEmpty()) return;
        reward(player, stack, true);
    }

    private static void hand(ServerPlayer player, ItemStack stack, boolean theirs) {
        if (stack.isEmpty() || player.getInventory().add(stack) || stack.isEmpty()) return;
        ItemEntity dropped = player.drop(stack, false);
        if (dropped != null && theirs) dropped.setTarget(player.getUUID());
    }

    private static void back(ServerPlayer player) {
        if (SvRaidReturn.inRaid(player.level())) return;
        KeptItems items = of(player);
        List<ItemStack> mine = items.kept.remove(player.getUUID());
        if (mine == null) return;
        items.setDirty();
        for (ItemStack stack : mine) {
            hand(player, stack.copy(), true);
        }
        player.containerMenu.broadcastChanges();
        RaidDenPlus.LOGGER.debug("{} is out of the den and gets what they won: {}", player.getName().getString(), mine);
    }

    private static KeptItems load(CompoundTag tag, HolderLookup.Provider lookup) {
        KeptItems items = new KeptItems();
        CODEC.parse(lookup.createSerializationContext(NbtOps.INSTANCE), tag.getCompound("kept"))
                .resultOrPartial(error -> RaidDenPlus.LOGGER.warn("Couldn't read all the items kept from raids: {}", error))
                .ifPresent(all -> all.forEach((id, stacks) -> items.kept.put(id, new ArrayList<>(stacks))));
        return items;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        CODEC.encodeStart(lookup.createSerializationContext(NbtOps.INSTANCE), kept)
                .resultOrPartial(error -> RaidDenPlus.LOGGER.warn("Couldn't save all the items kept from raids: {}", error))
                .ifPresent(all -> tag.put("kept", all));
        return tag;
    }
}
