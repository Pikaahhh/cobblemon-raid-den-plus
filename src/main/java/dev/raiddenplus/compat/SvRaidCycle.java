package dev.raiddenplus.compat;

import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.config.RaidConfig;
import com.necro.raid.dens.common.data.raid.RaidCycleMode;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.data.raid.RaidTimerMode;
import com.necro.raid.dens.common.registry.RaidRegistry;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maps.DenRecords;
import dev.raiddenplus.maps.MapDens;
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
 * </ul>
 * Picks use Raid Dens' own logic (weighted tier, then a boss of that tier) with a random Tera type from SvRaidTypes. Only crystals
 * on Raid Dens' default reset rules (game time, everything cycling) are handled; others are left to Raid Dens. A failure inside
 * Raid Dens switches this off and leaves dens to Raid Dens.
 */
public final class SvRaidCycle {
    private static boolean broken;

    private SvRaidCycle() {
    }

    private static boolean fail(RuntimeException e) {
        broken = true;
        RaidDenPlus.LOGGER.warn("Raid Dens' crystals failed; dens will change on Raid Dens' own schedule and the map may lag behind", e);
        return false;
    }

    /**
     * Called by SvRaidLobby when a player clicks a den whose star level is turned off (6 stars while sixStarOpen is off). Picks
     * a new boss the way Raid Dens does; the star pick goes through RaidTierWeightMixin, so it lands on an allowed level. False if
     * that couldn't run.
     */
    static boolean redo(ServerLevel level, BlockPos pos, RaidCrystalBlockEntity crystal, BlockState state) {
        if (broken) return false;
        try {
            crystal.generateRaidBoss(level, pos, state);
            RaidDenPlus.LOGGER.debug("the den at {} was {} stars, which aren't on: a new boss picked", pos.toShortString(), value(state, "raid_tier"));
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
            // a Max den made before its room was checked, now known to be cramped: a new boss at once, which comes out Tera
            if (MaxRaids.crampedMax(level, records, pos, state)) {
                raidCrystal.generateRaidBoss(level, pos, state);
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
            if (boss == null || !RaidRegistry.exists(boss) || resets && left == 0
                    || !SvRaidStars.offered(SvRaidTiers.stars(value(state, "raid_tier").toUpperCase(Locale.ROOT)))) {
                raidCrystal.generateRaidBoss(level, pos, state);
                RaidDenPlus.LOGGER.debug("the den at {} is due a new boss (had {})", pos.toShortString(), boss);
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
        if (!RaidRegistry.exists(next.boss()) || !give(level, pos, crystal, state, next)) return false;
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
            ResourceLocation boss = RaidRegistry.getRandomRaidBoss(random, level, tier, null, null);
            if (boss == null) return false;
            // the reset it would have had: after a long time away several have passed, and only the last counts
            long when = at > 0 && now >= at ? at + (now - at) / cycle * cycle : now;
            String[] types = SvRaidTypes.TYPES;
            // a Max den only where it is known to have a free 3x3 space
            String type = MaxRaids.nextBossUnloaded(records, pos, was) ? MaxRaids.STELLAR : types[ThreadLocalRandom.current().nextInt(types.length)].toLowerCase(Locale.ROOT);
            RaidRegistry.requestRaidBoss(boss);   // loaded ahead, so a boss not named for its species can be looked up for the map
            records.due(pos, when + cycle);   // set first, so the den shown from now on counts down to it (DenRecords.next)
            records.next(pos, new DenRecords.Next(pos, boss, tier.name().toLowerCase(Locale.ROOT), tier.ordinal() + 1, type, when));
            RaidDenPlus.LOGGER.debug("the den at {} will be {} ({}, {} Tera)", pos.toShortString(), boss, tier, type);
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
            ResourceLocation boss = RaidRegistry.getRandomRaidBoss(level.getRandom(), level, tier, null, null);
            if (boss == null) return false;
            RaidRegistry.requestRaidBoss(boss);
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
            next = new DenRecords.Next(next.pos(), next.boss(), next.tier(), next.stars(),
                    SvRaidTypes.TYPES[ThreadLocalRandom.current().nextInt(SvRaidTypes.TYPES.length)].toLowerCase(Locale.ROOT), next.at());
        }
        BlockState to = with(with(with(state, "raid_tier", next.tier()), "raid_type", next.type()), "is_active", "true");
        if (to == null) return false;
        crystal.setRaidBoss(next.boss(), next.at());
        SvRaidTypes.keep(crystal);   // its type is already picked
        RaidRegistry.requestRaidBoss(next.boss());
        level.setBlock(pos, to, 2);
        RaidDenPlus.LOGGER.debug("the den at {} is now what the map showed: {}, {} stars, {} Tera", pos.toShortString(), next.boss(), next.stars(), next.type());
        if (max) MaxRaids.turnedMax(level, pos);
        return true;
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
