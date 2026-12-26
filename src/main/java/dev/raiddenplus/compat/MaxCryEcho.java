package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Echoes Pokémon cries in a Max raid den. */
public final class MaxCryEcho {
    static final int[] DELAY = {1, 2, 5, 10, 15, 20};
    static final float[] GAIN = {0.5f, 0.4f, 0.7f, 0.5f, 0.32f, 0.2f};
    static final float[] PITCH = {0.995f, 0.99f, 0.98f, 0.965f, 0.95f, 0.935f};
    static final float[] SIDE = {-0.5f, 0.5f, -1f, 1f, -0.7f, 0.7f};
    static final float FLOOR = 0.85f;
    static final int BOSS_LAYERS = 2;
    static final int[] BOSS_DELAY = {3, 7, 12, 18, 25, 33, 42, 52};
    static final float[] BOSS_GAIN = {1f, 0.9f, 0.8f, 0.68f, 0.55f, 0.42f, 0.3f, 0.2f};
    static final float[] BOSS_PITCH = {0.99f, 0.98f, 0.97f, 0.955f, 0.94f, 0.925f, 0.91f, 0.895f};
    static final double BOSS_REACH = 9;
    static final double CRIER_REACH = 3;
    private static final long ROAR_QUIET = 3_000_000_000L;
    private static long roaredAt = Long.MIN_VALUE / 2;
    private static boolean warned;

    private MaxCryEcho() {
    }

    public static void bossRoar(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity mon)) return;
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("cobblemon",
                "pokemon." + mon.getPokemon().getSpecies().getResourceIdentifier().getPath() + ".cry");
        roaredAt = System.nanoTime();
        loud(mc, id, SoundSource.NEUTRAL, 1f, BOSS_LAYERS + 1);
        RaidDenPlus.LOGGER.debug("Max raid boss roar: {} ({}x loud, {} echoes)", id.getPath(), BOSS_LAYERS + 1, BOSS_DELAY.length);
    }

    private static void loud(Minecraft mc, ResourceLocation id, SoundSource source, float pitch, int layers) {
        for (int i = 0; i < layers; i++) {
            mc.getSoundManager()
                    .play(new SimpleSoundInstance(id, source, 1f, pitch, RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0,
                            0, 0, true));
        }
        for (int i = 0; i < BOSS_DELAY.length; i++) {
            mc.getSoundManager()
                    .playDelayed(new SimpleSoundInstance(id, source, BOSS_GAIN[i], pitch * BOSS_PITCH[i], RandomSource.create(), false, 0,
                            SoundInstance.Attenuation.NONE, i % 2 == 0 ? -1.5 : 1.5, 0, -1.0, true), BOSS_DELAY[i]);
        }
    }

    private static @Nullable PokemonEntity nearest(Minecraft mc, Vec3 at, double reach) {
        PokemonEntity best = null;
        double bestD = reach * reach;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof PokemonEntity mon) || !mon.isAlive()) continue;
            Vec3 c = mon.getBoundingBox().getCenter();
            double dx = Math.max(0, Math.abs(at.x - c.x) - mon.getBbWidth() / 2);
            double dy = Math.max(0, Math.abs(at.y - c.y) - mon.getBbHeight() / 2);
            double dz = Math.max(0, Math.abs(at.z - c.z) - mon.getBbWidth() / 2);
            double d = dx * dx + dy * dy + dz * dz;
            if (d <= bestD) {
                bestD = d;
                best = mon;
            }
        }
        return best;
    }

    public static void started(SoundInstance sound) {
        try {
            echo(sound);
        } catch (RuntimeException e) {
            if (!warned) RaidDenPlus.LOGGER.warn("Couldn't echo a cry in a Max den", e);
            warned = true;
        }
    }

    private static void echo(SoundInstance sound) {
        if (sound.isRelative()) return;
        ResourceLocation id = sound.getLocation();
        if (!"cobblemon".equals(id.getNamespace()) || !id.getPath().startsWith("pokemon.") || !id.getPath().endsWith(".cry")) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.isSameThread() || !SvRaidDensClient.max()) return;
        float volume = sound.getVolume();
        Vec3 spot = SvRaidDensClient.bossSpot();
        Vec3 at = new Vec3(sound.getX(), sound.getY(), sound.getZ());
        PokemonEntity crier = nearest(mc, at, CRIER_REACH);
        boolean boss;
        if (crier != null) {
            boss = spot != null && crier == nearest(mc, spot, BOSS_REACH);
        } else {
            boss = sound.getAttenuation() == SoundInstance.Attenuation.NONE
                    || spot != null && Math.hypot(sound.getX() - spot.x, sound.getZ() - spot.z) < BOSS_REACH;
        }
        if (boss) {
            if (System.nanoTime() - roaredAt < ROAR_QUIET) return;
            loud(mc, id, sound.getSource(), sound.getPitch(), BOSS_LAYERS);
            RaidDenPlus.LOGGER.debug("Max raid boss cry echo: {} ({}x loud, {} echoes)", id.getPath(), BOSS_LAYERS + 1, BOSS_DELAY.length);
            return;
        }
        double d = Math.sqrt(mc.player.distanceToSqr(sound.getX(), sound.getY(), sound.getZ()));
        float heard = (float) Math.max(FLOOR, 1 - d / Math.max(1, volume * 16)) * Math.min(1f, volume);
        for (int i = 0; i < DELAY.length; i++) {
            mc.getSoundManager()
                    .playDelayed(
                            new SimpleSoundInstance(id, sound.getSource(), GAIN[i] * heard, sound.getPitch() * PITCH[i],
                                    RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, SIDE[i] * 1.5, 0, -1.0, true),
                            DELAY[i]);
        }
        RaidDenPlus.LOGGER.debug("Cry echo for {} at {} blocks, volume {}", id.getPath(), String.format(Locale.ROOT, "%.1f", d),
                String.format(Locale.ROOT, "%.2f", heard));
    }
}
