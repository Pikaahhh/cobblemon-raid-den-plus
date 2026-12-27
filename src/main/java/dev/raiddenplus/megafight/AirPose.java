package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PoseTransitionAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.WingFlapIdleAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockPoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

/** Has a Pokémon that a move holds in the air fly, if its model can. */
public final class AirPose {
    private static final int INTO = 4;
    private static final double[] BELOW = {0.3, 1.3};

    private static final Map<PosableModel, Optional<Pose>> FLIES = new WeakHashMap<>();
    private static final Set<PosableState> IN = Collections.newSetFromMap(new WeakHashMap<>());

    private AirPose() {
    }

    public static @Nullable Pose of(PosableModel model, Object entity, PosableState state) {
        if (!(entity instanceof PokemonEntity e)) return null;
        PrimaryAnimation over = state.getPrimaryAnimation();
        boolean going = over != null && over.getAnimation() instanceof PoseTransitionAnimation;
        boolean covered = over != null && !going && state.getPoseIntensity() < 0.01f;
        Pose air = up(e) && !MegaStands.hangs(state) ? FLIES.computeIfAbsent(model, m -> Optional.ofNullable(find(m))).orElse(null) : null;
        if (air == null) {
            if (IN.contains(state) && !going) {
                IN.remove(state);
                if (covered) state.setPoseToFirstSuitable(type(model, e, e.getCurrentPoseType()));
            }
            return null;
        }
        IN.add(state);
        String on = state.getCurrentPose();
        Pose now = on == null ? null : model.getPoses().get(on);
        if (now == air) return air;
        if (now == null || covered) {
            state.setPose(air.getPoseName());
            return air;
        }
        if (over != null) return now;
        PrimaryAnimation into = new PrimaryAnimation(new PoseTransitionAnimation(now, air, INTO, t -> t), t -> 1f, Set.of(), false);
        into.setAfterAction(done -> {
            state.setPose(air.getPoseName());
            if (state.getPrimaryAnimation() == into) state.setPrimaryAnimation(null);
        });
        state.addPrimaryAnimation(into);
        return now;
    }

    public static PoseType type(PosableModel model, Object entity, PoseType type) {
        if (type != PoseType.FLY && type != PoseType.HOVER || !(entity instanceof PokemonEntity e)) return type;
        if (!MegaFightClient.active() && !MegaFightAnims.mega(e.getPokemon().getAspects())) return type;
        for (Pose p : model.getPoses().values()) {
            if (p.getPoseTypes().contains(PoseType.FLY) || p.getPoseTypes().contains(PoseType.HOVER)) return type;
        }
        return PoseType.STAND;
    }

    private static boolean up(PokemonEntity e) {
        if (UserMoves.flies(e)) return true;
        if (!MegaFightClient.active() || e.onGround() || e.getCurrentPoseType() == PoseType.SLEEP) return false;
        Level level = e.level();
        for (double d : BELOW) {
            BlockPos at = BlockPos.containing(e.getX(), e.getY() - d, e.getZ());
            if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) return false;
        }
        return true;
    }

    private static @Nullable Pose find(PosableModel model) {
        Pose best = null;
        double most = 0;
        for (Pose p : model.getPoses().values()) {
            Set<PoseType> types = p.getPoseTypes();
            if (!types.contains(PoseType.FLY) && !types.contains(PoseType.HOVER) || types.contains(PoseType.SLEEP)) continue;
            double flaps = 0;
            boolean glides = false;
            for (PoseAnimation a : p.getAnimations()) {
                String name = MegaStands.own(a) instanceof BedrockPoseAnimation b ? b.getAnimation().getName() : "";
                name = name.substring(name.lastIndexOf('.') + 1);
                if (name.contains("ride") || name.contains("quirk")) continue;
                glides |= name.contains("glide") || name.contains("dive");
                flaps = Math.max(flaps,
                        MegaStands.own(a) instanceof WingFlapIdleAnimation || name.contains("fly") || name.contains("flap") ? 3
                                : name.contains("air_") || name.contains("hover") ? 2 : 0);
            }
            if (glides) flaps = 1;
            if (flaps > 0 && types.contains(PoseType.FLY)) flaps += 0.5;
            if (flaps > most) {
                best = p;
                most = flaps;
            }
        }
        return best;
    }
}
