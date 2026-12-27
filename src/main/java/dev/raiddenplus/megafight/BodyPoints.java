package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.bodyacts.Aim;
import dev.raiddenplus.bodyacts.Brow;
import dev.raiddenplus.bodyacts.Cannons;
import dev.raiddenplus.bodyacts.Core;
import dev.raiddenplus.bodyacts.Maw;
import dev.raiddenplus.bodyacts.OwnPoint;
import dev.raiddenplus.bodyacts.Prism;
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
                if (own == null) own = Core.at(e, HandFxClient.partial());
                yield own == null && MegaFightClient.active() ? muzzle(e) : own;
            }
            case "eyes" -> Core.at(e, HandFxClient.partial()) instanceof Vec3 own ? own : eyes(e);
            case "jaws" -> jaws(e);
            case "bird" -> at(e, "eye3", "eye4");
            case "bowl" -> at(e, "middle");
            case "maw" -> Maw.at(e, HandFxClient.partial());
            case "moon" -> Brow.at(e);
            case "chest" -> at(e, OwnPoint.CHEST.locator);
            case "core", "palm" -> Core.at(e, HandFxClient.partial()) instanceof Vec3 own ? own : muzzle(e);
            case "finger", "bow" -> Aim.at(e, HandFxClient.partial()) instanceof Vec3 tip ? tip : muzzle(e);
            case "hand" -> at(e, OwnPoint.HAND.locator);
            case "prism" -> Prism.at(e, HandFxClient.partial());
            case "barrel" ->
                at(e, "cannon") instanceof Vec3 tip ? tip : Aim.at(e, HandFxClient.partial()) instanceof Vec3 own ? own : muzzle(e);
            case "crown" -> at(e, "item_hat") instanceof Vec3 hat ? hat.add(0, e.getBbHeight() * CROWN, 0) : muzzle(e);
            case "palms" ->
                at(e, OwnPoint.PALM_LEFT.locator) instanceof Vec3 left && at(e, OwnPoint.PALM_RIGHT.locator) instanceof Vec3 right
                        ? left.add(right).scale(0.5)
                        : muzzle(e);
            case "beak" -> at(e, OwnPoint.BEAK.locator);
            case "shell" -> at(e, OwnPoint.SHELL.locator);
            case Cannons.LEFT, Cannons.RIGHT -> at(e, from) instanceof Vec3 end ? end : muzzle(e);
            case "over" -> over(e);
            case "above" -> e == null ? null
                    : e.position().add(Vec3.directionFromRotation(0, e.getVisualRotationYInDegrees())).add(0, e.getBbHeight() + ABOVE, 0);
            case "aloft" -> e == null ? null
                    : e.position()
                            .add(Vec3.directionFromRotation(0, e.getYRot()).scale(e.getBbHeight() * BEFORE))
                            .add(0, e.getBbHeight() * OVER, 0);
            default -> muzzle(e);
        };
    }

    private static final double AHEAD = 2.95;
    private static final double HIGH = 3.75;

    private static @Nullable Vec3 over(@Nullable Entity e) {
        if (!(e instanceof PokemonEntity mon)) return null;
        double by = mon.getPokemon().getForm().getBaseScale() * mon.getPokemon().getScaleModifier() * mon.getScale();
        return e.position().add(Vec3.directionFromRotation(0, mon.yBodyRot).scale(AHEAD * by)).add(0, HIGH * by, 0);
    }

    private static final double ABOVE = 1.8;

    private static final double CROWN = 0.6;

    private static final double OVER = 1.15;
    private static final double BEFORE = 0.32;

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

    private static @Nullable Vec3 jaws(@Nullable Entity e) {
        Vec3 sum = Vec3.ZERO;
        for (String eye : new String[]{"eye1", "eye2"}) {
            if (at(e, eye) == null) return eyes(e);
            sum = sum.add(((PosableState) ((PosableEntity) e).getDelegate()).getLocatorStates().get(eye).transformPosition(JAWS));
        }
        return sum.scale(0.5);
    }

    private static final Vec3 JAWS = new Vec3(0, -4 / 16.0, -8 / 16.0);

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
