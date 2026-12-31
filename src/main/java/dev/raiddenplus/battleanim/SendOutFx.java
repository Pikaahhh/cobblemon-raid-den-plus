package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.net.effect.SpawnSnowstormParticleHandler;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.effect.SpawnSnowstormParticlePacket;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class SendOutFx {
    static final double MIN_OPEN_SECONDS = 0.25;
    private static final double SPARKS_DELAY = 0.01667;
    private static final double SPARKLE_DELAY = 0.4;
    private static final double OURS_SECONDS = 3.0;
    private static final double WATCH_SECONDS = 3.0;

    private record DelayedEffect(double playAt, ResourceLocation id, Vec3 pos) {}

    private static final List<DelayedEffect> DELAYED = new ArrayList<>();
    private static final Map<PokemonEntity, Double> PLAYED_AT = new WeakHashMap<>();
    private static final Map<PokemonEntity, Double> WATCHED_SINCE = new WeakHashMap<>();

    public static boolean isOurs(PokemonClientDelegate delegate) {
        PokemonEntity pokemon = delegate.currentEntity;
        if (pokemon == null) return false;
        return SendOuts.isHeld(pokemon) || BattleAnims.now() - PLAYED_AT.getOrDefault(pokemon, Double.NEGATIVE_INFINITY) < OURS_SECONDS;
    }

    static void play(PokemonEntity pokemon, Vec3 pos) {
        if (pokemon.isRemoved() || !pokemon.level().isClientSide()) return;
        double now = BattleAnims.now();
        PLAYED_AT.put(pokemon, now);
        WATCHED_SINCE.remove(pokemon);
        String mode = pokemon.isBattling() ? "/battle/" : "/casual/";
        String ball = getBallName(pokemon);
        if (isMissing(cobblemonId(ball + mode + "sendflash"))) ball = "pokeball";
        playEffect(cobblemonId(ball + mode + "sendflash"), pos);
        DELAYED.add(new DelayedEffect(now + SPARKS_DELAY, cobblemonId(ball + mode + "ballsparks"), pos));
        DELAYED.add(new DelayedEffect(now + SPARKS_DELAY, cobblemonId(ball + mode + "ballsendsparkle"), pos));
        DELAYED.add(new DelayedEffect(now + SPARKS_DELAY + SPARKLE_DELAY, cobblemonId(ball + "/ballsparkle"), pos));
    }

    private static ResourceLocation cobblemonId(String path) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", path);
    }

    private static String getBallName(PokemonEntity pokemon) {
        try {
            return pokemon.getPokemon().getCaughtBall().getName().getPath().toLowerCase(Locale.ROOT).replace("_", "");
        } catch (RuntimeException e) {
            return "pokeball";
        }
    }

    // Cobblemon doesn't have any particles for Pokemon without an owner
    static void watch(PokemonEntity pokemon) {
        if (pokemon.getOwnerUUID() == null) WATCHED_SINCE.put(pokemon, BattleAnims.now());
    }

    static void tick(double now) {
        for (Iterator<DelayedEffect> it = DELAYED.iterator(); it.hasNext();) {
            DelayedEffect effect = it.next();
            if (now < effect.playAt) continue;
            it.remove();
            playEffect(effect.id, effect.pos);
        }
        for (PokemonEntity pokemon : new ArrayList<>(WATCHED_SINCE.keySet())) {
            double elapsed = now - WATCHED_SINCE.get(pokemon);
            if (pokemon.isRemoved() || elapsed > WATCH_SECONDS) WATCHED_SINCE.remove(pokemon);
            else if (elapsed >= MIN_OPEN_SECONDS && pokemon.getDelegate() instanceof PokemonClientDelegate delegate
                    && delegate.getBallDone()) {
                Vec3 from = delegate.getSendOutPosition();
                Vec3 offset = delegate.getSendOutOffset();
                play(pokemon, from != null && offset != null ? from.add(offset) : pokemon.position());
            }
        }
    }

    static void clear() {
        DELAYED.clear();
        PLAYED_AT.clear();
        WATCHED_SINCE.clear();
    }

    private static boolean isMissing(ResourceLocation id) {
        return BedrockParticleOptionsRepository.INSTANCE.getEffect(id) == null;
    }

    public static boolean playEffect(ResourceLocation id, Vec3 pos) {
        if (isMissing(id)) return false;
        try {
            SpawnSnowstormParticleHandler.INSTANCE.handle(new SpawnSnowstormParticlePacket(id, pos), Minecraft.getInstance());
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't spawn the particle effect {}: {}", id, e.toString());
            return false;
        }
    }
}
