package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.Packets;
import dev.raiddenplus.compat.LevelCap;
import dev.raiddenplus.megafight.MoveAction.Placement;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class FightPackets {
    private final MegaFight fight;

    FightPackets(MegaFight fight) { this.fight = fight; }

    void sendStates() {
        for (Fighter fighter : fight.fighters.values()) {
            if (fight.getPlayer(fighter) instanceof ServerPlayer player) sendState(player, fighter);
        }
    }

    void showLastingEffect(MoveAction action, int id, Vec3 pos, Vec3 direction, double radius, int ticks) {
        sendEffect(MegaFightNet.FX_LAST, action.move, action.user.entity.getId(), id, pos, direction, radius, ticks, 0);
    }

    void showCue(int cue, Combatant combatant, int rgb, int ticks) {
        sendCue(cue, combatant.entity.getId(), combatant.centre(), rgb, ticks);
    }

    void sendParticles(ParticleOptions particle, double x, double y, double z, int count, double dx, double dy, double dz) {
        for (ServerPlayer player : fight.getPlayers()) fight.level.sendParticles(player, particle, true, x, y, z, count, dx, dy, dz, 0);
    }

    void sendEffect(int kind, MoveAction action, int target, Vec3 pos, Vec3 velocity, double radius, int ticks, int flags) {
        if (action.battleMove != null && kind != MegaFightNet.FX_HIT && kind != MegaFightNet.FX_DASH) return;
        if (action.usesFullZaEffect) flags |= MegaFightNet.FX_FULL;
        if (action.isBigMove) flags |= MegaFightNet.FX_BIG;
        if (action.ownAnimationTicks > 0 && !action.isBigMove) flags |= MegaFightNet.FX_ALONE;
        if (action.usesSecondLook) flags |= MegaFightNet.FX_SECOND;
        sendEffect(kind, action.move, action.user.entity.getId(), target, pos, velocity, radius, ticks, flags);
    }

    void sendEffect(int kind, MoveAction action, int phase, Vec3 pos, Vec3 direction, double radius, int ticks, int flags, double grow) {
        sendEffect(kind, action.move, action.user.entity.getId(), phase, pos, direction, radius, ticks, flags, grow);
    }

    void sendEffect(int kind, @Nullable ZaMoves.Move move, int user, int target, Vec3 pos, Vec3 velocity, double radius, int ticks,
            int flags) {
        sendEffect(kind, move, user, target, pos, velocity, radius, ticks, flags, 0);
    }

    void sendEffect(int kind, @Nullable ZaMoves.Move move, int user, int target, Vec3 pos, Vec3 velocity, double radius, int ticks,
            int flags, double grow) {
        int num = 0;
        int moveType = 0;
        if (move != null) {
            num = move.number;
            moveType = Mth.clamp(move.type, 0, 17);
        }
        sendToAll(new MegaFightNet.Fx(kind, num, moveType, user, target, (float) pos.x, (float) pos.y, (float) pos.z, (float) velocity.x,
                (float) velocity.y, (float) velocity.z, (float) radius, ticks, flags, (float) grow));
    }

    int getEffectTargetId(MoveAction action) {
        if (action.target != null) return action.target.entity.getId();
        ServerPlayer player = fight.getPlayer(action.trainer);
        if (player == null) return -1;
        return player.getId();
    }

    static int getAreaFlag(MoveAction action, double radius) {
        boolean isArea = action.placement == Placement.AROUND_USER || action.move.origin == ZaMoves.ORIGIN_USER_FLOOR
                || action.move.origin == ZaMoves.ORIGIN_TARGET_FLOOR || radius >= MegaFight.AREA_RADIUS;
        return isArea ? MegaFightNet.FX_AREA : 0;
    }

    void sendCue(int kind, int entityId, Vec3 pos, int data, int ticks) {
        sendToAll(new MegaFightNet.Cue(kind, entityId, (float) pos.x, (float) pos.y, (float) pos.z, data, ticks));
    }

    void sendBodyAnimation(Combatant combatant, int kind) {
        sendCue(MegaFightNet.CUE_ANIM, combatant.entity.getId(), combatant.entity.position(), kind, 0);
    }

    void sendPose(Combatant combatant, String name, int fallbackAnimation) {
        sendPose(combatant, name, fallbackAnimation, 0);
    }

    void sendPose(Combatant combatant, String name, int fallbackAnimation, int ticks) {
        sendToAll(new MegaFightNet.Pose(combatant.entity.getId(), name, fallbackAnimation, ticks));
    }

    void sendActAnimation(Combatant combatant, int look, int loopTicks, int ticks) {
        sendCue(MegaFightNet.CUE_ANIM, combatant.entity.getId(), combatant.entity.position(), MegaActs.packLook(look, loopTicks), ticks);
    }

    static void playAnimation(PokemonEntity entity, Collection<String> names) {
        new PlayPosableAnimationPacket(entity.getId(), new LinkedHashSet<>(names), List.of())
                .sendToPlayersAround(entity.getX(), entity.getY(), entity.getZ(), 128.0, entity.level().dimension(), viewer -> false);
    }

    void playBossSound(Vec3 pos, SoundEvent sound) {
        MegaFightSounds.play(fight.level, pos, sound, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
    }

    void playPlayerSound(Vec3 pos, SoundEvent sound) {
        MegaFightSounds.play(fight.level, pos, sound, SoundSource.PLAYERS, 1f, 1f);
    }

    void playHitSound(Vec3 pos, SoundEvent sound) {
        MegaFightSounds.play(fight.level, pos, sound, SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
    }

    void playMoveSound(Combatant user, SoundEvent sound) {
        if (user.isBoss()) playBossSound(user.centre(), sound);
        else MegaFightSounds.play(fight.level, user.centre(), sound, SoundSource.NEUTRAL, MegaFightSounds.MOVE_VOLUME, 1f);
    }

    void sendToAll(CustomPacketPayload packet) {
        for (ServerPlayer player : fight.getPlayers()) Packets.send(player, packet);
    }

    void tellPlayers(Component message) {
        for (ServerPlayer player : fight.getPlayers()) player.displayClientMessage(message, false);
    }

    void sendState(ServerPlayer player, Fighter fighter) {
        if (!ServerPlayNetworking.canSend(player, MegaFightNet.State.TYPE)) return;

        Combatant combatant = fighter.partner == null ? fighter.fainting : fighter.partner;
        Pokemon recalled = null;
        if (combatant == null && fighter.recalledId != null) recalled = Partners.getPartyMember(player, fighter.recalledId);
        Pokemon pokemon;
        if (combatant != null) pokemon = combatant.pokemon;
        else if (recalled != null) pokemon = recalled;
        else pokemon = fight.orders.getPokemonBeingSent(fighter);

        List<MegaFightNet.Bar> bars = fight.fighters.values().stream().filter(other -> other != fighter && other.activePartner() != null)
                .map(Fighter::activePartner).map(other -> new MegaFightNet.Bar(other.entity.getId(),
                (float) Mth.clamp(other.hp / Math.max(1, other.maxHp), 0, 1))).toList();
        List<MegaFightNet.OrbAt> orbsAt = fight.orbs.orbs.stream()
                .map(orb -> new MegaFightNet.OrbAt(orb.id, (float) orb.pos.x, (float) orb.pos.y, (float) orb.pos.z,
                (int) (fight.tick - orb.spawnedAt))).toList();
        MegaFightNet.Trainer trainer = new MegaFightNet.Trainer((float) fighter.trainerHp, (float) Fighter.TRAINER_MAX,
                (float) fighter.maxTrainerHp);
        MegaFightNet.Wall wall = new MegaFightNet.Wall((float) fight.wallCentre.x, (float) fight.wallCentre.y, (float) fight.wallCentre.z,
                (float) fight.wallRadius);
        int ailments = fighter.ailments.getFlags(fight.tick);
        if (combatant != null && fight.traits.trappedMessage(combatant) != null) ailments |= TrainerStatuses.TRAPPED;

        ServerPlayNetworking.send(player, new MegaFightNet.State(true, fighter.outOfFight, createBossState(),
                createPartnerState(fighter, combatant, pokemon, recalled != null), trainer, createMoveSlots(fighter, pokemon),
                createWaits(fighter, recalled != null), createPartyState(player, fighter, pokemon), bars, orbsAt,
                fight.marks.getMarks(fighter), wall, fight.isPaused, ailments, fight.currentAct != null));
    }

    private MegaFightNet.Boss createBossState() {
        int phases = 2;
        if (fight.formChanges > 0 || fight.hasNextForm) phases = 3 | fight.formChanges << 4;
        int phase = fight.isHeated ? 1 : 0;
        return new MegaFightNet.Boss(fight.boss.entity.getId(), fight.bossTitle, (float) fight.boss.hp, (float) fight.boss.maxHp, phase,
                phases, fight.boss.isStunned(fight.tick));
    }

    private MegaFightNet.Partner createPartnerState(Fighter fighter, @Nullable Combatant combatant, @Nullable Pokemon pokemon,
            boolean isRecalled) {
        float megaEnergy = (float) fighter.megaEnergy;
        if (pokemon == null) {
            return new MegaFightNet.Partner(-1, Component.empty(), "", "", 0, "GENDERLESS", 0, 0, 0, megaEnergy, false, false, false,
                    fighter.queuedSlot, isRecalled);
        }

        int entity = -1;
        int status = 0;
        int hp = pokemon.getCurrentHealth();
        int maxHp = pokemon.getMaxHealth();
        boolean isBusy = false;
        if (combatant != null) {
            entity = combatant.entity.getId();
            status = combatant.status;
            hp = (int) Math.ceil(combatant.hp);
            maxHp = (int) combatant.maxHp;
            isBusy = combatant.action != null || fighter.megaDoneAt >= 0 || fight.tick < fighter.partnerReadyAt;
        }

        return new MegaFightNet.Partner(entity, pokemon.getDisplayName(false), pokemon.getSpecies().getResourceIdentifier().toString(),
                String.join(",", pokemon.getAspects()), pokemon.getLevel(), pokemon.getGender().name(), hp, maxHp, status, megaEnergy,
                fighter.canMega && combatant != null, pokemon.getUuid().equals(fighter.megaEvolvedId), isBusy, fighter.queuedSlot,
                isRecalled);
    }

    private List<MegaFightNet.Slot> createMoveSlots(Fighter fighter, @Nullable Pokemon pokemon) {
        List<MegaFightNet.Slot> slots = new ArrayList<>();
        if (pokemon == null) return slots;
        Combatant partner = fighter.partner != null ? fighter.partner : fighter.recalledPartner;
        for (int i = 0; i < 4; i++) {
            Move move = pokemon.getMoveSet().get(i);
            if (move == null) {
                slots.add(new MegaFightNet.Slot("", -1, false, 0, 0, 0, 0));
                continue;
            }
            ZaMoves.Move zaMove = fight.orders.getUsableMove(pokemon, move);
            if (zaMove != null && partner != null && partner.pokemon == pokemon) zaMove = fight.traits.withTypeChanges(partner, zaMove);
            int type;
            if (zaMove != null) type = zaMove.type;
            else type = ZaDamage.getTypeIndex(move.getTemplate().getElementalType().getName());
            float secondsLeft = Math.max(0, (TrainerInput.getCooldownEnd(fighter, i) - fight.tick) / 20f);
            boolean canUse = zaMove != null && fight.orders.isInRange(fighter, zaMove) && fight.partners.hasTargetFor(fighter, zaMove);
            slots.add(new MegaFightNet.Slot(TrainerInput.getMoveName(pokemon, move), type, canUse, secondsLeft,
                    fighter.cooldownSeconds[i], move.getCurrentPp(), move.getMaxPp()));
        }
        return slots;
    }

    private List<MegaFightNet.Member> createPartyState(ServerPlayer player, Fighter fighter, @Nullable Pokemon pokemon) {
        PlayerPartyStore partyStore = Partners.getParty(player);
        int levelCap = LevelCap.getLevelCap(player);
        List<MegaFightNet.Member> party = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Pokemon member = partyStore.get(i);
            if (member == null) {
                party.add(new MegaFightNet.Member(Component.empty(), 0, 0, true, false, false));
                continue;
            }
            boolean isFainted = member.getCurrentHealth() <= 0 || fighter.faintedIds.contains(member.getUuid());
            boolean isCurrent = pokemon != null && pokemon.getUuid().equals(member.getUuid());
            party.add(new MegaFightNet.Member(member.getDisplayName(false), member.getCurrentHealth(), member.getMaxHealth(), isFainted,
                    isCurrent, !isCurrent && LevelCap.isAboveCap(levelCap, member.getLevel())));
        }
        return party;
    }

    private MegaFightNet.Waits createWaits(Fighter fighter, boolean isRecalled) {
        long recallAt = isRecalled ? fighter.recallReturnAt : fighter.recallReadyAt;
        return new MegaFightNet.Waits(getSecondsUntil(fighter.dodgeReadyAt),
                getSecondsUntil(Math.max(fighter.switchReadyAt, fighter.megaDoneAt)),
                getSecondsUntil(Math.max(recallAt, fighter.megaDoneAt)), getSecondsUntil(fighter.itemReadyAt));
    }

    private float getSecondsUntil(long when) { return Math.max(0, (when - fight.tick) / 20f); }
}
