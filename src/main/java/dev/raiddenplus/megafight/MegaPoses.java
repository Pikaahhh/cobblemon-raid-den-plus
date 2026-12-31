package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimationRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

final class MegaPoses {
    private static final String FILE = "raid_den_plus_poses";
    // The open wings on Mega Pidgeot are separate parts that are usually hidden
    private static final Set<String> OPEN_WINGED = Set.of("pidgeot_mega_twister", "pidgeot_mega_bravebird_out",
            "pidgeot_mega_bravebird_ready", "pidgeot_mega_bravebird_again", "pidgeot_mega_bravebird_dash", "pidgeot_mega_bravebird_back");
    private static final List<String> OPEN_WINGS = List.of("wing_open_left", "wing_open_right");

    private MegaPoses() {}

    static void play(MegaFightNet.Pose pose) {
        Minecraft mc = Minecraft.getInstance();
        if (MegaDefeatClient.isActive() || mc.level == null || !(mc.level.getEntity(pose.entity()) instanceof PokemonEntity entity)
                || !(entity.getDelegate() instanceof PosableState state)) {
            return;
        }
        if (pose.name().isEmpty()) {
            HeldPoseAnimation.stop(state);
            return;
        }

        String clip = findClip(entity, pose.name());
        if (clip == null) {
            if (pose.instead() >= MegaActs.CLOSE && !MegaActs.hasClip(entity, pose.instead())) {
                MegaFightAnims.play(entity, MegaFightAnims.RELEASE_PHYSICAL);
            } else if (pose.instead() >= 0) {
                MegaFightAnims.handleCue(
                        new MegaFightNet.Cue(MegaFightNet.CUE_ANIM, pose.entity(), 0, 0, 0, pose.instead(), Math.max(0, pose.ticks())));
            }
            return;
        }

        if (pose.ticks() < 0) return;
        try {
            HeldPoseAnimation.play(state, BedrockAnimationRepository.INSTANCE.getAnimation(FILE, "animation." + FILE + "." + clip),
                    OPEN_WINGED.contains(clip) ? OPEN_WINGS : List.of());
        } catch (RuntimeException | LinkageError error) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't play {}", clip, error);
        }
    }

    private static @Nullable String findClip(PokemonEntity entity, String poseName) {
        return MegaFightAnims.getGroups(entity).stream().map(group -> group + "_" + poseName)
                .filter(clip -> MegaFightAnims.hasAnimation(FILE, clip)).findFirst()
                .filter(clip -> MegaFightAnims.fitsModel(entity, FILE, clip)).orElse(null);
    }
}
