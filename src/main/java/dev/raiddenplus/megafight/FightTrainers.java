package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.github.yajatkaul.mega_showdown.gimmick.PrimalGimmick;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.BattleMega;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.megafight.MoveAction.Phase;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;
import java.util.stream.DoubleStream;

import static dev.raiddenplus.megafight.MoveShape.*;

final class FightTrainers {
    static final double HIGH_ABOVE = 6;
    private static final int KNOCK_OUT_DAMAGE = 999;
    static final int STREAM_RGB = 0x9CF04A;
    private static final DustParticleOptions MEGA_GLOW = new DustParticleOptions(new Vector3f(0.78f, 0.95f, 0.35f), 0.6f);

    static final ResourceLocation CHILL_MODIFIER = RaidDenPlus.id("megafight_chilled");

    private final MegaFight fight;

    FightTrainers(MegaFight fight) { this.fight = fight; }

    void holdControl(Combatant combatant) {
        PokemonEntity entity = combatant.entity;
        if (!entity.isNoAi()) {
            entity.setNoAi(true);
            entity.getNavigation().stop();
            entity.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            entity.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
            entity.setZza(0);
            entity.setXxa(0);
        }
        if (entity.getBbWidth() > 1 && !entity.getTags().contains(MegaFight.FIT_PATH_TAG)) entity.addTag(MegaFight.FIT_PATH_TAG);
    }

    void tickTrainer(Fighter fighter, ServerPlayer player) {
        if (fighter.chilledUntil > 0 && (fighter.outOfFight || fight.tick >= fighter.chilledUntil)) thawTrainer(fighter, player);
        if (fighter.outOfFight) {
            fighter.ailments.clear(player);
            return;
        }

        double ailmentDamage = fighter.ailments.tick(player, fight.tick);
        if (ailmentDamage > 0 && !MegaFight.devNoTrainerDamage && fight.tick >= fighter.reviveSafeUntil) {
            fighter.trainerHp = Math.max(0, fighter.trainerHp - ailmentDamage);
            if (fighter.trainerHp <= 0) {
                fight.partners.knockOutTrainer(fighter, player);
                return;
            }
        }

        if (isNearBoss(player, fight.boss.entity)) fighter.lastNearBossAt = fight.tick;
        if (!fighter.ailments.blocksHealing(fight.tick) && fight.tick - fighter.lastHurtAt > 200
                && fighter.trainerHp < fighter.maxTrainerHp) {
            fighter.trainerHp = Math.min(fighter.maxTrainerHp, fighter.trainerHp + 0.21);
        }
        if (fighter.megaEnergy > 0 && fighter.megaEvolvedId == null && fight.tick % 3 == 0) {
            fight.packets.sendParticles(MEGA_GLOW, player.getX(), player.getY() + player.getBbHeight() * 0.5, player.getZ(),
                    fighter.megaEnergy >= 100 ? 2 : 1, 0.3, player.getBbHeight() * 0.3, 0.3);
        }
    }

    void tickFighter(Fighter fighter, ServerPlayer player) {
        if (fighter.sending && fight.tick > fighter.partnerReadyAt) fighter.sending = false;
        if (fighter.queuedSlot >= 0 && (fighter.fainting != null || fighter.partner == null && !fighter.sending
                || fighter.ailments.blocksOrders(fight.tick))) {
            fighter.queuedSlot = -1;
        }

        if (fighter.megaDoneAt >= 0 && fighter.activePartner() != null && fight.tick == fighter.megaSoundAt) {
            fight.packets.playPlayerSound(fighter.activePartner().centre(), MegaFightSounds.MEGA_START);
        }
        if (fighter.megaDoneAt >= 0 && fight.tick >= fighter.megaDoneAt) {
            fighter.megaDoneAt = -1;
            if (fighter.activePartner() instanceof Combatant megaPokemon) {
                fight.packets.playPlayerSound(megaPokemon.centre(), MegaFightSounds.MEGA_DONE);
                fighter.cryAt = fight.tick + 3;
            }
        }

        if (fighter.cryAt >= 0 && fight.tick >= fighter.cryAt
                && (fighter.activePartner() == null || BattleMega.isMega(fighter.activePartner().entity)
                || fight.tick >= fighter.cryAt + 60)) {
            fighter.cryAt = -1;
            if (fighter.activePartner() instanceof Combatant megaPokemon) {
                megaPokemon.entity.cry();
                fight.traits.triggerEntrance(megaPokemon);
            }
        }

        if (fighter.fainting != null) {
            if (fight.tick >= fighter.faintEndsAt) fight.partners.finishFainting(fighter, player);
            return;
        }
        Combatant combatant = fighter.partner;
        if (combatant == null) return;
        if (combatant.entity.isRemoved()) {
            fight.partners.revertMega(fighter, combatant.pokemon);
            fighter.partner = null;
            return;
        }

        holdControl(combatant);
        double statusDamage = combatant.tickStatus(fight.tick);
        if (statusDamage > 0 && !fight.specialMoves.hasSafeguard(combatant) && !fight.traits.blocksEffect(combatant, "indirect", null)
                && (combatant.status != ZaDamage.POISON || !fight.traits.blocksEffect(combatant, "poison loss", null))) {
            fight.damage.dealDamage(combatant, statusDamage, null);
            if (fighter.fainting != null) return;
        }

        if (combatant.isMegaEvolved()) {
            fighter.megaEnergy -= 100.0 / 1200;
            if (fighter.megaEnergy <= 0) {
                fighter.megaEnergy = 0;
                boolean isPrimal = PrimalGimmick.isPrimal(combatant.pokemon);
                fight.partners.revertMega(fighter, combatant.pokemon);
                fight.log(combatant, isPrimal ? "primal_end" : "mega_end");
                fight.packets.playPlayerSound(combatant.centre(), MegaFightSounds.MEGA_REVERT);
            }
        }

        if (fight.tick % 10 == 0) fighter.canMega = fight.partners.canMegaEvolve(fighter, combatant);
        if (combatant.isFrozen(fight.tick)) return;
        if (combatant.isAsleepOrFrozen()) {
            if (combatant.action != null && combatant.action.phase != Phase.ATTACK) fight.moves.cancelMove(combatant, true);
            if (fighter.queuedSlot >= 0) fight.orders.deny(fighter, fighter.queuedSlot, MegaFightNet.DENIED_STOPPED);
            combatant.stand(null, 1, fight.tick);
            if (combatant.action == null) return;
        }

        if (combatant.action != null) fight.moves.tickAction(combatant);
        else if (fighter.megaDoneAt >= 0) combatant.stand(null, 1, fight.tick);
        else if (!fight.orders.tryQueuedMove(fighter, combatant)) fight.partnerSpots.follow(fighter, player, combatant);
    }

    private double getTrainerDamage(Shot shot) {
        MoveAction action = shot.action;
        int moveDamage = action.move.playerDamage;
        double fromDef = shot.bossDef == null ? 0 : shot.bossDef.trainerDamage();
        double fromAttack = shot.startsAt > 0 ? shot.attack.playerDamage() : 0;
        double fromBeam = shot.isLine ? getMainBeamAttack(action.move).playerDamage() : 0;
        double fromMove = 0;
        if (shot.bossDef == null || moveDamage < KNOCK_OUT_DAMAGE) fromMove = moveDamage;
        double damage = DoubleStream.of(shot.trainerDamage, fromDef, fromAttack, fromBeam, fromMove).filter(amount -> amount > 0)
                .findFirst().orElseGet(() -> ZaDamage.computeTrainerDamage(action.move.power, fight.bossBaseStatTotal));
        if (action.isAgainstTrainer()) return Mth.clamp(damage, 12, 30);
        if (action.user == fight.boss) return damage;
        return damage * BossHelpers.HELPER_DAMAGE_SHARE;
    }

    void hitTrainer(Shot shot, Fighter fighter, ServerPlayer player) {
        MoveAction action = shot.action;
        if (action.move.isStatus() && shot.trainerDamage <= 0) return;

        double damage = MegaFight.devNoTrainerDamage ? 0 : getTrainerDamage(shot) * action.damageMultiplier;
        fighter.trainerHp = Math.max(0, fighter.trainerHp - damage);
        fighter.lastHurtAt = fight.tick;
        Vec3 pos = player.position().add(0, player.getBbHeight() * 0.6, 0);
        MegaFightNet.Hit hitPacket = new MegaFightNet.Hit(player.getId(), action.user.entity.getId(), (float) pos.x, (float) pos.y,
                (float) pos.z, 0, false, 0, (float) damage, (float) (damage / Fighter.TRAINER_MAX));
        for (ServerPlayer viewer : fight.getPlayers()) {
            Packets.send(viewer, hitPacket);
            if (!shot.isSoft) viewer.connection.send(new ClientboundHurtAnimationPacket(player));
        }

        fight.packets.sendEffect(MegaFightNet.FX_HIT, action, player.getId(), pos, Vec3.ZERO, action.move.power,
                shot.isSoft ? MegaFightNet.HIT_SOFT : 0, MegaFightNet.FX_TRAINER);
        MegaFightSounds.play(fight.level, pos, MegaFightSounds.TRAINER_HIT, SoundSource.PLAYERS, MegaFightSounds.HIT_VOLUME, 1f);
        MegaFightSounds.play(fight.level, pos, MegaFightSounds.getImpactSound(action.move, true), SoundSource.HOSTILE,
                MegaFightSounds.HIT_VOLUME, 1f);
        if (!shot.isSoft) {
            Vec3 source;
            if (shot.isFlying) source = player.position().subtract(shot.velocity);
            else if (shot.rider != null) source = shot.rider.entity.position();
            else if (shot.startsAt > 0) source = shot.pos;
            else source = action.user.entity.position();
            Vec3 pushDirection = new Vec3(player.getX() - source.x, 0, player.getZ() - source.z);
            if (pushDirection.lengthSqr() < 1.0E-4) pushDirection = action.user.forward();
            else pushDirection = pushDirection.normalize();
            Vec3 fromCentre = player.position().subtract(fight.wallCentre).multiply(1, 0, 1);
            double centreDistance = fromCentre.length();
            double outwardShare = centreDistance < 0.1 ? 0 : pushDirection.dot(fromCentre) / centreDistance;
            if (outwardShare > 0 && centreDistance > fight.wallRadius - 4) {
                pushDirection = pushDirection.subtract(fromCentre.scale(outwardShare / centreDistance));
            }
            double pushSpeed = 0.6 * shot.pushScale;
            player.setDeltaMovement(pushDirection.x * pushSpeed, 0.3 * shot.pushScale, pushDirection.z * pushSpeed);
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
        }
        if (fighter.trainerHp <= 0) fight.partners.knockOutTrainer(fighter, player);
    }

    void returnToTrainer(Combatant combatant) {
        ServerPlayer player = combatant.owner == null ? null : fight.getOnlinePlayer(combatant.owner);
        if (player == null) return;
        Vec3 restSpot = PartnerSpots.getRestSpot(player, combatant.halfWidth());
        combatant.stopSlide();
        combatant.entity.teleportTo(restSpot.x, fight.arena.getFloorY(restSpot), restSpot.z);
    }

    @Nullable
    Vec3 getTrainerPos(Fighter fighter) {
        ServerPlayer player = canBeTargeted(fighter) ? fight.getPlayer(fighter) : null;
        if (player == null) return null;
        return player.position();
    }

    @Nullable
    Fighter pickAnyFighter() {
        List<Fighter> candidates = fight.fighters.values().stream()
                .filter(fighter -> getTrainerPos(fighter) != null || fighter.activePartner() != null).toList();
        if (candidates.isEmpty()) return null;
        return candidates.get(fight.random.nextInt(candidates.size()));
    }

    void capTrainerHp(Fighter fighter, double share) {
        fighter.maxTrainerHp = Fighter.TRAINER_MAX * share;
        fighter.trainerHp = Math.min(fighter.trainerHp, fighter.maxTrainerHp);
    }

    void chillTrainer(Fighter fighter, double speedMultiplier, int ticks, int extraDodgeWait) {
        fighter.chilledUntil = fight.tick + ticks;
        fighter.chilledDodgeDelay = extraDodgeWait;
        ServerPlayer player = fight.getPlayer(fighter);
        AttributeInstance speed = player == null ? null : player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(CHILL_MODIFIER, speedMultiplier - 1,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    void thawTrainer(Fighter fighter, @Nullable ServerPlayer player) {
        fighter.chilledUntil = 0;
        fighter.chilledDodgeDelay = 0;
        AttributeInstance speed = player == null ? null : player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(CHILL_MODIFIER);
    }

    boolean turnPartnerOnTrainer(Fighter fighter) {
        Combatant combatant = fighter.activePartner();
        if (combatant == null || combatant.action != null || combatant.isAsleepOrFrozen() || combatant.isFrozen(fight.tick)
                || combatant.isSliding(fight.tick) || fighter.megaDoneAt >= 0 || fight.tick < fighter.partnerReadyAt
                || !canBeTargeted(fighter) || fight.getPlayer(fighter) == null) {
            return false;
        }

        List<ZaMoves.Move> usableMoves = new ArrayList<>();
        for (Move move : combatant.pokemon.getMoveSet()) {
            if (fight.orders.getUsableMove(combatant.pokemon, move) instanceof ZaMoves.Move zaMove && !zaMove.isStatus()) {
                usableMoves.add(zaMove);
            }
        }

        if (usableMoves.isEmpty()) return false;
        fight.moves.startMove(combatant, usableMoves.get(fight.random.nextInt(usableMoves.size())), -1, null, fighter);
        fighter.holdingPosition = fighter.following = false;
        return true;
    }

    void stopAttackingTrainer(Fighter fighter) {
        Combatant combatant = fighter.partner;
        if (combatant != null && combatant.action != null && combatant.action.isAgainstTrainer()
                && combatant.action.phase != Phase.ATTACK) {
            fight.moves.cancelMove(combatant, true);
        }
    }

    boolean isPartner(Entity pokemon) {
        return fight.fighters.values().stream().anyMatch(fighter -> fighter.partner != null && fighter.partner.entity == pokemon);
    }

    void hurtTrainer(Fighter fighter, MoveAction action, double damage, Vec3 source, boolean isSoft, double pushStrength) {
        ServerPlayer player = canBeTargeted(fighter) ? fight.getPlayer(fighter) : null;
        if (player == null || fighter.isInvulnerable(fight.tick)) return;
        Shot shot = new Shot(action, DEFAULT_ATTACK, getFirstBullet(DEFAULT_ATTACK), source, Vec3.ZERO, fight.tick, 1);
        shot.startsAt = fight.tick;
        shot.trainerDamage = damage;
        shot.isSoft = isSoft;
        shot.pushScale = pushStrength;
        hitTrainer(shot, fighter, player);
    }

    void collectOrbs(Fighter fighter, ServerPlayer player) {
        if (fighter.outOfFight || fight.orbs.orbs.isEmpty()) return;
        if (!wantsOrbs(fighter) && fight.fighters.values().stream()
                .anyMatch(other -> other != fighter && !other.outOfFight && wantsOrbs(other))) {
            return;
        }
        List<Vec3> takenOrbs = fight.orbs.collect(player.position());
        if (takenOrbs.isEmpty()) return;
        for (Vec3 orbPos : takenOrbs) fight.packets.sendCue(MegaFightNet.CUE_STREAM, player.getId(), orbPos, STREAM_RGB, 8);
        MegaFightSounds.playTo(player, MegaFightSounds.ORB_PICKUP, 0.8f, 1.1f + fight.random.nextFloat() * 0.3f);
        if (fighter.megaEvolvedId == null) addMegaEnergy(fighter, takenOrbs.size() * 12.5);
    }

    private static boolean wantsOrbs(Fighter fighter) {
        return fighter.megaEvolvedId == null && fighter.megaEnergy < 100;
    }

    void addMegaEnergy(Fighter fighter, double amount) {
        boolean wasFull = fighter.megaEnergy >= 100;
        fighter.megaEnergy = Math.min(100, fighter.megaEnergy + amount);
        if (!wasFull && fighter.megaEnergy >= 100 && fight.getPlayer(fighter) instanceof ServerPlayer player) {
            MegaFightSounds.playTo(player, MegaFightSounds.MEGA_FULL, 1f, 1f);
        }
    }

    int findMoveSlot(ServerPlayer player, String move) {
        Fighter fighter = fight.fighters.get(player.getUUID());
        Combatant combatant = fighter == null ? null : fighter.activePartner();
        for (int i = 0; i < 4 && combatant != null; i++) {
            if (combatant.pokemon.getMoveSet().get(i) instanceof Move knownMove && knownMove.getName().equals(move)) return i;
        }
        return -1;
    }

    static boolean isNearBoss(Entity trainer, Entity boss) {
        if (boss.getY() - trainer.getY() > HIGH_ABOVE) return true;
        return Math.hypot(trainer.getX() - boss.getX(), trainer.getZ() - boss.getZ()) - boss.getBbWidth() / 2 <= 16;
    }

    void removeFighter(Fighter fighter, @Nullable ServerPlayer player) {
        if (fight.entrance != null) fight.entrance.removePlayer(fighter.id, player);
        thawTrainer(fighter, player);
        fighter.ailments.clear(player);
        restorePlayer(fighter, player);
        fight.fighters.remove(fighter.id);
        fighter.leftFight = fighter.outOfFight = true;
        if (player == null) return;
        MegaRaids.onPlayerLeft(player);
        player.displayClientMessage(Component.translatable("raid_den_plus.megafight.left"), false);
    }

    void restorePlayer(Fighter fighter, @Nullable ServerPlayer player) {
        Combatant combatant = fighter.partner == null ? fighter.fainting : fighter.partner;
        if (combatant != null) {
            boolean wasMegaEvolving = fight.partners.revertMega(fighter, combatant.pokemon);
            if (!combatant.entity.isRemoved()) {
                boolean isVisible = !MegaRaids.isBeaten(fight);
                if (isVisible && player != null && combatant.isAlive() && fighter.fainting != combatant && !wasMegaEvolving) {
                    combatant.entity.recallWithAnimation();
                } else {
                    combatant.pokemon.recall();
                }
            }
        }

        fighter.partner = null;
        fighter.fainting = null;
        MegaFights.BY_PLAYER.remove(fighter.id, fight);
        if (player == null) return;
        for (Pokemon pokemon : Partners.getParty(player)) if (pokemon != null) fight.partners.revertMega(fighter, pokemon);
        BattleHeal.tryRestore(player);
        MegaFights.removeBorrowed(player);
        Packets.send(player, MegaFightNet.State.NONE);
    }

    static boolean canBeTargeted(Fighter fighter) { return !fighter.outOfFight && fighter.loadedIn; }
}
