package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.types.ElementalType;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.util.RandomSource;

import java.util.Arrays;
import java.util.Locale;

/** The Mega fight's damage formula. */
public final class ZaDamage {
    public static final String[] TYPES = {"normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost", "steel", "fire",
            "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy"};
    public static final int PARALYSIS = 1;
    public static final int SLEEP = 2;
    public static final int FREEZE = 3;
    public static final int BURN = 4;
    public static final int POISON = 5;
    private static final int[][] CHART = new int[18][18];

    static {
        for (int[] row : CHART) {
            Arrays.fill(row, -1);
        }
        chart("normal", "", "rock steel", "ghost");
        chart("fighting", "normal rock steel ice dark", "flying poison bug psychic fairy", "ghost");
        chart("flying", "fighting bug grass", "rock steel electric", "");
        chart("poison", "grass fairy", "poison ground rock ghost", "steel");
        chart("ground", "poison rock steel fire electric", "bug grass", "flying");
        chart("rock", "flying bug fire ice", "fighting ground steel", "");
        chart("bug", "grass psychic dark", "fighting flying poison ghost steel fire fairy", "");
        chart("ghost", "ghost psychic", "dark", "normal");
        chart("steel", "rock ice fairy", "steel fire water electric", "");
        chart("fire", "bug steel grass ice", "rock fire water dragon", "");
        chart("water", "ground rock fire", "water grass dragon", "");
        chart("grass", "ground rock water", "flying poison bug steel fire grass dragon", "");
        chart("electric", "flying water", "grass electric dragon", "ground");
        chart("psychic", "fighting poison", "steel psychic", "dark");
        chart("ice", "flying ground grass dragon", "steel fire water ice", "");
        chart("dragon", "dragon", "steel", "fairy");
        chart("dark", "ghost psychic", "fighting dark fairy", "");
        chart("fairy", "fighting dragon dark", "poison steel fire", "");
    }

    static final int[] TRAINER_POWER = {25, 50, 75, 100, 999};
    static final double[] TRAINER_DAMAGE = {30, 40, 50, 60, 70};
    static final int[] TRAINER_TOTAL = {300, 400, 500, 599, 9999};
    static final double[] TRAINER_RATIO = {0.5, 0.75, 1.0, 1.25, 1.5};

    public record Hit(int damage, boolean critical, int step) {
    }

    private ZaDamage() {
    }

    private static void chart(String attacking, String superEffective, String notVery, String none) {
        int a = index(attacking);
        for (String d : superEffective.split(" ")) {
            if (!d.isEmpty()) CHART[a][index(d)] = 2;
        }
        for (String d : notVery.split(" ")) {
            if (!d.isEmpty()) CHART[a][index(d)] = 1;
        }
        for (String d : none.split(" ")) {
            if (!d.isEmpty()) CHART[a][index(d)] = 0;
        }
    }

    public static int index(String type) {
        String t = type.toLowerCase(Locale.ROOT);
        for (int i = 0; i < TYPES.length; i++) {
            if (TYPES[i].equals(t)) return i;
        }
        return -1;
    }

    public static int step(int attacking, Iterable<ElementalType> defending) {
        if (attacking < 0 || attacking >= TYPES.length) return 0;
        int step = 0;
        for (ElementalType t : defending) {
            int d = index(t.getName());
            if (d < 0) continue;
            int c = CHART[attacking][d];
            if (c == 0) return -3;
            if (c == 2) {
                step++;
            } else if (c == 1) {
                step--;
            }
        }
        return Math.max(-3, Math.min(3, step));
    }

    public static double typeMultiplier(int step, boolean plus, boolean megaBoss) {
        ZaMoves.Settings s = ZaMoves.settings();
        int i = Math.max(0, Math.min(6, step + 3));
        return (plus ? s.typeAffPlus() : s.typeAff())[i] * (megaBoss ? s.megaTypeAff()[i] : 1);
    }

    public static Hit hit(Combatant user, Combatant target, ZaMoves.Move move, boolean plus, boolean megaBoss, RandomSource random) {
        ZaMoves.Settings s = ZaMoves.settings();
        boolean physical = move.physical();
        double a = user.stat(physical ? 1 : 3);
        double d = Math.max(1, target.stat(physical ? 2 : 4));
        double base = ((2.0 * user.pokemon.getLevel() / 5 + 2) * move.power() * a / d) / 50 + 2;
        double roll = 1 - random.nextDouble() * s.randomAmplitude();
        boolean stab = false;
        for (ElementalType t : user.types()) {
            if (index(t.getName()) == move.type()) stab = true;
        }
        int step = step(move.type(), target.types());
        int[] ratios = s.criticalRatio();
        int ratio = ratios[Math.max(0, Math.min(ratios.length - 1, move.critRank() + user.keen))];
        boolean crit = random.nextInt(ratio) == 0;
        double damage = base * roll * (stab ? s.stab() : 1) * typeMultiplier(step, plus, megaBoss) * (crit ? s.critical() : 1)
                * s.wildBattle();
        if (physical && user.status == BURN) damage *= 0.5;
        return new Hit(Math.max(1, (int) Math.floor(damage)), crit, step);
    }

    public static double trainerHit(int power, int baseTotal) {
        double damage = TRAINER_DAMAGE[TRAINER_DAMAGE.length - 1];
        double ratio = TRAINER_RATIO[TRAINER_RATIO.length - 1];
        for (int i = 0; i < TRAINER_POWER.length; i++) {
            if (power <= TRAINER_POWER[i]) {
                damage = TRAINER_DAMAGE[i];
                break;
            }
        }
        for (int i = 0; i < TRAINER_TOTAL.length; i++) {
            if (baseTotal <= TRAINER_TOTAL[i]) {
                ratio = TRAINER_RATIO[i];
                break;
            }
        }
        return damage * ratio;
    }

    public static void selfCheck() {
        String[][] cases = {{"normal", "ghost"}, {"ghost", "normal"}, {"electric", "ground"}, {"ground", "flying"},
                {"ground", "flying", "steel"}, {"fire", "grass", "bug"}, {"water", "fire"}, {"grass", "water", "ground"}};
        StringBuilder out = new StringBuilder();
        for (String[] c : cases) {
            int a = index(c[0]);
            int step = 0;
            boolean none = false;
            for (int i = 1; i < c.length; i++) {
                int v = CHART[a][index(c[i])];
                if (v == 0) {
                    none = true;
                } else if (v == 2) {
                    step++;
                } else if (v == 1) {
                    step--;
                }
            }
            if (none) step = -3;
            if (!out.isEmpty()) out.append(", ");
            out.append(c[0])
                    .append(" on ")
                    .append(String.join("/", Arrays.copyOfRange(c, 1, c.length)))
                    .append(" x")
                    .append(String.format(Locale.ROOT, "%.2f", typeMultiplier(step, false, false)));
        }
        RaidDenPlus.LOGGER.info("Mega fight type check (Z-A has no immunities, the main games' 0x is its 1/8 step): {}", out);
    }
}
