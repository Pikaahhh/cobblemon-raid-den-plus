package dev.raiddenplus.maps;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidBossTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Saved data for one dimension behind the raid den map icons (MapDens): every den met as its chunk loaded, keyed by position, and
 * which of them each player has discovered, so dens already seen stay on the map through restarts. Raid Dens itself keeps no such
 * list. Any chunk load fills the first half; only a player coming near a den fills the second, and only the second is ever sent.
 * It also keeps each den's boss cycle (due, next) and Max room for compat.SvRaidCycle and compat.MaxRaids, and each den's boss as
 * last read loaded, so its card is filled while it is far off (fill).
 */
public final class DenRecords extends SavedData {
    private static final Codec<DenRecords> CODEC = RecordCodecBuilder.create(records -> records.group(
            MapDens.Den.CODEC.listOf().fieldOf("dens").forGetter(data -> List.copyOf(data.dens.values())),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, BlockPos.CODEC.listOf()).fieldOf("seen").forGetter(data -> lists(data.seen)),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, BlockPos.CODEC.listOf()).optionalFieldOf("beaten", Map.of()).forGetter(data -> lists(data.beaten)),
            Due.CODEC.listOf().optionalFieldOf("due", List.of()).forGetter(data -> data.due.entrySet().stream().map(e -> new Due(e.getKey(), e.getValue())).toList()),
            Next.CODEC.listOf().optionalFieldOf("next", List.of()).forGetter(data -> List.copyOf(data.next.values())),
            Room.CODEC.listOf().optionalFieldOf("room", List.of()).forGetter(data -> data.room.entrySet().stream().map(e -> new Room(e.getKey(), e.getValue())).toList()),
            BlockPos.CODEC.listOf().optionalFieldOf("power", List.of()).forGetter(data -> List.copyOf(data.power)),
            Boss.CODEC.listOf().optionalFieldOf("bosses", List.of()).forGetter(data -> data.bosses.entrySet().stream().map(e -> new Boss(e.getKey(), e.getValue())).toList())
    ).apply(records, DenRecords::new));
    /** Reads and writes CODEC through NBT; the file is data/raid_den_plus_raid_dens.dat in each dimension. */
    private static final SavedData.Factory<DenRecords> TYPE = new SavedData.Factory<>(DenRecords::new, DenRecords::load, null);
    private static final String FILE = "raid_den_plus_raid_dens";

    private final Map<BlockPos, MapDens.Den> dens = new HashMap<>();
    private final Map<UUID, Set<BlockPos>> seen = new HashMap<>();
    /** The dens each player has beaten since they last changed boss (as last seen loaded): theirs are drawn inactive. */
    private final Map<UUID, Set<BlockPos>> beaten = new HashMap<>();

    /** The game time each den's next boss is due (compat.SvRaidCycle): 0 or none, not known; -1 never. */
    private final Map<BlockPos, Long> due = new HashMap<>();
    /** The next boss picked for a den in an unloaded chunk, given to it as it loads. */
    private final Map<BlockPos, Next> next = new HashMap<>();
    /** Whether a natural Max place's den has the 3 x 3 round it free, decided once (compat.MaxRaids.room): true makes it a Max den
     *  at its next boss, false keeps it a Tera den. */
    private final Map<BlockPos, Boolean> room = new HashMap<>();
    /** The dens a Mega Showdown Power Spot made (compat.MaxRaids.turn): Max dens by the player's choice, wherever they are. */
    private final Set<BlockPos> power = new HashSet<>();
    /** The boss each den had as last read in a loaded chunk (Raid Dens' id, compat.SvRaidBossTypes.id). None for a den not read loaded
     *  yet: fill can't look its boss up, so compat.SvRaidCycle.early picks it one. */
    private final Map<BlockPos, ResourceLocation> bosses = new HashMap<>();

    private record Boss(BlockPos pos, ResourceLocation boss) {
        static final Codec<Boss> CODEC = RecordCodecBuilder.create(boss -> boss.group(BlockPos.CODEC.fieldOf("pos").forGetter(Boss::pos),
                ResourceLocation.CODEC.fieldOf("boss").forGetter(Boss::boss)).apply(boss, Boss::new));
    }

    private record Room(BlockPos pos, boolean free) {
        static final Codec<Room> CODEC = RecordCodecBuilder.create(room -> room.group(BlockPos.CODEC.fieldOf("pos").forGetter(Room::pos),
                Codec.BOOL.fieldOf("free").forGetter(Room::free)).apply(room, Room::new));
    }

    private record Due(BlockPos pos, long at) {
        static final Codec<Due> CODEC = RecordCodecBuilder.create(due -> due.group(BlockPos.CODEC.fieldOf("pos").forGetter(Due::pos),
                Codec.LONG.fieldOf("at").forGetter(Due::at)).apply(due, Due::new));
    }

    /** A den's next boss: Raid Dens' id for it, the raid_tier state's name and its stars, the Tera type, and the game time it counts from. */
    public record Next(BlockPos pos, ResourceLocation boss, String tier, int stars, String type, long at) {
        static final Codec<Next> CODEC = RecordCodecBuilder.create(next -> next.group(BlockPos.CODEC.fieldOf("pos").forGetter(Next::pos),
                ResourceLocation.CODEC.fieldOf("boss").forGetter(Next::boss), Codec.STRING.fieldOf("tier").forGetter(Next::tier),
                Codec.INT.fieldOf("stars").forGetter(Next::stars), Codec.STRING.fieldOf("type").forGetter(Next::type),
                Codec.LONG.fieldOf("at").forGetter(Next::at)).apply(next, Next::new));
    }

    private DenRecords() {}

    private DenRecords(List<MapDens.Den> dens, Map<UUID, List<BlockPos>> seen, Map<UUID, List<BlockPos>> beaten, List<Due> due, List<Next> next,
                       List<Room> room, List<BlockPos> power, List<Boss> bosses) {
        for (MapDens.Den den : dens) this.dens.put(den.pos(), den);
        seen.forEach((player, positions) -> this.seen.put(player, new HashSet<>(positions)));
        beaten.forEach((player, positions) -> this.beaten.put(player, new HashSet<>(positions)));
        for (Due each : due) this.due.put(each.pos(), each.at());
        for (Next each : next) this.next.put(each.pos(), each);
        for (Room each : room) this.room.put(each.pos(), each.free());
        this.power.addAll(power);
        for (Boss each : bosses) this.bosses.put(each.pos(), each.boss());
    }

    public static DenRecords get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE, FILE);
    }

    private static DenRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        return CODEC.parse(NbtOps.INSTANCE, tag).resultOrPartial(error -> RaidDenPlus.LOGGER.warn("Couldn't read the saved raid dens: {}", error))
                .orElseGet(DenRecords::new);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Tag saved = CODEC.encodeStart(NbtOps.INSTANCE, this).resultOrPartial(error -> RaidDenPlus.LOGGER.warn("Couldn't save the raid dens: {}", error))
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
        power.remove(pos);
        bosses.remove(pos);
        setDirty();
    }

    /** The boss the den had when last read loaded, or null when not known. */
    public @Nullable ResourceLocation boss(BlockPos pos) {
        return bosses.get(pos);
    }

    public void boss(BlockPos pos, @Nullable ResourceLocation boss) {
        if (boss == null ? bosses.remove(pos) != null : !boss.equals(bosses.put(pos.immutable(), boss))) setDirty();
    }

    /** Whether any player has beaten the den at its current boss. */
    public boolean beatenByAnyone(BlockPos pos) {
        for (Set<BlockPos> theirs : beaten.values()) if (theirs.contains(pos)) return true;
        return false;
    }

    /**
     * Called every second for a den in an unloaded chunk (MapDens): puts what is known of it on its card. Its picked boss (Next) as
     * next shows it, with its species and types looked up again in case they couldn't be at the pick; else the species and types of
     * the boss it had when last read loaded (bosses) where the record lacks them; and its next change from due where the record has
     * none (an emptied den comes back on the same clock). Dens saved without these get them without their chunk
     * loading. True when that changed the den.
     */
    public boolean fill(BlockPos pos) {
        MapDens.Den den = dens.get(pos);
        if (den == null) return false;
        Next to = next.get(pos);
        if (to != null) return put(shown(den, to));
        String boss = den.boss();
        List<String> aspects = den.bossAspects(), types = den.bossTypes();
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

    /** The den as its picked boss makes it: active, with its stars and Tera type, its species for the card's silhouette and its own
     *  next change (due) for the card's countdown. */
    private MapDens.Den shown(MapDens.Den den, Next to) {
        SvRaidBossTypes.Shape shape = SvRaidBossTypes.shape(to.boss());
        return new MapDens.Den(den.dimension(), den.pos(), to.stars(), to.type(), true, SvRaidBossTypes.of(to.boss()),
                to.type().equals(MaxRaids.STELLAR), shape.species(), shape.aspects(), Math.max(0, due(den.pos())));
    }

    /** A Max place's room (compat.MaxRaids.room): null not decided yet. */
    public @Nullable Boolean room(BlockPos pos) {
        return room.get(pos);
    }

    public void room(BlockPos pos, boolean free) {
        if (!Boolean.valueOf(free).equals(room.put(pos.immutable(), free))) setDirty();
    }

    /** Whether a Power Spot made the den here. */
    public boolean power(BlockPos pos) {
        return power.contains(pos);
    }

    public void power(BlockPos pos, boolean made) {
        if (made ? power.add(pos.immutable()) : power.remove(pos)) setDirty();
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

    /** The den's next boss picked (null: given to it): shown on the maps from now, beaten by nobody, with its species for the card's
     *  silhouette and its own next change (due, set first) for the card's countdown. */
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

    /** Whether this player has beaten the den now; true when that's news. */
    public boolean beat(UUID player, BlockPos pos, boolean now) {
        Set<BlockPos> theirs = beaten.get(player);
        if (now ? theirs != null && theirs.contains(pos) : theirs == null || !theirs.contains(pos)) return false;
        if (now) beaten.computeIfAbsent(player, id -> new HashSet<>()).add(pos);
        else theirs.remove(pos);
        setDirty();
        return true;
    }

    public void collect(UUID player, List<MapDens.Den> into) {
        for (BlockPos pos : seen.getOrDefault(player, Set.of())) {
            MapDens.Den den = dens.get(pos);
            if (den == null) continue;
            boolean done = beaten.getOrDefault(player, Set.of()).contains(pos);
            // beaten by them: the den they beat, out for them (a Max den's still drawn Max, its crystal stellar), back for them when its
            // boss changes (its card's "Back In")
            into.add(done ? new MapDens.Den(den.dimension(), den.pos(), den.stars(), den.type(), false, den.bossTypes(), den.max(),
                    den.boss(), den.bossAspects(), den.changes()) : den);
        }
    }
}
