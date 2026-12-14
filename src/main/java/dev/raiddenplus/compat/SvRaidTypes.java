package dev.raiddenplus.compat;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidType;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Gives every Tera raid a random Tera type, independent of the boss's own types. Raid Dens keeps a raid_type on each boss, but our
 * bosses only carry a placeholder there. Instead:
 * <ul>
 * <li>A crystal that has just been given a boss (RaidCrystalBlockEntity.setRaidBoss) gets one of the 18 types at random (not None
 *     or Stellar) on its block state's raid_type the next tick. That sets its colour, its beam and the den.</li>
 * <li>While a raid starts at a crystal (RaidCrystalBlock.startRaid picks the den, creates the boss and gives it its Tera type),
 *     RaidBoss.getType reports that crystal's type (context, through RaidBossTypeMixin).</li>
 * <li>While the reward pouch is built (RewardHandler.buildRaidPouch) it reports the reward Pokémon's Tera type.</li>
 * </ul>
 */
public final class SvRaidTypes {
    private static final ThreadLocal<RaidType> CONTEXT = new ThreadLocal<>();
    private static final List<BlockEntity> ROLL = new ArrayList<>();
    /** Crystals that were marked as a Power Spot den (MaxRaids.powerMarked) when given their boss, read before Raid Dens changes the state. */
    private static final Set<BlockEntity> MAX = Collections.newSetFromMap(new WeakHashMap<>());
    /**
     * Ticks to wait for a crystal created during chunk generation to be in the world. If the chunk takes longer, the crystal keeps
     * its boss's placeholder type until its next boss.
     */
    private static final int WAIT = 1200;
    private static final Map<BlockEntity, Integer> WAITING = new IdentityHashMap<>();
    static final String[] TYPES = {"NORMAL", "FIGHTING", "FLYING", "POISON", "GROUND", "ROCK", "BUG", "GHOST", "STEEL", "FIRE",
            "WATER", "GRASS", "ELECTRIC", "PSYCHIC", "ICE", "DRAGON", "DARK", "FAIRY"};

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(SvRaidTypes::tick);
    }

    /** The type RaidBoss.getType should report right now (RaidBossTypeMixin), or null for the boss's own. */
    public static @Nullable RaidType context() {
        return CONTEXT.get();
    }

    public static void set(@Nullable RaidType type) {
        if (type == null) CONTEXT.remove();
        else CONTEXT.set(type);
    }

    /** Sets the context to the crystal's raid_type while RaidCrystalBlock.startRaid runs. */
    public static void fromCrystal(RaidCrystalBlockEntity crystal) {
        BlockState state = crystal.getBlockState();
        set(state.hasProperty(RaidCrystalBlock.RAID_TYPE) ? state.getValue(RaidCrystalBlock.RAID_TYPE) : null);
    }

    /** Sets the context to the reward Pokémon's Tera type while RewardHandler.buildRaidPouch runs. */
    public static void fromPokemon(@Nullable Pokemon pokemon) {
        if (pokemon == null) {
            set(null);
            return;
        }
        try {
            set(RaidType.valueOf(pokemon.getTeraType().showdownId().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            set(null);   // a Tera type Raid Dens has no RaidType for
        }
    }

    /** Called from RaidCrystalTypeMixin when this crystal has just been given a boss; its type is rolled on the next tick. */
    public static void rolled(RaidCrystalBlockEntity crystal) {
        synchronized (ROLL) {
            ROLL.add(crystal);
            if (MaxRaids.powerMarked(crystal.getBlockState())) MAX.add(crystal);
            else MAX.remove(crystal);
        }
    }

    /** Called by SvRaidCycle when this crystal's type has already been picked. */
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
            if (be.isRemoved()) {
                WAITING.remove(be);
                continue;
            }
            BlockPos pos = be.getBlockPos();
            if (!(be.getLevel() instanceof ServerLevel level) || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                    || level.getBlockEntity(pos) != be) {
                if (WAITING.merge(be, 1, Integer::sum) > WAIT) WAITING.remove(be);
                else {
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
            boolean marked;
            synchronized (ROLL) {
                marked = MAX.contains(be);
            }
            // A Max den only goes where it has a 3x3 space. Wait for the surrounding ground to load like the chunk itself; if
            // that never happens in time, this one becomes a Tera den.
            Boolean room = MaxRaids.nextBoss(level, pos, state, marked);
            if (room == null && WAITING.merge(be, 1, Integer::sum) <= WAIT) {
                synchronized (ROLL) {
                    ROLL.add(be);
                }
                continue;
            }
            WAITING.remove(be);
            boolean max = Boolean.TRUE.equals(room);
            String pick = max ? MaxRaids.STELLAR : TYPES[ThreadLocalRandom.current().nextInt(TYPES.length)].toLowerCase(Locale.ROOT);
            BlockState rolled = with(state, RaidCrystalBlock.RAID_TYPE, pick);
            if (rolled != null) {
                level.setBlock(pos, rolled, 3);
                RaidDenPlus.LOGGER.debug("crystal at {} rolled {}", pos.toShortString(), pick);
                if (max) MaxRaids.turnedMax(level, pos);
            }
        }
    }

    private static <T extends Comparable<T>> @Nullable BlockState with(BlockState state, Property<T> prop, String name) {
        return prop.getValue(name).map(v -> state.setValue(prop, v)).orElse(null);
    }
}
