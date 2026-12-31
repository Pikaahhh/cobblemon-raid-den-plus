package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.function.Consumer;

public final class FormChangeFx {
    private static final double GLOW_IN_SECONDS = 0.25;
    private static final double BURST_AT = 1;
    private static final double GLOW_ENDS_AT = 1.35;
    private static final double EFFECT_SECONDS = 4;
    private static final StormShow EFFECT = new StormShow(List.of(new StormShow.Part(0, BURST_AT + 0.05, "obscuring"),
            new StormShow.Part(BURST_AT - 0.4, EFFECT_SECONDS, "implode"), new StormShow.Part(BURST_AT, EFFECT_SECONDS, "smokeburst"),
            new StormShow.Part(BURST_AT, EFFECT_SECONDS, "sparkleburst")), EFFECT_SECONDS, 1, FormChangeFx::startPart);
    private static boolean warned;

    static void play(PokemonEntity pokemon) { EFFECT.play(pokemon.getId()); }
    static void clear() { EFFECT.clear(); }
    static void tick() { EFFECT.tick(); }

    private static void startPart(PokemonEntity pokemon, String part, Consumer<ParticleStorm> started) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("cobblemon", "evo_" + part);
        try {
            if (StormShow.startEffect(pokemon, id, "middle", started)) return;
            if (!warned) RaidDenPlus.LOGGER.warn("{} isn't loaded, so a change of form shows less", id);
            warned = true;
        } catch (RuntimeException | LinkageError e) {
            if (!warned) RaidDenPlus.LOGGER.warn("Couldn't play {}, so a change of form shows less", id, e);
            warned = true;
        }
    }

    public static float glowStrength(Entity entity) {
        StormShow.Play play = EFFECT.getPlay(entity);
        if (play == null) return 0;
        double age = play.getAge();
        return (float) (age < BURST_AT ? Math.min(1, age / GLOW_IN_SECONDS)
                : Math.max(0, 1 - (age - BURST_AT) / (GLOW_ENDS_AT - BURST_AT)));
    }
}
