package dev.raiddenplus.maps;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidBossTypes;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Saved data for one dimension behind the raid den map icons. */
public final class DenRecords extends SavedData {
    private static final Codec<DenRecords> CODEC = RecordCodecBuilder.create(records -> records
            .group(MapDens.Den.CODEC.listOf().fieldOf("dens").forGetter(data -> List.copyOf(data.dens.values())),
                    Codec.unboundedMap(UUIDUtil.STRING_CODEC, BlockPos.CODEC.listOf()).fieldOf("seen").forGetter(data -> lists(data.seen)),
                    Codec.unboundedMap(UUIDUtil.STRING_CODEC, BlockPos.CODEC.listOf())
                            .optionalFieldOf("beaten", Map.of())
                            .forGetter(data -> lists(data.beaten)),
                    Due.CODEC.listOf()
                            .optionalFieldOf("due", List.of())
                            .forGetter(data -> data.due.entrySet().stream().map(e -> new Due(e.getKey(), e.getValue())).toList()),
                    Next.CODEC.listOf().optionalFieldOf("next", List.of()).forGetter(data -> List.copyOf(data.next.values())),
                    Room.CODEC.listOf()
                            .optionalFieldOf("room", List.of())
                            .forGetter(data -> data.room.entrySet().stream().map(e -> new Room(e.getKey(), e.getValue())).toList()),
                    BlockPos.CODEC.listOf().optionalFieldOf("power", List.of()).forGetter(data -> List.copyOf(data.alwaysMax)),
                    Boss.CODEC.listOf()
                            .optionalFieldOf("bosses", List.of())
                            .forGetter(data -> data.bosses.entrySet().stream().map(e -> new Boss(e.getKey(), e.getValue())).toList()),
                    Due.CODEC.listOf()
                            .optionalFieldOf("standard", List.of())
                            .forGetter(data -> data.standard.entrySet().stream().map(e -> new Due(e.getKey(), e.getValue())).toList()),
                    BlockPos.CODEC.listOf().optionalFieldOf("placed", List.of()).forGetter(data -> List.copyOf(data.placed)))
            .apply(records, DenRecords::new));
    private static final SavedData.Factory<DenRecords> TYPE = new SavedData.Factory<>(DenRecords::new, DenRecords::load, null);
    private static final String FILE = "raid_den_plus_raid_dens";

    private final Map<BlockPos, MapDens.Den> dens = new HashMap<>();
    private final Map<UUID, Set<BlockPos>> seen = new HashMap<>();
    private final Map<UUID, Set<BlockPos>> beaten = new HashMap<>();

    private final Map<BlockPos, Long> due = new HashMap<>();
    private final Map<BlockPos, Next> next = new HashMap<>();
    private final Map<BlockPos, Boolean> room = new HashMap<>();
    private final Set<BlockPos> alwaysMax = new HashSet<>();
    private final Map<BlockPos, ResourceLocation> bosses = new HashMap<>();

    private final Map<BlockPos, Long> standard = new HashMap<>();
    private final Set<BlockPos> placed = new HashSet<>();

    private record Boss(BlockPos pos, ResourceLocation boss) {
        static final Codec<Boss> CODEC = RecordCodecBuilder.create(boss -> boss
                .group(BlockPos.CODEC.fieldOf("pos").forGetter(Boss::pos), ResourceLocation.CODEC.fieldOf("boss").forGetter(Boss::boss))
                .apply(boss, Boss::new));
    }

    private record Room(BlockPos pos, boolean free) {
        static final Codec<Room> CODEC = RecordCodecBuilder.create(
                room -> room.group(BlockPos.CODEC.fieldOf("pos").forGetter(Room::pos), Codec.BOOL.fieldOf("free").forGetter(Room::free))
                        .apply(room, Room::new));
    }

    private record Due(BlockPos pos, long at) {
        static final Codec<Due> CODEC = RecordCodecBuilder
                .create(due -> due.group(BlockPos.CODEC.fieldOf("pos").forGetter(Due::pos), Codec.LONG.fieldOf("at").forGetter(Due::at))
                        .apply(due, Due::new));
    }

    public record Next(BlockPos pos, ResourceLocation boss, String tier, int stars, String type, long at) {
        static final Codec<Next> CODEC = RecordCodecBuilder.create(next -> next
                .group(BlockPos.CODEC.fieldOf("pos").forGetter(Next::pos), ResourceLocation.CODEC.fieldOf("boss").forGetter(Next::boss),
                        Codec.STRING.fieldOf("tier").forGetter(Next::tier), Codec.INT.fieldOf("stars").forGetter(Next::stars),
                        Codec.STRING.fieldOf("type").forGetter(Next::type), Codec.LONG.fieldOf("at").forGetter(Next::at))
                .apply(next, Next::new));
    }

    private DenRecords() {
    }

    private DenRecords(List<MapDens.Den> dens, Map<UUID, List<BlockPos>> seen, Map<UUID, List<BlockPos>> beaten, List<Due> due,
            List<Next> next, List<Room> room, List<BlockPos> alwaysMax, List<Boss> bosses, List<Due> standard, List<BlockPos> placed) {
        for (MapDens.Den den : dens) {
            this.dens.put(den.pos(), den);
        }
        seen.forEach((player, positions) -> this.seen.put(player, new HashSet<>(positions)));
        beaten.forEach((player, positions) -> this.beaten.put(player, new HashSet<>(positions)));
        for (Due each : due) {
            this.due.put(each.pos(), each.at());
        }
        for (Next each : next) {
            this.next.put(each.pos(), each);
        }
        for (Room each : room) {
            this.room.put(each.pos(), each.free());
        }
        this.alwaysMax.addAll(alwaysMax);
        for (Boss each : bosses) {
            this.bosses.put(each.pos(), each.boss());
        }
        for (Due each : standard) {
            this.standard.put(each.pos(), each.at());
        }
        this.placed.addAll(placed);
    }

    public static DenRecords get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE, FILE);
    }

    private static DenRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        return CODEC.parse(NbtOps.INSTANCE, tag)
                .resultOrPartial(error -> RaidDenPlus.LOGGER.warn("Couldn't read the saved raid dens: {}", error))
                .orElseGet(DenRecords::new);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Tag saved = CODEC.encodeStart(NbtOps.INSTANCE, this)
                .resultOrPartial(error -> RaidDenPlus.LOGGER.warn("Couldn't save the raid dens: {}", error))
                .orElse(null);
        if (saved instanceof CompoundTag compound) tag.merge(compound);
        return tag;
    }

    private static Map<UUID, List<BlockPos>> lists(Map<UUID, Set<BlockPos>> sets) {
        Map<UUID, List<BlockPos>> lists = new HashMap<>();
        sets.forEach((player, positions) -> lists.put(player, List.copyOf(positions)));
        return lists;
    }

    public Collection<MapDens.Den> dens() {
        return dens.values();
    }

    public boolean put(MapDens.Den den) {
        if (den.equals(dens.put(den.pos(), den))) return false;
        setDirty();
        return true;
    }

    public void drop(BlockPos pos) {
        dens.remove(pos);
        seen.values().forEach(positions -> positions.remove(pos));
        beaten.values().forEach(positions -> positions.remove(pos));
        due.remove(pos);
        next.remove(pos);
        room.remove(pos);
        alwaysMax.remove(pos);
        bosses.remove(pos);
        placed.remove(pos);
        setDirty();
    }

    public boolean has(BlockPos pos) {
        return dens.containsKey(pos);
    }

    public Map<BlockPos, Long> standard() {
        return standard;
    }

    public boolean standard(BlockPos pos, @Nullable Long until) {
        Long was = until == null ? standard.remove(pos) : standard.put(pos.immutable(), until);
        if (!Objects.equals(was, until)) setDirty();
        return (was == null) != (until == null);
    }

    public boolean standardWaiting(long now) {
        for (long until : standard.values()) {
            if (until < 0 || until > now) return true;
        }
        return false;
    }

    public boolean placed(BlockPos pos) {
        return placed.contains(pos);
    }

    public void placed(BlockPos pos, boolean now) {
        if (now ? placed.add(pos.immutable()) : placed.remove(pos)) setDirty();
    }

    public @Nullable ResourceLocation boss(BlockPos pos) {
        return bosses.get(pos);
    }

    public void boss(BlockPos pos, @Nullable ResourceLocation boss) {
        if (boss == null ? bosses.remove(pos) != null : !boss.equals(bosses.put(pos.immutable(), boss))) setDirty();
    }

    public boolean beatenByAnyone(BlockPos pos) {
        for (Set<BlockPos> theirs : beaten.values()) {
            if (theirs.contains(pos)) return true;
        }
        return false;
    }

    public boolean fill(BlockPos pos) {
        MapDens.Den den = dens.get(pos);
        if (den == null) return false;
        Next to = next.get(pos);
        if (to != null) return put(shown(den, to));
        String boss = den.boss();
        List<String> aspects = den.bossAspects();
        List<String> types = den.bossTypes();
        ResourceLocation id = bosses.get(pos);
        if (id != null && boss.isEmpty()) {
            SvRaidBossTypes.Shape shape = SvRaidBossTypes.shape(id);
            boss = shape.species();
            aspects = shape.aspects();
        }
        if (id != null && types.isEmpty()) types = SvRaidBossTypes.of(id);
        long changes = den.changes() > 0 ? den.changes() : Math.max(0, due(pos));
        return put(new MapDens.Den(den.dimension(), pos, den.stars(), den.type(), den.active(), types, den.max(), boss, aspects, changes));
    }

    private MapDens.Den shown(MapDens.Den den, Next to) {
        SvRaidBossTypes.Shape shape = SvRaidBossTypes.shape(to.boss());
        return new MapDens.Den(den.dimension(), den.pos(), to.stars(), MegaDens.is(to.boss()) ? MegaDens.CARD : to.type(), true,
                SvRaidBossTypes.of(to.boss()), to.type().equals(MaxRaids.STELLAR), shape.species(), shape.aspects(),
                Math.max(0, due(den.pos())));
    }

    public @Nullable Boolean room(BlockPos pos) {
        return room.get(pos);
    }

    public void room(BlockPos pos, boolean free) {
        if (!Boolean.valueOf(free).equals(room.put(pos.immutable(), free))) setDirty();
    }

    public void keep(BlockPos pos, boolean max) {
        if (max) {
            alwaysMax.add(pos.immutable());
            room.remove(pos);
        } else {
            alwaysMax.remove(pos);
            room.put(pos.immutable(), false);
        }
        next.remove(pos);
        setDirty();
    }

    public boolean alwaysMax(BlockPos pos) {
        return alwaysMax.contains(pos);
    }

    public boolean see(UUID player, BlockPos pos) {
        if (!seen.computeIfAbsent(player, id -> new HashSet<>()).add(pos)) return false;
        setDirty();
        return true;
    }

    public long due(BlockPos pos) {
        return due.getOrDefault(pos, 0L);
    }

    public void due(BlockPos pos, long at) {
        long was = due(pos);
        if (was == at) return;
        due.put(pos, at);
        setDirty();
    }

    public Next next(BlockPos pos) {
        return next.get(pos);
    }

    public void next(BlockPos pos, Next to) {
        if (to == null) {
            if (next.remove(pos) != null) setDirty();
            return;
        }
        next.put(pos, to);
        MapDens.Den den = dens.get(pos);
        if (den != null) dens.put(pos, shown(den, to));
        beaten.values().forEach(positions -> positions.remove(pos));
        setDirty();
    }

    public boolean beat(UUID player, BlockPos pos, boolean now) {
        Set<BlockPos> theirs = beaten.get(player);
        if (now ? theirs != null && theirs.contains(pos) : theirs == null || !theirs.contains(pos)) return false;
        if (now) {
            beaten.computeIfAbsent(player, id -> new HashSet<>()).add(pos);
        } else {
            theirs.remove(pos);
        }
        setDirty();
        return true;
    }

    public void collect(UUID player, List<MapDens.Den> into) {
        for (BlockPos pos : seen.getOrDefault(player, Set.of())) {
            MapDens.Den den = dens.get(pos);
            if (den == null) continue;
            boolean done = beaten.getOrDefault(player, Set.of()).contains(pos);
            into.add(done ? new MapDens.Den(den.dimension(), den.pos(), den.stars(), den.type(), false, den.bossTypes(), den.max(),
                    den.boss(), den.bossAspects(), den.changes()) : den);
        }
    }
}
