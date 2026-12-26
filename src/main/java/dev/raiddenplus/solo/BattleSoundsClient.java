package dev.raiddenplus.solo;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.dimensions.ModDimensions;
import dev.raiddenplus.compat.StandardDens;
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

/** Makes sure a raid's players always hear its battle sounds. */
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
        if (source != SoundSource.NEUTRAL && source != SoundSource.HOSTILE && source != SoundSource.PLAYERS && source != SoundSource.VOICE)
            return false;
        AABB box = zone();
        return box != null && box.contains(x, y, z);
    }

    private static @Nullable AABB zone() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !level.dimension().equals(ModDimensions.RAID_DIMENSION) || StandardDens.at(player))
            return null;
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

    public static int reach(SoundInstance sound, int reach) {
        Vec3 ear = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double far = ear.distanceTo(new Vec3(sound.getX(), sound.getY(), sound.getZ()));
        return far <= CLOSE ? reach : (int) Math.ceil(reach * far / CLOSE);
    }

    public static float volume(float volume) {
        return Mth.clamp(volume, 0f, 1f);
    }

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
