package dev.raiddenplus.megaden;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.StandardDens;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

// Mega dens used to be their own thing. This turns the ones in old saves into crystals
final class OldMegaDens extends SavedData {
    private static final String DENS_FILE = "raid_den_plus_mega_dens";
    private static final String HOMES_FILE = "raid_den_plus_mega_homes";
    private static final SavedData.Factory<OldMegaDens> DEN_TYPE = new SavedData.Factory<>(OldMegaDens::new,
            (tag, registries) -> new OldMegaDens(tag), null);
    private static final int CHECK_TICKS = 20;
    private static final int SEARCH_RADIUS = 24;
    private static final int SEARCH_HEIGHT = 6;

    private static final int ARENA_SPACING = 1024;
    private static final int ARENA_RADIUS = 32;
    private static final int ARENA_FLOOR_Y = 64;

    private static final Map<ServerLevel, OldMegaDens> REMAINING = new HashMap<>();

    private record Den(BlockPos spot, @Nullable BlockPos crystal) {}

    private final List<Den> dens = new ArrayList<>();

    private OldMegaDens() {}

    private OldMegaDens(CompoundTag tag) {
        Set<BlockPos> unclaimed = new HashSet<>();
        for (Tag crystalTag : tag.getList("decided", Tag.TAG_COMPOUND)) {
            if (((CompoundTag) crystalTag).getBoolean("mega")) {
                NbtUtils.readBlockPos((CompoundTag) crystalTag, "pos").ifPresent(unclaimed::add);
            }
        }

        List<Den> withoutCrystal = new ArrayList<>();
        for (Tag denTag : tag.getList("dens", Tag.TAG_COMPOUND)) {
            BlockPos spot = NbtUtils.readBlockPos((CompoundTag) denTag, "spot").orElse(null);
            BlockPos crystal = NbtUtils.readBlockPos((CompoundTag) denTag, "crystal").orElse(null);
            if (spot == null) continue;
            unclaimed.remove(crystal);
            (crystal == null ? withoutCrystal : dens).add(new Den(spot, crystal));
        }

        // Some never saved which crystal was theirs so they get the nearest one
        for (Den den : withoutCrystal) {
            BlockPos nearest = unclaimed.stream().filter(pos -> Math.abs(pos.getX() - den.spot.getX()) <= SEARCH_RADIUS
                    && Math.abs(pos.getZ() - den.spot.getZ()) <= SEARCH_RADIUS && Math.abs(pos.getY() - den.spot.getY()) <= SEARCH_HEIGHT)
                    .min(Comparator.comparingDouble(pos -> pos.distSqr(den.spot))).orElse(null);
            if (nearest == null) continue;
            unclaimed.remove(nearest);
            dens.add(new Den(den.spot, nearest));
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag denList = new ListTag();
        for (Den den : dens) {
            CompoundTag denTag = new CompoundTag();
            denTag.put("spot", NbtUtils.writeBlockPos(den.spot));
            denTag.put("crystal", NbtUtils.writeBlockPos(den.crystal));
            denList.add(denTag);
        }
        tag.put("dens", denList);
        return tag;
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                OldMegaDens oldDens = level.getDataStorage().get(DEN_TYPE, DENS_FILE);
                if (oldDens == null) continue;
                RaidDenPlus.LOGGER.info("{} Mega dens from before are to be crystals again in {}", oldDens.dens.size(),
                        level.dimension().location());
                REMAINING.put(level, oldDens);
            }
        });

        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> REMAINING.clear());
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (REMAINING.isEmpty() || event.getServer().getTickCount() % CHECK_TICKS != 0) return;
            REMAINING.entrySet().removeIf(entry -> restoreDens(entry.getKey(), entry.getValue()));
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class,
                event -> event.getEntity().getServer().execute(() -> sendHome((ServerPlayer) event.getEntity())));
    }

    private static boolean restoreDens(ServerLevel level, OldMegaDens oldDens) {
        if (oldDens.dens.removeIf(den -> restoreDen(level, den))) oldDens.setDirty();
        if (!oldDens.dens.isEmpty()) return false;
        // Keeps it from getting saved again
        oldDens.setDirty(false);
        deleteFile(level, DENS_FILE);
        return true;
    }

    private static boolean restoreDen(ServerLevel level, Den den) {
        Boolean placed = placeCrystal(level, den.crystal);
        if (Boolean.FALSE.equals(placed)) placed = placeCrystal(level, den.spot);
        return placed != null;
    }

    // Null means the chunk isn't loaded and it has to try again later
    private static @Nullable Boolean placeCrystal(ServerLevel level, BlockPos pos) {
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return null;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof RaidCrystalBlock) return true;
        BlockPos below = pos.below();
        if (!state.canBeReplaced() || !state.getFluidState().isEmpty()
                || !level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
            return false;
        }
        if (!level.getEntitiesOfClass(Player.class, new AABB(pos)).isEmpty()) return null;
        return level.setBlock(pos, StandardDens.createCrystalState(level), Block.UPDATE_ALL);
    }

    private static void deleteFile(ServerLevel level, String name) {
        try {
            Files.deleteIfExists(DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT))
                    .resolve("data").resolve(name + ".dat"));
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't delete the old Mega den file {}", name, e);
        }
    }

    private static final class OldArenaPlayers extends SavedData {
        static final SavedData.Factory<OldArenaPlayers> TYPE = new SavedData.Factory<>(OldArenaPlayers::new, (tag, registries) -> {
            OldArenaPlayers homes = new OldArenaPlayers();
            homes.entries.addAll(tag.getList("homes", Tag.TAG_COMPOUND));
            return homes;
        }, null);
        final ListTag entries = new ListTag();

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.put("homes", entries);
            return tag;
        }
    }

    // For players who left the game inside one of the old arenas
    private static void sendHome(ServerPlayer player) {
        ServerLevel overworld = player.server.overworld();
        OldArenaPlayers homes = overworld.getDataStorage().get(OldArenaPlayers.TYPE, HOMES_FILE);
        if (homes == null || homes.entries.isEmpty()) return;
        for (int i = 0; i < homes.entries.size(); i++) {
            CompoundTag home = homes.entries.getCompound(i);
            if (!home.hasUUID("player") || !home.getUUID("player").equals(player.getUUID())) continue;
            homes.entries.remove(i);
            homes.setDirty();
            if (isInOldArena(player)) teleportHome(player, home);
            break;
        }
        if (!homes.entries.isEmpty()) return;
        homes.setDirty(false);
        deleteFile(overworld, HOMES_FILE);
    }

    private static boolean isInOldArena(ServerPlayer player) {
        double x = player.getX() - Math.round(player.getX() / ARENA_SPACING) * (double) ARENA_SPACING;
        double z = player.getZ() - Math.round(player.getZ() / ARENA_SPACING) * (double) ARENA_SPACING;
        return player.level() == player.server.overworld() && Math.hypot(x, z) <= ARENA_RADIUS
                && Math.abs(player.getY() - ARENA_FLOOR_Y) <= ARENA_RADIUS;
    }

    private static void teleportHome(ServerPlayer player, CompoundTag home) {
        ResourceLocation id = ResourceLocation.tryParse(home.getString("dimension"));
        ServerLevel level = null;
        if (id != null) level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        if (level == null) return;
        player.teleportTo(level, home.getDouble("x"), home.getDouble("y"), home.getDouble("z"), home.getFloat("yaw"),
                home.getFloat("pitch"));
        player.resetFallDistance();
    }
}
