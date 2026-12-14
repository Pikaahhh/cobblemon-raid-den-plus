package dev.raiddenplus.solo;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.dimensions.ModDimensions;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.util.IRaidAccessor;
import dev.raiddenplus.compat.RaidTurns;
import dev.raiddenplus.compat.SvRaidAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * A raid's battle sounds reach everyone in that raid, the server half; the client half is BattleSoundsClient. A sound a Pokémon in a
 * raid makes itself (Entity.playSound: Cobblemon's entity_sound keyframes, the hit sounds of its move animations, cries; hooked in
 * solo.mixin.SoloEntityMixin) and Mega Showdown's sounds at it (mega.mixin.MegaSoundMixin) would only go to players within the sound's
 * range (16 blocks at volume 1) of the Pokémon, so a raider on the far side of a big den would miss the boss's or another raider's.
 * Here such a sound goes to everyone within that range plus every player and spectator of that raid in the same level however far,
 * and only to players who are sent that Pokémon (SoloEntities.sentTo). Outside Raid Dens' raid dimension, or for a Pokémon that
 * belongs to no raid, nothing changes.
 */
public final class BattleSounds {
    /** How far from a raid's boss a Pokémon with no battle of its own (a helper's) still counts as that raid's. */
    private static final double AREA = 40;

    private BattleSounds() {
    }

    /** Entity.playSound by a raid's Pokémon on the server goes out here instead of vanilla's way; true when it did. */
    public static boolean fromEntity(Entity entity, SoundEvent sound, float volume, float pitch) {
        if (!(entity instanceof PokemonEntity pokemon) || !(entity.level() instanceof ServerLevel level)) return false;
        Set<UUID> audience = audience(pokemon, level);
        if (audience == null) return false;
        if (!entity.isSilent()) send(level, entity, audience, sound, entity.getSoundSource(), volume, pitch);
        return true;
    }

    /** A sound at a raid's Pokémon (Mega Showdown's), sent as fromEntity's; true when it was. */
    public static boolean at(Entity entity, SoundEvent sound, SoundSource source, float volume, float pitch) {
        if (!(entity instanceof PokemonEntity pokemon) || !(entity.level() instanceof ServerLevel level)) return false;
        Set<UUID> audience = audience(pokemon, level);
        if (audience == null) return false;
        send(level, entity, audience, sound, source, volume, pitch);
        return true;
    }

    /** The players and spectators of the raid this Pokémon belongs to, or null when it isn't in one. */
    private static @Nullable Set<UUID> audience(PokemonEntity pokemon, ServerLevel level) {
        if (!level.dimension().equals(ModDimensions.RAID_DIMENSION)) return null;
        RaidInstance raid = raidOf(pokemon, level);
        if (raid == null) return null;
        Set<UUID> audience = new HashSet<>();
        for (ServerPlayer player : SvRaidAccess.players(raid)) audience.add(player.getUUID());
        for (PokemonBattle battle : SvRaidAccess.battles(raid)) {
            audience.addAll(battle.getSpectators());
            for (UUID each : battle.getPlayerUUIDs()) audience.add(each);
        }
        return audience;
    }

    /** By the Pokémon's battle, then its raid boss mark, then the nearest boss within AREA in the same level. */
    private static @Nullable RaidInstance raidOf(PokemonEntity pokemon, ServerLevel level) {
        UUID battleId = pokemon.getBattleId();
        PokemonBattle battle = battleId == null ? null : BattleRegistry.getBattle(battleId);
        if (battle != null) {
            RaidInstance raid = RaidTurns.raidOf(battle);
            if (raid != null) return raid;
        }
        UUID raidId = ((IRaidAccessor) pokemon).crd_getRaidId();
        if (raidId != null) {
            RaidInstance raid = RaidHelper.ACTIVE_RAIDS.get(raidId);
            if (raid != null) return raid;
        }
        RaidInstance nearest = null;
        double best = AREA * AREA;
        for (RaidInstance raid : SvRaidAccess.raids()) {
            PokemonEntity boss = SvRaidAccess.boss(raid);
            if (boss == null || boss.level() != level || SvRaidAccess.finished(raid)) continue;
            double far = boss.distanceToSqr(pokemon);
            if (far <= best) {
                nearest = raid;
                best = far;
            }
        }
        return nearest;
    }

    private static void send(ServerLevel level, Entity from, Set<UUID> audience, SoundEvent sound, SoundSource source, float volume, float pitch) {
        double range = sound.getRange(volume);
        ClientboundSoundPacket packet = new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source, from.getX(), from.getY(), from.getZ(),
                volume, pitch, level.getRandom().nextLong());
        for (ServerPlayer player : level.players()) {
            if (!audience.contains(player.getUUID()) && player.distanceToSqr(from) > range * range) continue;
            if (!SoloEntities.sentTo(from, player)) continue;
            player.connection.send(packet);
        }
    }
}
