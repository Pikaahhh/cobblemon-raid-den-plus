package dev.raiddenplus.compat;

import com.cobblemon.mod.common.pokemon.Pokemon;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.raid.RaidType;
import dev.raiddenplus.maps.DenKind;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;

public final class SvRaidTypes {
    private static final String[] TYPES = {"normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost", "steel", "fire",
            "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy"};
    private static final int MAX_WAIT_TICKS = 1200;

    private record StartedRaid(RaidType tera, @Nullable RaidType crystalType) {}

    private static final ThreadLocal<RaidType> CURRENT_TERA = new ThreadLocal<>();
    private static final ThreadLocal<RaidType> CRYSTAL_TYPE = new ThreadLocal<>();
    private static final Map<UUID, StartedRaid> STARTED_RAIDS = new HashMap<>();
    // World generation can add to this from another thread
    private static final Queue<BlockEntity> TO_ROLL = new ConcurrentLinkedQueue<>();
    private static final Map<BlockEntity, Integer> TICKS_WAITED = new IdentityHashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            STARTED_RAIDS.clear();
            TO_ROLL.clear();
            TICKS_WAITED.clear();
        });
    }

    static String randomType() { return TYPES[ThreadLocalRandom.current().nextInt(TYPES.length)]; }
    public static @Nullable RaidType getTera() { return CURRENT_TERA.get(); }
    static @Nullable RaidType getCrystalType() { return CRYSTAL_TYPE.get(); }

    public static void setTera(@Nullable RaidType type) {
        CRYSTAL_TYPE.remove();
        if (type == null) CURRENT_TERA.remove();
        else CURRENT_TERA.set(type);
    }

    public static void setFromCrystal(RaidCrystalBlockEntity crystal) {
        if (StandardDens.isStandard(crystal) || MegaDens.isMega(crystal)) {
            setTera(null);
            return;
        }

        BlockState state = crystal.getBlockState();
        RaidType crystalType = null;
        if (state.hasProperty(RaidCrystalBlock.RAID_TYPE)) crystalType = state.getValue(RaidCrystalBlock.RAID_TYPE);
        int stars = SvRaidTiers.getStars(state);
        boolean isMax = MaxRaids.isMax(state);
        RaidType tera = null;
        if (SvRaidStars.isStellar(stars, isMax)) tera = RaidType.STELLAR;
        else if (stars == 7 && !isMax) tera = SvRaidTiers.getSevenStarTera(crystal.getRaidBossLocation());
        setTera(tera != null ? tera : crystalType);
        if (tera != null && tera != crystalType && crystalType != null) CRYSTAL_TYPE.set(crystalType);
        if (crystal.getUuid() != null && CURRENT_TERA.get() != null) {
            STARTED_RAIDS.put(crystal.getUuid(), new StartedRaid(CURRENT_TERA.get(), CRYSTAL_TYPE.get()));
        }
    }

    public static void setFromRaid(UUID raidId) {
        StartedRaid start = STARTED_RAIDS.remove(raidId);
        setTera(start == null ? null : start.tera);
        if (start != null && start.crystalType != null) CRYSTAL_TYPE.set(start.crystalType);
    }

    public static void setFromPokemon(@Nullable Pokemon pokemon) {
        RaidType type = null;
        try {
            if (pokemon != null) type = RaidType.valueOf(pokemon.getTeraType().showdownId().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            // The type is from another mod so there's nothing to match it to
        }
        setTera(type);
    }

    public static void queueRoll(RaidCrystalBlockEntity crystal) {
        if (!StandardDens.isStandard(crystal)) TO_ROLL.add(crystal);
    }

    static void cancelRoll(BlockEntity crystal) { TO_ROLL.removeIf(queued -> queued == crystal); }

    public static boolean isRollPending(BlockEntity crystal) {
        return TO_ROLL.stream().anyMatch(queued -> queued == crystal) || TICKS_WAITED.containsKey(crystal);
    }

    private static void tick() {
        // The Tera type is still set if Raid Dens broke halfway through
        setTera(null);
        StandardDens.stopPicking();
        MegaDens.afterBossPick();
        SvRaidAccess.setBuildingFor(null, null);
        List<BlockEntity> crystals = new ArrayList<>();
        for (BlockEntity crystal = TO_ROLL.poll(); crystal != null; crystal = TO_ROLL.poll()) crystals.add(crystal);
        crystals.forEach(SvRaidTypes::rollType);
    }

    private static void rollType(BlockEntity crystal) {
        BlockPos pos = crystal.getBlockPos();
        if (crystal.isRemoved() || StandardDens.isStandard(crystal)) {
            TICKS_WAITED.remove(crystal);
            return;
        }

        if (!(crystal.getLevel() instanceof ServerLevel level)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null || level.getBlockEntity(pos) != crystal) {
            tryAgainLater(crystal);
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.hasProperty(RaidCrystalBlock.RAID_TYPE)) {
            TICKS_WAITED.remove(crystal);
            return;
        }
        if (MegaDens.isMega(crystal)) {
            TICKS_WAITED.remove(crystal);
            RaidType shownType = MegaDens.getCrystalType(state.getValue(RaidCrystalBlock.RAID_TYPE));
            if (state.getValue(RaidCrystalBlock.RAID_TYPE) != shownType) {
                DenBlocks.setBlock(level, pos, state.setValue(RaidCrystalBlock.RAID_TYPE, shownType), 3);
            }
            return;
        }

        DenRecords records = DenRecords.get(level);
        boolean roomUnknown = records.hasRoomForMax(pos) == null;
        DenKind placedKind = records.getPlacedKind(pos);
        Boolean isMaxNext;
        if (placedKind != null) isMaxNext = placedKind == DenKind.MAX;
        else isMaxNext = MaxRaids.checkNextBossMax(level, pos, state);
        if (isMaxNext == null && tryAgainLater(crystal)) return;
        TICKS_WAITED.remove(crystal);
        RaidCrystalBlockEntity den = crystal instanceof RaidCrystalBlockEntity raidCrystal ? raidCrystal : null;
        // There's no room for a Max den after all but it can still be a Mega one
        if (roomUnknown && Boolean.FALSE.equals(records.hasRoomForMax(pos)) && den != null
                && MegaDens.replacesBoss(records, pos, den, state)) {
            den.generateRaid(level, pos, state);
            return;
        }

        boolean isMax = Boolean.TRUE.equals(isMaxNext);
        String fixedType;
        if (isMax || den == null) fixedType = null;
        else fixedType = SvRaidStars.getCrystalType(SvRaidTiers.getStars(state), den.getRaidBossLocation());
        String value;
        if (isMax) value = MaxRaids.STELLAR;
        else if (fixedType != null) value = fixedType;
        else value = randomType();
        BlockState rolled = SvRaidCycle.withProperty(state, "raid_type", value);
        if (rolled == null) return;
        DenBlocks.setBlock(level, pos, rolled, 3);
        if (isMax) MaxRaids.clearPlantsAround(level, pos);
        SvRaidCycle.replaceUnfitBoss(level, pos, crystal, rolled, isMax);
    }

    private static boolean tryAgainLater(BlockEntity crystal) {
        if (TICKS_WAITED.merge(crystal, 1, Integer::sum) > MAX_WAIT_TICKS) {
            TICKS_WAITED.remove(crystal);
            return false;
        }
        TO_ROLL.add(crystal);
        return true;
    }
}
