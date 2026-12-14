package dev.raiddenplus.solo;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.dimensions.ModDimensions;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A raid's battle sounds always heard by its players, the client half (the server half, which sends them, is BattleSounds). While this
 * client is in a raid battle in Raid Dens' raid dimension (or between its battles while its Pokémon gets back up), a positional sound
 * in the raid's zone (every Pokémon within AREA of the player, ROUND blocks out) from a creature, player or voice source counts as the
 * raid's: Cobblemon's particle-event sounds (most move sounds, played on the client at the particle), the entity_sound keyframes' and
 * hit sounds the server sends, cries and animation sounds, Mega Showdown's. For those (solo.mixin.BattleSoundEngineMixin,
 * BattleSoundLevelMixin):
 * <ul>
 * <li>Distance: vanilla fades a sound to nothing 16 blocks from the camera, so with the raid camera or a big den's far spot the moves
 *     would be silent. Its reach grows so it's heard from the camera as loud as from CLOSE blocks away (reach times distance / CLOSE once
 *     past CLOSE), still from its side.</li>
 * <li>No speed-of-sound wait: vanilla holds back a particle sound more than 10 blocks off by a tick per 2 blocks.</li>
 * <li>Sliders: only Master's applies (through the listener's gain), not the source's own (Friendly Creatures for nearly all of them),
 *     so turning wild Pokémon down doesn't mute the raid.</li>
 * <li>Channels: when every sound channel is taken, one other sound (ambient first, then weather, blocks and the rest; never music, a
 *     record or another raid sound) is stopped for it.</li>
 * </ul>
 * Every sound out of a raid is as vanilla plays it.
 */
public final class BattleSoundsClient {
    private static final double AREA = 40;
    private static final double ROUND = 8;
    private static final double CLOSE = 4;
    private static final Set<SoundInstance> OURS = Collections.newSetFromMap(new WeakHashMap<>());
    private static long zoneAt = Long.MIN_VALUE;
    private static @Nullable AABB zone;

    private BattleSoundsClient() {
    }

    public static boolean near(double x, double y, double z, SoundSource source) {
        if (source != SoundSource.NEUTRAL && source != SoundSource.HOSTILE && source != SoundSource.PLAYERS && source != SoundSource.VOICE) return false;
        AABB box = zone();
        return box != null && box.contains(x, y, z);
    }

    private static @Nullable AABB zone() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !level.dimension().equals(ModDimensions.RAID_DIMENSION)) return null;
        if (CobblemonClient.INSTANCE.getBattle() == null && !SvRaidHudClient.betweenBattles()) return null;
        long now = level.getGameTime();
        if (now == zoneAt) return zone;
        AABB box = null;
        for (PokemonEntity each : level.getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(AREA))) {
            box = box == null ? each.getBoundingBox() : box.minmax(each.getBoundingBox());
        }
        zoneAt = now;
        zone = box == null ? null : box.inflate(ROUND);
        return zone;
    }

    public static void started(SoundInstance sound) {
        if (sound.getAttenuation() != SoundInstance.Attenuation.LINEAR || sound.isRelative()) return;
        if (near(sound.getX(), sound.getY(), sound.getZ(), sound.getSource())) OURS.add(sound);
    }

    public static boolean ours(SoundInstance sound) {
        return !OURS.isEmpty() && OURS.contains(sound);
    }

    /** The sound's reach in blocks, grown so it's heard from the camera as from CLOSE blocks away. */
    public static int reach(SoundInstance sound, int reach) {
        Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double far = ear.distanceTo(new Vec3(sound.getX(), sound.getY(), sound.getZ()));
        return far <= CLOSE ? reach : (int) Math.ceil(reach * far / CLOSE);
    }

    /** The sound's own volume alone; Master is the listener's gain. */
    public static float volume(float volume) {
        return Mth.clamp(volume, 0f, 1f);
    }

    /** The playing sound to stop so a raid sound gets a channel, or null if there's none to spare. */
    public static @Nullable SoundInstance spare(Collection<SoundInstance> playing) {
        SoundInstance best = null;
        int bestRank = Integer.MAX_VALUE;
        for (SoundInstance each : playing) {
            if (ours(each)) continue;
            Sound sound = each.getSound();
            if (sound == null || sound.shouldStream()) continue;
            int rank = switch (each.getSource()) {
                case AMBIENT -> 0;
                case WEATHER -> 1;
                case BLOCKS -> 2;
                case HOSTILE, NEUTRAL -> 3;
                case PLAYERS -> 4;
                default -> Integer.MAX_VALUE;
            };
            if (rank < bestRank) {
                best = each;
                bestRank = rank;
            }
        }
        return best;
    }
}
