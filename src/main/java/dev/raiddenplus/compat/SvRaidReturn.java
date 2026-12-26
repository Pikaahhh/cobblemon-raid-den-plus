package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.util.IRaidTeleporter;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidHomeAccessor;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Gets every raider home from a raid den, whichever way they leave, to exactly where they stood when they went in, host or joiner
 * alike. */
public final class SvRaidReturn {
    private static final String RAID_DIMENSION = "cobblemonraiddens:raid_dimension";
    private static final int GRACE = 100;
    private static final int JOIN_DELAY = 2;
    private static final int UP = 8;
    private static final int AROUND = 3;
    private static final int NEAR_DOWN = 16;
    private static final int WARM = 4;
    private static final double HALF = 0.299;
    private static final double TALL = 1.8;
    private static final int[][] RING = ring(AROUND);

    record Spot(ResourceKey<Level> level, Vec3 pos) {
        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s (%.1f, %.1f, %.1f)", level.location(), pos.x, pos.y, pos.z);
        }
    }

    record Found(Spot spot, String how) {
    }

    private static final Map<UUID, Spot> PENDING = new HashMap<>();
    private static final Map<UUID, Spot> DEN = new ConcurrentHashMap<>();
    private static final Map<UUID, Spot> STOOD = new ConcurrentHashMap<>();
    private static final Map<UUID, Spot> CRYSTAL = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> STRAY = new HashMap<>();
    private static final int IDLE_ON = 1500;
    private static final int IDLE_OVER = 200;
    private static final Map<UUID, Integer> IDLE = new HashMap<>();
    private static final Queue<Joined> JOINED = new ArrayDeque<>();
    private static @Nullable ServerLevel denLevel;
    private static @Nullable BlockPos denPos;

    private record Later(UUID raid, ServerLevel level, BlockPos pos) {
    }

    private static final Map<UUID, Later> LATER = new HashMap<>();
    private static long tick;

    private record Joined(ServerPlayer player, long at) {
    }

    private SvRaidReturn() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            synchronized (JOINED) {
                JOINED.add(new Joined((ServerPlayer) event.getEntity(), tick + JOIN_DELAY));
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            STRAY.remove(event.getEntity().getUUID());
            IDLE.remove(event.getEntity().getUUID());
            PENDING.remove(event.getEntity().getUUID());
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            PENDING.clear();
            DEN.clear();
            LATER.clear();
            STOOD.clear();
            CRYSTAL.clear();
            STRAY.clear();
            IDLE.clear();
            synchronized (JOINED) {
                JOINED.clear();
            }
        });
    }

    static void denAt(@Nullable ServerLevel level, @Nullable BlockPos pos) {
        denLevel = level;
        denPos = pos;
    }

    static void denLater(ServerPlayer host, UUID raid, ServerLevel level, BlockPos pos) {
        LATER.put(host.getUUID(), new Later(raid, level, pos));
    }

    static boolean inRaid(Level level) {
        return level.dimension().location().toString().equals(RAID_DIMENSION);
    }

    public static void entering(ServerPlayer player) {
        try {
            MinecraftServer server = player.level().getServer();
            UUID id = player.getUUID();
            boolean here = !inRaid(player.level());
            ServerLevel atLevel = denLevel;
            BlockPos atPos = denPos;
            Later later = LATER.remove(id);
            RaidJoinHelper.Participant in = RaidJoinHelper.getParticipant(player);
            if (atLevel == null && later != null && in != null && later.raid().equals(in.raid())) {
                atLevel = later.level();
                atPos = later.pos();
            }
            if (atLevel != null && atPos != null) {
                Spot den = denSpot(atLevel, atPos);
                if (den != null) {
                    DEN.put(id, den);
                } else {
                    DEN.remove(id);
                }
                CRYSTAL.put(id, new Spot(atLevel.dimension(), Vec3.atBottomCenterOf(atPos)));
            } else if (here) {
                CRYSTAL.remove(id);
                DEN.remove(id);
            }
            Spot from = here ? new Spot(player.level().dimension(), player.position()) : rawHome(player);
            boolean standing = here && player.onGround() && !player.isPassenger() && !player.isFallFlying();
            Found safe = from == null ? null : safe(server, from);
            if (standing) {
                STOOD.put(id, from);
            } else if (here) {
                STOOD.remove(id);
            }
            boolean stoodThere = standing || !here && from != null && from.equals(STOOD.get(id));
            if (stoodThere && (safe == null || !safe.spot().equals(from))) {
                safe = new Found(from,
                        "where they stood on the ground, kept as it is" + (safe == null ? "; nothing near it passed the check"
                                : "; the check alone would have picked " + safe.spot() + ", " + safe.how()));
            }
            if (safe == null) {
                safe = fallback(server, id, from == null ? "no home outside the raid dimension" : "nothing safe near it");
            }
            PENDING.put(id, safe.spot());
            RaidDenPlus.LOGGER.debug("{} goes into a raid from {} ({}): home kept as {} ({})", player.getName().getString(), from,
                    !here ? "already in the raid dimension" : standing ? "on the ground" : "not on the ground", safe.spot(), safe.how());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check {}'s return point on entering the raid; keeping Raid Dens' own",
                    player.getName().getString(), e);
        }
    }

    public static void entered(ServerPlayer player) {
        Spot safe = PENDING.remove(player.getUUID());
        if (safe != null) setHome(player, safe);
    }

    public static @Nullable Vec3 den(ServerPlayer player) {
        Spot at = CRYSTAL.get(player.getUUID());
        return at == null || !at.level().equals(player.level().dimension()) ? null : at.pos();
    }

    public static void warm(ServerPlayer player) {
        Spot home = rawHome(player);
        ServerLevel level = home == null ? null : player.server.getLevel(home.level());
        if (level == null) return;
        BlockPos at = BlockPos.containing(home.pos());
        level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(at), WARM, at);
    }

    public static boolean home(ServerPlayer player, String why) {
        MinecraftServer server = player.level().getServer();
        UUID id = player.getUUID();
        try {
            Spot home = rawHome(player);
            Found to = stood(server, id, home);
            if (to == null && home != null) to = safe(server, home);
            if (to == null) {
                to = fallback(server, id,
                        home == null ? "Raid Dens had no home for them" : "nothing safe within " + AROUND + " blocks of " + home);
            }
            ServerLevel level = server.getLevel(to.spot().level());
            if (level == null) {
                to = new Found(spawn(server), "the world spawn (the home's level is gone)");
                level = server.overworld();
            }
            Vec3 at = to.spot().pos();
            for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                if (pokemon != null && pokemon.getEntity() != null && !pokemon.getEntity().isRemoved()) pokemon.recall();
            }
            player.stopRiding();
            player.teleportTo(level, at.x, at.y, at.z, player.getYRot(), player.getXRot());
            player.resetFallDistance();
            clearHome(player);
            STOOD.remove(id);
            RaidDenPlus.LOGGER.debug("{} sent home ({}): {} ({}){}", player.getName().getString(), why, to.spot(), to.how(),
                    home == null || to.spot().equals(home) ? "" : "; where they went into the raid: " + home);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't send {} home ({})", player.getName().getString(), why, e);
            return false;
        }
    }

    private static @Nullable Found safe(MinecraftServer server, Spot spot) {
        ServerLevel level = server.getLevel(spot.level());
        if (level == null || inRaid(level)) return null;
        ResourceKey<Level> key = spot.level();
        Vec3 pos = spot.pos();
        load(level, pos);
        if (standable(level, pos)) return new Found(spot, "exactly where they were");
        Vec3 at = down(level, pos, Integer.MAX_VALUE);
        if (at != null)
            return new Found(new Spot(key, at), String.format(Locale.ROOT, "the ground %.1f under where they were", pos.y - at.y));
        at = up(level, pos, UP);
        if (at != null) return new Found(new Spot(key, at), String.format(Locale.ROOT, "stepped up %.1f out of a block", at.y - pos.y));
        int bx = Mth.floor(pos.x);
        int bz = Mth.floor(pos.z);
        for (int[] off : RING) {
            Vec3 column = new Vec3(bx + off[0] + 0.5, pos.y, bz + off[1] + 0.5);
            at = standable(level, column) ? column : down(level, column, NEAR_DOWN);
            if (at == null) at = up(level, column, UP);
            if (at != null)
                return new Found(new Spot(key, at), String.format(Locale.ROOT, "a column %d, %d off where they were", off[0], off[1]));
        }
        for (int i = -1; i < RING.length; i++) {
            double x = i < 0 ? pos.x : bx + RING[i][0] + 0.5;
            double z = i < 0 ? pos.z : bz + RING[i][1] + 0.5;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
            if (top <= level.getMinBuildHeight()) continue;
            Vec3 ground = new Vec3(x, top, z);
            at = down(level, ground, 4);
            if (at == null) at = up(level, ground, 2 * UP);
            if (at != null) return new Found(new Spot(key, at), i < 0 ? "the top of the ground at that x/z"
                    : String.format(Locale.ROOT, "the top of the ground %d, %d off where they were", RING[i][0], RING[i][1]));
        }
        return null;
    }

    private static @Nullable Found stood(MinecraftServer server, UUID id, @Nullable Spot home) {
        if (home == null || !home.equals(STOOD.get(id))) return null;
        ServerLevel level = server.getLevel(home.level());
        if (level == null || inRaid(level)) return null;
        load(level, home.pos());
        return clear(level, home.pos()) ? new Found(home, "exactly where they stood going in") : null;
    }

    private static Found fallback(MinecraftServer server, UUID id, String why) {
        Spot den = DEN.get(id);
        if (den != null && server.getLevel(den.level()) != null) return new Found(den, why + ": the den they joined at");
        return new Found(spawn(server), why + ": the world spawn");
    }

    private static Spot spawn(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        BlockPos at = overworld.getSharedSpawnPos();
        int y = overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        if (y <= overworld.getMinBuildHeight()) y = at.getY();
        return new Spot(Level.OVERWORLD, new Vec3(at.getX() + 0.5, y, at.getZ() + 0.5));
    }

    private static @Nullable Spot denSpot(ServerLevel level, BlockPos crystal) {
        if (inRaid(level)) return null;
        int[][] offsets = {{0, 2}, {2, 0}, {0, -2}, {-2, 0}, {0, 0}};
        for (int[] off : offsets) {
            Vec3 from = new Vec3(crystal.getX() + off[0] + 0.5, crystal.getY() + 4, crystal.getZ() + off[1] + 0.5);
            load(level, from);
            Vec3 ground = down(level, from, 8);
            if (ground != null && ground.y >= crystal.getY() - 3) return new Spot(level.dimension(), ground);
        }
        return null;
    }

    private static void load(ServerLevel level, Vec3 pos) {
        int reach = AROUND + 1;
        for (int cx = Mth.floor(pos.x - reach) >> 4; cx <= Mth.floor(pos.x + reach) >> 4; cx++) {
            for (int cz = Mth.floor(pos.z - reach) >> 4; cz <= Mth.floor(pos.z + reach) >> 4; cz++) {
                level.getChunk(cx, cz);
            }
        }
    }

    private static boolean standable(ServerLevel level, Vec3 feet) {
        if (!clear(level, feet)) return false;
        if (level.getFluidState(BlockPos.containing(feet.x, feet.y + 1.6, feet.z)).is(FluidTags.WATER)) return false;
        AABB under = new AABB(feet.x - HALF, feet.y - 0.1, feet.z - HALF, feet.x + HALF, feet.y - 0.001, feet.z + HALF);
        return !level.noCollision(under) || level.getFluidState(BlockPos.containing(feet.x, feet.y - 0.5, feet.z)).is(FluidTags.WATER);
    }

    private static boolean clear(ServerLevel level, Vec3 feet) {
        if (feet.y < level.getMinBuildHeight() || feet.y + TALL > level.getMaxBuildHeight()) return false;
        AABB body = new AABB(feet.x - HALF, feet.y + 0.001, feet.z - HALF, feet.x + HALF, feet.y + TALL, feet.z + HALF);
        if (!level.noCollision(body)) return false;
        for (BlockPos at : BlockPos.betweenClosed(Mth.floor(body.minX), Mth.floor(feet.y - 0.5), Mth.floor(body.minZ), Mth.floor(body.maxX),
                Mth.floor(body.maxY), Mth.floor(body.maxZ))) {
            BlockState state = level.getBlockState(at);
            if (dangerous(state) || state.getFluidState().is(FluidTags.LAVA)) return false;
        }
        return true;
    }

    private static @Nullable Vec3 down(ServerLevel level, Vec3 from, int maxDown) {
        int x = Mth.floor(from.x);
        int z = Mth.floor(from.z);
        int start = Math.min(level.getMaxBuildHeight() - 1, Mth.floor(from.y));
        int end = maxDown == Integer.MAX_VALUE ? level.getMinBuildHeight() : Math.max(level.getMinBuildHeight(), start - maxDown);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = start; y >= end; y--) {
            at.set(x, y, z);
            BlockState state = level.getBlockState(at);
            if (state.getFluidState().is(FluidTags.LAVA) || dangerous(state)) return null;
            VoxelShape shape = state.getCollisionShape(level, at);
            if (!shape.isEmpty()) {
                boolean whole = Block.isShapeFullBlock(shape);
                double feet = y + shape.max(Direction.Axis.Y);
                if (feet > from.y + 1.0E-4) {
                    if (whole) return null;
                    continue;
                }
                Vec3 spot = new Vec3(from.x, feet, from.z);
                if (standable(level, spot)) return spot;
                if (whole) return null;
                continue;
            }
            if (state.getFluidState().is(FluidTags.WATER)) {
                if (level.getFluidState(at.above()).is(FluidTags.WATER)) return null;
                Vec3 spot = new Vec3(from.x, y + 1, from.z);
                return standable(level, spot) ? spot : null;
            }
        }
        return null;
    }

    private static @Nullable Vec3 up(ServerLevel level, Vec3 from, int maxUp) {
        int x = Mth.floor(from.x);
        int z = Mth.floor(from.z);
        int start = Math.max(level.getMinBuildHeight(), Mth.floor(from.y));
        int end = Math.min(level.getMaxBuildHeight() - 3, start + maxUp);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = start; y <= end; y++) {
            at.set(x, y, z);
            BlockState state = level.getBlockState(at);
            VoxelShape shape = state.getCollisionShape(level, at);
            double feet;
            if (!shape.isEmpty()) {
                feet = y + shape.max(Direction.Axis.Y);
            } else if (state.getFluidState().is(FluidTags.WATER) && !level.getFluidState(at.above()).is(FluidTags.WATER)) {
                feet = y + 1;
            } else {
                continue;
            }
            if (feet <= from.y + 1.0E-4) continue;
            Vec3 spot = new Vec3(from.x, feet, from.z);
            if (standable(level, spot)) return spot;
        }
        return null;
    }

    private static boolean dangerous(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS)
                || state.is(Blocks.LAVA) || state.is(Blocks.POWDER_SNOW);
    }

    private static int[][] ring(int reach) {
        List<int[]> out = new ArrayList<>();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                if (dx != 0 || dz != 0) out.add(new int[]{dx, dz});
            }
        }
        out.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        return out.toArray(new int[0][]);
    }

    private static void tick(MinecraftServer server) {
        tick++;
        while (true) {
            Joined next;
            synchronized (JOINED) {
                next = JOINED.peek();
                if (next == null || next.at() > tick) break;
                JOINED.poll();
            }
            ServerPlayer player = next.player();
            if (!player.hasDisconnected() && !player.isRemoved()) joined(player);
        }
        if (tick % 20 != 0) return;
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            UUID id = player.getUUID();
            idle(player);
            if (!inRaid(player.level()) || StandardDens.at(player) || player.isSpectator() || player.isCreative()
                    || SvRaidWin.raiding(player) || SvRaidAccess.raidOf(player) != null || MegaRaids.holds(player)) {
                STRAY.remove(id);
                continue;
            }
            int ticks = STRAY.merge(id, 20, Integer::sum);
            if (ticks < GRACE) continue;
            STRAY.remove(id);
            home(player, "in the raid dimension with no raid of theirs for " + ticks / 20 + " s");
        }
    }

    private static void idle(ServerPlayer player) {
        UUID id = player.getUUID();
        RaidInstance raid = inRaid(player.level()) && !player.isSpectator() && !player.isCreative() ? SvRaidAccess.raidOf(player) : null;
        if (raid == null || !SvRaidAccess.ours(raid) || StandardDens.is(raid) || MegaRaids.holds(player) || SvRaidWin.winning(player)
                || SvRaidTimer.busy(player, raid)) {
            IDLE.remove(id);
            return;
        }
        boolean on = SvRaidTimer.goesOn(player) && !raid.session().hasFailed(player);
        if (IDLE.merge(id, 20, Integer::sum) < (on ? IDLE_ON : IDLE_OVER)) return;
        IDLE.remove(id);
        SvRaidTimer.stranded(player, raid, on);
    }

    private static void joined(ServerPlayer player) {
        if (StandardDens.leftInside(player)) return;
        try {
            if (inRaid(player.level())) {
                if (player.isSpectator() || player.isCreative() || SvRaidWin.raiding(player) || SvRaidAccess.raidOf(player) != null) return;
                home(player, "joined in the raid dimension with no raid of theirs");
                return;
            }
            Spot saved = rawHome(player);
            if (saved == null) return;
            ServerLevel level = (ServerLevel) player.level();
            MinecraftServer server = level.getServer();
            UUID id = player.getUUID();
            Spot here = new Spot(level.dimension(), player.position());
            Found to = here.pos().distanceToSqr(saved.pos()) < 0.01 && here.level().equals(saved.level()) ? stood(server, id, saved) : null;
            if (to == null) to = safe(server, here);
            if (to == null) to = fallback(server, id, "nothing safe within " + AROUND + " blocks");
            if (!to.spot().equals(here)) {
                ServerLevel there = server.getLevel(to.spot().level());
                if (there == null) {
                    to = new Found(spawn(server), "the world spawn (the level is gone)");
                    there = server.overworld();
                }
                Vec3 at = to.spot().pos();
                player.teleportTo(there, at.x, at.y, at.z, player.getYRot(), player.getXRot());
                player.resetFallDistance();
            }
            RaidDenPlus.LOGGER.debug("{} came back from a raid at their home {}: {} ({})", player.getName().getString(), here, to.spot(),
                    to.how());
            STOOD.remove(id);
            clearHome(player);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't check where {} logged back in", player.getName().getString(), e);
        }
    }

    private static @Nullable Spot rawHome(ServerPlayer player) {
        RaidHomeAccessor home = (RaidHomeAccessor) player;
        Vec3 pos = home.raid_den_plus$getHomePos();
        ResourceLocation level = home.raid_den_plus$getHomeLevel();
        if (pos == null) return null;
        return new Spot(ResourceKey.create(Registries.DIMENSION, level == null ? Level.OVERWORLD.location() : level), pos);
    }

    private static void setHome(ServerPlayer player, Spot spot) {
        ((IRaidTeleporter) player).crd_setHomePos(spot.pos());
        ((IRaidTeleporter) player).crd_setHomeLevel(spot.level().location());
    }

    private static void clearHome(ServerPlayer player) {
        ((IRaidTeleporter) player).crd_clearHome();
    }
}
