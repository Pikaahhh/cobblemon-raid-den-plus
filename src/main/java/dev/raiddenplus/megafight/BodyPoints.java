package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Finds where on a Pokémon's model its beams and shots come out. */
final class BodyPoints {
    private static final String[] MUZZLES = {"special", "mouth", "jaw", "face", "head"};
    private static final String[] MOUTH = {"mouth", "beak", "jaw1", "jaw_upper", "jaw", "face", "head"};
    private static final String[] FACE = {"face", "head"};
    private static final String[][] EYES = {{"eye1", "eye_left", "eye"}, {"eye2", "eye_right"}};
    private static final double NEAR = 2.5;

    private BodyPoints() {
    }

    static @Nullable Vec3 muzzle(@Nullable Entity e) {
        Vec3 own = at(e, MUZZLES);
        return own == null && MegaFightClient.active() && e instanceof PokemonEntity mon && MegaFightAnims.mega(mon) ? underEyes(mon) : own;
    }

    private static Vec3 underEyes(PokemonEntity e) {
        Vec3 eyes = eyes(e);
        Vec3 ahead = Vec3.directionFromRotation(0, e.yBodyRot);
        double wide = e.getBbWidth();
        double high = e.getBbHeight();
        if (eyes == null) return e.position().add(ahead.scale(wide * 0.45)).add(0, high * 0.7, 0);
        return eyes.add(ahead.scale(wide * (e.getPokemon().getSpecies().getName().equals("Feraligatr") ? 0.45 : 0.12)))
                .add(0, -high * 0.1, 0);
    }

    static @Nullable Vec3 muzzle(@Nullable Entity e, String from) {
        return switch (from) {
            case "mouth" -> {
                Vec3 own = at(e, MOUTH);
                yield own == null && MegaFightClient.active() ? muzzle(e) : own;
            }
            case "eyes" -> eyes(e);
            default -> muzzle(e);
        };
    }

    private static @Nullable Vec3 eyes(@Nullable Entity e) {
        Vec3 one = at(e, EYES[0]);
        Vec3 two = at(e, EYES[1]);
        Vec3 face = at(e, FACE);
        if (one == null) one = two;
        if (one == null) return face;
        if (two == null) two = one;
        Vec3 mid = one.add(two).scale(0.5);
        return face == null ? mid : new Vec3(face.x, mid.y, face.z);
    }

    static @Nullable Vec3 at(@Nullable Entity e, String... names) {
        if (!(e instanceof PosableEntity posable) || !(posable.getDelegate() instanceof PosableState state)) return null;
        double most = 3 * Math.max(e.getBbWidth(), e.getBbHeight()) + 3;
        for (String name : names) {
            MatrixWrapper at = state.getLocatorStates().get(name);
            if (at == null) continue;
            Vec3 p = at.getOrigin();
            if (Double.isFinite(p.x + p.y + p.z) && p.distanceTo(e.position()) <= most && p.distanceToSqr(e.position()) > 1.0E-6) return p;
        }
        return null;
    }

    static double meets(double x, double z, double wide, Vec3 from, Vec3 vel) {
        double dx = x - from.x;
        double dz = z - from.z;
        double flat = vel.x * vel.x + vel.z * vel.z;
        if (flat < 1.0E-8) return -1;
        double t = (dx * vel.x + dz * vel.z) / flat;
        return t > 0 && Math.abs(dx * vel.z - dz * vel.x) / Math.sqrt(flat) <= wide ? t : -1;
    }

    static @Nullable Vec3 shift(@Nullable Entity user, Vec3 from, Vec3 way) {
        return shift(user, "", from, way);
    }

    static @Nullable Vec3 shift(@Nullable Entity user, String where, Vec3 from, Vec3 way) {
        Vec3 flat = new Vec3(way.x, 0, way.z);
        if (user == null || flat.lengthSqr() < 1.0E-8) return null;
        Vec3 feet = user.position();
        Vec3 off = from.subtract(feet);
        if (off.horizontalDistance() > user.getBbWidth() / 2 + NEAR || off.y < -1 || off.y > user.getBbHeight() + 1) return null;
        Vec3 muzzle = muzzle(user, where);
        if (muzzle == null) return null;
        Vec3 side = new Vec3(-flat.z, 0, flat.x).normalize();
        return muzzle.add(side.scale(off.dot(side))).subtract(from);
    }
}
