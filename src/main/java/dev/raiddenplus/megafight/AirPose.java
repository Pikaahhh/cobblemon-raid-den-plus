package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.*;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockPoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class AirPose {
    private static final int TRANSITION_TICKS = 4;
    private static final Map<PosableModel, Optional<Pose>> FLYING_POSES = new WeakHashMap<>();
    private static final Set<PosableState> FLYING_STATES = Collections.newSetFromMap(new WeakHashMap<>());

    private AirPose() {}

    public static @Nullable Pose findPose(PosableModel model, Object entity, PosableState state) {
        if (!(entity instanceof PokemonEntity pokemon)) return null;

        PrimaryAnimation animation = state.getPrimaryAnimation();
        boolean isTransitioning = animation != null && animation.getAnimation() instanceof PoseTransitionAnimation;
        // If an animation is covering its whole body then nobody can see it swap to its flying pose
        boolean isCovered = animation != null && !isTransitioning && state.getPoseIntensity() < 0.01f
                && !IdleSway.isShowing(state);
        Pose flyingPose;
        if (isInAir(pokemon) && !MegaStands.isHanging(state)) {
            flyingPose = FLYING_POSES.computeIfAbsent(model, key -> Optional.ofNullable(findFlyingPose(key))).orElse(null);
        } else {
            flyingPose = null;
        }

        if (flyingPose == null) {
            if (!isTransitioning && FLYING_STATES.remove(state) && isCovered) {
                state.setPoseToFirstSuitable(adjustPoseType(model, pokemon, pokemon.getCurrentPoseType()));
            }
            return null;
        }

        FLYING_STATES.add(state);
        String currentName = state.getCurrentPose();
        Pose currentPose = currentName == null ? null : model.getPoses().get(currentName);
        if (currentPose == null || isCovered && currentPose != flyingPose) {
            state.setPose(flyingPose.getPoseName());
            return flyingPose;
        }
        if (currentPose == flyingPose || animation != null) return currentPose;
        PrimaryAnimation transition = new PrimaryAnimation(new PoseTransitionAnimation(currentPose, flyingPose, TRANSITION_TICKS, t -> t),
                t -> 1f, Set.of(), false);
        transition.setAfterAction(done -> {
            state.setPose(flyingPose.getPoseName());
            if (state.getPrimaryAnimation() == transition) state.setPrimaryAnimation(null);
        });
        state.addPrimaryAnimation(transition);
        return currentPose;
    }

    // Megas without a flying pose wouldn't have a pose at all so they stand instead
    public static PoseType adjustPoseType(PosableModel model, Object entity, PoseType type) {
        if (type != PoseType.FLY && type != PoseType.HOVER || !(entity instanceof PokemonEntity pokemon)) return type;
        if (!MegaFightClient.isActive() && !MegaFightAnims.isMega(pokemon.getPokemon().getAspects())) return type;
        if (model.getPoses().values().stream().anyMatch(AirPose::isFlyingPose)) return type;
        return PoseType.STAND;
    }

    private static boolean isFlyingPose(Pose pose) {
        return pose.getPoseTypes().contains(PoseType.FLY) || pose.getPoseTypes().contains(PoseType.HOVER);
    }

    private static boolean isInAir(PokemonEntity entity) {
        if (UserMoves.isFlying(entity)) return true;
        if (!MegaFightClient.isActive() || entity.onGround() || entity.getCurrentPoseType() == PoseType.SLEEP) return false;
        for (double depth : new double[]{0.3, 1.3}) {
            BlockPos pos = BlockPos.containing(entity.getX(), entity.getY() - depth, entity.getZ());
            if (!entity.level().getBlockState(pos).getCollisionShape(entity.level(), pos).isEmpty()) return false;
        }
        return true;
    }

    private static @Nullable Pose findFlyingPose(PosableModel model) {
        Pose bestPose = null;
        double bestScore = 0;
        for (Pose pose : model.getPoses().values()) {
            if (!isFlyingPose(pose) || pose.getPoseTypes().contains(PoseType.SLEEP)) continue;
            double score = 0;
            boolean isGliding = false;
            for (PoseAnimation poseAnimation : pose.getAnimations()) {
                PoseAnimation original = MegaStands.getOriginal(poseAnimation);
                String name = "";
                if (original instanceof BedrockPoseAnimation bedrockAnimation) {
                    name = bedrockAnimation.getAnimation().getName();
                }
                name = name.substring(name.lastIndexOf('.') + 1);
                if (name.contains("ride") || name.contains("quirk")) continue;
                isGliding |= name.contains("glide") || name.contains("dive");
                if (original instanceof WingFlapIdleAnimation || name.contains("fly") || name.contains("flap")) score = 3;
                else if (name.contains("air_") || name.contains("hover")) score = Math.max(score, 2);
            }
            if (isGliding) score = 1;
            if (score > 0 && pose.getPoseTypes().contains(PoseType.FLY)) score += 0.5;
            if (score > bestScore) {
                bestPose = pose;
                bestScore = score;
            }
        }
        return bestPose;
    }
}
