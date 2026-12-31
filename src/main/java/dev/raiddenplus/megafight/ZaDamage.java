package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.types.ElementalType;
import net.minecraft.util.RandomSource;

import java.util.*;

public final class ZaDamage {
    public static final String[] TYPES = {"normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost", "steel", "fire",
            "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy"};
    public static final int PARALYSIS = 1;
    public static final int SLEEP = 2;
    public static final int FREEZE = 3;
    public static final int BURN = 4;
    public static final int POISON = 5;
    static final String[] STATUS_NAMES = {"", "paralysis", "sleep", "freeze", "burn", "poison"};
    // The weakest a hit can be, since Z-A doesn't have immunities
    private static final int IMMUNE = -3;
    private static final int[][] EFFECTIVENESS = new int[18][18];

    static {
        addMatchups("normal", "", "rock steel", "ghost");
        addMatchups("fighting", "normal rock steel ice dark", "flying poison bug psychic fairy", "ghost");
        addMatchups("flying", "fighting bug grass", "rock steel electric", "");
        addMatchups("poison", "grass fairy", "poison ground rock ghost", "steel");
        addMatchups("ground", "poison rock steel fire electric", "bug grass", "flying");
        addMatchups("rock", "flying bug fire ice", "fighting ground steel", "");
        addMatchups("bug", "grass psychic dark", "fighting flying poison ghost steel fire fairy", "");
        addMatchups("ghost", "ghost psychic", "dark", "normal");
        addMatchups("steel", "rock ice fairy", "steel fire water electric", "");
        addMatchups("fire", "bug steel grass ice", "rock fire water dragon", "");
        addMatchups("water", "ground rock fire", "water grass dragon", "");
        addMatchups("grass", "ground rock water", "flying poison bug steel fire grass dragon", "");
        addMatchups("electric", "flying water", "grass electric dragon", "ground");
        addMatchups("psychic", "fighting poison", "steel psychic", "dark");
        addMatchups("ice", "flying ground grass dragon", "steel fire water ice", "");
        addMatchups("dragon", "dragon", "steel", "fairy");
        addMatchups("dark", "ghost psychic", "fighting dark fairy", "");
        addMatchups("fairy", "fighting dragon dark", "poison steel fire", "");
    }

    // How hard a trainer gets hit depends on the move's power and the total of the boss's base stats
    private static final int[] POWER_LIMITS = {25, 50, 75, 100, 999};
    private static final double[] DAMAGE_BY_POWER = {30, 40, 50, 60, 70};
    private static final int[] STAT_TOTAL_LIMITS = {300, 400, 500, 599, 9999};
    private static final double[] SCALE_BY_STAT_TOTAL = {0.5, 0.75, 1.0, 1.25, 1.5};

    public record Hit(int damage, boolean critical, int effectiveness) {}

    private ZaDamage() {}

    private static void addMatchups(String attacking, String superEffective, String notVeryEffective, String noEffect) {
        int[] row = EFFECTIVENESS[getTypeIndex(attacking)];
        setMatchups(row, superEffective, 1);
        setMatchups(row, notVeryEffective, -1);
        setMatchups(row, noEffect, IMMUNE);
    }

    private static void setMatchups(int[] row, String types, int effectiveness) {
        for (String type : types.split(" ")) if (!type.isEmpty()) row[getTypeIndex(type)] = effectiveness;
    }

    public static int getTypeIndex(String type) {
        return Arrays.asList(TYPES).indexOf(type.toLowerCase(Locale.ROOT));
    }

    public static int getEffectiveness(int attacking, Iterable<ElementalType> defending) {
        if (attacking < 0 || attacking >= TYPES.length) return 0;
        int effectiveness = 0;
        for (ElementalType defendingType : defending) {
            int type = getTypeIndex(defendingType.getName());
            if (type < 0) continue;
            if (EFFECTIVENESS[attacking][type] == IMMUNE) return IMMUNE;
            effectiveness += EFFECTIVENESS[attacking][type];
        }
        return Math.clamp(effectiveness, -3, 3);
    }

    public static double getTypeMultiplier(int effectiveness, boolean isPlusMove, boolean isMegaBoss) {
        ZaMoves.Settings settings = ZaMoves.getSettings();
        int index = Math.clamp(effectiveness + 3, 0, 6);
        double[] typeScales = isPlusMove ? settings.plusTypeMultipliers() : settings.typeMultipliers();
        double bossScale = isMegaBoss ? settings.megaBossTypeMultipliers()[index] : 1;
        return typeScales[index] * bossScale;
    }

    public static Hit computeHit(Combatant user, Combatant target, ZaMoves.Move move, boolean isPlusMove, boolean isMegaBoss, Traits traits,
            RandomSource random) {
        ZaMoves.Settings settings = ZaMoves.getSettings();
        boolean physical = move.isPhysical();
        double attack = user.getStat(physical ? 1 : 3, !traits.blocksEffect(target, "stages", user));
        double defence = Math.max(1, target.getStat(physical ? 2 : 4, !traits.blocksEffect(user, "stages", null)
                && !move.id.equals("nihillight")));
        double base = ((2.0 * user.pokemon.getLevel() / 5 + 2) * move.power * attack / defence) / 50 + 2;
        double randomFactor = 1 - random.nextDouble() * settings.randomAmplitude();
        boolean isSameType = user.getTypes().stream().anyMatch(type -> getTypeIndex(type.getName()) == move.type);
        int effectiveness = traits.effectiveness(user, target, move);
        int critStages = user.critStages + traits.extraCritStages(user, target, move);
        int[] critOdds = settings.critOdds();
        boolean isCritical = random.nextInt(critOdds[Math.clamp(move.critRank + critStages, 0, critOdds.length - 1)]) == 0
                && !traits.blocksEffect(target, "crit", user);
        double sameTypeScale = isSameType ? settings.sameTypeMultiplier() : 1;
        double criticalScale = isCritical ? settings.criticalMultiplier() : 1;
        double damage = base * randomFactor * sameTypeScale * getTypeMultiplier(effectiveness, isPlusMove,
                isMegaBoss) * criticalScale * settings.wildBattleMultiplier() * traits.damageMultiplier(user, target, move, effectiveness,
                isCritical);
        if (physical && user.status == BURN && !traits.blocksEffect(user, "burn drop", null)) damage *= 0.5;
        return new Hit(Math.max(1, (int) Math.floor(damage)), isCritical, effectiveness);
    }

    public static double computeTrainerDamage(int power, int baseTotal) {
        return getForLimit(power, POWER_LIMITS, DAMAGE_BY_POWER) * getForLimit(baseTotal, STAT_TOTAL_LIMITS, SCALE_BY_STAT_TOTAL);
    }

    private static double getForLimit(int value, int[] limits, double[] results) {
        for (int i = 0; i < limits.length; i++) if (value <= limits[i]) return results[i];
        return results[results.length - 1];
    }
}
