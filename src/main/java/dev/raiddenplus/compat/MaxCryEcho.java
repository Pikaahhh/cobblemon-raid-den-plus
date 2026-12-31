package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class MaxCryEcho {
    private static final int[] ECHO_DELAYS = {1, 2, 5, 10, 15, 20};
    private static final int[] BOSS_ECHO_DELAYS = {3, 7, 12, 18, 25, 33, 42, 52};
    private static final float[] ECHO_VOLUMES = {0.5f, 0.4f, 0.7f, 0.5f, 0.32f, 0.2f};
    private static final float[] ECHO_PITCHES = {0.995f, 0.99f, 0.98f, 0.965f, 0.95f, 0.935f};
    private static final float[] ECHO_SIDES = {-0.5f, 0.5f, -1f, 1f, -0.7f, 0.7f};
    private static final float[] BOSS_ECHO_VOLUMES = {1f, 0.9f, 0.8f, 0.68f, 0.55f, 0.42f, 0.3f, 0.2f};
    private static final float[] BOSS_ECHO_PITCHES = {0.99f, 0.98f, 0.97f, 0.955f, 0.94f, 0.925f, 0.91f, 0.895f};
    private static final double BOSS_DISTANCE = 9;
    private static final double CRIER_DISTANCE = 3;
    private static long lastRoarTime = Long.MIN_VALUE / 2;
    private static boolean warned;

    public static void playBossRoar(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon)) return;
        ResourceLocation cry = ResourceLocation.fromNamespaceAndPath("cobblemon",
                "pokemon." + pokemon.getPokemon().getSpecies().getResourceIdentifier().getPath() + ".cry");
        lastRoarTime = System.nanoTime();
        playLoudCry(cry, SoundSource.NEUTRAL, 1f, 3);
    }

    // Sounds can't go over full volume but playing the cry a few times at once makes it louder
    private static void playLoudCry(ResourceLocation id, SoundSource source, float pitch, int layers) {
        SoundManager soundManager = Minecraft.getInstance().getSoundManager();
        for (int i = 0; i < layers; i++) soundManager.play(createSound(id, source, 1f, pitch, 0, 0));
        for (int i = 0; i < BOSS_ECHO_DELAYS.length; i++) {
            soundManager.playDelayed(createSound(id, source, BOSS_ECHO_VOLUMES[i], pitch * BOSS_ECHO_PITCHES[i], i % 2 == 0 ? -1.5 : 1.5,
                    -1), BOSS_ECHO_DELAYS[i]);
        }
    }

    private static SoundInstance createSound(ResourceLocation id, SoundSource source, float volume, float pitch, double x, double z) {
        return new SimpleSoundInstance(id, source, volume, pitch, RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, x, 0, z,
                true);
    }

    private static @Nullable PokemonEntity findNearestPokemon(Vec3 pos, double maxDistance) {
        PokemonEntity nearestPokemon = null;
        double nearestDistance = maxDistance * maxDistance;
        for (Entity entity : Minecraft.getInstance().level.entitiesForRendering()) {
            if (!(entity instanceof PokemonEntity pokemon) || !pokemon.isAlive()) continue;
            Vec3 centre = pokemon.getBoundingBox().getCenter();
            double x = Math.max(0, Math.abs(pos.x - centre.x) - pokemon.getBbWidth() / 2);
            double y = Math.max(0, Math.abs(pos.y - centre.y) - pokemon.getBbHeight() / 2);
            double z = Math.max(0, Math.abs(pos.z - centre.z) - pokemon.getBbWidth() / 2);
            double distance = x * x + y * y + z * z;
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearestPokemon = pokemon;
            }
        }
        return nearestPokemon;
    }

    public static void onSoundStarted(SoundInstance sound) {
        try {
            playEchoes(sound);
        } catch (RuntimeException e) {
            if (!warned) RaidDenPlus.LOGGER.warn("Couldn't echo a cry in a Max den", e);
            warned = true;
        }
    }

    private static void playEchoes(SoundInstance sound) {
        // Otherwise the echoes would echo too
        if (sound.isRelative()) return;

        ResourceLocation id = sound.getLocation();
        if (!"cobblemon".equals(id.getNamespace()) || !id.getPath().startsWith("pokemon.") || !id.getPath().endsWith(".cry")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.isSameThread() || !SvRaidDensClient.isMax()) return;
        if (isBossCry(sound)) {
            // The boss already roared in the intro
            if (System.nanoTime() - lastRoarTime >= 3_000_000_000L) playLoudCry(id, sound.getSource(), sound.getPitch(), 2);
            return;
        }

        float volume = sound.getVolume();
        double distance = Math.sqrt(mc.player.distanceToSqr(sound.getX(), sound.getY(), sound.getZ()));
        float heardVolume = (float) Math.max(0.85f, 1 - distance / Math.max(1, volume * 16)) * Math.min(1f, volume);
        for (int i = 0; i < ECHO_DELAYS.length; i++) {
            SoundInstance echo = createSound(id, sound.getSource(), ECHO_VOLUMES[i] * heardVolume, sound.getPitch() * ECHO_PITCHES[i],
                    ECHO_SIDES[i] * 1.5, -1);
            mc.getSoundManager().playDelayed(echo, ECHO_DELAYS[i]);
        }
    }

    private static boolean isBossCry(SoundInstance sound) {
        Vec3 bossSpot = SvRaidDensClient.getBossPos();
        PokemonEntity crier = findNearestPokemon(new Vec3(sound.getX(), sound.getY(), sound.getZ()), CRIER_DISTANCE);
        if (crier != null) return bossSpot != null && crier == findNearestPokemon(bossSpot, BOSS_DISTANCE);
        return sound.getAttenuation() == SoundInstance.Attenuation.NONE
                || bossSpot != null && Math.hypot(sound.getX() - bossSpot.x, sound.getZ() - bossSpot.z) < BOSS_DISTANCE;
    }
}
