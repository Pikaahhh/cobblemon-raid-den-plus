package dev.raiddenplus.solo;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.dimensions.ModDimensions;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidHudClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// The camera can be far away in raids but the Pokemon's sounds should still be loud and clear
public final class BattleSoundsClient {
    private static final double POKEMON_RANGE = 40;
    private static final double ZONE_MARGIN = 8;
    private static final double FULL_VOLUME_DISTANCE = 4;
    private static final Set<SoundInstance> BATTLE_SOUNDS = Collections.newSetFromMap(new WeakHashMap<>());
    private static long zoneUpdatedAt = Long.MIN_VALUE;
    private static @Nullable AABB battleZone;

    private BattleSoundsClient() {}

    public static boolean isInBattleZone(double x, double y, double z, SoundSource source) {
        return switch (source) {
            case NEUTRAL, HOSTILE, PLAYERS, VOICE -> getBattleZone() instanceof AABB box && box.contains(x, y, z);
            case null, default -> false;
        };
    }

    private static @Nullable AABB getBattleZone() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !level.dimension().equals(ModDimensions.RAID_DIMENSION)
                || StandardDens.isInStandardDen(player) || CobblemonClient.INSTANCE.getBattle() == null
                && !SvRaidHudClient.isBetweenBattles()) {
            return null;
        }
        long now = level.getGameTime();
        if (now == zoneUpdatedAt) return battleZone;
        zoneUpdatedAt = now;
        battleZone = level.getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(POKEMON_RANGE)).stream()
                .map(PokemonEntity::getBoundingBox).reduce(AABB::minmax).map(box -> box.inflate(ZONE_MARGIN)).orElse(null);
        return battleZone;
    }

    public static void onSoundStarted(SoundInstance sound) {
        if (sound.getAttenuation() != SoundInstance.Attenuation.LINEAR || sound.isRelative()) return;
        if (isInBattleZone(sound.getX(), sound.getY(), sound.getZ(), sound.getSource())) BATTLE_SOUNDS.add(sound);
    }

    public static boolean isBattleSound(SoundInstance sound) {
        return !BATTLE_SOUNDS.isEmpty() && BATTLE_SOUNDS.contains(sound);
    }

    // As loud at the camera as it would be up close
    public static int extendRange(SoundInstance sound, int range) {
        Vec3 cameraPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = cameraPos.distanceTo(new Vec3(sound.getX(), sound.getY(), sound.getZ()));
        if (distance <= FULL_VOLUME_DISTANCE) return range;
        return (int) Math.ceil(range * distance / FULL_VOLUME_DISTANCE);
    }

    public static float clampVolume(float volume) { return Mth.clamp(volume, 0f, 1f); }

    public static @Nullable SoundInstance findLeastImportant(Collection<SoundInstance> playing) {
        return playing.stream().filter(sound -> !isBattleSound(sound) && sound.getSound() != null && !sound.getSound().shouldStream())
                .filter(sound -> getImportance(sound) < Integer.MAX_VALUE).min(Comparator.comparingInt(BattleSoundsClient::getImportance))
                .orElse(null);
    }

    private static int getImportance(SoundInstance sound) {
        return switch (sound.getSource()) {
            case AMBIENT -> 0;
            case WEATHER -> 1;
            case BLOCKS -> 2;
            case HOSTILE, NEUTRAL -> 3;
            case PLAYERS -> 4;
            default -> Integer.MAX_VALUE;
        };
    }
}
