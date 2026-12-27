package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimationRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Map;

/** Clips made for one boss act each: a staff brought down, a guard held. */
final class MegaPoses {
    private static final String FILE = "raid_den_plus_poses";
    private static final List<String> OPEN_WINGS = List.of("wing_open_left", "wing_open_right");
    private static final Map<String, List<String>> SHOWS = Map.of("pidgeot_mega_twister", OPEN_WINGS, "pidgeot_mega_bravebird_out",
            OPEN_WINGS, "pidgeot_mega_bravebird_ready", OPEN_WINGS, "pidgeot_mega_bravebird_again", OPEN_WINGS,
            "pidgeot_mega_bravebird_dash", OPEN_WINGS, "pidgeot_mega_bravebird_back", OPEN_WINGS);

    private MegaPoses() {
    }

    static void play(MegaFightNet.Pose pose) {
        Minecraft mc = Minecraft.getInstance();
        if (MegaDefeatClient.active() || mc.level == null || !(mc.level.getEntity(pose.entity()) instanceof PokemonEntity e)
                || !(e.getDelegate() instanceof PosableState state))
            return;
        if (pose.name().isEmpty()) {
            Posing.stop(state);
            return;
        }
        String clip = clip(e, pose.name());
        if (clip == null) {
            if (pose.instead() >= MegaActs.CLOSE && !MegaActs.has(e, pose.instead())) {
                MegaFightAnims.play(e, MegaFightAnims.RELEASE_PHYSICAL);
            } else if (pose.instead() >= 0) {
                MegaFightAnims.cue(
                        new MegaFightNet.Cue(MegaFightNet.CUE_ANIM, pose.entity(), 0, 0, 0, pose.instead(), Math.max(0, pose.ticks())));
            }
            return;
        }
        if (pose.ticks() < 0) return;
        try {
            Posing.begin(state, BedrockAnimationRepository.INSTANCE.getAnimation(FILE, "animation." + FILE + "." + clip),
                    SHOWS.getOrDefault(clip, List.of()));
        } catch (RuntimeException | LinkageError ex) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't play {}", clip, ex);
        }
    }

    private static String clip(PokemonEntity e, String name) {
        for (String group : MegaFightAnims.groups(e)) {
            if (MegaFightAnims.has(FILE, group + "_" + name))
                return MegaFightAnims.fits(e, FILE, group + "_" + name) ? group + "_" + name : null;
        }
        return null;
    }
}
