package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.util.IRaidTeleporter;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidHomeAccessor;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class SvRaidReturn {
    private static final int STRAY_LIMIT_TICKS = 100;
    private static final int IDLE_LIMIT_TICKS = 1500;
    private static final int IDLE_LIMIT_WHEN_OVER_TICKS = 200;
    private static final int JOIN_DELAY_TICKS = 2;
    private static final int TICKET_RADIUS = 4;
    private static final int MAX_UP = 8;
    private static final int MAX_DOWN_NEARBY = 16;
    private static final int SEARCH_RADIUS = 3;
    private static final double PLAYER_HALF_WIDTH = 0.299;
    private static final double PLAYER_HEIGHT = 1.8;
    private static final int[][] NEARBY_OFFSETS = createNearbyOffsets();

    private record Spot(ResourceKey<Level> level, Vec3 pos) {}
    private record Den(@Nullable UUID raidId, ServerLevel level, BlockPos pos) {}
    private record Joined(ServerPlayer player, long checkTick) {}

    private static final Map<UUID, Spot> PENDING_HOMES = new HashMap<>();
    private static final Map<UUID, Spot> DEN_SPOTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Spot> STANDING_SPOTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Spot> CRYSTAL_SPOTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Den> HOST_DENS = new HashMap<>();
    private static final Map<UUID, Integer> STRAY_TICKS = new HashMap<>();
    private static final Map<UUID, Integer> IDLE_TICKS = new HashMap<>();
    private static final Queue<Joined> JOINED_PLAYERS = new ConcurrentLinkedQueue<>();
    private static @Nullable Den joiningDen;
    private static long tick;

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class,
                event -> JOINED_PLAYERS.add(new Joined((ServerPlayer) event.getEntity(), tick + JOIN_DELAY_TICKS)));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            for (Map<UUID, ?> playerMap : List.of(STRAY_TICKS, IDLE_TICKS, PENDING_HOMES)) playerMap.remove(event.getEntity().getUUID());
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            for (Map<?, ?> playerMap : List.of(PENDING_HOMES, DEN_SPOTS, HOST_DENS, STANDING_SPOTS, CRYSTAL_SPOTS, STRAY_TICKS,
                    IDLE_TICKS)) {
                playerMap.clear();
            }
            JOINED_PLAYERS.clear();
        });
    }

    static void setJoiningDen(@Nullable ServerLevel level, @Nullable BlockPos pos) {
        joiningDen = level == null ? null : new Den(null, level, pos);
    }

    static void rememberHostDen(ServerPlayer host, UUID raidId, ServerLevel level, BlockPos pos) {
        HOST_DENS.put(host.getUUID(), new Den(raidId, level, pos));
    }

    static boolean isInRaid(Level level) {
        return RaidUtils.isRaidDimension(level);
    }

    public static void beforeEntering(ServerPlayer player) {
        try {
            MinecraftServer server = player.level().getServer();
            UUID id = player.getUUID();
            boolean isOutside = !isInRaid(player.level());
            Den hostDen = HOST_DENS.remove(id);
            RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
            boolean isHostOfRaid = hostDen != null && participant != null && hostDen.raidId.equals(participant.raid());
            Den den = null;
            if (joiningDen != null) den = joiningDen;
            else if (isHostOfRaid) den = hostDen;
            Spot spotByCrystal = den == null ? null : findSpotByCrystal(den.level, den.pos);
            if (den != null || isOutside) {
                DEN_SPOTS.remove(id);
                CRYSTAL_SPOTS.remove(id);
            }
            if (spotByCrystal != null) DEN_SPOTS.put(id, spotByCrystal);
            if (den != null) CRYSTAL_SPOTS.put(id, new Spot(den.level.dimension(), Vec3.atBottomCenterOf(den.pos)));
            Spot startSpot;
            if (isOutside) startSpot = new Spot(player.level().dimension(), player.position());
            else startSpot = getSavedHome(player);
            if (isOutside) {
                if (player.onGround() && !player.isPassenger() && !player.isFallFlying()) STANDING_SPOTS.put(id, startSpot);
                else STANDING_SPOTS.remove(id);
            }
            boolean stoodThere = startSpot != null && startSpot.equals(STANDING_SPOTS.get(id));
            PENDING_HOMES.put(id, pickHome(server, id, stoodThere ? startSpot : null, startSpot));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check {}'s return point on entering the raid; keeping Raid Dens' own",
                    player.getName().getString(), e);
        }
    }

    public static void afterEntering(ServerPlayer player) {
        Spot home = PENDING_HOMES.remove(player.getUUID());
        if (home == null) return;
        ((IRaidTeleporter) player).crd_setHomePos(home.pos);
        ((IRaidTeleporter) player).crd_setHomeLevel(home.level.location());
    }

    public static @Nullable Vec3 getCrystalPos(ServerPlayer player) {
        Spot crystal = CRYSTAL_SPOTS.get(player.getUUID());
        if (crystal == null || !crystal.level.equals(player.level().dimension())) return null;
        return crystal.pos;
    }

    public static void preloadHome(ServerPlayer player) {
        Spot home = getSavedHome(player);
        ServerLevel level = null;
        if (home != null) level = player.server.getLevel(home.level);
        if (level == null) return;
        BlockPos pos = BlockPos.containing(home.pos);
        level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(pos), TICKET_RADIUS, pos);
    }

    public static boolean sendHome(ServerPlayer player, String reason) {
        MinecraftServer server = player.level().getServer();
        UUID id = player.getUUID();
        try {
            Spot home = getSavedHome(player);
            Spot target = pickHome(server, id, getSafeStandingSpot(server, id, home), home);
            for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                if (pokemon != null && pokemon.getEntity() != null && !pokemon.getEntity().isRemoved()) pokemon.recall();
            }
            player.stopRiding();
            teleportHome(player, server, target);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't send {} home ({})", player.getName().getString(), reason, e);
            return false;
        }
    }

    private static void teleportHome(ServerPlayer player, MinecraftServer server, Spot target) {
        player.teleportTo(server.getLevel(target.level), target.pos.x, target.pos.y, target.pos.z, player.getYRot(), player.getXRot());
        player.resetFallDistance();
        clearHome(player);
    }

    private static void clearHome(ServerPlayer player) {
        ((IRaidTeleporter) player).crd_clearHome();
        STANDING_SPOTS.remove(player.getUUID());
    }

    private static Spot pickHome(MinecraftServer server, UUID id, @Nullable Spot standingSpot, @Nullable Spot nearbySpot) {
        if (standingSpot != null) return standingSpot;
        Spot safeSpot = nearbySpot == null ? null : findSafeSpot(server, nearbySpot);
        if (safeSpot != null) return safeSpot;
        Spot denSpot = DEN_SPOTS.get(id);
        if (denSpot != null && server.getLevel(denSpot.level) != null) return denSpot;
        return getWorldSpawn(server);
    }

    private static @Nullable Spot getSafeStandingSpot(MinecraftServer server, UUID id, @Nullable Spot home) {
        if (home == null || !home.equals(STANDING_SPOTS.get(id))) return null;
        ServerLevel level = server.getLevel(home.level);
        if (level == null || isInRaid(level)) return null;
        loadChunksAround(level, home.pos);
        if (isClear(level, home.pos)) return home;
        return null;
    }

    private static @Nullable Spot findSafeSpot(MinecraftServer server, Spot spot) {
        ServerLevel level = server.getLevel(spot.level);
        Vec3 pos;
        if (level == null || isInRaid(level)) pos = null;
        else pos = findSafeSpot(level, spot.pos);
        if (pos == null) return null;
        return new Spot(spot.level, pos);
    }

    private static @Nullable Vec3 findSafeSpot(ServerLevel level, Vec3 pos) {
        loadChunksAround(level, pos);
        if (canStandAt(level, pos)) return pos;

        Vec3 safePos = findGround(level, pos, level.getHeight(), MAX_UP);
        if (safePos != null) return safePos;
        List<Vec3> columns = new ArrayList<>();
        for (int[] offset : NEARBY_OFFSETS) {
            columns.add(new Vec3(Mth.floor(pos.x) + offset[0] + 0.5, pos.y, Mth.floor(pos.z) + offset[1] + 0.5));
        }
        for (Vec3 column : columns) {
            safePos = canStandAt(level, column) ? column : findGround(level, column, MAX_DOWN_NEARBY, MAX_UP);
            if (safePos != null) return safePos;
        }

        columns.addFirst(pos);
        for (Vec3 column : columns) {
            int groundY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(column.x), Mth.floor(column.z));
            if (groundY <= level.getMinBuildHeight()) continue;
            safePos = findGround(level, new Vec3(column.x, groundY, column.z), 4, 2 * MAX_UP);
            if (safePos != null) return safePos;
        }
        return null;
    }

    private static Spot getWorldSpawn(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        BlockPos pos = overworld.getSharedSpawnPos();
        int y = overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        if (y <= overworld.getMinBuildHeight()) y = pos.getY();
        return new Spot(Level.OVERWORLD, new Vec3(pos.getX() + 0.5, y, pos.getZ() + 0.5));
    }

    private static @Nullable Spot findSpotByCrystal(ServerLevel level, BlockPos crystal) {
        if (isInRaid(level)) return null;
        for (int[] offset : new int[][]{{0, 2}, {2, 0}, {0, -2}, {-2, 0}, {0, 0}}) {
            Vec3 from = new Vec3(crystal.getX() + offset[0] + 0.5, crystal.getY() + 4, crystal.getZ() + offset[1] + 0.5);
            loadChunksAround(level, from);
            Vec3 ground = findGroundBelow(level, from, 8);
            if (ground != null && ground.y >= crystal.getY() - 3) return new Spot(level.dimension(), ground);
        }
        return null;
    }

    private static void loadChunksAround(ServerLevel level, Vec3 pos) {
        int radius = SEARCH_RADIUS + 1;
        for (int chunkX = Mth.floor(pos.x - radius) >> 4; chunkX <= Mth.floor(pos.x + radius) >> 4; chunkX++) {
            for (int chunkZ = Mth.floor(pos.z - radius) >> 4; chunkZ <= Mth.floor(pos.z + radius) >> 4; chunkZ++) {
                level.getChunk(chunkX, chunkZ);
            }
        }
    }

    private static boolean isWaterAt(ServerLevel level, double x, double y, double z) {
        return level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
    }

    private static boolean canStandAt(ServerLevel level, Vec3 feet) {
        if (!isClear(level, feet) || isWaterAt(level, feet.x, feet.y + 1.6, feet.z)) return false;
        AABB belowFeet = new AABB(feet.x - PLAYER_HALF_WIDTH, feet.y - 0.1, feet.z - PLAYER_HALF_WIDTH, feet.x + PLAYER_HALF_WIDTH,
                feet.y - 0.001, feet.z + PLAYER_HALF_WIDTH);
        return !level.noCollision(belowFeet) || isWaterAt(level, feet.x, feet.y - 0.5, feet.z);
    }

    private static boolean isClear(ServerLevel level, Vec3 feet) {
        if (feet.y < level.getMinBuildHeight() || feet.y + PLAYER_HEIGHT > level.getMaxBuildHeight()) return false;
        AABB body = new AABB(feet.x - PLAYER_HALF_WIDTH, feet.y + 0.001, feet.z - PLAYER_HALF_WIDTH, feet.x + PLAYER_HALF_WIDTH,
                feet.y + PLAYER_HEIGHT, feet.z + PLAYER_HALF_WIDTH);
        if (!level.noCollision(body)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(body.minX), Mth.floor(feet.y - 0.5), Mth.floor(body.minZ), Mth.floor(body.maxX),
                Mth.floor(body.maxY), Mth.floor(body.maxZ))) {
            if (isDangerous(level.getBlockState(pos))) return false;
        }
        return true;
    }

    private static @Nullable Vec3 findGround(ServerLevel level, Vec3 from, int maxDown, int maxUp) {
        Vec3 pos = findGroundBelow(level, from, maxDown);
        if (pos != null) return pos;
        return findGroundAbove(level, from, maxUp);
    }

    private static @Nullable Vec3 findGroundBelow(ServerLevel level, Vec3 from, int maxDown) {
        int start = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(from.y));
        int end = Math.max(level.getMinBuildHeight(), start - maxDown);
        for (int y = start; y >= end; y--) {
            BlockPos pos = BlockPos.containing(from.x, y, from.z);
            BlockState state = level.getBlockState(pos);
            if (isDangerous(state)) return null;
            VoxelShape shape = state.getCollisionShape(level, pos);
            boolean isWater = shape.isEmpty() && state.getFluidState().is(FluidTags.WATER);
            if (shape.isEmpty() && !isWater) continue;
            if (isWater && level.getFluidState(pos.above()).is(FluidTags.WATER)) return null;
            Vec3 spot = new Vec3(from.x, isWater ? y + 1 : y + shape.max(Direction.Axis.Y), from.z);
            if ((isWater || spot.y <= from.y + 1.0E-4) && canStandAt(level, spot)) return spot;
            if (isWater || Block.isShapeFullBlock(shape)) return null;
        }
        return null;
    }

    private static @Nullable Vec3 findGroundAbove(ServerLevel level, Vec3 from, int maxUp) {
        int start = Math.max(level.getMinBuildHeight(), Mth.floor(from.y));
        int end = Math.min(level.getMaxBuildHeight() - 3, start + maxUp);
        for (int y = start; y <= end; y++) {
            BlockPos pos = BlockPos.containing(from.x, y, from.z);
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            boolean isWaterSurface = state.getFluidState().is(FluidTags.WATER) && !level.getFluidState(pos.above()).is(FluidTags.WATER);
            if (shape.isEmpty() && !isWaterSurface) continue;
            Vec3 spot = new Vec3(from.x, shape.isEmpty() ? y + 1 : y + shape.max(Direction.Axis.Y), from.z);
            if (spot.y > from.y + 1.0E-4 && canStandAt(level, spot)) return spot;
        }
        return null;
    }

    private static boolean isDangerous(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS)
                || state.is(Blocks.LAVA) || state.is(Blocks.POWDER_SNOW) || state.getFluidState().is(FluidTags.LAVA);
    }

    private static int[][] createNearbyOffsets() {
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) if (dx != 0 || dz != 0) offsets.add(new int[]{dx, dz});
        }
        offsets.sort(Comparator.comparingInt(offset -> offset[0] * offset[0] + offset[1] * offset[1]));
        return offsets.toArray(new int[0][]);
    }

    private static void tick(MinecraftServer server) {
        tick++;
        while (!JOINED_PLAYERS.isEmpty() && JOINED_PLAYERS.peek().checkTick <= tick) {
            ServerPlayer player = JOINED_PLAYERS.poll().player;
            if (!player.hasDisconnected() && !player.isRemoved()) onJoined(player);
        }

        if (tick % 20 != 0) return;

        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            UUID id = player.getUUID();
            tickIdle(player);
            if (StandardDens.isInStandardDen(player) || !hasStrayed(player) || MegaRaids.isHeld(player)) {
                STRAY_TICKS.remove(id);
                continue;
            }
            int strayTicks = STRAY_TICKS.merge(id, 20, Integer::sum);
            if (strayTicks < STRAY_LIMIT_TICKS) continue;
            STRAY_TICKS.remove(id);
            sendHome(player, "in the raid dimension with no raid of theirs for " + strayTicks / 20 + " s");
        }
    }

    private static boolean hasStrayed(ServerPlayer player) {
        return isInRaid(player.level()) && !player.isSpectator() && !player.isCreative() && !SvRaidWin.isRaiding(player)
                && SvRaidAccess.getRaidOf(player) == null;
    }

    private static void tickIdle(ServerPlayer player) {
        UUID id = player.getUUID();
        RaidInstance raid = null;
        if (isInRaid(player.level()) && !player.isSpectator() && !player.isCreative()) raid = SvRaidAccess.getRaidOf(player);
        if (raid == null || !SvRaidAccess.isInOurDen(raid) || StandardDens.isStandard(raid) || MegaRaids.isHeld(player)
                || SvRaidWin.isWinning(player) || SvRaidTimer.isBusy(player, raid)) {
            IDLE_TICKS.remove(id);
            return;
        }
        boolean isRaidGoing = SvRaidTimer.canContinue(player) && !raid.session().hasFailed(player);
        if (IDLE_TICKS.merge(id, 20, Integer::sum) < (isRaidGoing ? IDLE_LIMIT_TICKS : IDLE_LIMIT_WHEN_OVER_TICKS)) return;
        IDLE_TICKS.remove(id);
        SvRaidTimer.handleStranded(player, raid, isRaidGoing);
    }

    private static void onJoined(ServerPlayer player) {
        if (StandardDens.takeLeftInside(player)) return;

        try {
            if (isInRaid(player.level())) {
                if (hasStrayed(player)) sendHome(player, "joined in the raid dimension with no raid of theirs");
                return;
            }
            Spot savedHome = getSavedHome(player);
            if (savedHome == null) return;
            MinecraftServer server = player.level().getServer();
            Spot currentSpot = new Spot(player.level().dimension(), player.position());
            boolean isAtSavedHome = currentSpot.level.equals(savedHome.level) && currentSpot.pos.distanceToSqr(savedHome.pos) < 0.01;
            Spot target = pickHome(server, player.getUUID(), isAtSavedHome ? getSafeStandingSpot(server, player.getUUID(), savedHome) : null,
                    currentSpot);
            if (target.equals(currentSpot)) clearHome(player);
            else teleportHome(player, server, target);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check where {} logged back in", player.getName().getString(), e);
        }
    }

    private static @Nullable Spot getSavedHome(ServerPlayer player) {
        Vec3 pos = ((RaidHomeAccessor) player).raid_den_plus$getHomePos();
        ResourceLocation level = ((RaidHomeAccessor) player).raid_den_plus$getHomeLevel();
        if (pos == null) return null;
        return new Spot(level == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, level), pos);
    }
}
