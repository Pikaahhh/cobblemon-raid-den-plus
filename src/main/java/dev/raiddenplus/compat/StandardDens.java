package dev.raiddenplus.compat;

import com.google.gson.JsonObject;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.ModBlocks;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidCycleMode;
import com.necro.raid.dens.common.data.raid.RaidResetContext;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidType;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidRegionHelper;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import com.necro.raid.dens.common.registry.generator.RaidGenerator;
import com.necro.raid.dens.common.reloaders.BossAdditionsReloadImpl;
import com.necro.raid.dens.common.reloaders.RaidBossReloadImpl;
import com.necro.raid.dens.common.reloaders.RaidBucketReloadImpl;
import com.necro.raid.dens.common.reloaders.RaidTagReloadImpl;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidCrystalResetAccessor;
import dev.raiddenplus.compat.mixin.RaidRegistryTagsAccessor;
import dev.raiddenplus.config.RaidRules;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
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
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** With the preserveStandardRaids gamerule on, half of the natural dens work the way Raid Dens makes them. */
public final class StandardDens {
    static final int ONE_IN = 2;
    private static final String TWIN = "raid_den_plus_standard/";
    private static final String RAID_DENS = "cobblemonraiddens";
    public static final String KEY = "raid_den_plus_standard";
    private static final int CHECK_EVERY = 20;

    public interface Marked {
        boolean raid_den_plus$standard();
    }

    public record Inside(boolean standard) implements CustomPacketPayload {
        public static final Type<Inside> TYPE = new Type<>(RaidDenPlus.id("standard_den"));
        public static final StreamCodec<ByteBuf, Inside> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Inside::standard, Inside::new);

        @Override
        public Type<Inside> type() {
            return TYPE;
        }
    }

    private static volatile @Nullable MinecraftServer server;
    private static volatile boolean loaded;
    private static volatile Set<ResourceLocation> bosses = Set.of();
    private static volatile BitSet indices = new BitSet();
    private static final Map<ResourceLocation, JsonObject> HELD = new LinkedHashMap<>();
    private static final Set<ResourceLocation> GENERATED = new HashSet<>();
    private static final Set<ResourceLocation> FILES = new HashSet<>();
    private static final ThreadLocal<Boolean> PICKING = ThreadLocal.withInitial(() -> false);
    private static final Map<UUID, BlockPos> CENTRES = new ConcurrentHashMap<>();
    private static final Set<UUID> TOLD = new HashSet<>();
    private static final Set<UUID> LEFT = new HashSet<>();
    private static volatile boolean clientInside;
    private static boolean loading;

    private StandardDens() {
    }

    public static void register() {
        Packets.toClient(Inside.TYPE, Inside.CODEC);
        StandardDensDev.register();
        NeoForge.EVENT_BUS.addListener(ServerAboutToStartEvent.class, event -> server = event.getServer());
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
            if (!loaded && wanted()) reload();
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            server = null;
            loaded = false;
            bosses = Set.of();
            indices = new BitSet();
            CENTRES.clear();
            TOLD.clear();
            LEFT.clear();
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> StandardDens.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            if (RaidUtils.isRaidDimension(player.server.getLevel(event.getFrom()))
                    && !RaidUtils.isRaidDimension(player.server.getLevel(event.getTo())))
                tell(player, false);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            TOLD.remove(player.getUUID());
            if (at(player)) LEFT.add(player.getUUID());
        });
    }

    public static boolean is(@Nullable ResourceLocation boss) {
        return boss != null && bosses.contains(boss);
    }

    public static boolean is(@Nullable RaidBoss boss) {
        return boss != null && is(boss.getId());
    }

    public static boolean is(@Nullable BlockEntity crystal) {
        if (!(crystal instanceof RaidCrystalBlockEntity den)) return false;
        if (den.getLevel() != null && den.getLevel().isClientSide()) return ((Marked) den).raid_den_plus$standard();
        return is(den.getRaidBossLocation());
    }

    public static boolean is(@Nullable RaidSession raid) {
        return raid != null && is(raid.boss());
    }

    public static boolean is(@Nullable RaidInstance raid) {
        return raid != null && is(raid.session());
    }

    public static boolean at(Level level, @Nullable Vec3 pos) {
        if (level.isClientSide()) return clientInside && RaidUtils.isRaidDimension(level);
        if (pos == null || CENTRES.isEmpty() || !RaidUtils.isRaidDimension(level)) return false;
        return centre(Math.round(pos.x / 2000) * 2000, Math.round(pos.z / 2000) * 2000);
    }

    public static boolean at(Entity entity) {
        return at(entity.level(), entity.position());
    }

    private static boolean centre(long x, long z) {
        for (Map.Entry<UUID, BlockPos> each : CENTRES.entrySet()) {
            BlockPos at = each.getValue();
            RaidRegion region = RaidRegionHelper.getRegion(each.getKey());
            if (region == null || !region.centre().equals(at)) {
                CENTRES.remove(each.getKey());
            } else if (at.getX() == x && at.getZ() == z) {
                return true;
            }
        }
        return false;
    }

    public static boolean spot(BlockPos pos) {
        long h = pos.getX() * 0xFF51AFD7ED558CCDL + pos.getZ() * 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 32;
        h *= 0x87C37B91114253D5L;
        h ^= h >>> 29;
        h *= 0x4CF5AD432745937FL;
        h ^= h >>> 31;
        return Math.floorMod(h, ONE_IN) == 0;
    }

    public static boolean next(DenRecords records, BlockPos pos, boolean natural) {
        return loaded && natural && RaidRules.preserveStandardRaids(server) && spot(pos) && !records.alwaysMax(pos);
    }

    public static boolean turning(ServerLevel level, BlockPos pos, @Nullable BlockEntity crystal, BlockState state) {
        return loaded && crystal instanceof RaidCrystalBlockEntity den && !den.isInProgress() && natural(state)
                && DenRecords.get(level).next(pos) == null && next(DenRecords.get(level), pos, true) && due(level, den, state)
                && !keepsBoss(den, state) && !SvRaidLobby.hasLobby(den);
    }

    public static boolean turning(ServerLevel level, DenRecords records, BlockPos pos) {
        if (!next(records, pos, !records.placed(pos))) return false;
        long at = records.due(pos);
        return at >= 0 && level.getGameTime() >= at;
    }

    public static BlockState crystal(ServerLevel level) {
        RaidCycleMode mode = CobblemonRaidDens.CONFIG.cycle_mode;
        BlockState state = ModBlocks.RAID_CRYSTAL_BLOCK.value()
                .defaultBlockState()
                .setValue(RaidCrystalBlock.RAID_TYPE, mode.canCycleType() ? RaidType.NORMAL : RaidType.getRandom(level.getRandom()));
        return mode.canCycleTier() ? state
                : state.setValue(RaidCrystalBlock.RAID_TIER, RaidTier.getWeightedRandom(level.getRandom(), level));
    }

    public static boolean natural(BlockState state) {
        return state.hasProperty(RaidCrystalBlock.IS_NATURAL) && state.getValue(RaidCrystalBlock.IS_NATURAL);
    }

    private static boolean resets(BlockState state) {
        return state.getValue(RaidCrystalBlock.CAN_RESET) && CobblemonRaidDens.CONFIG.reset_time > 0;
    }

    private static boolean due(Level level, RaidCrystalBlockEntity crystal, BlockState state) {
        ResourceLocation boss = crystal.getRaidBossLocation();
        if (boss == null || !CustomRaidRegistries.RAID_REGISTRY.exists(boss)) return true;
        if (!resets(state)) return false;
        RaidResetContext last = ((RaidCrystalResetAccessor) crystal).raid_den_plus$getLastReset();
        return last == null || last.shouldReset(level.getGameTime()) || crystal.getTicksUntilNextReset() == 0;
    }

    private static boolean keepsBoss(RaidCrystalBlockEntity crystal, BlockState state) {
        RaidCycleMode mode = state.getValue(RaidCrystalBlock.CYCLE_MODE);
        if (mode == RaidCycleMode.CONFIG) mode = CobblemonRaidDens.CONFIG.cycle_mode;
        return mode == RaidCycleMode.NONE && crystal.getRaidBossLocation() != null
                && CustomRaidRegistries.RAID_REGISTRY.exists(crystal.getRaidBossLocation());
    }

    public static boolean generating(Level level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        if (!loaded || !(level instanceof ServerLevel at)) return false;
        boolean was = is(crystal);
        boolean standard = was;
        if (due(at, crystal, state) && !SvRaidLobby.hasLobby(crystal)) {
            standard = next(DenRecords.get(at), pos, natural(state));
            if (keepsBoss(crystal, state)) {
                PICKING.set(was && standard);
                return was && !standard;
            }
        }
        PICKING.set(standard);
        return false;
    }

    public static void wishing(@Nullable BlockEntity crystal) {
        PICKING.set(is(crystal));
    }

    public static void picked() {
        PICKING.remove();
    }

    public static boolean picking() {
        return loaded && PICKING.get();
    }

    public static void bossSet(RaidCrystalBlockEntity crystal) {
        if (!loaded || !(crystal.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        if (is(crystal)) {
            standing(level, crystal);
            return;
        }
        BlockPos pos = crystal.getBlockPos();
        DenRecords records = DenRecords.get(level);
        if (records.standard(pos, null)) {
            RaidDenPlus.LOGGER.debug("The standard den at {} is one of ours again: {}", pos.toShortString(), crystal.getRaidBossLocation());
        }
        MapDens.again(level, crystal);
    }

    public static void standing(ServerLevel level, RaidCrystalBlockEntity crystal) {
        BlockPos pos = crystal.getBlockPos();
        if (DenRecords.get(level).standard(pos, changes(level, crystal))) {
            RaidDenPlus.LOGGER.debug("The den at {} is a standard one: {}", pos.toShortString(), crystal.getRaidBossLocation());
        }
        SvRaidTypes.keep(crystal);
        MapDens.leave(level, pos);
    }

    private static long changes(ServerLevel level, RaidCrystalBlockEntity crystal) {
        return resets(crystal.getBlockState()) ? level.getGameTime() + crystal.getTicksUntilNextReset() : -1;
    }

    private static void tick(MinecraftServer now) {
        if (now.getTickCount() % CHECK_EVERY != 0) return;
        for (ServerLevel level : now.getAllLevels()) {
            DenRecords records = DenRecords.get(level);
            if (records.standard().isEmpty()) continue;
            for (BlockPos pos : List.copyOf(records.standard().keySet())) {
                LevelChunk chunk = level.getChunkSource()
                        .getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
                if (chunk == null) continue;
                if (chunk.getBlockEntity(pos) instanceof RaidCrystalBlockEntity crystal && is(crystal)) {
                    long at = changes(level, crystal);
                    long was = records.standard().get(pos);
                    if (at < 0 != was < 0 || Math.abs(at - was) > 200) records.standard(pos, at);
                } else {
                    records.standard(pos, null);
                }
            }
        }
    }

    public static boolean hold(ResourceLocation key, JsonObject json) {
        if (key.getNamespace().equals(RaidDenPlus.NAMESPACE)) return false;
        boolean own = key.getNamespace().equals(RAID_DENS);
        HELD.put(key, own ? json : json.deepCopy());
        return own;
    }

    public static void forget() {
        HELD.clear();
        FILES.clear();
        GENERATED.clear();
    }

    private static boolean wanted() {
        MinecraftServer at = server;
        if (at == null) return false;
        if (RaidRules.preserveStandardRaids(at)) return true;
        for (RaidSession raid : List.copyOf(RaidHelper.ACTIVE_RAIDS.values())) {
            if (is(raid)) return true;
        }
        for (ServerLevel level : at.getAllLevels()) {
            if (DenRecords.get(level).standardWaiting(level.getGameTime())) return true;
        }
        return false;
    }

    public static void prepare() {
        loading = wanted();
        if (loading) {
            Map<ResourceLocation, Set<ResourceLocation>> tags = ((RaidRegistryTagsAccessor) CustomRaidRegistries.RAID_REGISTRY)
                    .raid_den_plus$getTags();
            HELD.forEach((key, json) -> {
                boolean own = key.getNamespace().equals(RAID_DENS);
                if (own) FILES.add(key);
                read(own ? key : twin(key), json);
            });
            for (ResourceLocation tag : List.copyOf(tags.keySet())) {
                Set<ResourceLocation> twins = new HashSet<>();
                for (ResourceLocation boss : tags.get(tag)) {
                    if (HELD.containsKey(boss) && !FILES.contains(boss)) twins.add(twin(boss));
                }
                if (!twins.isEmpty()) CustomRaidRegistries.RAID_REGISTRY.addTags(tag, twins);
            }
        }
        HELD.clear();
    }

    private static void read(ResourceLocation id, JsonObject json) {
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

    public static void generated() {
        if (!loading || !CobblemonRaidDens.GENERATOR_CONFIG.enabled) return;
        RaidRegistry registry = CustomRaidRegistries.RAID_REGISTRY;
        for (ResourceLocation id : List.copyOf(registry.getAll())) {
            if (!id.getNamespace().equals(RAID_DENS) || FILES.contains(id)) continue;
            RaidBoss boss = registry.getLoading(id);
            if (boss == null) continue;
            GENERATED.add(id);
            RaidBoss copy = boss.copy();
            copy.setId(twin(id));
            registry.register(copy);
        }
    }

    public static void registered() {
        boolean both = loading;
        loading = false;
        if (!both) {
            loaded = false;
            bosses = Set.of();
            indices = new BitSet();
            return;
        }
        Set<ResourceLocation> theirs = new HashSet<>();
        BitSet places = new BitSet();
        List<ResourceLocation> all = CustomRaidRegistries.RAID_REGISTRY.getAll();
        for (int i = 0; i < all.size(); i++) {
            ResourceLocation id = all.get(i);
            if (!id.getPath().startsWith(TWIN) && (!id.getNamespace().equals(RAID_DENS) || fromGenerator(id))) continue;
            theirs.add(id);
            places.set(i);
        }
        bosses = theirs;
        indices = places;
        loaded = true;
        RaidDenPlus.LOGGER.info("Standard raid dens: {} of {} raid bosses are theirs", theirs.size(), all.size());
    }

    private static boolean fromGenerator(ResourceLocation id) {
        if (GENERATED.contains(id)) return true;
        for (ResourceLocation each : GENERATED) {
            if (id.getPath().startsWith(each.getPath() + "_")) return true;
        }
        return false;
    }

    private static ResourceLocation twin(ResourceLocation boss) {
        return ResourceLocation.fromNamespaceAndPath(boss.getNamespace(), TWIN + boss.getPath());
    }

    static boolean untouched(ResourceLocation boss) {
        return boss.getPath().startsWith(TWIN) || boss.getNamespace().equals(RAID_DENS);
    }

    public static BitSet filter(BitSet matches) {
        if (!loaded) return matches;
        BitSet kept = (BitSet) matches.clone();
        if (picking()) {
            kept.and(indices);
        } else {
            kept.andNot(indices);
        }
        return kept;
    }

    public static String key(@Nullable String key) {
        return key != null && picking() ? key + "|standard" : key;
    }

    public static Set<ResourceLocation> withTwins(Set<ResourceLocation> named) {
        if (!loaded || named == null || named.isEmpty()) return named;
        Set<ResourceLocation> all = new LinkedHashSet<>(named);
        for (ResourceLocation boss : named) {
            if (is(twin(boss))) all.add(twin(boss));
        }
        return all;
    }

    public static List<ResourceLocation> ofRaid(RaidSession raid, List<ResourceLocation> named) {
        boolean standard = is(raid);
        Set<ResourceLocation> kept = new LinkedHashSet<>();
        for (ResourceLocation boss : named) {
            boolean twin = boss.getPath().startsWith(TWIN);
            if (!standard && (twin || is(boss))) continue;
            kept.add(standard && !twin && is(twin(boss)) ? twin(boss) : boss);
        }
        return new ArrayList<>(kept);
    }

    public static void ruleChanged(@Nullable MinecraftServer at) {
        if (at == null || server == null) return;
        RaidDenPlus.LOGGER.debug("preserveStandardRaids is {}", RaidRules.preserveStandardRaids(at) ? "on" : "off");
        if (!loaded && RaidRules.preserveStandardRaids(at)) reload();
    }

    private static void reload() {
        MinecraftServer at = server;
        if (at == null) return;
        long start = System.nanoTime();
        try {
            ResourceManager resources = at.getResourceManager();
            new RaidBossReloadImpl().load(resources);
            new RaidTagReloadImpl().load(resources);
            new RaidBucketReloadImpl().load(resources);
            new BossAdditionsReloadImpl().load(resources);
            RaidGenerator.INSTANCE.generate();
            RaidGenerator.INSTANCE.registerRaids();
            RaidDenPlus.LOGGER.debug("Loaded the raid bosses again in {} ms", (System.nanoTime() - start) / 1_000_000L);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't load Raid Dens' own bosses; run /reload to try again", e);
        }
    }

    public static void started(RaidCrystalBlockEntity crystal, RaidRegion region) {
        if (!is(crystal)) return;
        CENTRES.put(crystal.getUuid(), region.centre().immutable());
        RaidDenPlus.LOGGER.debug("A standard raid starts at {}: {}, in the den {}", crystal.getBlockPos().toShortString(),
                crystal.getRaidBossLocation(), region.structure());
    }

    public static boolean entering(ServerPlayer player, RaidRegion region) {
        boolean standard = centre(region.centre().getX(), region.centre().getZ());
        tell(player, standard);
        if (standard) SvRaidLobby.leaves(player);
        return standard;
    }

    private static void tell(ServerPlayer player, boolean standard) {
        if (standard ? !TOLD.add(player.getUUID()) : !TOLD.remove(player.getUUID())) return;
        if (Packets.canSend(player, Inside.TYPE)) PacketDistributor.sendToPlayer(player, new Inside(standard));
    }

    static boolean leftInside(ServerPlayer player) {
        return LEFT.remove(player.getUUID());
    }

    static void clientInside(boolean standard) {
        clientInside = standard;
    }

    public static boolean loaded() {
        return loaded;
    }
}
