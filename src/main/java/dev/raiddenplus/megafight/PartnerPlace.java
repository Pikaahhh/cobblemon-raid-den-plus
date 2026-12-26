package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Where a large Pokémon can stand in a Mega fight with the boss still in view past it, and how much of the boss one hides. */
final class PartnerPlace {
    record Size(double half, double front, double back, double side, double high) {
        boolean large() {
            return side > LARGE_SIDE || high > LARGE_HIGH;
        }

        Size core() {
            double round = half * CORE;
            return new Size(half, Math.max(round, front * CORE_AHEAD), Math.max(round, back * CORE_BACK), Math.min(round, side),
                    high * BODY);
        }
    }

    static final double LARGE_SIDE = 1;
    static final double LARGE_HIGH = 2.6;
    static final double HIDES = 0.12;
    private static final double BODY = 0.85;
    private static final double CORE = 1.15;
    private static final double CORE_AHEAD = 0.7;
    private static final double CORE_BACK = 0.5;
    private static final double[] UP = {0.1, 0.3, 0.5, 0.7, 0.9};
    private static final double[] ACROSS = {-0.7, -0.35, 0, 0.35, 0.7};
    private static final double MOST_HIGH = 3;
    private static final double MOST_SIDE = 5;
    private static final double MOST_LONG = 8;

    private static final Map<String, Size> DRAWN = new ConcurrentHashMap<>();

    private PartnerPlace() {
    }

    private static String key(Pokemon pokemon) {
        return pokemon.getSpecies().getResourceIdentifier() + "/" + pokemon.getForm().getName();
    }

    static boolean known(PokemonEntity e) {
        return DRAWN.containsKey(key(e.getPokemon()));
    }

    static void learn(PokemonEntity e, double front, double back, double side, double high) {
        double half = e.getBbWidth() / 2;
        double tall = e.getBbHeight();
        if (!(half > 0.01 && tall > 0.01 && Double.isFinite(front + back + side + high))) return;
        DRAWN.put(key(e.getPokemon()), new Size(1, Mth.clamp(front / half, 1, MOST_LONG), Mth.clamp(back / half, 1, MOST_LONG),
                Mth.clamp(side / half, 1, MOST_SIDE), Mth.clamp(high / tall, 1, MOST_HIGH)));
    }

    static Size size(PokemonEntity e) {
        return size(e.getPokemon(), e.getBbWidth() / 2, e.getBbHeight());
    }

    static Size size(Pokemon pokemon, double half, double tall) {
        Size drawn = DRAWN.isEmpty() ? null : DRAWN.get(key(pokemon));
        return drawn == null ? new Size(half, half, half, half, tall)
                : new Size(half, drawn.front * half, drawn.back * half, drawn.side * half, drawn.high * tall);
    }

    static double beside(Size s) {
        return BODY * (s.front + s.side);
    }

    static double hides(Vec3 camera, Vec3 boss, Size bossSize, Vec3 at, float yaw, Size s) {
        double tx = boss.x - camera.x;
        double tz = boss.z - camera.z;
        double far = Math.hypot(tx, tz);
        if (far < 1.0E-3) return 0;
        int hidden = 0;
        for (double up : UP) {
            for (double across : ACROSS) {
                double w = across * bossSize.side / far;
                if (between(camera, new Vec3(boss.x - tz * w, boss.y + up * bossSize.high, boss.z + tx * w), at, yaw, s)) hidden++;
            }
        }
        return hidden / (double) (UP.length * ACROSS.length);
    }

    static boolean between(Vec3 one, Vec3 other, Vec3 at, float yaw, Size s) {
        return meets(one, other, at, yaw, new Size(s.half, s.front * BODY, s.back * BODY, s.side * BODY, s.high * BODY)) <= 1;
    }

    static double meets(Vec3 one, Vec3 other, Vec3 at, float yaw, Size s) {
        double[] from = own(one, at, yaw);
        double[] to = own(other, at, yaw);
        double[] least = {-s.back, 0, -s.side};
        double[] most = {s.front, s.high, s.side};
        double in = 0;
        double out = 1;
        for (int i = 0; i < 3; i++) {
            double way = to[i] - from[i];
            if (Math.abs(way) < 1.0E-9) {
                if (from[i] < least[i] || from[i] > most[i]) return 2;
                continue;
            }
            double t0 = (least[i] - from[i]) / way;
            double t1 = (most[i] - from[i]) / way;
            in = Math.max(in, Math.min(t0, t1));
            out = Math.min(out, Math.max(t0, t1));
            if (in > out) return 2;
        }
        return in;
    }

    private static double[] own(Vec3 point, Vec3 at, float yaw) {
        Vec3 ahead = Vec3.directionFromRotation(0, yaw);
        double x = point.x - at.x;
        double z = point.z - at.z;
        return new double[]{x * ahead.x + z * ahead.z, point.y - at.y, -x * ahead.z + z * ahead.x};
    }
}
