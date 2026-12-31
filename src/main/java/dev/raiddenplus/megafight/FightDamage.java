package dev.raiddenplus.megafight;

import dev.raiddenplus.megafight.MoveAction.Phase;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class FightDamage {
    static final int ORB_MIN = 1;
    static final double STATUS_SECONDS = 5;

    private final MegaFight fight;
    private long nextBossFreezeAt;

    private boolean ignoresShield;

    FightDamage(MegaFight fight) { this.fight = fight; }

    void landHit(Shot shot, Combatant victim) {
        MoveAction action = shot.action;
        ZaMoves.Move move = action.move;
        Combatant user = action.user;
        Long lastHitAt = action.lastHit.get(victim);
        if (victim == fight.boss) action.shotsLanded++;
        if (lastHitAt != null && shot.bossDef == null && fight.tick - lastHitAt < Math.round(shot.attack.hitInterval() / 1.5)) return;
        action.lastHit.put(victim, fight.tick);
        if (fight.tick < victim.safeUntil || !user.isBoss() && !fight.specialMoves.isBossLifted() && !action.neverMisses
                && !fight.moves.rollChance(move.hitChance)) {
            return;
        }
        double protectShare = 0;
        if (fight.tick < victim.protectedUntil && fight.traits.makesContact(user, move)) {
            protectShare = fight.traits.getNumber(user, "through", 0);
        }
        if (fight.tick < victim.protectedUntil && protectShare == 0) {
            fight.packets.showCue(MegaFightNet.CUE_BLOCKED, victim, MegaFight.PROTECT_RGB, 6);
            fight.packets.playHitSound(victim.centre(), MegaFightSounds.HIT_BLOCKED);
            if (action.impactShownOn.add(victim)) fight.log(victim, "protected");
            return;
        }

        boolean isFirstHit = action.impactShownOn.add(victim);
        if (isFirstHit && !action.usesFullZaEffect) {
            MoveFx.playImpact(move.id, user.entity, victim.entity, action.impactShownOn.size() == 1);
        }
        if (!move.isStatus() && !applyHitDamage(shot, victim, isFirstHit, protectShare == 0 ? 1 : protectShare)) return;
        if (Trait.moveHasFlag(move, "reflectable") && victim != user && fight.traits.blocksEffect(victim, "status moves", user)) {
            if (isFirstHit) fight.traits.showMessage(victim, "ability.magicbounce", FightMoves.getMoveName(move));
            if (move.extras.isAimed()) return;
            victim = user;
        }

        applyUserStages(action);
        if (move.isStatus() && victim.substituteHp > 0 && user.isBoss()) return;
        if (!victim.isAlive() || shot.isSoft || move.isStatus() && victim == fight.boss && fight.currentAct != null
                && fight.currentAct.isImmovable()) {
            return;
        }
        if (!isFirstHit && ZaMoves.isExtraMove(move.id)) return;
        if (move.extras.isAimed()) {
            if (!fight.specialMoves.applyOnHit(user, victim, move)) return;
            heal(user, user.maxHp * move.extras.heal());
        } else if (move.isStatus() && victim == fight.boss && user.owner != null) fight.specialMoves.affectBoss(user, move);

        if (fight.specialMoves.hasSafeguard(victim)) return;
        double chanceMultiplier = move.isStatus() ? 1 : fight.traits.effectChanceMultiplier(user, victim);
        if (move.statusId >= ZaDamage.PARALYSIS && move.statusId <= ZaDamage.POISON && move.statusChance > 0
                && fight.random.nextInt(100) < move.statusChance * chanceMultiplier) {
            fight.traits.inflictStatus(victim, move.statusId, Math.max(1, move.statusTurns) * STATUS_SECONDS, user);
        }

        for (ZaMoves.StatChange rank : move.statChanges) {
            if (chanceMultiplier == 0 && !move.changesUserStats(rank)
                    || !fight.moves.rollChance((int) (rank.chance() * Math.max(1, chanceMultiplier)))) {
                continue;
            }
            if (move.changesUserStats(rank)) {
                if (!move.isStatus()) fight.traits.changeStage(user, rank.stat(), rank.value(), FightMoves.getEffectSeconds(move), user);
            } else if (rank.value() >= 0 || !fight.specialMoves.hasMist(victim)) {
                fight.traits.changeStage(victim, rank.stat(), rank.value(), FightMoves.getEffectSeconds(move), user);
            }
        }
    }

    private boolean applyHitDamage(Shot shot, Combatant victim, boolean isFirstHit, double multiplier) {
        MoveAction action = shot.action;
        ZaMoves.MoveExtras extras = action.move.extras;
        Combatant user = action.user;
        ZaDamage.Hit hit = calculateHit(action, victim);
        double damage = hit.damage();
        if (!SpecialMoves.isBide(action)) {
            boolean hasScreen = victim == fight.boss
                    && fight.tick < (action.move.isPhysical() ? fight.reflectUntil : fight.lightScreenUntil);
            double screenScale = hasScreen ? 0.5 : 1;
            damage = damage * screenScale * action.damageScale * action.damageMultiplier * fight.specialMoves.getScreenMultiplier(victim,
                    action.move) * (victim.isBoss() && victim.isStunned(fight.tick) ? 1.5 : 1);
        }

        if (victim == fight.boss && user.owner != null) {
            damage *= user.owner.ailments.getDamageShare(fight.tick);
            if (fight.currentAct != null && !ignoresProtection(action)) damage = fight.currentAct.changeDamageTaken(shot, user, damage);
            for (BossAct act : fight.sideActs) if (damage >= 0) damage = act.changeDamageTaken(shot, user, damage);
            if (damage < 0) return false;
        }

        if (fight.specialMoves.hitSubstitute(victim, damage) || fight.traits.blocksMove(victim, user, action.move)) return false;
        damage *= multiplier * action.usedUpBoosts.getOrDefault(victim, 1.0);
        double hpBefore = victim.hp;
        showImpact(shot, victim, hit, isFirstHit, damage);
        ignoresShield = ignoresProtection(action);
        dealDamage(victim, damage, user);
        ignoresShield = false;
        if (fight.isOver) return false;
        if (isFirstHit || !victim.isAlive()) fight.traits.onHit(action, victim, hit, Math.min(damage, hpBefore), isFirstHit);
        if (fight.isOver) return false;
        if (extras.drain() > 0) heal(user, damage * extras.drain() * fight.traits.getNumber(user, "drains", 1));
        if (extras.recoil() > 0 && !fight.traits.blocksEffect(user, "recoil", null) && !user.isBoss() && user.isOnField()) {
            dealDamage(user, damage * extras.recoil(), null);
        }
        if (isFirstHit && victim.isBoss() && !user.isBoss() && fight.random.nextDouble() < 0.4) {
            fight.orbs.drop(fight.boss, ORB_MIN + fight.random.nextInt(MegaFight.ORB_MAX - ORB_MIN + 1), fight.tick, fight.random);
            fight.packets.playHitSound(fight.boss.centre(), MegaFightSounds.ORB_DROP);
        }
        return true;
    }

    private void showImpact(Shot shot, Combatant victim, ZaDamage.Hit hit, boolean isFirstHit, double damage) {
        Combatant user = shot.action.user;
        AABB box = victim.getHitbox();
        Vec3 pos;
        if (shot.isLine) {
            pos = victim.centre();
        } else {
            pos = new Vec3(Mth.clamp(shot.pos.x, box.minX, box.maxX),
                Mth.clamp(shot.pos.y, box.minY + box.getYsize() * 0.25, box.maxY), Mth.clamp(shot.pos.z, box.minZ, box.maxZ));
        }

        boolean isBigHit = hit.effectiveness() > 0 || hit.critical();
        fight.packets.sendToAll(new MegaFightNet.Hit(victim.entity.getId(), user.entity.getId(), (float) pos.x, (float) pos.y, (float) pos.z,
                hit.effectiveness(), hit.critical(), isBigHit ? 5 : 2, (float) damage, (float) (damage / Math.max(1, victim.maxHp))));
        int ticks = shot.isSoft ? MegaFightNet.HIT_SOFT : 0;
        int critFlag = hit.critical() ? MegaFightNet.FX_CRIT : 0;
        int superFlag = hit.effectiveness() > 0 ? MegaFightNet.FX_SUPER : 0;
        fight.packets.sendEffect(MegaFightNet.FX_HIT, shot.action, victim.entity.getId(), pos, Vec3.ZERO, shot.action.move.power, ticks,
                critFlag | superFlag);
        fight.packets.playHitSound(victim.centre(), MegaFightSounds.getHitSound(hit.effectiveness()));
        SoundEvent impactSound = MegaFightSounds.getSoundForLook(shot.action, "hit",
                MegaFightSounds.getImpactSound(shot.action.move, user.isBoss()));
        MegaFightSounds.play(fight.level, pos, impactSound,
                user.isBoss() ? SoundSource.HOSTILE : SoundSource.NEUTRAL, MegaFightSounds.HIT_VOLUME, 1f);
        if (victim.isBoss()) {
            MegaFightSounds.play(fight.level, pos, MegaFightSounds.BOSS_HIT, SoundSource.NEUTRAL, MegaFightSounds.BOSS_HIT_VOLUME, 1f);
        }
        MegaFightSounds.play(fight.level, victim.centre(), isBigHit ? MegaFightSounds.HIT_LAYER_BIG : MegaFightSounds.HIT_LAYER,
                SoundSource.NEUTRAL, MegaFightSounds.HIT_LAYER_VOLUME, 0.8f + fight.random.nextFloat() * 0.2f);
        if (hit.critical()) fight.packets.playHitSound(victim.centre(), MegaFightSounds.HIT_CRITICAL);
        boolean isBusy = victim.action != null && victim.action.phase != Phase.APPROACH;
        boolean shouldFlinch = victim.isBoss() && isBusy && victim.action.phase == Phase.CHARGE && !victim.action.isBigMove
                && (isBigHit || damage >= victim.maxHp * 0.05);
        if (!shot.isSoft && (!isBusy || shouldFlinch)) FightPackets.playAnimation(victim.entity, List.of("recoil", "hurt"));
        Vec3 pushDirection;
        if (shot.isFlying) pushDirection = shot.velocity;
        else if (shot.isLine) pushDirection = shot.direction;
        else pushDirection = victim.entity.position().subtract(user.entity.position());
        if (!victim.isBoss() && !shot.isSoft) victim.slide(pushDirection, shot.action.isBigMove ? 4 : 2, 10, fight.tick);
        if (victim.isBoss() && fight.stunStage == 0 && !isBusy) victim.slide(pushDirection, 0.25, 2, fight.tick);
        if (isBigHit && shot.graceTicks == 0 && !shot.isSoft && (isFirstHit || shot.repeatEvery <= 0)) {
            freeze(user, 3);
            freeze(victim, 3);
        }

        if (!isFirstHit) return;
        if (hit.effectiveness() != 0) fight.log(victim, hit.effectiveness() > 0 ? "super_effective" : "not_very_effective");
        if (hit.critical()) fight.log(victim, "critical");
    }

    void freeze(Combatant combatant, int ticks) {
        if (combatant.isBoss() && fight.fighters.size() > 1) {
            if (fight.tick < nextBossFreezeAt) return;
            nextBossFreezeAt = fight.tick + 20;
        }
        long until = fight.tick + ticks;
        if (until <= combatant.frozenUntil) return;
        long addedTicks = until - Math.max(fight.tick, combatant.frozenUntil);
        combatant.frozenUntil = until;
        combatant.extendSlide(addedTicks, fight.tick);
        for (Shot shot : fight.shots.live) if (shot.rider == combatant) shot.endsAt += addedTicks;
        MoveAction action = combatant.action;
        if (action == null) return;
        action.phaseStartedAt += addedTicks;
        action.nextShotAt += addedTicks;
        action.attackEndsAt += addedTicks;
    }

    private boolean ignoresProtection(MoveAction action) {
        return SpecialMoves.isFeint(action) && (fight.stageShots.ward != null
                || (fight.currentAct instanceof MetronomeAct metronome ? metronome.otherAct : fight.currentAct) instanceof ProtectAct);
    }

    ZaDamage.Hit calculateHit(MoveAction action, Combatant victim) {
        if (SpecialMoves.isBide(action)) return new ZaDamage.Hit((int) Math.max(1, Math.round(action.damageTaken * 2)), false, 0);
        return ZaDamage.computeHit(action.user, victim, action.move, action.isPlusMove || action.user.isMegaEvolved(),
                victim.isBoss() && fight.isMegaBoss, fight.traits, fight.random);
    }

    void applyUserStages(MoveAction action) {
        if (action.ownStatsChanged) return;
        action.ownStatsChanged = true;
        for (ZaMoves.StatChange rank : action.move.extras.userStatChanges()) {
            if (action.user.isAlive() && fight.moves.rollChance(rank.chance())) {
                fight.traits.changeStage(action.user, rank.stat(), rank.value(), FightMoves.getEffectSeconds(action.move), action.user);
            }
        }
    }

    void heal(Combatant combatant, double amount) {
        if (amount <= 0 || !combatant.isAlive() || combatant.isBoss()) return;
        combatant.hp = Math.min(combatant.maxHp, combatant.hp + amount);
        combatant.pokemon.setCurrentHealth((int) Math.ceil(combatant.hp));
    }

    void dealDamage(Combatant victim, double amount, @Nullable Combatant attacker) {
        if (MegaFight.devNoTrainerDamage && !victim.isBoss()) amount = 0;
        if (victim.isBoss() && fight.tick < fight.hpRefillUntil) return;

        boolean willEndure = fight.tick < victim.endureUntil || attacker != null && fight.traits.survivesHit(victim, amount);
        victim.hp = Math.max(willEndure ? Math.min(1, victim.hp) : 0, victim.hp - amount);
        for (ServerPlayer player : fight.getPlayers()) player.connection.send(new ClientboundHurtAnimationPacket(victim.entity));
        if (!victim.isBoss()) {
            victim.pokemon.setCurrentHealth((int) Math.max(1, Math.ceil(victim.hp)));
            if (victim.action != null) victim.action.damageTaken += amount;
            if (victim.hp <= 0) fight.partners.faint(victim.owner, victim);
            else fight.traits.onHpLost(victim, amount);
            return;
        }

        if (attacker != null && attacker.owner != null) attacker.owner.recordDamage(fight.tick, amount);
        if (victim.hp <= 0) {
            if (fight.hasNextForm) fight.phases.startFormChange();
            else fight.win();
            return;
        }

        fight.traits.onHpLost(victim, amount);
        if (fight.damageCheck != null && !ignoresShield) {
            fight.checkDamage += amount;
            if (fight.checkDamage >= victim.maxHp * fight.checkHpShare) fight.phases.onCheckPassed();
        }
        fight.phases.addStaggerDamage(amount);
        if (fight.isZygarde) return;
        if (fight.stunStage == 0) fight.phases.checkHeatUp(victim);
        else fight.heatUpAfterStun |= fight.phases.shouldHeatUp(victim);
    }

    void hurt(Combatant combatant, double amount) {
        if (combatant == fight.boss) hurtBoss(amount);
        else if (combatant.isOnField()) dealDamage(combatant, amount, null);
    }

    void faint(Combatant combatant) {
        if (combatant.owner != null && combatant.owner.partner == combatant && combatant.owner.fainting == null) {
            fight.partners.faint(combatant.owner, combatant);
        }
    }

    void interruptBoss(double amount) {
        fight.moves.cancelMove(fight.boss, false);
        FightPackets.playAnimation(fight.boss.entity, List.of("recoil", "hurt"));
        dealDamage(fight.boss, amount, null);
    }

    void hurtBoss(double amount) { if (!isBossUntouchable()) dealDamage(fight.boss, amount, null); }

    boolean payHp(Combatant combatant, double share) {
        if (combatant.hp <= combatant.maxHp * share) return false;
        dealDamage(combatant, combatant.maxHp * share, null);
        return true;
    }

    void startScreen(int moveNumber) {
        if (moveNumber == MegaFight.LIGHT_SCREEN) fight.lightScreenUntil = fight.tick + 400;
        if (moveNumber == MegaFight.REFLECT) fight.reflectUntil = fight.tick + 400;
    }

    boolean isBossUntouchable() {
        return fight.tick < fight.hpRefillUntil || fight.phases.hasBossTag(MegaFight.INVINCIBLE_TAG) || fight.currentAct != null
                && fight.currentAct.isAway();
    }

    void payBossHp(double share) {
        fight.boss.hp = Math.max(1, fight.boss.hp - fight.boss.maxHp * share);
        if (fight.stunStage == 0) fight.phases.checkHeatUp(fight.boss);
    }

    void healBoss(double share) {
        fight.boss.hp = Math.min(fight.boss.maxHp, fight.boss.hp + fight.boss.maxHp * share);
    }
}
