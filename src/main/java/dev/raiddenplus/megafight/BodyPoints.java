package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.bodyacts.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class BodyPoints {
    private static final String[] MUZZLE_LOCATORS = {"special", "mouth", "jaw", "face", "head"};
    private static final String[] MOUTH_LOCATORS = {"mouth", "beak", "jaw1", "jaw_upper", "jaw", "face", "head"};
    private static final Vec3 JAW_FROM_EYE = new Vec3(0, -4 / 16.0, -8 / 16.0);

    private BodyPoints() {}

    static @Nullable Vec3 findMuzzle(@Nullable Entity entity) {
        Vec3 found = findLocator(entity, MUZZLE_LOCATORS);
        if (found == null && MegaFightClient.isActive() && entity instanceof PokemonEntity pokemon && MegaFightAnims.isMega(pokemon)) {
            return guessMuzzle(pokemon);
        }
        return found;
    }

    // Most Megas don't have a point for this so it gets guessed from the eyes or how big it is
    private static Vec3 guessMuzzle(PokemonEntity entity) {
        Vec3 eyes = findEyes(entity);
        Vec3 ahead = Vec3.directionFromRotation(0, entity.yBodyRot);
        double width = entity.getBbWidth(), height = entity.getBbHeight();
        if (eyes == null) return entity.position().add(ahead.scale(width * 0.45)).add(0, height * 0.7, 0);
        boolean hasLongSnout = entity.getPokemon().getSpecies().getName().equals("Feraligatr");
        return eyes.add(ahead.scale(width * (hasLongSnout ? 0.45 : 0.12))).add(0, -height * 0.1, 0);
    }

    static @Nullable Vec3 findMuzzle(@Nullable Entity entity, String source) {
        float partial = HandFxClient.getPartialTick();
        return switch (source) {
            case "mouth" -> {
                Vec3 core = findLocator(entity, MOUTH_LOCATORS);
                if (core == null) core = EternatusCore.getPos(entity, partial);
                yield core == null && MegaFightClient.isActive() ? findMuzzle(entity) : core;
            }
            case "eyes" -> EternatusCore.getPos(entity, partial) instanceof Vec3 core ? core : findEyes(entity);
            case "jaws" -> findJaws(entity);
            case "bird" -> findLocator(entity, "eye3", "eye4");
            case "bowl" -> findLocator(entity, "middle");
            case "maw" -> BeamMouth.getPos(entity, partial);
            case "moon" -> UrsalunaBeam.getLightPosition(entity);
            case "chest" -> findLocator(entity, MoveLocator.CHEST.locator);
            case "hand" -> findLocator(entity, MoveLocator.HAND.locator);
            case "beak" -> findLocator(entity, MoveLocator.BEAK.locator);
            case "shell" -> findLocator(entity, MoveLocator.SHELL.locator);
            case "prism" -> NecrozmaPrism.getPos(entity, partial);
            case "core", "palm" -> orMuzzle(EternatusCore.getPos(entity, partial), entity);
            case "finger", "bow" -> orMuzzle(Aim.getTipPosition(entity, partial), entity);
            case "barrel" -> findLocator(entity, "cannon") instanceof Vec3 tip ? tip
                    : orMuzzle(Aim.getTipPosition(entity, partial), entity);
            case "crown" -> findLocator(entity, "item_hat") instanceof Vec3 hat ? hat.add(0, entity.getBbHeight() * 0.6, 0)
                    : findMuzzle(entity);
            case "palms" -> findLocator(entity, MoveLocator.PALM_LEFT.locator) instanceof Vec3 left
                    && findLocator(entity, MoveLocator.PALM_RIGHT.locator) instanceof Vec3 right ? left.add(right).scale(0.5)
                    : findMuzzle(entity);
            case Cannons.LEFT, Cannons.RIGHT -> orMuzzle(findLocator(entity, source), entity);
            case "over" -> getOverheadPoint(entity);
            case "above" -> entity == null ? null : entity.position()
                    .add(Vec3.directionFromRotation(0, entity.getVisualRotationYInDegrees())).add(0, entity.getBbHeight() + 1.8, 0);
            case "aloft" -> entity == null ? null
                    : entity.position().add(Vec3.directionFromRotation(0, entity.getYRot()).scale(entity.getBbHeight() * 0.32))
                            .add(0, entity.getBbHeight() * 1.15, 0);
            default -> findMuzzle(entity);
        };
    }

    private static @Nullable Vec3 orMuzzle(@Nullable Vec3 found, @Nullable Entity entity) {
        if (found != null) return found;
        return findMuzzle(entity);
    }

    private static @Nullable Vec3 getOverheadPoint(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon)) return null;
        double scale = pokemon.getPokemon().getForm().getBaseScale() * pokemon.getPokemon().getScaleModifier() * pokemon.getScale();
        return entity.position().add(Vec3.directionFromRotation(0, pokemon.yBodyRot).scale(2.95 * scale)).add(0, 3.75 * scale, 0);
    }

    private static @Nullable Vec3 findEyes(@Nullable Entity entity) {
        Vec3 firstEye = findLocator(entity, "eye1", "eye_left", "eye");
        Vec3 secondEye = findLocator(entity, "eye2", "eye_right");
        Vec3 face = findLocator(entity, "face", "head");
        if (firstEye == null) firstEye = secondEye;
        if (firstEye == null) return face;
        Vec3 middle = firstEye.add(secondEye == null ? firstEye : secondEye).scale(0.5);
        if (face == null) return middle;
        return new Vec3(face.x, middle.y, face.z);
    }

    private static @Nullable Vec3 findJaws(@Nullable Entity entity) {
        if (findLocator(entity, "eye1") == null || findLocator(entity, "eye2") == null) return findEyes(entity);
        var locators = ((PosableState) ((PosableEntity) entity).getDelegate()).getLocatorStates();
        return locators.get("eye1").transformPosition(JAW_FROM_EYE).add(locators.get("eye2").transformPosition(JAW_FROM_EYE)).scale(0.5);
    }

    // If a point is way off or right at its feet then it hasn't been worked out yet
    static @Nullable Vec3 findLocator(@Nullable Entity entity, String... names) {
        if (!(entity instanceof PosableEntity posable) || !(posable.getDelegate() instanceof PosableState state)) return null;
        double maxDistance = 3 * Math.max(entity.getBbWidth(), entity.getBbHeight()) + 3;
        for (String name : names) {
            MatrixWrapper locator = state.getLocatorStates().get(name);
            if (locator == null) continue;
            Vec3 pos = locator.getOrigin();
            if (Double.isFinite(pos.x + pos.y + pos.z) && pos.distanceTo(entity.position()) <= maxDistance
                    && pos.distanceToSqr(entity.position()) > 1.0E-6) {
                return pos;
            }
        }
        return null;
    }

    static double getSecondsUntilPassing(double x, double z, double halfWidth, Vec3 from, Vec3 velocity) {
        double dx = x - from.x, dz = z - from.z;
        double speedSqr = velocity.x * velocity.x + velocity.z * velocity.z;
        if (speedSqr < 1.0E-8) return -1;
        double seconds = (dx * velocity.x + dz * velocity.z) / speedSqr;
        if (seconds > 0 && Math.abs(dx * velocity.z - dz * velocity.x) / Math.sqrt(speedSqr) <= halfWidth) return seconds;
        return -1;
    }

    static @Nullable Vec3 getMuzzleOffset(@Nullable Entity user, Vec3 from, Vec3 velocity) {
        return getMuzzleOffset(user, "", from, velocity);
    }

    static @Nullable Vec3 getMuzzleOffset(@Nullable Entity user, String source, Vec3 from, Vec3 velocity) {
        Vec3 horizontalVelocity = new Vec3(velocity.x, 0, velocity.z);
        if (user == null || horizontalVelocity.lengthSqr() < 1.0E-8) return null;
        Vec3 fromUser = from.subtract(user.position());
        if (fromUser.horizontalDistance() > user.getBbWidth() / 2 + 2.5 || fromUser.y < -1 || fromUser.y > user.getBbHeight() + 1) {
            return null;
        }
        Vec3 muzzle = findMuzzle(user, source);
        if (muzzle == null) return null;
        Vec3 sideways = new Vec3(-horizontalVelocity.z, 0, horizontalVelocity.x).normalize();
        return muzzle.add(sideways.scale(fromUser.dot(sideways))).subtract(from);
    }
}
