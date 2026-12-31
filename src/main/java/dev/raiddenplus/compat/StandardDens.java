package dev.raiddenplus.compat;

import com.google.gson.JsonObject;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.ModBlocks;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.*;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import com.necro.raid.dens.common.registry.generator.RaidGenerator;
import com.necro.raid.dens.common.reloaders.*;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidCrystalResetAccessor;
import dev.raiddenplus.compat.mixin.RaidRegistryTagsAccessor;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.maps.DenKind;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

// Loads Raid Dens' own bosses next to ours. Bosses from other packs get a copy that we don't touch
public final class StandardDens {
    public static final String KEY = "raid_den_plus_standard";
    private static final String TWIN_PREFIX = KEY + "/";
    private static final String RAID_DENS = "cobblemonraiddens";

    public interface Marked {
        boolean raid_den_plus$standard();
    }

    public record InsideDenPacket(boolean standard) implements CustomPacketPayload {
        public static final Type<InsideDenPacket> TYPE = new Type<>(RaidDenPlus.id("standard_den"));
        public static final StreamCodec<ByteBuf, InsideDenPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, InsideDenPacket::standard,
                InsideDenPacket::new);

        @Override public Type<InsideDenPacket> type() { return TYPE; }
    }

    private static volatile @Nullable MinecraftServer server;
    private static volatile boolean loaded;
    private static volatile Set<ResourceLocation> standardBosses = Set.of();
    private static volatile BitSet standardIndices = new BitSet();

    private static final Map<ResourceLocation, JsonObject> HELD_FILES = new LinkedHashMap<>();
    private static final Set<ResourceLocation> GENERATED = new HashSet<>();
    private static final Set<ResourceLocation> BOSSES_WITH_FILES = new HashSet<>();
    private static final ThreadLocal<Boolean> PICKING = ThreadLocal.withInitial(() -> false);
    private static final Map<UUID, OtherDens.Den> DENS = new ConcurrentHashMap<>();
    private static final Set<UUID> PLAYERS_TOLD = new HashSet<>();
    private static final Set<UUID> LEFT_INSIDE = new HashSet<>();

    private static volatile boolean clientInside;
    private static boolean loadingBoth;
    private static boolean loadingForCommand;

    public static void register() {
        Packets.registerToClient(InsideDenPacket.TYPE, InsideDenPacket.CODEC);
        if (DevBuild.isDevBuild()) StandardDensDev.register();
        NeoForge.EVENT_BUS.addListener(ServerAboutToStartEvent.class, event -> server = event.getServer());
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
            if (!loaded && needsStandardBosses()) reloadBosses();
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            server = null;
            clearBosses();
            DENS.clear();
            PLAYERS_TOLD.clear();
            LEFT_INSIDE.clear();
        });

        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            if (RaidUtils.isRaidDimension(player.server.getLevel(event.getFrom()))
                    && !RaidUtils.isRaidDimension(player.server.getLevel(event.getTo()))) sendInside(player, false);
        });

        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            PLAYERS_TOLD.remove(player.getUUID());
            if (isInStandardDen(player)) LEFT_INSIDE.add(player.getUUID());
        });
    }

    private static void clearBosses() {
        loaded = false;
        standardBosses = Set.of();
        standardIndices = new BitSet();
    }

    public static boolean isStandard(@Nullable ResourceLocation boss) {
        return boss != null && standardBosses.contains(boss);
    }

    public static boolean isStandard(@Nullable RaidBoss boss) {
        return boss != null && isStandard(boss.getId());
    }

    public static boolean isStandard(@Nullable BlockEntity crystal) {
        if (!(crystal instanceof RaidCrystalBlockEntity den)) return false;
        if (den.getLevel() != null && den.getLevel().isClientSide()) return ((Marked) den).raid_den_plus$standard();
        return isStandard(den.getRaidBossLocation());
    }

    public static boolean isStandard(@Nullable RaidSession raid) {
        return raid != null && isStandard(raid.boss());
    }

    public static boolean isStandard(@Nullable RaidInstance raid) {
        return raid != null && isStandard(raid.session());
    }

    public static boolean isInStandardDen(Level level, @Nullable Vec3 pos) {
        if (level.isClientSide()) return clientInside && RaidUtils.isRaidDimension(level);
        if (pos == null || DENS.isEmpty() || !RaidUtils.isRaidDimension(level)) return false;
        return OtherDens.findKind(DENS, Math.round(pos.x / 2000) * 2000, Math.round(pos.z / 2000) * 2000) != null;
    }

    public static boolean isInStandardDen(Entity entity) {
        return isInStandardDen(entity.level(), entity.position());
    }

    // A higher percentage keeps the dens that were already standard
    public static boolean isStandardSpot(BlockPos pos, int percentage) {
        long hash = pos.getX() * 0xFF51AFD7ED558CCDL + pos.getZ() * 0xC4CEB9FE1A85EC53L;
        hash ^= hash >>> 32;
        hash *= 0x87C37B91114253D5L;
        hash ^= hash >>> 29;
        hash *= 0x4CF5AD432745937FL;
        hash ^= hash >>> 31;
        // The even half goes first because preserveStandardRaids used to pick those
        int place = Math.floorMod(hash >> 1, 50) + (hash % 2 == 0 ? 0 : 50);
        return place < percentage;
    }

    public static boolean isStandardNext(DenRecords records, BlockPos pos, boolean natural) {
        if (!loaded) return false;
        DenKind keptKind = records.getKeptKind(pos);
        if (keptKind != null) return keptKind == DenKind.STANDARD;
        return natural && isStandardSpot(records.getFirstSpot(pos), RaidRules.originalRaidSplitPercentage(server));
    }

    public static boolean shouldTurnStandard(ServerLevel level, BlockPos pos, @Nullable BlockEntity crystal, BlockState state) {
        return loaded && crystal instanceof RaidCrystalBlockEntity den && !den.isInProgress() && isNatural(state)
                && DenRecords.get(level).getNextBoss(pos) == null && isStandardNext(DenRecords.get(level), pos, true)
                && isResetDue(level, den, state) && !keepsBoss(den, state) && !SvRaidLobby.hasLobby(den);
    }

    public static boolean shouldTurnStandard(ServerLevel level, DenRecords records, BlockPos pos) {
        if (!isStandardNext(records, pos, !records.isPlacedByPlayer(pos))) return false;
        long resetAt = records.getChangesAt(pos);
        return resetAt >= 0 && level.getGameTime() >= resetAt;
    }

    public static BlockState createCrystalState(ServerLevel level) {
        RaidCycleMode mode = CobblemonRaidDens.CONFIG.cycle_mode;
        BlockState state = ModBlocks.RAID_CRYSTAL_BLOCK.value().defaultBlockState()
                .setValue(RaidCrystalBlock.RAID_TYPE, mode.canCycleType() ? RaidType.NORMAL : RaidType.getRandom(level.getRandom()));
        if (mode.canCycleTier()) return state;
        return state.setValue(RaidCrystalBlock.RAID_TIER, RaidTier.getWeightedRandom(level.getRandom(), level));
    }

    public static boolean isNatural(BlockState state) {
        return state.hasProperty(RaidCrystalBlock.IS_NATURAL) && state.getValue(RaidCrystalBlock.IS_NATURAL);
    }

    private static boolean canReset(BlockState state) {
        return state.getValue(RaidCrystalBlock.CAN_RESET) && CobblemonRaidDens.CONFIG.reset_time > 0;
    }

    public static boolean isResetDue(Level level, RaidCrystalBlockEntity crystal, BlockState state) {
        ResourceLocation boss = crystal.getRaidBossLocation();
        if (boss == null || !CustomRaidRegistries.RAID_REGISTRY.exists(boss)) return true;
        if (!canReset(state)) return false;
        RaidResetContext lastReset = ((RaidCrystalResetAccessor) crystal).raid_den_plus$getLastReset();
        return lastReset == null || lastReset.shouldReset(level.getGameTime()) || crystal.getTicksUntilNextReset() == 0;
    }

    public static boolean keepsBoss(RaidCrystalBlockEntity crystal, BlockState state) {
        RaidCycleMode mode = state.getValue(RaidCrystalBlock.CYCLE_MODE);
        if (mode == RaidCycleMode.CONFIG) mode = CobblemonRaidDens.CONFIG.cycle_mode;
        return mode == RaidCycleMode.NONE && crystal.getRaidBossLocation() != null
                && CustomRaidRegistries.RAID_REGISTRY.exists(crystal.getRaidBossLocation());
    }

    public static boolean onBossGenerating(Level level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        if (!loaded || !(level instanceof ServerLevel serverLevel)) return false;
        boolean wasStandard = isStandard(crystal);
        boolean standard = wasStandard;
        if (isResetDue(serverLevel, crystal, state) && !SvRaidLobby.hasLobby(crystal)) {
            standard = isStandardNext(DenRecords.get(serverLevel), pos, isNatural(state));
            if (keepsBoss(crystal, state)) {
                PICKING.set(wasStandard && standard);
                return wasStandard && !standard;
            }
        }
        PICKING.set(standard);
        return false;
    }

    public static void onWish(@Nullable BlockEntity crystal) { PICKING.set(isStandard(crystal)); }
    public static void stopPicking() { PICKING.remove(); }
    public static boolean isPickingStandard() { return loaded && PICKING.get(); }

    public static void onBossSet(RaidCrystalBlockEntity crystal) {
        if (!loaded || !(crystal.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        if (isStandard(crystal)) {
            recordDen(level, crystal);
            return;
        }
        DenRecords.get(level).setStandardUntil(crystal.getBlockPos(), null);
        MapDens.addIfMissing(level, crystal);
    }

    public static void recordDen(ServerLevel level, RaidCrystalBlockEntity crystal) {
        DenRecords.get(level).setStandardUntil(crystal.getBlockPos(), getNextReset(level, crystal));
        SvRaidTypes.cancelRoll(crystal);
        MapDens.removeDen(level, crystal.getBlockPos());
    }

    private static long getNextReset(ServerLevel level, RaidCrystalBlockEntity crystal) {
        if (canReset(crystal.getBlockState())) return level.getGameTime() + crystal.getTicksUntilNextReset();
        return -1;
    }

    private static void tick(MinecraftServer runningServer) {
        if (runningServer.getTickCount() % 20 != 0) return;

        for (ServerLevel level : runningServer.getAllLevels()) {
            DenRecords records = DenRecords.get(level);
            for (BlockPos pos : List.copyOf(records.getStandardUntil().keySet())) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk == null) continue;
                if (chunk.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal && isStandard(crystal)) {
                    long nextReset = getNextReset(level, crystal);
                    long recordedReset = records.getStandardUntil().get(pos);
                    if (nextReset < 0 != recordedReset < 0 || Math.abs(nextReset - recordedReset) > 200) {
                        records.setStandardUntil(pos, nextReset);
                    }
                } else {
                    records.setStandardUntil(pos, null);
                }
            }
        }
    }

    public static boolean holdBossFile(ResourceLocation key, JsonObject json) {
        if (key.getNamespace().equals(RaidDenPlus.NAMESPACE)) return false;
        boolean fromRaidDens = key.getNamespace().equals(RAID_DENS);
        HELD_FILES.put(key, fromRaidDens ? json : json.deepCopy());
        return fromRaidDens;
    }

    public static void clearHeldBosses() {
        HELD_FILES.clear();
        BOSSES_WITH_FILES.clear();
        GENERATED.clear();
    }

    // Loading both sets is slower so it's skipped when nothing needs the standard ones
    private static boolean needsStandardBosses() {
        MinecraftServer runningServer = server;
        if (runningServer == null) return false;
        if (loadingForCommand || RaidRules.originalRaidSplitPercentage(runningServer) > 0) return true;
        if (List.copyOf(RaidHelper.ACTIVE_RAIDS.values()).stream().anyMatch(StandardDens::isStandard)) return true;
        for (ServerLevel level : runningServer.getAllLevels()) {
            DenRecords records = DenRecords.get(level);
            if (records.hasKeptStandard() || records.isStandardWaiting(level.getGameTime())) return true;
        }
        return false;
    }

    public static void readHeldBosses() {
        loadingBoth = needsStandardBosses();
        if (loadingBoth) {
            Map<ResourceLocation, Set<ResourceLocation>> tags = ((RaidRegistryTagsAccessor) CustomRaidRegistries.RAID_REGISTRY)
                    .raid_den_plus$getTags();
            HELD_FILES.forEach((key, json) -> {
                boolean fromRaidDens = key.getNamespace().equals(RAID_DENS);
                if (fromRaidDens) BOSSES_WITH_FILES.add(key);
                registerBoss(fromRaidDens ? key : getTwin(key), json);
            });
            for (ResourceLocation tag : List.copyOf(tags.keySet())) {
                Set<ResourceLocation> twins = new HashSet<>();
                for (ResourceLocation boss : tags.get(tag)) {
                    if (HELD_FILES.containsKey(boss) && !BOSSES_WITH_FILES.contains(boss)) twins.add(getTwin(boss));
                }
                if (!twins.isEmpty()) CustomRaidRegistries.RAID_REGISTRY.addTags(tag, twins);
            }
        }
        HELD_FILES.clear();
    }

    private static void registerBoss(ResourceLocation id, JsonObject json) {
        try {
            RaidBoss boss = RaidBoss.GSON.fromJson(json, RaidBoss.class);
            boss.setId(id);
            boss.applyDefaults();
            CustomRaidRegistries.RAID_REGISTRY.register(boss);
            RaidGenerator.INSTANCE.add(boss.getReward().getSpecies());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't load the raid boss {} for standard dens", id, e);
        }
    }

    public static void addGeneratedTwins() {
        if (!loadingBoth || !CobblemonRaidDens.GENERATOR_CONFIG.enabled) return;
        RaidRegistry registry = CustomRaidRegistries.RAID_REGISTRY;
        for (ResourceLocation id : List.copyOf(registry.getAll())) {
            if (!id.getNamespace().equals(RAID_DENS) || BOSSES_WITH_FILES.contains(id)) continue;
            RaidBoss boss = registry.getLoading(id);
            if (boss == null) continue;
            GENERATED.add(id);
            RaidBoss copy = boss.copy();
            copy.setId(getTwin(id));
            registry.register(copy);
        }
    }

    public static void findStandardBosses() {
        boolean loadedBoth = loadingBoth;
        loadingBoth = false;
        if (!loadedBoth) {
            clearBosses();
            return;
        }

        Set<ResourceLocation> standardIds = new HashSet<>();
        BitSet indicesFound = new BitSet();
        List<ResourceLocation> all = CustomRaidRegistries.RAID_REGISTRY.getAll();
        for (int i = 0; i < all.size(); i++) {
            ResourceLocation id = all.get(i);
            if (!id.getPath().startsWith(TWIN_PREFIX) && (!id.getNamespace().equals(RAID_DENS) || isGenerated(id))) continue;
            standardIds.add(id);
            indicesFound.set(i);
        }

        standardBosses = standardIds;
        standardIndices = indicesFound;
        loaded = true;
        RaidDenPlus.LOGGER.info("Standard raid dens: {} of {} raid bosses are theirs", standardIds.size(), all.size());
    }

    private static boolean isGenerated(ResourceLocation id) {
        return GENERATED.contains(id) || GENERATED.stream().anyMatch(generated -> id.getPath().startsWith(generated.getPath() + "_"));
    }

    private static ResourceLocation getTwin(ResourceLocation boss) {
        return ResourceLocation.fromNamespaceAndPath(boss.getNamespace(), TWIN_PREFIX + boss.getPath());
    }

    public static boolean isLeftAlone(ResourceLocation boss) {
        return boss.getPath().startsWith(TWIN_PREFIX) || boss.getNamespace().equals(RAID_DENS);
    }

    public static BitSet filterBosses(BitSet matches) {
        if (!loaded) return matches;
        BitSet kept = (BitSet) matches.clone();
        if (isPickingStandard()) kept.and(standardIndices);
        else kept.andNot(standardIndices);
        return kept;
    }

    public static String getCacheKey(@Nullable String key) {
        if (key != null && isPickingStandard()) return key + "|standard";
        return key;
    }

    public static Set<ResourceLocation> withTwins(Set<ResourceLocation> bossIds) {
        if (!loaded || bossIds == null || bossIds.isEmpty()) return bossIds;
        Set<ResourceLocation> withTwins = new LinkedHashSet<>(bossIds);
        for (ResourceLocation boss : bossIds) if (isStandard(getTwin(boss))) withTwins.add(getTwin(boss));
        return withTwins;
    }

    public static List<ResourceLocation> getBossesForRaid(RaidSession raid, List<ResourceLocation> bossIds) {
        boolean standard = isStandard(raid);
        Set<ResourceLocation> kept = new LinkedHashSet<>();
        for (ResourceLocation boss : bossIds) {
            boolean isTwin = boss.getPath().startsWith(TWIN_PREFIX);
            if (!standard && (isTwin || isStandard(boss))) continue;
            kept.add(standard && !isTwin && isStandard(getTwin(boss)) ? getTwin(boss) : boss);
        }
        return new ArrayList<>(kept);
    }

    public static void onRuleChanged(@Nullable MinecraftServer runningServer) {
        if (runningServer != null && server != null && !loaded && RaidRules.originalRaidSplitPercentage(runningServer) > 0) reloadBosses();
    }

    // At 0 Raid Dens' own bosses aren't loaded until someone places one
    static void loadForCommand(ResourceLocation boss) {
        if (loaded || !isLeftAlone(boss) || CustomRaidRegistries.RAID_REGISTRY.exists(boss)) return;
        loadingForCommand = true;
        reloadBosses();
        loadingForCommand = false;
    }

    private static void reloadBosses() {
        MinecraftServer runningServer = server;
        if (runningServer == null) return;
        try {
            ResourceManager resources = runningServer.getResourceManager();
            new RaidBossReloadImpl().load(resources);
            new RaidTagReloadImpl().load(resources);
            new RaidBucketReloadImpl().load(resources);
            new BossAdditionsReloadImpl().load(resources);
            RaidGenerator.INSTANCE.generate();
            RaidGenerator.INSTANCE.registerRaids();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't load Raid Dens' own bosses; run /reload to try again", e);
        }
    }

    public static void onRaidStarted(RaidCrystalBlockEntity crystal, RaidRegion region) {
        if (isStandard(crystal)) DENS.put(crystal.getUuid(), new OtherDens.Den(region.centre().immutable(), KEY));
    }

    public static boolean onPlayerEntering(ServerPlayer player, RaidRegion region) {
        boolean standard = OtherDens.findKind(DENS, region.centre().getX(), region.centre().getZ()) != null;
        sendInside(player, standard);
        if (standard) SvRaidLobby.leaveLobby(player);
        return standard;
    }

    private static void sendInside(ServerPlayer player, boolean standard) {
        if (standard ? PLAYERS_TOLD.add(player.getUUID()) : PLAYERS_TOLD.remove(player.getUUID())) {
            Packets.send(player, new InsideDenPacket(standard));
        }
    }

    static boolean takeLeftInside(ServerPlayer player) { return LEFT_INSIDE.remove(player.getUUID()); }
    static void setClientInside(boolean standard) { clientInside = standard; }
    public static boolean isLoaded() { return loaded; }
    public static @Nullable MinecraftServer getServer() { return server; }
}
