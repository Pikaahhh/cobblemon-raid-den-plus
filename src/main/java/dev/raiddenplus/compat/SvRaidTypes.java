package dev.raiddenplus.compat;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Gives every Tera raid a random Tera type, independent of the boss's own types. */
public final class SvRaidTypes {
    private static final ThreadLocal<RaidType> CONTEXT = new ThreadLocal<>();
    private static final ThreadLocal<RaidType> DEN = new ThreadLocal<>();

    private record Start(RaidType type, @Nullable RaidType den) {
    }

    private static final Map<UUID, Start> STARTED = new HashMap<>();
    private static final List<BlockEntity> ROLL = new ArrayList<>();
    private static final int WAIT = 1200;
    private static final Map<BlockEntity, Integer> WAITING = new IdentityHashMap<>();
    static final String[] TYPES = {"NORMAL", "FIGHTING", "FLYING", "POISON", "GROUND", "ROCK", "BUG", "GHOST", "STEEL", "FIRE", "WATER",
            "GRASS", "ELECTRIC", "PSYCHIC", "ICE", "DRAGON", "DARK", "FAIRY"};

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> STARTED.clear());
    }

    public static @Nullable RaidType context() {
        return CONTEXT.get();
    }

    public static void set(@Nullable RaidType type) {
        DEN.remove();
        if (type == null) {
            CONTEXT.remove();
        } else {
            CONTEXT.set(type);
        }
    }

    static @Nullable RaidType den() {
        return DEN.get();
    }

    public static void fromCrystal(RaidCrystalBlockEntity crystal) {
        if (StandardDens.is(crystal) || MegaDens.is(crystal)) {
            set(null);
            return;
        }
        BlockState state = crystal.getBlockState();
        RaidType own = state.hasProperty(RaidCrystalBlock.RAID_TYPE) ? state.getValue(RaidCrystalBlock.RAID_TYPE) : null;
        int stars = state.hasProperty(RaidCrystalBlock.RAID_TIER) ? state.getValue(RaidCrystalBlock.RAID_TIER).ordinal() + 1 : 0;
        boolean max = MaxRaids.isMax(state);
        RaidType tera = SvRaidStars.stellarTera(stars, max) ? RaidType.STELLAR
                : stars == 7 && !max ? SvRaidTiers.sevenTera(crystal.getRaidBossLocation()) : null;
        set(tera != null ? tera : own);
        if (tera != null && tera != own && own != null) {
            DEN.set(own);
            RaidDenPlus.LOGGER.debug("{} star Tera raid at {}: Tera {}, in its {} den", stars, crystal.getBlockPos().toShortString(), tera,
                    own);
        }
        if (crystal.getUuid() != null && CONTEXT.get() != null) STARTED.put(crystal.getUuid(), new Start(CONTEXT.get(), DEN.get()));
    }

    public static void forRaid(UUID raid) {
        Start start = STARTED.remove(raid);
        set(start == null ? null : start.type());
        if (start != null && start.den() != null) DEN.set(start.den());
    }

    public static boolean pending(BlockEntity crystal) {
        synchronized (ROLL) {
            for (BlockEntity be : ROLL) {
                if (be == crystal) return true;
            }
        }
        return WAITING.containsKey(crystal);
    }

    public static void fromPokemon(@Nullable Pokemon pokemon) {
        if (pokemon == null) {
            set(null);
            return;
        }
        try {
            set(RaidType.valueOf(pokemon.getTeraType().showdownId().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            set(null);
        }
    }

    public static void rolled(RaidCrystalBlockEntity crystal) {
        if (StandardDens.is(crystal)) return;
        synchronized (ROLL) {
            ROLL.add(crystal);
        }
    }

    static void keep(BlockEntity crystal) {
        synchronized (ROLL) {
            ROLL.removeIf(be -> be == crystal);
        }
    }

    private static void tick(MinecraftServer server) {
        List<BlockEntity> now;
        synchronized (ROLL) {
            if (ROLL.isEmpty()) return;
            now = new ArrayList<>(ROLL);
            ROLL.clear();
        }
        for (BlockEntity be : now) {
            if (be.isRemoved() || StandardDens.is(be)) {
                WAITING.remove(be);
                continue;
            }
            BlockPos pos = be.getBlockPos();
            if (!(be.getLevel() instanceof ServerLevel level)
                    || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null || level.getBlockEntity(pos) != be) {
                if (WAITING.merge(be, 1, Integer::sum) > WAIT) {
                    WAITING.remove(be);
                } else {
                    synchronized (ROLL) {
                        ROLL.add(be);
                    }
                }
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.hasProperty(RaidCrystalBlock.RAID_TYPE)) {
                WAITING.remove(be);
                continue;
            }
            if (MegaDens.is(be)) {
                WAITING.remove(be);
                RaidType own = state.getValue(RaidCrystalBlock.RAID_TYPE);
                RaidType shown = MegaDens.type(own);
                if (own != shown) DenBlocks.set(level, pos, state.setValue(RaidCrystalBlock.RAID_TYPE, shown), 3);
                continue;
            }
            DenRecords records = DenRecords.get(level);
            boolean unknown = records.room(pos) == null;
            Boolean room = MaxRaids.nextBoss(level, pos, state);
            if (room == null && WAITING.merge(be, 1, Integer::sum) <= WAIT) {
                synchronized (ROLL) {
                    ROLL.add(be);
                }
                continue;
            }
            WAITING.remove(be);
            if (unknown && Boolean.FALSE.equals(records.room(pos)) && be instanceof RaidCrystalBlockEntity crystal
                    && MegaDens.instead(records, pos, crystal, state)) {
                crystal.generateRaid(level, pos, state);
                RaidDenPlus.LOGGER.debug("Crystal at {} has no room for a Max den: a new boss picked (Mega)", pos.toShortString());
                continue;
            }
            boolean max = Boolean.TRUE.equals(room);
            String own = be instanceof RaidCrystalBlockEntity crystal && state.hasProperty(RaidCrystalBlock.RAID_TIER)
                    ? SvRaidStars.crystalType(state.getValue(RaidCrystalBlock.RAID_TIER).ordinal() + 1, crystal.getRaidBossLocation())
                    : null;
            String pick = max ? MaxRaids.STELLAR
                    : own != null ? own : TYPES[ThreadLocalRandom.current().nextInt(TYPES.length)].toLowerCase(Locale.ROOT);
            BlockState rolled = with(state, RaidCrystalBlock.RAID_TYPE, pick);
            if (rolled != null) {
                DenBlocks.set(level, pos, rolled, 3);
                RaidDenPlus.LOGGER.debug("Crystal at {} rolled {}", pos.toShortString(), pick);
                if (max) MaxRaids.turnedMax(level, pos);
                SvRaidCycle.fitDen(level, pos, be, rolled, max);
            }
        }
    }

    private static <T extends Comparable<T>> @Nullable BlockState with(BlockState state, Property<T> prop, String name) {
        return prop.getValue(name).map(v -> state.setValue(prop, v)).orElse(null);
    }
}
