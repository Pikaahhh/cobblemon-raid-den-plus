package dev.raiddenplus.maps;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidBossTypes;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;

public final class DenRecords extends SavedData {
    private static final Codec<Set<BlockPos>> POSITIONS_CODEC = BlockPos.CODEC.listOf().xmap(HashSet::new, List::copyOf);
    private static final Codec<Map<UUID, Set<BlockPos>>> PLAYER_POSITIONS_CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, POSITIONS_CODEC)
            .xmap(HashMap::new, Function.identity());
    private static final Codec<DenRecords> CODEC = RecordCodecBuilder.create(records ->
            records.group(recordMapCodec(MapDens.Den.CODEC, MapDens.Den::pos).fieldOf("dens").forGetter(data -> data.dens),
            PLAYER_POSITIONS_CODEC.fieldOf("seen").forGetter(data -> data.seenBy),
            optionalOrDefault("beaten", PLAYER_POSITIONS_CODEC, HashMap::new).forGetter(data -> data.beatenBy),
            optionalOrDefault("due", valueMapCodec("at", Codec.LONG), HashMap::new).forGetter(data -> data.changesAt),
            optionalOrDefault("next", recordMapCodec(NextBoss.CODEC, NextBoss::pos), HashMap::new).forGetter(data -> data.nextBosses),
            optionalOrDefault("room", valueMapCodec("free", Codec.BOOL), HashMap::new).forGetter(data -> data.roomForMax),
            optionalOrDefault("power", POSITIONS_CODEC, HashSet::new).forGetter(data -> Set.of()),
            optionalOrDefault("bosses", valueMapCodec("boss", ResourceLocation.CODEC), HashMap::new).forGetter(data -> data.bosses),
            optionalOrDefault("standard", valueMapCodec("at", Codec.LONG), HashMap::new).forGetter(data -> data.standardUntil),
            optionalOrDefault("placed", POSITIONS_CODEC, HashSet::new).forGetter(data -> data.placedByPlayer),
            optionalOrDefault("kinds", valueMapCodec("den", PlacedKind.CODEC), HashMap::new).forGetter(data -> data.placedKinds),
            optionalOrDefault("first_spots", valueMapCodec("first", BlockPos.CODEC), HashMap::new).forGetter(data -> data.firstSpots))
            .apply(records, DenRecords::new));
    private static final SavedData.Factory<DenRecords> TYPE = new SavedData.Factory<>(DenRecords::new, DenRecords::load, null);

    private final Map<BlockPos, MapDens.Den> dens;
    private final Map<UUID, Set<BlockPos>> seenBy;
    private final Map<UUID, Set<BlockPos>> beatenBy;
    private final Map<BlockPos, Long> changesAt;
    // New bosses for dens that weren't loaded, they go in once the den loads
    private final Map<BlockPos, NextBoss> nextBosses;
    private final Map<BlockPos, Boolean> roomForMax;
    private final Map<BlockPos, ResourceLocation> bosses;
    private final Map<BlockPos, Long> standardUntil; // When it stops being one of Raid Dens' own
    private final Set<BlockPos> placedByPlayer;
    private final Map<BlockPos, PlacedKind> placedKinds;
    private final Map<BlockPos, BlockPos> firstSpots; // Where dens that moved to a wall were before

    // Only lasts until the next reset unless it's kept
    public record PlacedKind(DenKind kind, boolean isKept) {
        static final Codec<PlacedKind> CODEC = RecordCodecBuilder.create(placed ->
                placed.group(DenKind.CODEC.fieldOf("kind").forGetter(PlacedKind::kind),
                Codec.BOOL.fieldOf("kept").forGetter(PlacedKind::isKept)).apply(placed, PlacedKind::new));
    }

    public record NextBoss(BlockPos pos, ResourceLocation boss, String tier, int stars, String type, long changesAt) {
        static final Codec<NextBoss> CODEC = RecordCodecBuilder.create(next ->
                next.group(BlockPos.CODEC.fieldOf("pos").forGetter(NextBoss::pos),
                ResourceLocation.CODEC.fieldOf("boss").forGetter(NextBoss::boss), Codec.STRING.fieldOf("tier").forGetter(NextBoss::tier),
                Codec.INT.fieldOf("stars").forGetter(NextBoss::stars), Codec.STRING.fieldOf("type").forGetter(NextBoss::type),
                Codec.LONG.fieldOf("at").forGetter(NextBoss::changesAt)).apply(next, NextBoss::new));
    }

    private DenRecords() {
        this(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashSet<>(),
                new HashMap<>(), new HashMap<>(), new HashSet<>(), new HashMap<>(), new HashMap<>());
    }

    private DenRecords(Map<BlockPos, MapDens.Den> dens, Map<UUID, Set<BlockPos>> seenBy, Map<UUID, Set<BlockPos>> beatenBy,
            Map<BlockPos, Long> changesAt, Map<BlockPos, NextBoss> nextBosses, Map<BlockPos, Boolean> roomForMax,
            Set<BlockPos> oldMaxDens, Map<BlockPos, ResourceLocation> bosses, Map<BlockPos, Long> standardUntil,
            Set<BlockPos> placedByPlayer, Map<BlockPos, PlacedKind> placedKinds, Map<BlockPos, BlockPos> firstSpots) {
        this.dens = dens;
        this.seenBy = seenBy;
        this.beatenBy = beatenBy;
        this.changesAt = changesAt;
        this.nextBosses = nextBosses;
        this.roomForMax = roomForMax;
        this.bosses = bosses;
        this.standardUntil = standardUntil;
        this.placedByPlayer = placedByPlayer;
        this.placedKinds = placedKinds;
        this.firstSpots = firstSpots;
        // Max dens from commands used to always stay Max
        for (BlockPos pos : oldMaxDens) placedKinds.putIfAbsent(pos, new PlacedKind(DenKind.MAX, true));
    }

    // Saved as a list because NBT can't use positions as keys
    private static <T> Codec<Map<BlockPos, T>> recordMapCodec(Codec<T> codec, Function<T, BlockPos> getPos) {
        return codec.listOf().xmap(list -> {
            Map<BlockPos, T> byPos = new HashMap<>();
            for (T record : list) byPos.put(getPos.apply(record), record);
            return byPos;
        }, map -> List.copyOf(map.values()));
    }

    private static <T> Codec<Map<BlockPos, T>> valueMapCodec(String name, Codec<T> codec) {
        Codec<Map.Entry<BlockPos, T>> entry = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Map.Entry::getKey), codec.fieldOf(name).forGetter(Map.Entry::getValue))
                .apply(instance, Map::entry));
        return entry.listOf().xmap(list -> {
            Map<BlockPos, T> byPos = new HashMap<>();
            for (Map.Entry<BlockPos, T> savedEntry : list) byPos.put(savedEntry.getKey(), savedEntry.getValue());
            return byPos;
        }, map -> List.copyOf(map.entrySet()));
    }

    // The lists get added to later so it has to be a new one every time
    private static <T> MapCodec<T> optionalOrDefault(String name, Codec<T> codec, Supplier<T> createDefault) {
        return codec.optionalFieldOf(name).xmap(saved -> saved.orElseGet(createDefault),
                value -> value.equals(createDefault.get()) ? Optional.empty() : Optional.of(value));
    }

    public static DenRecords get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE, "raid_den_plus_raid_dens");
    }

    private static DenRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        return CODEC.parse(NbtOps.INSTANCE, tag)
                .resultOrPartial(error -> RaidDenPlus.LOGGER.warn("Couldn't read the saved raid dens: {}", error))
                .orElseGet(DenRecords::new);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CODEC.encodeStart(NbtOps.INSTANCE, this)
                .resultOrPartial(error -> RaidDenPlus.LOGGER.warn("Couldn't save the raid dens: {}", error))
                .ifPresent(saved -> tag.merge((CompoundTag) saved));
        return tag;
    }

    public Collection<MapDens.Den> getDens() { return dens.values(); }

    public boolean putDen(MapDens.Den den) {
        if (den.equals(dens.put(den.pos(), den))) return false;
        setDirty();
        return true;
    }

    public void removeDen(BlockPos pos) {
        for (Map<BlockPos, ?> map : List.of(dens, changesAt, nextBosses, roomForMax, bosses)) map.remove(pos);
        seenBy.values().forEach(positions -> positions.remove(pos));
        beatenBy.values().forEach(positions -> positions.remove(pos));
        placedByPlayer.remove(pos);
        setDirty();
    }

    // Den types go by this so moving one doesn't change it
    public BlockPos getFirstSpot(BlockPos pos) { return firstSpots.getOrDefault(pos, pos); }
    public Set<BlockPos> getMovedDens() { return firstSpots.keySet(); }
    public void forgetFirstSpot(BlockPos pos) { if (firstSpots.remove(pos) != null) setDirty(); }

    public void moveDen(BlockPos from, BlockPos to) {
        BlockPos firstSpot = getFirstSpot(from);
        firstSpots.remove(from);
        if (!firstSpot.equals(to)) firstSpots.put(to, firstSpot);
        dens.remove(from);
        moveValue(changesAt, from, to);
        moveValue(roomForMax, from, to);
        moveValue(bosses, from, to);
        moveValue(standardUntil, from, to);
        moveValue(placedKinds, from, to);
        NextBoss next = nextBosses.remove(from);
        if (next != null) nextBosses.put(to, new NextBoss(to, next.boss, next.tier, next.stars, next.type, next.changesAt));
        for (Set<BlockPos> positions : seenBy.values()) if (positions.remove(from)) positions.add(to);
        for (Set<BlockPos> positions : beatenBy.values()) if (positions.remove(from)) positions.add(to);
        if (placedByPlayer.remove(from)) placedByPlayer.add(to);
        setDirty();
    }

    private static <T> void moveValue(Map<BlockPos, T> map, BlockPos from, BlockPos to) {
        T value = map.remove(from);
        if (value != null) map.put(to, value);
    }

    public boolean hasDen(BlockPos pos) { return dens.containsKey(pos); }
    public Map<BlockPos, Long> getStandardUntil() { return standardUntil; }

    public boolean setStandardUntil(BlockPos pos, @Nullable Long until) {
        Long previous = until == null ? standardUntil.remove(pos) : standardUntil.put(pos.immutable(), until);
        if (!Objects.equals(previous, until)) setDirty();
        return (previous == null) != (until == null);
    }

    public boolean isStandardWaiting(long now) {
        return standardUntil.values().stream().anyMatch(until -> until < 0 || until > now);
    }

    public boolean isPlacedByPlayer(BlockPos pos) { return placedByPlayer.contains(pos); }

    public void setPlacedByPlayer(BlockPos pos, boolean isPlaced) {
        if (isPlaced ? placedByPlayer.add(pos.immutable()) : placedByPlayer.remove(pos)) setDirty();
    }

    public @Nullable ResourceLocation getBoss(BlockPos pos) { return bosses.get(pos); }

    public void setBoss(BlockPos pos, @Nullable ResourceLocation boss) {
        if (!Objects.equals(boss, boss == null ? bosses.remove(pos) : bosses.put(pos.immutable(), boss))) setDirty();
    }

    public boolean isBeatenByAnyone(BlockPos pos) {
        return beatenBy.values().stream().anyMatch(positions -> positions.contains(pos));
    }

    // For unloaded dens that were saved before we kept the info for their map card
    public boolean fillMapCard(BlockPos pos) {
        MapDens.Den den = dens.get(pos);
        if (den == null) return false;

        NextBoss nextBoss = nextBosses.get(pos);
        if (nextBoss != null) return putDen(withNextBoss(den, nextBoss));
        String boss = den.boss();
        List<String> aspects = den.bossAspects();
        List<String> types = den.bossTypes();
        ResourceLocation id = bosses.get(pos);
        if (id != null && boss.isEmpty()) {
            SvRaidBossTypes.Look shape = SvRaidBossTypes.getShape(id);
            boss = shape.species();
            aspects = shape.aspects();
        }

        if (id != null && types.isEmpty()) types = SvRaidBossTypes.getTypes(id);
        long changes = den.changesAt() > 0 ? den.changesAt() : Math.max(0, getChangesAt(pos));
        return putDen(new MapDens.Den(den.dimension(), pos, den.stars(), den.type(), den.active(), types, den.max(), boss,
                aspects, changes));
    }

    private MapDens.Den withNextBoss(MapDens.Den den, NextBoss nextBoss) {
        SvRaidBossTypes.Look shape = SvRaidBossTypes.getShape(nextBoss.boss);
        return new MapDens.Den(den.dimension(), den.pos(), nextBoss.stars, MegaDens.isMega(nextBoss.boss) ? MegaDens.MAP_CARD
                : nextBoss.type, true, SvRaidBossTypes.getTypes(nextBoss.boss), nextBoss.type.equals(MaxRaids.STELLAR), shape.species(),
                shape.aspects(), Math.max(0, getChangesAt(den.pos())));
    }

    public @Nullable Boolean hasRoomForMax(BlockPos pos) { return roomForMax.get(pos); }

    public void setRoomForMax(BlockPos pos, boolean hasRoom) {
        if (!Objects.equals(roomForMax.put(pos.immutable(), hasRoom), hasRoom)) setDirty();
    }

    public @Nullable DenKind getPlacedKind(BlockPos pos) {
        PlacedKind placed = placedKinds.get(pos);
        return placed == null ? null : placed.kind;
    }

    public @Nullable DenKind getKeptKind(BlockPos pos) {
        PlacedKind placed = placedKinds.get(pos);
        return placed != null && placed.isKept ? placed.kind : null;
    }

    public void setPlacedKind(BlockPos pos, @Nullable PlacedKind placed) {
        if (!Objects.equals(placed, placed == null ? placedKinds.remove(pos) : placedKinds.put(pos.immutable(), placed))) setDirty();
    }

    public void onReset(BlockPos pos) {
        if (getKeptKind(pos) == null) setPlacedKind(pos, null);
    }

    public boolean hasKeptStandard() { return placedKinds.containsValue(new PlacedKind(DenKind.STANDARD, true)); }

    public boolean markSeen(UUID player, BlockPos pos) {
        if (!seenBy.computeIfAbsent(player, id -> new HashSet<>()).add(pos)) return false;
        setDirty();
        return true;
    }

    public long getChangesAt(BlockPos pos) { return changesAt.getOrDefault(pos, 0L); }

    public void setChangesAt(BlockPos pos, long time) {
        if (getChangesAt(pos) == time) return;
        changesAt.put(pos, time);
        setDirty();
    }

    public @Nullable NextBoss getNextBoss(BlockPos pos) { return nextBosses.get(pos); }

    public void setNextBoss(BlockPos pos, @Nullable NextBoss nextBoss) {
        if (nextBoss == null) {
            if (nextBosses.remove(pos) != null) setDirty();
            return;
        }
        nextBosses.put(pos, nextBoss);
        dens.computeIfPresent(pos, (key, den) -> withNextBoss(den, nextBoss));
        beatenBy.values().forEach(positions -> positions.remove(pos));
        setDirty();
    }

    public boolean setBeaten(UUID player, BlockPos pos, boolean isBeaten) {
        boolean hasChanged;
        if (isBeaten) hasChanged = beatenBy.computeIfAbsent(player, id -> new HashSet<>()).add(pos);
        else hasChanged = beatenBy.containsKey(player) && beatenBy.get(player).remove(pos);
        if (hasChanged) setDirty();
        return hasChanged;
    }

    public void collectDens(UUID player, List<MapDens.Den> result) {
        for (BlockPos pos : seenBy.getOrDefault(player, Set.of())) {
            MapDens.Den den = dens.get(pos);
            if (den == null) continue;
            boolean active = den.active() && !beatenBy.getOrDefault(player, Set.of()).contains(pos);
            result.add(new MapDens.Den(den.dimension(), den.pos(), den.stars(), den.type(), active, den.bossTypes(), den.max(), den.boss(),
                    den.bossAspects(), den.changesAt()));
        }
    }
}
