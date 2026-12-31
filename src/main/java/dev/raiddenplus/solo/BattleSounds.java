package dev.raiddenplus.solo;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.dimensions.ModDimensions;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.util.IRaidAccessor;
import dev.raiddenplus.compat.RaidTurns;
import dev.raiddenplus.compat.SvRaidAccess;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class BattleSounds {
    private static final double RAID_RANGE = 40;

    private BattleSounds() {}

    public static boolean playFromEntity(Entity entity, SoundEvent sound, float volume, float pitch) {
        return playToRaid(entity, sound, entity.getSoundSource(), volume, pitch, entity.isSilent());
    }

    public static boolean playAt(Entity entity, SoundEvent sound, SoundSource source, float volume, float pitch) {
        return playToRaid(entity, sound, source, volume, pitch, false);
    }

    private static boolean playToRaid(Entity entity, SoundEvent sound, SoundSource source, float volume, float pitch, boolean silent) {
        if (!(entity instanceof PokemonEntity pokemon) || !(entity.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.RAID_DIMENSION) || MegaRaids.isInArena(pokemon)) {
            return false;
        }

        RaidInstance raid = findRaid(pokemon, level);
        if (raid == null) return false;
        if (silent) return true;
        Set<UUID> audience = new HashSet<>();
        for (ServerPlayer player : SvRaidAccess.getPlayers(raid)) audience.add(player.getUUID());
        for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) {
            audience.addAll(battle.getSpectators());
            for (UUID playerId : battle.getPlayerUUIDs()) audience.add(playerId);
        }

        double range = sound.getRange(volume);
        ClientboundSoundPacket packet = new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source,
                entity.getX(), entity.getY(), entity.getZ(), volume, pitch, level.getRandom().nextLong());
        for (ServerPlayer player : level.players()) {
            boolean canHear = audience.contains(player.getUUID()) || !(player.distanceToSqr(entity) > range * range);
            if (canHear && SoloEntities.isSentTo(entity, player)) player.connection.send(packet);
        }
        return true;
    }

    private static @Nullable RaidInstance findRaid(PokemonEntity pokemon, ServerLevel level) {
        PokemonBattle battle = null;
        if (pokemon.getBattleId() != null) battle = BattleRegistry.getBattle(pokemon.getBattleId());
        RaidInstance raid = battle == null ? null : RaidTurns.getRaid(battle);
        if (raid != null) return raid;
        raid = SvRaidAccess.getRaid(((IRaidAccessor) pokemon).crd_getRaidId());
        if (raid != null) return raid;
        RaidInstance nearest = null;
        double nearestDistance = RAID_RANGE * RAID_RANGE;
        for (RaidInstance otherRaid : SvRaidAccess.getRaids()) {
            PokemonEntity boss = SvRaidAccess.getBoss(otherRaid);
            if (boss == null || boss.level() != level || SvRaidAccess.isFinished(otherRaid)) continue;
            double distance = boss.distanceToSqr(pokemon);
            if (distance <= nearestDistance) {
                nearest = otherRaid;
                nearestDistance = distance;
            }
        }
        return nearest;
    }
}
