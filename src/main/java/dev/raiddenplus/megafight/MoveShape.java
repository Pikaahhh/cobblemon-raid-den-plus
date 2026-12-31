package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.animations.ActionEffectTimeline;
import com.cobblemon.mod.common.api.moves.animations.keyframes.ActionEffectKeyframe;
import com.cobblemon.mod.common.api.moves.animations.keyframes.AnimationActionEffectKeyframe;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import dev.raiddenplus.megafight.MoveAction.Placement;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Stream;

final class MoveShape {
    private static final double MIN_BEAM_LENGTH = 4;
    private static final double MIN_FALL_HEIGHT = 3;
    // Nothing in their numbers says they're beams
    private static final Set<String> BEAM_MOVES = Set.of("flamethrower", "dragonbreath", "frostbreath", "mysticalfire", "watergun",
            "bubblebeam", "dragonpulse", "scald", "hydropump", "icebeam", "hyperbeam", "solarbeam", "psybeam", "chargebeam", "aurorabeam",
            "signalbeam", "flashcannon", "steelbeam", "meteorbeam", "oblivionwing", "originpulse", "steameruption", "fleurcannon",
            "lightofruin", "coreenforcer", "powergem", "overheat", "blastburn", "hydrocannon", "frenzyplant", "eternabeam", "prismaticlaser",
            "moongeistbeam", "spacialrend", "roaroftime", "dynamaxcannon", "sludgewave", "heatwave");
    static final Set<String> USER_CENTRED_MOVES = Set.of("explosion", "selfdestruct");
    static final ZaMoves.Attack DEFAULT_ATTACK = new ZaMoves.Attack(10, false,
            List.of(new ZaMoves.Bullet(0, 0.3, 0, 0, 0, 1.0, 0, false)), false, 0, 0);

    static Stream<ZaMoves.Bullet> getBullets(ZaMoves.Move move) {
        return move.attacks.stream().flatMap(attack -> attack.bullets().stream());
    }

    private static boolean hasMovingBullets(ZaMoves.Move move) {
        return getBullets(move).anyMatch(bullet -> bullet.velocity() > 0);
    }

    static Placement getPlacement(boolean isBoss, ZaMoves.Move move) {
        ZaMoves.Bullet first = getFirstBullet(isBoss, move);
        if (isBeamMove(move)) return Placement.LINE;
        if (first != null && first.velocity() > 0 && !isFalling(move)) return Placement.FLYING;
        if (USER_CENTRED_MOVES.contains(move.id)) return Placement.AROUND_USER;
        return switch (move.origin) {
            case 4 -> Placement.AROUND_USER;
            case 1, 2, 5, 6, 7 -> Placement.AT_TARGET;
            default -> move.getReach() <= 3 ? Placement.IN_FRONT : Placement.AT_TARGET;
        };
    }

    static boolean isFalling(ZaMoves.Move move) {
        if (move.origin != ZaMoves.ORIGIN_TARGET || move.offsetY < MIN_FALL_HEIGHT) return false;
        return hasMovingBullets(move);
    }

    // Some bullets are only there to bring the real hit along and don't hit anything themselves
    static boolean isCarrier(boolean isBoss, ZaMoves.Move move, ZaMoves.Bullet bullet) {
        if (bullet.velocity() > 0 || bullet.radius() > 0) return false;
        return isFalling(move) || isBoss && hasMovingBullets(move);
    }

    static boolean isBeamMove(ZaMoves.Move move) {
        if (move.isStatus() || isFalling(move)) return false;
        return BEAM_MOVES.contains(move.id) || getBullets(move).anyMatch(MoveShape::isBeamShaped);
    }

    static boolean isBeamShaped(ZaMoves.Bullet bullet) {
        return bullet.shape() == 1 && bullet.height() >= MIN_BEAM_LENGTH;
    }

    static boolean startsWithMovingBullet(ZaMoves.Attack attack) {
        return !attack.groundOnly() && !attack.bullets().isEmpty() && attack.bullets().getFirst().velocity() > 0;
    }

    static ZaMoves.Attack getMainBeamAttack(ZaMoves.Move move) {
        return move.attacks.stream().filter(MoveShape::startsWithMovingBullet)
                .max(Comparator.comparingDouble((ZaMoves.Attack attack) -> attack.bullets().getFirst().radius())
                        .thenComparingDouble(ZaMoves.Attack::playerDamage))
                .or(() -> move.attacks.stream().filter(attack -> !attack.bullets().isEmpty()).findFirst()).orElse(DEFAULT_ATTACK);
    }

    static @Nullable ZaMoves.Attack getLandingAttack(Placement placement, ZaMoves.Move move) {
        for (ZaMoves.Attack attack : move.attacks) {
            if (placement == Placement.LINE && attack.landingAttack() > 0) {
                ZaMoves.Attack landingAttack = move.attacks.get(attack.landingAttack() - 1);
                if (!landingAttack.groundOnly()) return landingAttack;
            } else if (placement == Placement.FLYING && !attack.groundOnly() && !attack.bullets().isEmpty()
                    && attack.bullets().getFirst().velocity() <= 0 && !isCarrier(true, move, attack.bullets().getFirst())) return attack;
        }
        return null;
    }

    static @Nullable ZaMoves.Bullet getFirstBullet(boolean isBoss, ZaMoves.Move move) {
        for (ZaMoves.Attack attack : move.attacks) {
            if (!attack.bullets().isEmpty() && (!isBoss || !isCarrier(true, move, attack.bullets().getFirst()))) {
                return attack.bullets().getFirst();
            }
        }
        return null;
    }

    static ZaMoves.Attack getFirstAttack(ZaMoves.Move move) {
        return move.attacks.isEmpty() ? DEFAULT_ATTACK : move.attacks.getFirst();
    }

    static ZaMoves.Bullet getFirstBullet(ZaMoves.Attack attack) {
        if (attack.bullets().isEmpty()) return DEFAULT_ATTACK.bullets().getFirst();
        return attack.bullets().getFirst();
    }

    static double getDashDistance(ZaMoves.Move move) {
        if (move.origin != ZaMoves.ORIGIN_USER) return 0;
        return getBullets(move).filter(bullet -> bullet.velocity() <= 0 && bullet.homing() <= 0 && bullet.scalesWithAttacker())
                .mapToDouble(ZaMoves.Bullet::distance).reduce(0, Math::max);
    }

    static boolean hasTargetEffects(ZaMoves.Move move) {
        return move.statusId > 0 || SpecialMoves.affectsTarget(move.id) || move.extras.isAimed()
                || move.statChanges.stream().anyMatch(rank -> !move.changesUserStats(rank));
    }

    // Curse is a different move when a Ghost type uses it
    static boolean usesSecondLook(String move, Iterable<ElementalType> types) {
        if (!move.equals("curse")) return false;
        for (ElementalType type : types) if (type == ElementalTypes.GHOST) return false;
        return true;
    }

    static Collection<String> getAnimationNames(ZaMoves.Move move) {
        String category = "special";
        if (move.isStatus()) category = "status";
        else if (move.isPhysical()) category = "physical";
        Set<String> names = new LinkedHashSet<>(List.of(move.id));
        try {
            ActionEffectTimeline timeline = MoveFx.getAnimation(move.id, null);
            if (timeline == null) timeline = MoveFx.getOwnAnimation(move.id, null);
            for (ActionEffectKeyframe keyframe : timeline == null ? List.<ActionEffectKeyframe>of() : timeline.getTimeline()) {
                if (!(keyframe instanceof AnimationActionEffectKeyframe animation)) continue;
                for (String entry : animation.getAnimation()) {
                    String name = entry;
                    if (entry.equals("q.move.name")) name = move.id;
                    else if (entry.equals("q.move.damage_category")) name = category;
                    if (!name.startsWith("q.")) names.add(name);
                }
                break;
            }
        } catch (RuntimeException | LinkageError ignored) {
        }

        names.add(category);
        names.add("physical");
        return names;
    }
}
