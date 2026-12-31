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

import java.util.*;

// Players would lose anything they get in a den or while they're dead if we didn't save it here
final class KeptItems extends SavedData {
    private static final Codec<Map<UUID, List<ItemStack>>> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, ItemStack.CODEC.listOf());
    private static final SavedData.Factory<KeptItems> TYPE = new SavedData.Factory<>(KeptItems::new, KeptItems::load, null);

    private final Map<UUID, List<ItemStack>> kept = new HashMap<>();

    static void register() {
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> giveBack(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> giveBack(player));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> giveBack(handler.getPlayer()));
    }

    private static KeptItems get(ServerPlayer player) {
        return player.server.overworld().getDataStorage().computeIfAbsent(TYPE, "raid_den_plus_kept_items");
    }

    private static boolean mustWait(ServerPlayer player) {
        return player.isDeadOrDying() || SvRaidReturn.isInRaid(player.level());
    }

    static void reward(ServerPlayer player, ItemStack stack, boolean onlyForThem) {
        if (!mustWait(player)) {
            giveOrDrop(player, stack, onlyForThem);
        } else if (!stack.isEmpty()) {
            KeptItems items = get(player);
            items.kept.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(stack);
            items.setDirty();
        }
    }

    static void give(ServerPlayer player, ItemStack stack) {
        if (!stack.isEmpty() && !player.getInventory().add(stack)) reward(player, stack, true);
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack, boolean onlyForThem) {
        if (stack.isEmpty() || player.getInventory().add(stack)) return;
        ItemEntity dropped = player.drop(stack, false);
        // Keeps other players from picking it up
        if (dropped != null && onlyForThem) dropped.setTarget(player.getUUID());
    }

    private static void giveBack(ServerPlayer player) {
        if (mustWait(player)) return;
        KeptItems items = get(player);
        List<ItemStack> stacks = items.kept.remove(player.getUUID());
        if (stacks == null) return;
        items.setDirty();
        stacks.forEach(stack -> giveOrDrop(player, stack, true));
        player.containerMenu.broadcastChanges();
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
