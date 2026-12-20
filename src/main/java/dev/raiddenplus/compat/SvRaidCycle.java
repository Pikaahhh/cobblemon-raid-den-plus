package dev.raiddenplus.compat;

import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.config.RaidConfig;
import com.necro.raid.dens.common.data.raid.RaidCycleMode;
import com.necro.raid.dens.common.data.raid.RaidResetContext;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidTimerMode;
import com.necro.raid.dens.common.registry.CustomRaidRegistries;
import com.necro.raid.dens.common.registry.custom.RaidRegistry;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidCrystalResetAccessor;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps every raid den matching what the map shows. Raid Dens gives a crystal its next boss (with tier and type) after reset_time,
 * but only when the crystal ticks, so a den seen on the map would change as a player came near it. Instead:
 * <ul>
 * <li>A den in a loaded chunk that is due, or whose boss no longer exists, gets its next boss within a second however far away the
 *     players are (loaded, called from maps.MapDens every second).</li>
 * <li>A den in an unloaded chunk has its next boss picked when it falls due (unloaded). The pick is stored in the den's record
 *     (DenRecords.Next), shown on the maps straight away, and given to the crystal when its chunk loads.</li>
 * <li>A den in an unloaded chunk whose boss the maps have never known (saved without one and not loaded since) gets
 *     its boss picked early, in its own stars and Tera type and on its own clock (early).</li>
 * <li>A 6 star den's boss is made to fit its den (fitSix, SvRaidStars): a G-Max boss or another pack's Dynamax boss in a Max den,
 *     any other in a Tera den.</li>
 * <li>A 7 star den's boss must fit 7 stars (SvRaidStars.keeps): a den holding one that doesn't (a legendary that isn't
 *     implemented) gets a new boss.</li>
 * <li>A Dynamax boss (our 7 star Max den ones, or another pack's) only goes in a Max den and a Tera boss only in a Tera den (fitDen,
 *     SvRaidTiers.denFits), and a 7 star Tera den's crystal shows its boss's own Tera type (SvRaidStars.crystalType).</li>
 * </ul>
 * Picks use Raid Dens' own logic (weighted tier, then a boss of that tier) with a random Tera type from SvRaidTypes. Only crystals
 * on Raid Dens' default reset rules (game time, everything cycling) are handled; others are left to Raid Dens. A failure inside
 * Raid Dens switches this off and leaves dens to Raid Dens.
 */
public final class SvRaidCycle {
    private static boolean broken;

    private SvRaidCycle() {
    }

    private static RaidRegistry bosses() {
        return CustomRaidRegistries.RAID_REGISTRY;
    }

    private static boolean fail(RuntimeException e) {
        broken = true;
        RaidDenPlus.LOGGER.warn("Raid Dens' crystals failed; dens will change on Raid Dens' own schedule and the map may lag behind", e);
        return false;
    }

    /**
     * Called by SvRaidLobby when a player clicks a den whose star level is turned off (SvRaidStars.offered). Picks
     * a new boss the way Raid Dens does; the star pick goes through RaidTierWeightMixin, so it lands on an allowed level. False if
     * that couldn't run.
     */
    static boolean redo(ServerLevel level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        if (broken) return false;
        try {
            crystal.generateRaid(level, pos, state);
            RaidDenPlus.LOGGER.debug("The den at {} was {} stars, which are turned off: picked a new boss", pos.toShortString(), value(state, "raid_tier"));
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't re-roll the den at {}", pos.toShortString(), e);
            return false;
        }
    }

    /** Ticks between a den's bosses, or 0 unless dens reset on game time with everything cycling (then nothing is picked ahead). */
    private static long cycle() {
        RaidConfig c = CobblemonRaidDens.CONFIG;
        if (c == null || c.reset_mode != RaidTimerMode.GAME_TIME || c.cycle_mode != RaidCycleMode.ALL) return 0;
        return Math.max(0, c.reset_time * 20L);
    }

    /**
     * The game time this loaded crystal next changes boss, or comes back if it is inactive (Raid Dens resets an emptied crystal on
     * the same clock). Used for the countdown on its map card (maps.DenCard). 0 when it doesn't reset or it can't be worked out.
     */
    public static long changesAt(ServerLevel level, @Nullable BlockEntity crystal, BlockState state) {
        if (!(crystal instanceof RaidCrystalBlockEntity raidCrystal) || broken) return 0;
        if (!value(state, "can_reset").equals("true") || resetTicks() <= 0) return 0;
        long left = raidCrystal.getTicksUntilNextReset();
        if (left <= 0) return 0;
        long at = level.getGameTime() + left;
        // A wall-clock reset (SYSTEM_TIME) drifts against game time when the server lags. Round to 5 seconds so the den isn't
        // resent every second because of it.
        return CobblemonRaidDens.CONFIG.reset_mode.name().contains("SYSTEM") ? Math.round(at / 100.0) * 100 : at;
    }

    /** Called every second for a recorded den in a loaded chunk: gives it its picked boss, or its next boss now if it is due. */
    public static void loaded(ServerLevel level, DenRecords records, BlockPos pos, @Nullable BlockEntity crystal, BlockState state) {
        if (!(crystal instanceof RaidCrystalBlockEntity raidCrystal) || broken) return;
        try {
            if (raidCrystal.isInProgress()) return;
            if (value(state, "is_active").equals("true") && !SvRaidTypes.pending(crystal) && !SvRaidLobby.hasLobby(crystal)
                    && fitDen(level, pos, raidCrystal, state, MaxRaids.isMax(state))) return;
            // a Max den made before its room was checked, now known to be cramped: a new boss at once, which comes out Tera
            if (MaxRaids.crampedMax(level, records, pos, state)) {
                raidCrystal.generateRaid(level, pos, state);
                RaidDenPlus.LOGGER.debug("The Max den at {} has no room: a new boss picked (Tera)", pos.toShortString());
                return;
            }
            long now = level.getGameTime(), cycle = cycle();
            if (shown(level, records, pos, raidCrystal, state)) return;
            if (!raidCrystal.canGenerateBoss(state)) {
                records.due(pos, -1);
                return;
            }
            ResourceLocation boss = raidCrystal.getRaidBossLocation();
            boolean resets = value(state, "can_reset").equals("true") && resetTicks() > 0;
            long left = resets ? raidCrystal.getTicksUntilNextReset() : -1;
            int stars = SvRaidTiers.stars(value(state, "raid_tier").toUpperCase(Locale.ROOT));
            if (boss == null || !bosses().exists(boss) || resets && left == 0 || !SvRaidStars.offered(stars) || !SvRaidStars.keeps(stars, boss)) {
                raidCrystal.generateRaid(level, pos, state);
                RaidDenPlus.LOGGER.debug("The den at {} is due a new boss (had {})", pos.toShortString(), boss);
                return;
            }
            String mode = value(state, "cycle_mode");
            records.due(pos, cycle > 0 && resets && left > 0 && (mode.equals("config") || mode.equals("all")) ? now + left : left > 0 || !resets ? -1 : records.due(pos));
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /**
     * Called from RaidCycleMixin when a crystal is about to pick a boss itself, which happens if it ticks before the maps check it.
     * True when a boss was already picked for it and has now been given to it.
     */
    public static boolean take(Level level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        if (!(level instanceof ServerLevel server) || broken) return false;
        try {
            return shown(server, DenRecords.get(server), pos, crystal, state);
        } catch (RuntimeException e) {
            return fail(e);
        }
    }

    /** Gives this den the boss picked for it while it was unloaded; false if there is none. */
    private static boolean shown(ServerLevel level, DenRecords records, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        DenRecords.Next next = records.next(pos);
        if (next == null) return false;
        records.next(pos, null);
        if (!bosses().exists(next.boss()) || !give(level, pos, crystal, state, next)) return false;
        long cycle = cycle();
        records.due(pos, cycle > 0 ? next.at() + cycle : 0);
        return true;
    }

    private static long resetTicks() {
        RaidConfig c = CobblemonRaidDens.CONFIG;
        return c == null ? 0 : c.reset_time * 20L;
    }

    /**
     * Called every second for a recorded den in an unloaded chunk. Once it is due, or its star level is turned off (SvRaidStars),
     * its next boss is picked and shown. True when that changed it.
     */
    public static boolean unloaded(ServerLevel level, DenRecords records, BlockPos pos, int stars, String was) {
        if (broken) return false;
        long at = records.due(pos), now = level.getGameTime();
        boolean off = !SvRaidStars.offered(stars);
        if (!off && (at < 0 || at > 0 && now < at)) return false;   // never, or not yet (0 means unknown, which counts as due)
        try {
            long cycle = cycle();
            if (cycle <= 0) return false;
            RandomSource random = level.getRandom();
            RaidTier tier = RaidTier.getWeightedRandom(random, level);
            ResourceLocation boss = bosses().getRandomRaidBoss(random, level, tier, null, null, false);
            if (boss == null) return false;
            // a 7 star roll that no other pack's boss fits comes back lower (SvRaidTiers.check)
            RaidTier picked = SvRaidTiers.tierOf(boss);
            if (picked != null) tier = picked;
            // the reset it would have had: after a long time away several have passed, and only the last counts
            long when = at > 0 && now >= at ? at + (now - at) / cycle * cycle : now;
            String[] types = SvRaidTypes.TYPES;
            // a Max den only where it is known to have a free 3x3 space
            String type = MaxRaids.nextBossUnloaded(records, pos, was) ? MaxRaids.STELLAR : types[ThreadLocalRandom.current().nextInt(types.length)].toLowerCase(Locale.ROOT);
            boss = fitting(boss, tier, type.equals(MaxRaids.STELLAR), level, random);
            String own = type.equals(MaxRaids.STELLAR) ? null : SvRaidStars.crystalType(tier.ordinal() + 1, boss);
            if (own != null) type = own;
            bosses().requestRaidBoss(boss);   // loaded ahead, so a boss not named for its species can be looked up for the map
            records.due(pos, when + cycle);   // set first, so the den shown from now on counts down to it (DenRecords.next)
            records.next(pos, new DenRecords.Next(pos, boss, tier.name().toLowerCase(Locale.ROOT), tier.ordinal() + 1, type, when));
            RaidDenPlus.LOGGER.debug("The den at {} will be {} ({}, {} Tera)", pos.toShortString(), boss, tier, type);
            return true;
        } catch (RuntimeException e) {
            return fail(e);
        }
    }

    /**
     * Called every second for a recorded den in an unloaded chunk whose boss the maps have never had: one saved without a boss
     * and not read loaded since, so neither its species nor Raid Dens' id for its boss is kept (DenRecords.boss) and
     * its card has no boss or types. Its boss is picked now, as unloaded picks one, but in the den's own stars and Tera type (what
     * the map already shows) and on its own clock (counted from its last reset, due less a cycle, so "New Boss In" is unchanged), and
     * it gets that boss as its chunk loads. Only an active den, beaten by nobody, with its next change known and still ahead, on Raid
     * Dens' default reset rules (cycle). True when that changed it.
     */
    public static boolean early(ServerLevel level, DenRecords records, BlockPos pos, MapDens.Den den) {
        if (broken || !den.boss().isEmpty() || !den.active() || records.next(pos) != null || records.boss(pos) != null || records.beatenByAnyone(pos)) return false;
        RaidTier[] tiers = RaidTier.values();
        int stars = den.stars();
        if (stars < 1 || stars > tiers.length || !SvRaidStars.offered(stars)) return false;
        long due = records.due(pos), now = level.getGameTime();
        if (due <= now) return false;
        try {
            long cycle = cycle();
            if (cycle <= 0 || due - now > cycle) return false;
            RaidTier tier = tiers[stars - 1];
            ResourceLocation boss = bosses().getRandomRaidBoss(level.getRandom(), level, tier, null, null, false);
            if (boss == null) return false;
            RaidTier picked = SvRaidTiers.tierOf(boss);
            if (picked != null && picked != tier) return false;   // a 7 star pick can come back lower (SvRaidTiers.check)
            boss = fitting(boss, tier, den.type().equals(MaxRaids.STELLAR), level, level.getRandom());
            bosses().requestRaidBoss(boss);
            records.next(pos, new DenRecords.Next(pos, boss, tier.name().toLowerCase(Locale.ROOT), stars, den.type(), due - cycle));
            RaidDenPlus.LOGGER.debug("The den at {} had no boss on the map: it will be {} ({} stars, {} Tera, same clock)", pos.toShortString(), boss, stars, den.type());
            return true;
        } catch (RuntimeException e) {
            return fail(e);
        }
    }

    private static boolean give(ServerLevel level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state, DenRecords.Next next) {
        boolean max = next.type().equals(MaxRaids.STELLAR);
        if (max && !MaxRaids.mayStayMax(level, pos, state)) {   // a Max boss picked for a spot that turns out too cramped
            max = false;
            String own = SvRaidStars.crystalType(next.stars(), next.boss());
            next = new DenRecords.Next(next.pos(), next.boss(), next.tier(), next.stars(),
                    own != null ? own : SvRaidTypes.TYPES[ThreadLocalRandom.current().nextInt(SvRaidTypes.TYPES.length)].toLowerCase(Locale.ROOT), next.at());
        }
        BlockState to = with(with(with(state, "raid_tier", next.tier()), "raid_type", next.type()), "is_active", "true");
        if (to == null) return false;
        crystal.setRaidBoss(next.boss(), next.at());
        crystal.setWishesLeft(CobblemonRaidDens.CONFIG.wish_uses);   // a new boss, so its Wishing Piece uses refill as Raid Dens' own would
        SvRaidTypes.keep(crystal);   // its type is already picked
        bosses().requestRaidBoss(next.boss());
        level.setBlock(pos, to, 2);
        RaidDenPlus.LOGGER.debug("The den at {} now has the boss the map showed: {}, {} stars, {} Tera", pos.toShortString(), next.boss(), next.stars(), next.type());
        if (max) MaxRaids.turnedMax(level, pos);
        fitDen(level, pos, crystal, to, max);
        return true;
    }

    /**
     * Makes a 6 star den's boss fit its den (SvRaidStars): one of the G-Max bosses or another pack's Dynamax boss in a Max den, any
     * other in a Tera den bar a Dynamax boss (sixFits). Called through fitDen once it is known which the den is (SvRaidTypes: a crystal
     * just given its boss and its type; give: a boss picked while it was unloaded; loaded: every second, for any other den whose boss
     * doesn't fit yet). The den keeps its clock (its last reset) and its type. True when the boss was swapped. Nothing happens while
     * 6 stars are off, since such a den gets a new boss anyway.
     */
    static boolean fitSix(ServerLevel level, BlockPos pos, BlockEntity crystal, BlockState state, boolean max) {
        if (broken || !(crystal instanceof RaidCrystalBlockEntity raidCrystal) || !SvRaidStars.offered(6)) return false;
        if (!state.hasProperty(RaidCrystalBlock.RAID_TIER) || state.getValue(RaidCrystalBlock.RAID_TIER) != RaidTier.TIER_SIX) return false;
        try {
            ResourceLocation boss = raidCrystal.getRaidBossLocation();
            if (boss == null || sixFits(boss, max)) return false;
            ResourceLocation to = sixFor(max, level.getRandom());
            if (to == null) {
                RaidDenPlus.LOGGER.warn("The 6 star den at {} has {}, but no {} boss was found to replace it", pos.toShortString(), boss,
                        max ? "G-Max" : "Tera");
                return false;
            }
            swap(level, raidCrystal, to);
            RaidDenPlus.LOGGER.debug("The 6 star {} den at {}: {} swapped for {}", max ? "Max" : "Tera", pos.toShortString(), boss, to);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't fit the 6 star den at {}", pos.toShortString(), e);
            return false;
        }
    }

    /**
     * Makes a den's boss fit its den, once it is known whether the den is Max (SvRaidTypes, give, loaded): a 6 star den by fitSix, and
     * for the rest a Dynamax boss only in a Max den and a Tera boss only in a Tera den (SvRaidTiers.denFits). A boss that doesn't fit
     * is swapped for one of the same stars that does, and the den keeps its clock and its type, except that a 7 star Tera den's
     * crystal takes its boss's Tera type (retype). True when swapped or retyped.
     */
    static boolean fitDen(ServerLevel level, BlockPos pos, BlockEntity crystal, BlockState state, boolean max) {
        if (broken || !(crystal instanceof RaidCrystalBlockEntity raidCrystal) || !state.hasProperty(RaidCrystalBlock.RAID_TIER)) return false;
        RaidTier tier = state.getValue(RaidCrystalBlock.RAID_TIER);
        if (tier == RaidTier.TIER_SIX) return fitSix(level, pos, crystal, state, max);
        if (!SvRaidStars.offered(tier.ordinal() + 1)) return false;
        try {
            ResourceLocation boss = raidCrystal.getRaidBossLocation();
            if (boss == null) return false;
            if (SvRaidTiers.denFits(boss, max)) return !max && retype(level, pos, state, boss, tier);
            ResourceLocation to = fitting(boss, tier, max, level, level.getRandom());
            if (to.equals(boss)) {
                RaidDenPlus.LOGGER.debug("The {} den at {} has {}, which can't be its boss, and nothing else fits", max ? "Max" : "Tera", pos.toShortString(), boss);
                return false;
            }
            swap(level, raidCrystal, to);
            RaidDenPlus.LOGGER.debug("The {} star {} den at {}: {} swapped for {}", tier.ordinal() + 1, max ? "Max" : "Tera", pos.toShortString(), boss, to);
            if (!max) retype(level, pos, level.getBlockState(pos), to, tier);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't fit the den at {}", pos.toShortString(), e);
            return false;
        }
    }

    /** Gives a 7 star Tera den's crystal its boss's own Tera type (SvRaidStars.crystalType) where it shows another. True when changed. */
    private static boolean retype(ServerLevel level, BlockPos pos, BlockState state, ResourceLocation boss, RaidTier tier) {
        String own = SvRaidStars.crystalType(tier.ordinal() + 1, boss);
        if (own == null || own.equals(value(state, "raid_type"))) return false;
        BlockState to = with(state, "raid_type", own);
        if (to == null) return false;
        level.setBlock(pos, to, 2);
        RaidDenPlus.LOGGER.debug("The 7 star den at {} now shows {}'s Tera type, {}", pos.toShortString(), boss, own);
        return true;
    }

    /** This boss if it can be the boss of a den of these stars that is Max (max) or Tera, otherwise one that can (sixFor for 6 stars,
     *  SvRaidTiers.pickFor for the rest). This boss again when none is found. */
    private static ResourceLocation fitting(ResourceLocation boss, RaidTier tier, boolean max, Level level, RandomSource random) {
        if (tier == RaidTier.TIER_SIX) {
            if (sixFits(boss, max)) return boss;
            ResourceLocation fit = sixFor(max, random);
            return fit == null ? boss : fit;
        }
        if (SvRaidTiers.denFits(boss, max)) return boss;
        ResourceLocation fit = SvRaidTiers.pickFor(random, level, tier, max);
        // a 7 star pick nothing fits comes back lower (SvRaidTiers.check), which this den can't take
        return fit != null && SvRaidTiers.starsOf(fit) == tier.ordinal() + 1 && SvRaidTiers.denFits(fit, max) ? fit : boss;
    }

    /** Gives a crystal a new boss in place of its own, keeping its clock (its last reset) and its type. */
    private static void swap(ServerLevel level, RaidCrystalBlockEntity crystal, ResourceLocation to) {
        RaidResetContext reset = ((RaidCrystalResetAccessor) crystal).raid_den_plus$getLastReset();
        crystal.setRaidBoss(to, reset == null ? level.getGameTime() : reset.gameTime());
        if (reset != null) ((RaidCrystalResetAccessor) crystal).raid_den_plus$setLastReset(reset);
        SvRaidTypes.keep(crystal);
        bosses().requestRaidBoss(to);
    }

    /** Whether this 6 star boss may be the boss of a Max den (max: a G-Max boss, or another pack's Dynamax boss) or a Tera den
     *  (anything else but a Dynamax boss). */
    static boolean sixFits(ResourceLocation boss, boolean max) {
        return max ? SvRaidStars.gmax(boss) || SvRaidTiers.otherPack(boss) && SvRaidTiers.dynamaxOnly(boss)
                : !SvRaidStars.gmax(boss) && SvRaidTiers.denFits(boss, false);
    }

    /** A random 6 star boss: for a Max den a G-Max one or another pack's Dynamax one that fits 6 stars, by Raid Dens' weights;
     *  otherwise one SvRaidTiers lets in (the Tera Stellar pool). Null if none is found. */
    static @Nullable ResourceLocation sixFor(boolean max, RandomSource random) {
        List<ResourceLocation> fits = new ArrayList<>();
        for (ResourceLocation id : List.copyOf(bosses().getAll())) if (six(id) && sixFits(id, max)) fits.add(id);
        if (max) return weighted(fits, random);
        for (int tries = 0; tries < 60 && !fits.isEmpty(); tries++) {
            ResourceLocation id = SvRaidTiers.pickBySpecies(fits, random);
            if (bosses().exists(id) && SvRaidTiers.fits(6, id)) return id;
        }
        return null;
    }

    /** One of these Max den bosses by Raid Dens' weights, leaving out any that doesn't exist or (another pack's) doesn't fit 6 stars. */
    private static @Nullable ResourceLocation weighted(List<ResourceLocation> ids, RandomSource random) {
        List<ResourceLocation> kept = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double total = 0;
        for (ResourceLocation id : ids) {
            Integer index = bosses().getIndex(id);
            double weight = index == null ? 0 : bosses().getWeight(index);
            if (weight <= 0 || !bosses().exists(id) || !SvRaidStars.gmax(id) && !SvRaidTiers.fits(6, id)) continue;
            kept.add(id);
            weights.add(weight);
            total += weight;
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < kept.size(); i++) if ((roll -= weights.get(i)) < 0) return kept.get(i);
        return kept.isEmpty() ? null : kept.getLast();
    }

    /** Whether this boss is a 6 star one: ours by its id (t6/...), any other by Raid Dens' index. */
    private static boolean six(ResourceLocation id) {
        if (id.getNamespace().equals(RaidDenPlus.NAMESPACE)) return id.getPath().startsWith("t6/");
        return SvRaidTiers.tierOf(id) == RaidTier.TIER_SIX;
    }

    private static @Nullable BlockState with(@Nullable BlockState state, String property, String value) {
        Property<?> p = state == null ? null : state.getBlock().getStateDefinition().getProperty(property);
        return p == null ? null : set(state, p, value);
    }

    private static <T extends Comparable<T>> @Nullable BlockState set(BlockState state, Property<T> p, String value) {
        return p.getValue(value).map(v -> state.setValue(p, v)).orElse(null);
    }

    private static String value(BlockState state, String property) {
        Property<?> p = state.getBlock().getStateDefinition().getProperty(property);
        return p == null ? "" : name(state, p);
    }

    private static <T extends Comparable<T>> String name(BlockState state, Property<T> p) {
        return p.getName(state.getValue(p));
    }
}
