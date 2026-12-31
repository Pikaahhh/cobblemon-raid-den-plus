package dev.raiddenplus.arena;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.arena.ArenaCamera.Lens;
import dev.raiddenplus.arena.ArenaCamera.View;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static dev.raiddenplus.arena.ArenaCamera.*;

final class ArenaShots {
    record Scene(Player player, PokemonEntity boss, List<PokemonEntity> allPokemon, List<Entity> otherTrainers) {}

    record Shot(int token, Vec3 closeFrom, Vec3 closeTo, Vec3 closeLookAt, View wideView, Vec3 wideLookAt, Vec3 trainerPos, Vec3 pokemonPos,
            @Nullable Vec3 behindTrainer) {}

    private record Limits(double maxFrontShare, double maxBackShare, double minEffectShare) {}

    private static final double[][][] CLOSE_SPOTS = {{{2.0, 2.0, 2.6, 2.6}, {1.4, 2.4, 1.9, 3.0}},
            {{1.6, 1.5, 2.0, 1.9}, {1.3, 1.1, 1.6, 1.4}}, {{1.0, 1.9, 1.15, 2.3}, {0.9, 1.4, 1.1, 1.8}}};
    private static final double[][] BEHIND_SPOTS = {{3.4, 1.25}, {3.4, -1.25}, {2.2, 1.0}, {2.2, -1.0}, {1.6, 0.8}, {1.6, -0.8}, {1.2, 0.5},
            {1.2, -0.5}, {2.2, 0.0}};
    private static final double CLOSE_HEIGHT = 1.6;
    private static final double BEHIND_HEIGHT = 2.3;
    private static final double EFFECT_MARGIN = 1.1;
    private static final double CORE_SHARE = 0.3;
    private static final double BIG_SIZE = 2.0;
    private static final double BODY_CLEARANCE = 0.8;

    private static final double MAX_DISTANCE = 12.5;
    private static final double MAX_FROM_BOSS = 26;
    private static final double MAX_ABOVE_BOSS = 14;

    private static final double[] DISTANCES = {4, 5, 6, 7, 8, 9, 10, 12, 14, 16, 18, 21, 24, 28, 33, 39, 46};
    private static final double[] ELEVATIONS = {4, 8, 12, 18, 26};
    private static final double[] FOVS = {58, 64, 70, 76};
    private static final Limits STRICT = new Limits(0.12, 0.45, 0.5);
    private static final Limits LOOSE = new Limits(0.3, 0.75, 0.0);

    private final Scene scene;
    private final TransformTiming.Show show;
    private final LivingEntity trainer;
    private final PokemonEntity pokemon;
    private final Vec3 trainerPos;
    private final Vec3 trainerHead;
    private final Vec3 toMiddle;
    private final Vec3 forward;
    private final Vec3 right;
    private final Vec3 pokemonPos;
    private final Vec3 pokemonMiddle;
    private final Vec3 pokemonTop;
    private final double height, width;
    private final double startHeight, startWidth;
    private final double[] sides;
    private final List<PokemonEntity> otherPokemon;
    private final List<AABB> bigBoxes;
    private final Map<Vec3, Boolean> clearSpots = new HashMap<>();
    private final Vec3[] pokemonPoints;

    private Vec3[] corePoints;
    private double[] effectRoom;
    private View wideView;
    private Vec3 wideLookAt;

    static Shot findShot(Scene scene, TransformTiming.Show show, LivingEntity trainer, PokemonEntity pokemon) {
        ArenaShots shots = new ArenaShots(scene, show, trainer, pokemon);
        Vec3[] closeUp = shots.findCloseUp();
        shots.findWideView();
        return new Shot(show.info.token(), closeUp[0], closeUp[1], closeUp[2], shots.wideView, shots.wideLookAt, shots.trainerPos,
                shots.pokemonPos, show.isDynamax() ? shots.findSpotBehind() : null);
    }

    private ArenaShots(Scene scene, TransformTiming.Show show, LivingEntity trainer, PokemonEntity pokemon) {
        this.scene = scene;
        this.show = show;
        this.trainer = trainer;
        this.pokemon = pokemon;
        trainerPos = trainer.position();
        trainerHead = trainerPos.add(0, 1.6, 0);
        toMiddle = getHorizontalDirection(trainerPos, scene.player.position().add(scene.boss.position()).scale(0.5), 1e-6,
                getFacing(trainer));
        forward = getHorizontalDirection(trainerPos, pokemon.position(), 0.25, toMiddle);
        right = getSideways(forward);
        pokemonPos = show.info.behindTrainer() != null ? show.info.behindTrainer() : pokemon.position();
        float startScale = show.info.fromScale();
        float endScale = show.info.toScale();
        float currentScale = pokemon.getPokemon().getScaleModifier();
        double ownScale = 1;
        if (show.isDynamax() && currentScale > 1e-4) ownScale = startScale / currentScale;
        double growth = 4;
        if (!show.isDynamax()) growth = 1;
        else if (startScale > 0 && endScale > 0) growth = endScale / startScale;
        startHeight = Math.max(0.4, pokemon.getBbHeight() * ownScale);
        startWidth = Math.max(0.4, pokemon.getBbWidth() * ownScale);
        height = startHeight * growth;
        width = startWidth * growth;
        pokemonMiddle = pokemonPos.add(0, height * 0.5, 0);
        pokemonTop = pokemonPos.add(0, height + 0.1, 0);
        pokemonPoints = new Vec3[]{pokemonPos.add(0, 0.1, 0), pokemonPos.add(0, height + 0.15, 0), pokemonMiddle};
        double side = 1;
        if (show.info.wrist() == TransformPackets.LEFT_WRIST && !show.isDynamax()) side = -1;
        sides = new double[]{side, -side};
        otherPokemon = scene.allPokemon.stream().filter(entity -> entity != pokemon).toList();
        bigBoxes = otherPokemon.stream().filter(ArenaShots::isBig).map(Entity::getBoundingBox).toList();
    }

    private static boolean isBig(Entity entity) {
        return Math.max(entity.getBbHeight(), entity.getBbWidth()) >= BIG_SIZE;
    }

    private Vec3[] findCloseUp() {
        AABB bodyBox = getBoxAround(startHeight, startWidth);
        double lookHeight = show.isDynamax() ? 1.45 : 1.95;
        for (Vec3 direction : new Vec3[]{forward, toMiddle}) {
            for (double[][] spots : CLOSE_SPOTS) {
                for (double side : sides) {
                    Vec3 lookPos = getRelativePos(trainerPos, direction, 0, 0.15 * side, lookHeight);
                    for (double[] spot : spots) {
                        Vec3 to = getRelativePos(trainerPos, direction, spot[0], side * spot[1], CLOSE_HEIGHT);
                        Vec3 from = getRelativePos(trainerPos, direction, spot[2], side * spot[3], CLOSE_HEIGHT + 0.05);
                        if (isPathClear(from, to, lookPos, bodyBox) && isCloseUpClear(lookAt(from, lookPos, CLOSE_FOV))
                                && isCloseUpClear(lookAt(to, lookPos, CLOSE_FOV_END))) {
                            return new Vec3[]{from, to, lookPos};
                        }
                    }
                }
            }
        }

        Vec3 cameraPos = moveUntilBlocked(trainerHead,
                getRelativePos(trainerPos, forward, CLOSE_SPOTS[0][0][0], sides[0] * CLOSE_SPOTS[0][0][1], CLOSE_HEIGHT));
        return new Vec3[]{cameraPos, cameraPos, getRelativePos(trainerPos, forward, 0, 0.15 * sides[0], lookHeight)};
    }

    private boolean isCloseUpClear(View view) {
        return getOtherBodies(trainer).noneMatch(entity -> isHiddenBy(view.position(), trainerHead, entity))
                && !isScreenCrowded(view, trainer, trainerPos, STRICT);
    }

    private boolean isPathClear(Vec3 from, Vec3 to, Vec3 lookPos, AABB bodyBox) {
        int steps = Math.max(14, (int) Math.ceil(from.distanceTo(to) / 0.6));
        for (int i = 0; i <= steps; i++) {
            double share = i / (double) steps;
            double progress = share * share * share * (share * (6 * share - 15) + 10);
            Vec3 cameraPos = from.lerp(to, progress);
            if (isBlockNear(cameraPos, CLEARANCE) || bodyBox.contains(cameraPos) || isNearBody(cameraPos, null)) return false;
            if (new Lens(lookAt(cameraPos, lookPos, CLOSE_FOV + (CLOSE_FOV_END - CLOSE_FOV) * progress)).canSee(trainerHead, 0.8)
                    && !hasLineOfSight(cameraPos, trainerHead)) {
                return false;
            }
        }
        return true;
    }

    private Stream<Entity> getOtherBodies(Entity except) {
        return Stream.of(scene.allPokemon, List.of(scene.player), scene.otherTrainers).<Entity>flatMap(List::stream)
                .filter(entity -> entity != except);
    }

    private boolean isScreenCrowded(View view, Entity subject, Vec3 subjectPos, Limits limits) {
        Lens lens = new Lens(view);
        double distance = view.position().distanceTo(subjectPos);
        return getOtherBodies(subject).anyMatch(entity -> {
            boolean isInFront = view.position().distanceTo(entity.position()) < distance;
            return lens.getScreenShare(entity.getBoundingBox()) > (isInFront ? limits.maxFrontShare : limits.maxBackShare);
        });
    }

    private boolean isNearBody(Vec3 cameraPos, @Nullable Entity filmed) {
        for (PokemonEntity entity : scene.allPokemon) {
            double size = Math.max(entity.getBbHeight(), entity.getBbWidth());
            double clearance = Math.max(0.5, filmed == null || entity == filmed ? 0.6 * size
                    : Math.min(0.6 * size, Math.max(1.0, 0.3 * size)));
            if (entity.getBoundingBox().inflate(clearance).contains(cameraPos)) return true;
        }
        return Stream.concat(Stream.of(scene.player), scene.otherTrainers.stream())
                .anyMatch(entity -> entity.getBoundingBox().inflate(BODY_CLEARANCE).contains(cameraPos));
    }

    private AABB getBoxAround(double height, double width) {
        return new AABB(pokemonPos.x - width / 2, pokemonPos.y, pokemonPos.z - width / 2, pokemonPos.x + width / 2, pokemonPos.y + height,
                pokemonPos.z + width / 2).inflate(Math.max(0.5, 0.3 * Math.max(height, width)));
    }

    private void findWideView() {
        EffectSizes.Reach reach;
        if (show.info.isQuick()) reach = EffectSizes.getQuickReach(startHeight, startWidth);
        else reach = EffectSizes.getReach(show.info.kind(), show.info.item(), startHeight, startWidth);
        effectRoom = measureRoom(reach.sideways() * EFFECT_MARGIN, Math.max(height, reach.height()) * EFFECT_MARGIN);
        Vec3 toLeft = right.scale(-effectRoom[0] * CORE_SHARE);
        Vec3 toRight = right.scale(effectRoom[1] * CORE_SHARE);
        double top = Math.max(height, effectRoom[2] * CORE_SHARE);
        corePoints = new Vec3[]{pokemonMiddle.add(toLeft), pokemonMiddle.add(toRight), pokemonPos.add(toLeft).add(0, top, 0),
                pokemonPos.add(toRight).add(0, top, 0), pokemonPos.add(0, Math.max(height + 0.3, effectRoom[2] * 0.6), 0)};

        List<Vec3> spots = getWideSpots(30, 55);
        List<Vec3> allSpots = getWideSpots(30, 55, 80);
        for (Limits limits : new Limits[]{STRICT, LOOSE}) {
            List<Vec3> nearSpots = (limits == STRICT ? spots : allSpots).stream()
                    .filter(spot -> spot.distanceTo(pokemonPos) <= MAX_DISTANCE).toList();
            for (int share = 10; share >= 2; share--) {
                if (share / 10.0 >= limits.minEffectShare
                        && findClearView(nearSpots, getEffectCorners(share / 10.0), view -> isCoreVisible(view.position())
                        && !isScreenCrowded(view, pokemon, pokemonPos, limits))) {
                    return;
                }
            }
        }

        boolean[] passes = bigBoxes.isEmpty() ? new boolean[]{false} : new boolean[]{true, false};
        for (int share = 10; share >= 6; share--) {
            for (boolean avoidsBig : passes) {
                if (findClearView(allSpots, getEffectCorners(share / 10.0),
                        view -> isCoreVisible(view.position()) && !(avoidsBig && isBlockedByBig(view.position())))) {
                    return;
                }
            }
        }

        List<Vec3> closeSpots = getNearSpots();
        for (boolean avoidsBig : passes) {
            if (findClearView(closeSpots, getEffectCorners(CORE_SHARE),
                    view -> isCoreVisible(view.position()) && !(avoidsBig && isBlockedByBig(view.position())))) {
                return;
            }
        }

        for (boolean avoidsBig : passes) {
            if (findClearView(closeSpots, new Vec3[0], view -> !(avoidsBig && isBlockedByBig(view.position())))) return;
        }
        Vec3 cameraPos = getShoulderSpot(pokemonMiddle, 0.7);
        wideLookAt = getMiddlePoint(cameraPos, pokemonPoints);
        wideView = lookAt(cameraPos, wideLookAt, FOVS[3]);
    }

    private boolean findClearView(List<Vec3> spots, Vec3[] points, Predicate<View> check) {
        Vec3[] allPoints = concat(pokemonPoints, points);
        for (Vec3 cameraPos : spots) {
            if (!isClearSpot(cameraPos)) continue;
            wideLookAt = getMiddlePoint(cameraPos, allPoints);
            for (double fov : FOVS) {
                wideView = lookAt(cameraPos, wideLookAt, fov);
                Lens lens = new Lens(wideView);
                if (!Arrays.stream(allPoints).allMatch(point -> lens.canSee(point, 0.85))) continue;
                if (check.test(wideView)) return true;
                break;
            }
        }
        return false;
    }

    private List<Vec3> getWideSpots(double... turns) {
        Vec3 facing = getHorizontalDirection(pokemonPos, scene.boss.position(), 0, Vec3.ZERO);
        List<Vec3> spots = new ArrayList<>();
        for (double distance : DISTANCES) {
            for (double elevation : ELEVATIONS) {
                for (double aside : new double[]{0, sides[0] * 0.12, sides[1] * 0.12}) {
                    spots.add(getRelativePos(pokemonPos, facing, distance, aside * distance, getCameraHeight(distance, elevation)));
                }
            }
        }

        for (double turn : turns) {
            for (double distance : DISTANCES) {
                for (double elevation : ELEVATIONS) {
                    for (double side : sides) {
                        double angle = Math.toRadians(turn * side);
                        Vec3 direction = facing.scale(Math.cos(angle)).add(getSideways(facing).scale(Math.sin(angle)));
                        spots.add(pokemonPos.add(direction.scale(distance)).add(0, getCameraHeight(distance, elevation), 0));
                    }
                }
            }
        }
        return spots;
    }

    private static double getCameraHeight(double distance, double degrees) {
        return 1.0 + distance * Math.tan(Math.toRadians(degrees));
    }

    private List<Vec3> getNearSpots() {
        Vec3 facing = getHorizontalDirection(pokemonPos, scene.boss.position(), 0, Vec3.ZERO);
        List<Vec3> spots = new ArrayList<>();
        for (double[] offsets : new double[][]{{2.6, 1.0, 2.4}, {2.0, 0.9, 2.1}, {1.5, 0.8, 1.9}}) {
            for (double side : sides) spots.add(getRelativePos(trainerPos, forward, -offsets[0], side * offsets[1], offsets[2]));
        }
        for (double gap : new double[]{2.6, 1.9, 1.3}) {
            double distance = width * 0.5 + gap + 0.4 * height;
            for (double side : sides) spots.add(getRelativePos(pokemonPos, facing, distance * 0.5, side * distance, 0.5));
        }
        for (double gap : new double[]{2.4, 1.8, 1.3}) {
            for (double side : sides) {
                spots.add(getRelativePos(pokemonPos, forward, -(width * 0.5 + gap + 0.5 * height), 0.6 * side, 1.2 + 0.3 * height));
            }
        }
        return spots;
    }

    private boolean isClearSpot(Vec3 cameraPos) {
        return clearSpots.computeIfAbsent(cameraPos, spot -> !getBoxAround(height, width).contains(spot) && !isBlockNear(spot, CLEARANCE)
                && !isNearBody(spot, pokemon) && hasLineOfSight(spot, pokemonMiddle) && hasLineOfSight(spot, pokemonTop)
                && Math.hypot(spot.x - scene.boss.getX(), spot.z - scene.boss.getZ()) <= MAX_FROM_BOSS
                && spot.y - scene.boss.getY() <= MAX_ABOVE_BOSS && !isHiddenBy(spot, pokemonMiddle, scene.player)
                && scene.otherTrainers.stream().noneMatch(entity -> isHiddenBy(spot, pokemonMiddle, entity))
                && otherPokemon.stream().noneMatch(entity -> isBlockedBy(spot, entity)));
    }

    private boolean isBlockedBy(Vec3 spot, PokemonEntity entity) {
        if (isBig(entity)) {
            return passesThrough(spot, pokemonMiddle, entity.getBoundingBox()) || passesThrough(spot, pokemonTop, entity.getBoundingBox());
        }
        return isHiddenBy(spot, pokemonMiddle, entity.position(), Math.max(0.4, entity.getBbHeight()),
                Math.max(0.4, entity.getBbWidth()));
    }

    private boolean isCoreVisible(Vec3 cameraPos) {
        return Arrays.stream(corePoints).filter(point -> hasLineOfSight(cameraPos, point) && !isBigBetween(cameraPos, point)).count() >= 3;
    }

    private boolean isBlockedByBig(Vec3 cameraPos) {
        return Arrays.stream(concat(pokemonPoints, corePoints)).anyMatch(point -> isBigBetween(cameraPos, point));
    }

    private boolean isBigBetween(Vec3 from, Vec3 to) {
        return bigBoxes.stream().anyMatch(box -> passesThrough(from, to, box));
    }

    private static boolean passesThrough(Vec3 from, Vec3 to, AABB box) {
        return box.contains(from) || box.clip(from, to).isPresent();
    }

    private Vec3[] getEffectCorners(double share) {
        double top = Math.max(height + 0.3, effectRoom[2] * share);
        List<Vec3> corners = new ArrayList<>();
        for (double ahead : new double[]{-0.6, 0.6}) {
            for (double side : new double[]{-effectRoom[0], effectRoom[1]}) {
                corners.add(getRelativePos(pokemonPos, forward, ahead, side * share, 0.05));
                corners.add(getRelativePos(pokemonPos, forward, ahead, side * share, top));
            }
        }
        corners.add(pokemonPos.add(0, top, 0));
        return corners.toArray(Vec3[]::new);
    }

    private double[] measureRoom(double maxSide, double maxTop) {
        double leftRoom = 0;
        double rightRoom = 0;
        double upRoom = 0;
        for (double y : new double[]{height * 0.5, Math.max(height, 1.5)}) {
            for (double ahead : new double[]{-0.6, 0.6}) {
                Vec3 from = pokemonPos.add(forward.scale(ahead)).add(0, y, 0);
                leftRoom = Math.max(leftRoom, getFreeDistance(from, right.scale(-1), maxSide));
                rightRoom = Math.max(rightRoom, getFreeDistance(from, right, maxSide));
            }
        }
        for (double side : new double[]{-1, 0, 1}) {
            upRoom = Math.max(upRoom, height * 0.5 + getFreeDistance(pokemonPos.add(right.scale(side)).add(0, height * 0.5, 0),
                    new Vec3(0, 1, 0), Math.max(0, maxTop - height * 0.5)));
        }
        double minSide = Math.min(maxSide, width * 0.5 + 0.5);
        return new double[]{Math.max(minSide, leftRoom), Math.max(minSide, rightRoom), Math.max(Math.min(maxTop, height + 0.3), upRoom)};
    }

    private static double getFreeDistance(Vec3 from, Vec3 direction, double maxDistance) {
        for (double distance = 0.25; distance < maxDistance; distance += 0.25) {
            if (isBlockNear(from.add(direction.scale(distance)), 0)) return distance - 0.25;
        }
        return maxDistance;
    }

    private Vec3 findSpotBehind() {
        Vec3[] directions;
        if (show.info.behindTrainer() != null) {
            directions = new Vec3[]{getHorizontalDirection(trainerPos, pokemonPos, 0, Vec3.ZERO)};
        } else {
            directions = new Vec3[]{forward, toMiddle};
        }

        Vec3 lookPos = getRelativePos(trainerPos, directions[0], LOOK_AHEAD, 0, LOOK_AHEAD_HEIGHT);
        for (Vec3 direction : directions) {
            for (double[] offsets : BEHIND_SPOTS) {
                Vec3 cameraPos = getRelativePos(trainerPos, direction, -offsets[0], offsets[1], BEHIND_HEIGHT);
                if (!isBlockNear(cameraPos, CLEARANCE) && !isNearBody(cameraPos, null) && hasLineOfSight(cameraPos, lookPos)
                        && hasLineOfSight(cameraPos, trainerPos.add(0, 1.2, 0))) {
                    return cameraPos;
                }
            }
        }
        return getShoulderSpot(lookPos, 0.9);
    }

    private Vec3 getShoulderSpot(Vec3 lookPos, double height) {
        Vec3 eyePos = trainer.getEyePosition();
        return moveUntilBlocked(eyePos, getRelativePos(eyePos,
                getHorizontalDirection(eyePos, lookPos, 1e-6, Vec3.directionFromRotation(0, trainer.getYRot())), -2.4, 0.8, height));
    }

    private static Vec3 getMiddlePoint(Vec3 cameraPos, Vec3[] points) {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 point : points) {
            Vec3 direction = point.subtract(cameraPos);
            if (direction.lengthSqr() > 1e-6) sum = sum.add(direction.normalize());
        }
        if (sum.lengthSqr() < 1e-6) return points[0];
        return cameraPos.add(sum.normalize().scale(8));
    }

    private static Vec3[] concat(Vec3[] a, Vec3[] b) {
        return Stream.of(a, b).flatMap(Arrays::stream).toArray(Vec3[]::new);
    }
}
