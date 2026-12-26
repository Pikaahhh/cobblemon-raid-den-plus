package dev.raiddenplus.megaden;

import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.StandardDens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Cleans up what's left in worlds from earlier versions of the Mega dens. */
final class OldMegaDens extends SavedData {
    private static final String DENS = "raid_den_plus_mega_dens";
    private static final String HOMES = "raid_den_plus_mega_homes";
    private static final SavedData.Factory<OldMegaDens> DEN_TYPE = new SavedData.Factory<>(OldMegaDens::new,
            (tag, registries) -> new OldMegaDens(tag), null);
    private static final int EVERY = 20;
    private static final int SEARCH = 24;
    private static final int SEARCH_UP = 6;
    private static final int GRID = 1024;
    private static final int NEAR = 32;
    private static final int FLOOR = 64;

    private record Den(BlockPos spot, @Nullable BlockPos crystal) {
    }

    private final List<Den> dens = new ArrayList<>();

    private OldMegaDens() {
    }

    private OldMegaDens(CompoundTag tag) {
        Set<BlockPos> free = new HashSet<>();
        for (Tag each : tag.getList("decided", Tag.TAG_COMPOUND)) {
            if (((CompoundTag) each).getBoolean("mega")) NbtUtils.readBlockPos((CompoundTag) each, "pos").ifPresent(free::add);
        }
        List<Den> without = new ArrayList<>();
        for (Tag each : tag.getList("dens", Tag.TAG_COMPOUND)) {
            BlockPos spot = NbtUtils.readBlockPos((CompoundTag) each, "spot").orElse(null);
            BlockPos crystal = NbtUtils.readBlockPos((CompoundTag) each, "crystal").orElse(null);
            if (spot == null) continue;
            free.remove(crystal);
            (crystal == null ? without : dens).add(new Den(spot, crystal));
        }
        for (Den den : without) {
            BlockPos best = null;
            for (BlockPos pos : free) {
                int dx = Math.abs(pos.getX() - den.spot.getX());
                int dy = Math.abs(pos.getY() - den.spot.getY());
                int dz = Math.abs(pos.getZ() - den.spot.getZ());
                if (Math.max(dx, dz) <= SEARCH && dy <= SEARCH_UP && (best == null || pos.distSqr(den.spot) < best.distSqr(den.spot)))
                    best = pos;
            }
            if (best == null) continue;
            free.remove(best);
            dens.add(new Den(den.spot, best));
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Den den : dens) {
            CompoundTag t = new CompoundTag();
            t.put("spot", NbtUtils.writeBlockPos(den.spot));
            t.put("crystal", NbtUtils.writeBlockPos(den.crystal));
            list.add(t);
        }
        tag.put("dens", list);
        return tag;
    }

    private static final Map<ServerLevel, OldMegaDens> LEFT = new HashMap<>();

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                OldMegaDens old = level.getDataStorage().get(DEN_TYPE, DENS);
                if (old == null) continue;
                RaidDenPlus.LOGGER.info("{} Mega dens from before are to be crystals again in {}", old.dens.size(),
                        level.dimension().location());
                LEFT.put(level, old);
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> LEFT.clear());
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (LEFT.isEmpty() || event.getServer().getTickCount() % EVERY != 0) return;
            LEFT.entrySet().removeIf(each -> done(each.getKey(), each.getValue()));
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class,
                event -> event.getEntity().getServer().execute(() -> home((ServerPlayer) event.getEntity())));
    }

    private static boolean done(ServerLevel level, OldMegaDens old) {
        if (old.dens.removeIf(den -> back(level, den))) old.setDirty();
        if (!old.dens.isEmpty()) return false;
        old.setDirty(false);
        delete(level, DENS);
        return true;
    }

    private static boolean back(ServerLevel level, Den den) {
        Boolean there = put(level, den.crystal);
        if (there == null) return false;
        if (!there) there = put(level, den.spot);
        if (there == null) return false;
        if (there) {
            RaidDenPlus.LOGGER.debug("The Mega den at {} is a crystal again, at {}", den.spot.toShortString(), den.crystal.toShortString());
        } else {
            RaidDenPlus.LOGGER.debug("The Mega den at {} is gone: its crystal's place at {} is built over", den.spot.toShortString(),
                    den.crystal.toShortString());
        }
        return true;
    }

    private static @Nullable Boolean put(ServerLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return null;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof RaidCrystalBlock) return true;
        if (!state.canBeReplaced() || !state.getFluidState().isEmpty()
                || !level.getBlockState(below).isFaceSturdy(level, below, Direction.UP))
            return false;
        if (!level.getEntitiesOfClass(Player.class, new AABB(pos)).isEmpty()) return null;
        return level.setBlock(pos, StandardDens.crystal(level), Block.UPDATE_ALL);
    }

    private static void delete(ServerLevel level, String name) {
        try {
            Files.deleteIfExists(DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT))
                    .resolve("data")
                    .resolve(name + ".dat"));
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't delete the old Mega den file {}", name, e);
        }
    }

    private static final class Homes extends SavedData {
        static final SavedData.Factory<Homes> TYPE = new SavedData.Factory<>(Homes::new, (tag, registries) -> {
            Homes homes = new Homes();
            homes.list.addAll(tag.getList("homes", Tag.TAG_COMPOUND));
            return homes;
        }, null);
        final ListTag list = new ListTag();

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.put("homes", list);
            return tag;
        }
    }

    private static void home(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel overworld = server.overworld();
        Homes homes = overworld.getDataStorage().get(Homes.TYPE, HOMES);
        if (homes == null || homes.list.isEmpty()) return;
        for (int i = 0; i < homes.list.size(); i++) {
            CompoundTag t = homes.list.getCompound(i);
            if (!t.hasUUID("player") || !t.getUUID("player").equals(player.getUUID())) continue;
            homes.list.remove(i);
            homes.setDirty();
            Vec3 at = player.position();
            double x = at.x - Math.round(at.x / GRID) * (double) GRID;
            double z = at.z - Math.round(at.z / GRID) * (double) GRID;
            if (player.level() != overworld || Math.hypot(x, z) > NEAR || Math.abs(at.y - FLOOR) > NEAR) break;
            ResourceLocation id = ResourceLocation.tryParse(t.getString("dimension"));
            ServerLevel to = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
            if (to == null) break;
            player.teleportTo(to, t.getDouble("x"), t.getDouble("y"), t.getDouble("z"), t.getFloat("yaw"), t.getFloat("pitch"));
            player.resetFallDistance();
            RaidDenPlus.LOGGER.debug("{} logged out in an old Mega arena: back to where they came from", player.getScoreboardName());
            break;
        }
        if (homes.list.isEmpty()) {
            homes.setDirty(false);
            delete(overworld, HOMES);
        }
    }
}
