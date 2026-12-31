package dev.raiddenplus.compat;

import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.config.RaidConfig;
import com.necro.raid.dens.common.data.raid.*;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidCrystalResetAccessor;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megaden.RedDistortions;
import dev.raiddenplus.megaden.UnsetMegas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Dens in unloaded chunks can't change so their next boss gets picked early
public final class SvRaidCycle {
    private static final Set<String> LOGGED = Collections.synchronizedSet(new HashSet<>());

    private static RaidRegistry getBossRegistry() { return CustomRaidRegistries.RAID_REGISTRY; }

    private static boolean logFailure(RuntimeException e) {
        if (LOGGED.add(e.toString())) {
            RaidDenPlus.LOGGER.warn("Couldn't change a raid den, so the map may lag behind until it works again", e);
        }
        return false;
    }

    static boolean rerollDen(ServerLevel level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        try {
            crystal.generateRaid(level, pos, state);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't re-roll the den at {}", pos.toShortString(), e);
            return false;
        }
    }

    private static long getResetTicks() {
        RaidConfig config = CobblemonRaidDens.CONFIG;
        if (config == null) return 0;
        return config.reset_time * 20L;
    }

    // 0 if the dens don't all change together because there's no way to know when the next one is
    private static long getCycleTicks() {
        RaidConfig config = CobblemonRaidDens.CONFIG;
        boolean isPredictable = config != null && config.reset_mode == RaidTimerMode.GAME_TIME && config.cycle_mode == RaidCycleMode.ALL;
        if (isPredictable) return Math.max(0, getResetTicks());
        return 0;
    }

    private static boolean canReset(BlockState state) {
        return state.getOptionalValue(RaidCrystalBlock.CAN_RESET).orElse(false) && getResetTicks() > 0;
    }

    public static long getNextChangeTime(ServerLevel level, @Nullable BlockEntity crystal, BlockState state) {
        if (!(crystal instanceof RaidCrystalBlockEntity raidCrystal) || !canReset(state)) return 0;
        long ticksLeft = raidCrystal.getTicksUntilNextReset();
        if (ticksLeft <= 0) return 0;
        long changeTime = level.getGameTime() + ticksLeft;
        // Real time and game time drift apart so you'd get a new number every time without rounding
        if (CobblemonRaidDens.CONFIG.reset_mode.name().contains("SYSTEM")) return Math.round(changeTime / 100.0) * 100;
        return changeTime;
    }

    public static void updateLoadedDen(ServerLevel level, DenRecords records, BlockPos pos, @Nullable BlockEntity crystal,
            BlockState state) {
        if (!(crystal instanceof RaidCrystalBlockEntity raidCrystal)) return;

        try {
            if (raidCrystal.isInProgress()) return;
            if (state.getOptionalValue(RaidCrystalBlock.ACTIVE).orElse(false) && !SvRaidTypes.isRollPending(raidCrystal)
                    && !SvRaidLobby.hasLobby(raidCrystal) && replaceUnfitBoss(level, pos, raidCrystal, state,
                    MaxDenShape.isMaxCrystal(state))) {
                return;
            }
            if (MaxRaids.isCrampedMaxDen(level, records, pos, state)) {
                raidCrystal.generateRaid(level, pos, state);
                return;
            }
            if (giveShownBoss(level, records, pos, raidCrystal, state)) return;
            if (!raidCrystal.canGenerateBoss(state)) {
                records.setChangesAt(pos, -1);
                return;
            }
            ResourceLocation boss = raidCrystal.getRaidBossLocation();
            boolean canReset = canReset(state);
            long ticksLeft = canReset ? raidCrystal.getTicksUntilNextReset() : -1;
            int stars = SvRaidTiers.getStars(state);
            String cycleMode = MaxRaids.getPropertyValue(state, "cycle_mode");
            if (boss == null || !getBossRegistry().exists(boss) || canReset && ticksLeft == 0 || !SvRaidStars.isOffered(stars)
                    || !SvRaidStars.canKeepBoss(stars, boss) || !UnsetMegas.canAppear(boss) && !cycleMode.equals("none")) {
                raidCrystal.generateRaid(level, pos, state);
                return;
            }
            if (getCycleTicks() > 0 && ticksLeft > 0 && (cycleMode.equals("config") || cycleMode.equals("all"))) {
                records.setChangesAt(pos, level.getGameTime() + ticksLeft);
            } else if (ticksLeft > 0 || !canReset) records.setChangesAt(pos, -1);
        } catch (RuntimeException e) {
            logFailure(e);
        }
    }

    public static boolean takeShownBoss(Level level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        if (!(level instanceof ServerLevel serverLevel)) return false;
        try {
            return giveShownBoss(serverLevel, DenRecords.get(serverLevel), pos, crystal, state);
        } catch (RuntimeException e) {
            return logFailure(e);
        }
    }

    private static boolean giveShownBoss(ServerLevel level, DenRecords records, BlockPos pos, RaidCrystalBlockEntity crystal,
            BlockState state) {
        DenRecords.NextBoss next = records.getNextBoss(pos);
        if (next == null) return false;
        if (RedDistortions.leaveWall(level, pos, crystal)) return true;
        records.setNextBoss(pos, null);
        if (!getBossRegistry().exists(next.boss()) || !UnsetMegas.canAppear(next.boss())
                || !applyNextBoss(level, pos, crystal, state, next)) {
            return false;
        }
        long cycleTicks = getCycleTicks();
        records.setChangesAt(pos, cycleTicks > 0 ? next.changesAt() + cycleTicks : 0);
        return true;
    }

    public static boolean updateUnloadedDen(ServerLevel level, DenRecords records, BlockPos pos, int stars) {
        long dueTime = records.getChangesAt(pos);
        long now = level.getGameTime();
        DenRecords.NextBoss next = records.getNextBoss(pos);
        boolean bossStillValid = SvRaidStars.isOffered(stars) && UnsetMegas.canAppear(next != null ? next.boss() : records.getBoss(pos));
        if (bossStillValid && (dueTime < 0 || dueTime > 0 && now < dueTime)) return false;
        try {
            long cycleTicks = getCycleTicks();
            if (cycleTicks <= 0) return false;
            RandomSource random = level.getRandom();
            RaidTier tier = RaidTier.getWeightedRandom(random, level);
            ResourceLocation boss;
            records.onReset(pos);
            MegaDens.beforePreviewPick(records, pos);
            try {
                boss = getBossRegistry().getRandomRaidBoss(random, level, tier, null, null, false);
            } finally {
                MegaDens.afterBossPick();
            }
            if (boss == null) return false;
            RaidTier bossTier = SvRaidTiers.getTier(boss);
            if (bossTier != null) tier = bossTier;
            String type;
            if (MegaDens.isMega(boss)) {
                type = MegaDens.getCrystalType(SvRaidTiers.getType(boss)).getSerializedName();
            } else {
                boolean isMax = MaxRaids.isNextBossMaxUnloaded(records, pos);
                type = isMax ? MaxRaids.STELLAR : SvRaidTypes.randomType();
                boss = findFittingBoss(boss, tier, isMax, level, random);
                String fixedType = isMax ? null : SvRaidStars.getCrystalType(tier.ordinal() + 1, boss);
                if (fixedType != null) type = fixedType;
            }
            getBossRegistry().requestRaidBoss(boss);
            // The dens could've been due to change a few times by now
            long changedAt = now;
            if (dueTime > 0 && now >= dueTime) changedAt = dueTime + (now - dueTime) / cycleTicks * cycleTicks;

            records.setChangesAt(pos, changedAt + cycleTicks);
            records.setNextBoss(pos, new DenRecords.NextBoss(pos, boss, tier.name().toLowerCase(Locale.ROOT), tier.ordinal() + 1, type,
                    changedAt));
            return true;
        } catch (RuntimeException e) {
            return logFailure(e);
        }
    }

    public static boolean pickEarlyBoss(ServerLevel level, DenRecords records, BlockPos pos, MapDens.Den den) {
        if (!den.boss().isEmpty() || den.type().equals(MegaDens.MAP_CARD) || !den.active() || records.getNextBoss(pos) != null
                || records.getBoss(pos) != null || records.isBeatenByAnyone(pos)) {
            return false;
        }

        int stars = den.stars();
        if (stars < 1 || stars > RaidTier.values().length || !SvRaidStars.isOffered(stars)) return false;
        long dueTime = records.getChangesAt(pos);
        long now = level.getGameTime();
        if (dueTime <= now) return false;
        try {
            long cycleTicks = getCycleTicks();
            if (cycleTicks <= 0 || dueTime - now > cycleTicks) return false;
            RaidTier tier = RaidTier.values()[stars - 1];
            ResourceLocation boss = getBossRegistry().getRandomRaidBoss(level.getRandom(), level, tier, null, null, false);
            if (boss == null) return false;
            RaidTier bossTier = SvRaidTiers.getTier(boss);
            if (bossTier != null && bossTier != tier) return false;
            boss = findFittingBoss(boss, tier, den.type().equals(MaxRaids.STELLAR), level, level.getRandom());
            getBossRegistry().requestRaidBoss(boss);
            records.setNextBoss(pos, new DenRecords.NextBoss(pos, boss, tier.name().toLowerCase(Locale.ROOT), stars, den.type(),
                    dueTime - cycleTicks));
            return true;
        } catch (RuntimeException e) {
            return logFailure(e);
        }
    }

    private static boolean applyNextBoss(ServerLevel level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state,
            DenRecords.NextBoss next) {
        String type = next.type();
        // Turns out there's no room for a Max den
        if (type.equals(MaxRaids.STELLAR) && !MaxRaids.canStayMax(level, pos, state)) {
            String fixedType = SvRaidStars.getCrystalType(next.stars(), next.boss());
            type = fixedType == null ? SvRaidTypes.randomType() : fixedType;
        }

        boolean isMax = type.equals(MaxRaids.STELLAR);
        BlockState newState = withProperty(withProperty(withProperty(state, "raid_tier", next.tier()), "raid_type", type),
                "is_active", "true");
        if (newState == null) return false;
        crystal.setRaidBoss(next.boss(), next.changesAt());
        crystal.setWishesLeft(CobblemonRaidDens.CONFIG.wish_uses);
        SvRaidTypes.cancelRoll(crystal);
        getBossRegistry().requestRaidBoss(next.boss());
        DenBlocks.setBlock(level, pos, newState, 2);
        if (isMax) MaxRaids.clearPlantsAround(level, pos);
        replaceUnfitBoss(level, pos, crystal, newState, isMax);
        return true;
    }

    static boolean replaceUnfitBoss(ServerLevel level, BlockPos pos, BlockEntity crystal, BlockState state, boolean isMaxDen) {
        int stars = SvRaidTiers.getStars(state);
        if (MegaDens.isMega(crystal) || !(crystal instanceof RaidCrystalBlockEntity raidCrystal) || stars == 0
                || !SvRaidStars.isOffered(stars)) {
            return false;
        }

        try {
            ResourceLocation boss = raidCrystal.getRaidBossLocation();
            if (boss == null) return false;
            if (isAllowedInDen(boss, stars == 6, isMaxDen)) return !isMaxDen && updateCrystalType(level, pos, state, boss, stars);
            ResourceLocation newBoss = findFittingBoss(boss, RaidTier.values()[stars - 1], isMaxDen, level, level.getRandom());
            if (newBoss.equals(boss)) {
                if (stars == 6 && LOGGED.add(level.dimension().location() + pos.toShortString())) {
                    RaidDenPlus.LOGGER.warn("The 6 star den at {} has {}, but no {} boss was found to replace it", pos.toShortString(), boss,
                            isMaxDen ? "G-Max" : "Tera");
                }
                return false;
            }
            RaidResetContext lastReset = ((RaidCrystalResetAccessor) raidCrystal).raid_den_plus$getLastReset();
            raidCrystal.setRaidBoss(newBoss, lastReset == null ? level.getGameTime() : lastReset.gameTime());
            // The new one still changes at the same time
            if (lastReset != null) ((RaidCrystalResetAccessor) raidCrystal).raid_den_plus$setLastReset(lastReset);

            SvRaidTypes.cancelRoll(raidCrystal);
            getBossRegistry().requestRaidBoss(newBoss);
            if (!isMaxDen) updateCrystalType(level, pos, level.getBlockState(pos), newBoss, stars);
            return true;
        } catch (RuntimeException e) {
            return logFailure(e);
        }
    }

    private static boolean updateCrystalType(ServerLevel level, BlockPos pos, BlockState state, ResourceLocation boss, int stars) {
        String fixedType = SvRaidStars.getCrystalType(stars, boss);
        BlockState newState;
        if (fixedType == null || fixedType.equals(MaxRaids.getPropertyValue(state, "raid_type"))) newState = null;
        else newState = withProperty(state, "raid_type", fixedType);
        if (newState == null) return false;
        DenBlocks.setBlock(level, pos, newState, 2);
        return true;
    }

    private static ResourceLocation findFittingBoss(ResourceLocation boss, RaidTier tier, boolean isMaxDen, Level level,
            RandomSource random) {
        boolean isSixStar = tier == RaidTier.TIER_SIX;
        if (isAllowedInDen(boss, isSixStar, isMaxDen)) return boss;
        ResourceLocation other;
        if (isSixStar) other = pickSixStarBoss(isMaxDen, random);
        else other = SvRaidTiers.pickBossForDen(random, level, tier, isMaxDen);
        if (other == null || !isSixStar && (SvRaidTiers.getStars(other) != tier.ordinal() + 1 || !SvRaidTiers.fitsDen(other, isMaxDen))) {
            return boss;
        }
        return other;
    }

    static boolean canBeInDen(ResourceLocation boss, boolean isMaxDen) {
        return isAllowedInDen(boss, isSixStar(boss), isMaxDen);
    }

    // 6 star Max dens only have G-Max bosses or ones that another pack made for Dynamax
    private static boolean isAllowedInDen(ResourceLocation boss, boolean isSixStar, boolean isMaxDen) {
        if (!isSixStar) return SvRaidTiers.fitsDen(boss, isMaxDen);
        if (isMaxDen) {
            return SvRaidStars.isGmax(boss) || SvRaidTiers.isFromOtherPack(boss) && SvRaidTiers.isDynamaxOnly(boss);
        }
        return !SvRaidStars.isGmax(boss) && SvRaidTiers.fitsDen(boss, false);
    }

    static @Nullable ResourceLocation pickSixStarBoss(boolean isMaxDen, RandomSource random) {
        List<ResourceLocation> candidates = List.copyOf(getBossRegistry().getAll()).stream()
                .filter(id -> !StandardDens.isStandard(id) && !MegaDens.isMega(id) && isSixStar(id)
                && isAllowedInDen(id, true, isMaxDen)).toList();
        if (isMaxDen) return SvRaidTiers.pickWeighted(candidates.stream().filter(id -> SvRaidTiers.canHaveStars(6, id)).toList(), random);
        for (int attempt = 0; attempt < 60 && !candidates.isEmpty(); attempt++) {
            ResourceLocation id = SvRaidTiers.pickBySpecies(candidates, random);
            if (SvRaidTiers.canHaveStars(6, id)) return id;
        }
        return null;
    }

    private static boolean isSixStar(ResourceLocation id) {
        if (id.getNamespace().equals(RaidDenPlus.NAMESPACE)) return id.getPath().startsWith("t6/");
        return SvRaidTiers.getTier(id) == RaidTier.TIER_SIX;
    }

    // Found by name in case Raid Dens changes its crystals
    static @Nullable BlockState withProperty(@Nullable BlockState state, String property, String value) {
        Property<?> foundProperty = null;
        if (state != null) foundProperty = state.getBlock().getStateDefinition().getProperty(property);
        if (foundProperty == null) return null;
        return withParsedValue(state, foundProperty, value);
    }

    private static <T extends Comparable<T>> @Nullable BlockState withParsedValue(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(parsed -> state.setValue(property, parsed)).orElse(null);
    }
}
