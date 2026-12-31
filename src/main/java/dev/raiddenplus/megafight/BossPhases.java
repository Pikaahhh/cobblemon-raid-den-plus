package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.github.yajatkaul.mega_showdown.api.codec.Effect;
import com.google.gson.JsonArray;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.regex.Pattern;

// The boss changing form, getting heated, being stunned and staggering
final class BossPhases {
    static final int STUN_ORBS = 6;
    private static final int STUN_DOWN = 1;
    private static final int STUN_RISING = 2;

    private static final int CELL_RGB = 0x5CF08A;
    private static final Pattern ROUND_TAG = Pattern.compile("BosoMega_Control_\\d[A-C]|Mega_Manual_Count_\\d");

    private final MegaFight fight;
    String zygardePart;
    ZaBosses.Health health;
    @Nullable BossBrain brain;
    private boolean isResized;
    private boolean canStagger = true;
    private int staggerStep = 9;
    private double staggerDamage;
    private long canStaggerAt;
    private long staggerUntil;
    private long standsUpAt;

    private final Set<String> tagsWithoutBrain = new HashSet<>();

    BossPhases(MegaFight fight) { this.fight = fight; }

    void updateBossForm(List<ZaMoves.Move> moves) {
        Pokemon pokemon = fight.boss.pokemon;
        fight.turns.bossMoves = (fight.bossFile.moves().isEmpty() ? moves : fight.bossFile.moves()).stream()
                .map(move -> fight.turns.getMoveFile(move.id).applyTo(move)).toList();
        fight.bossActs = (fight.bossFile.specials().isEmpty() ? BossActs.getActs(pokemon, fight.isMegaBoss) : fight.bossFile.specials())
                .stream().map(entry -> fight.turns.getMoveFile(entry.move() + BossFile.BOSS_MOVE_SUFFIX).applyTo(entry)).toList();
        BossActs.Entry turnAct = fight.turns.getTurnAct();
        if (turnAct != null) fight.nextBigMoveAt = Math.max(fight.tick, turnAct.firstTick());
        fight.bossKey = zygardePart.isEmpty() ? ZaBosses.getFormKey(pokemon) : zygardePart;
        fight.isZygarde = fight.bossKey.startsWith(ZaBosses.ZYGARDE);
        JsonArray brainTrees = null;
        if (fight.bossFile.moves().isEmpty() && fight.bossFile.specials().isEmpty()) brainTrees = ZaBosses.getTrees(fight.bossKey);
        BossBrain newBrain = brainTrees == null ? null : new BossBrain(brainTrees, new BrainBody(fight));
        if (newBrain != null && newBrain.canStart()) brain = newBrain;
        else brain = null;
        health = ZaBosses.getHealth(fight.bossKey, fight.bossArena);
        fight.bossBaseStatTotal = pokemon.getForm().getBaseStats().values().stream().mapToInt(Integer::intValue).sum();
        if (fight.bossBaseStatTotal <= 0) fight.bossBaseStatTotal = 500;
        double height = fight.boss.entity.getBbHeight();
        double[] size = ZaBosses.getSize(ZaBosses.getSizeKey(pokemon));
        if (size != null && size.length == 2) {
            height = Math.min(height, Math.max(BossMaker.MIN_BOSS_METRES, size[1]) * BossMaker.BLOCKS_PER_METRE);
        }
        fight.boss.turnRate = Mth.clamp((float) (MegaFight.BOSS_TURN_SPEED * Math.min(1, 5 / Math.max(0.1, height))), 2.5f,
                MegaFight.BOSS_TURN_SPEED);
    }

    private double getActiveShare() {
        long activeCount = fight.fighters.values().stream().filter(fighter -> !fighter.outOfFight).count();
        return Mth.clamp(activeCount / (double) fight.startingPlayers, 1.0 / fight.startingPlayers, 1);
    }

    void addStaggerDamage(double amount) {
        if (fight.stunStage != 0 || fight.tick < staggerUntil || fight.currentAct != null) return;

        if (!canStagger) {
            if (fight.tick < canStaggerAt) return;
            canStagger = true;
            staggerDamage = 0;
        }
        staggerDamage += amount;
        if (fight.boss.aloft || staggerDamage < fight.boss.maxHp * health.staggerShares()[staggerStep - 1] * getActiveShare()) return;
        staggerDamage = 0;
        boolean willStun = health.stunningStaggers().contains(staggerStep);
        // After the 8th it repeats from the 4th. The odds after the 9th are from Legends Z-A
        staggerStep = switch (staggerStep) {
            case 8 -> 4;
            case 9 -> {
                if (fight.random.nextInt(10) < 3) yield 10;
                yield fight.random.nextInt(7) < 3 ? 1 : 2;
            }
            case 10 -> 1;
            default -> staggerStep + 1;
        };
        if (willStun) stunBoss();
        else staggerBoss();
    }

    void knockFromAir() {
        if (!fight.boss.aloft || fight.currentAct != null || fight.stunStage != 0 || fight.damage.isBossUntouchable()) return;
        staggerBoss();
        fight.boss.aloft = false;
    }

    boolean canLiftBoss() {
        return fight.currentAct == null && fight.stunStage == 0 && !fight.boss.aloft && !fight.boss.gone
                && !fight.damage.isBossUntouchable();
    }

    private void staggerBoss() {
        fight.moves.cancelMove(fight.boss, false);
        fight.turns.resetBossPlans();
        staggerUntil = fight.nextBossMoveAt = fight.tick + 24;
        fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.FLINCH);
        fight.orbs.drop(fight.boss, 2, fight.tick, fight.random);
        fight.packets.playHitSound(fight.boss.centre(), MegaFightSounds.ORB_DROP);
    }

    void setStaggerStep(String step) {
        if (step.equals("stop")) {
            canStagger = false;
            canStaggerAt = fight.tick + 900;
            return;
        }
        if (canStagger) return;
        canStagger = true;
        staggerDamage = 0;
        staggerStep = Mth.clamp(Integer.parseInt(step), 1, 10);
    }

    void startFormChange() {
        fight.boss.hp = 1;
        fight.moves.cancelMove(fight.boss, false);
        fight.boss.aloft = false;
        fight.turns.resetBossPlans();
        fight.boss.clearEffects();
        fight.shots.endShots(shot -> shot.action.user == fight.boss);
        fight.helpers.clear();
        fight.damageCheck = null;
        fight.stunStage = 0;
        fight.boss.stunnedUntil = staggerUntil = 0;
        fight.bossAim = null;
        fight.runUntil = 0;
        fight.nextBossMoveAt = Long.MAX_VALUE;
        fight.formChangeAt = fight.tick + 68;
        fight.hpRefillUntil = fight.formChangeAt + 26;
        fight.packets.showCue(MegaFightNet.CUE_PROTECT, fight.boss, CELL_RGB, (int) (fight.hpRefillUntil - fight.tick));
        fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.DOWN);
        fight.orbs.drop(fight.boss, STUN_ORBS, fight.tick, fight.random);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_STUN);
        try {
            Effect.getEffect("mega_showdown:zygarde_power_construct")
                    .applyEffects(fight.boss.pokemon, zygardePart.isEmpty() ? List.of("percent_cells=" + getNextForm()) : List.of(),
                    Optional.empty(), null);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega Showdown couldn't show Zygarde changing its form", e);
        }
        fight.log(fight.boss, "cells");
    }

    private String getNextForm() {
        return fight.bossKey.equals(ZaBosses.CELLS_10) ? "50" : "complete";
    }

    private void resizeBoss(Pokemon pokemon) {
        pokemon.setScaleModifier(fight.bossNormalScale);
        pokemon.setScaleModifier(fight.bossNormalScale * BossMaker.getScale(pokemon));
        fight.boss.entity.refreshDimensions();
        isResized = true;
    }

    void refillHp() {
        if (fight.hpRefillUntil == 0 || fight.tick < fight.hpRefillUntil - 80) return;
        fight.boss.hp = Math.max(1, fight.boss.maxHp * Mth.clamp((fight.tick - fight.hpRefillUntil + 80) / 80.0, 0, 1));
        if (fight.tick >= fight.hpRefillUntil) fight.hpRefillUntil = 0;
    }

    void tickFormChange() {
        fight.footwork.holdInPlace(fight.boss, null);
        Pokemon pokemon = fight.boss.pokemon;
        if (zygardePart.isEmpty() && !isResized && !ZaBosses.getFormKey(pokemon).equals(fight.bossKey)) resizeBoss(pokemon);
        if (fight.tick < fight.formChangeAt) return;

        fight.formChangeAt = 0;
        String nextForm = getNextForm();
        if (zygardePart.isEmpty()) {
            PokemonProperties.Companion.parse("percent_cells=" + nextForm).apply(pokemon);
            resizeBoss(pokemon);
            isResized = false;
        } else if (fight.bossKey.equals(ZaBosses.CELLS_10)) zygardePart = ZaBosses.CELLS_50;
        else zygardePart = ZaBosses.COMPLETE;

        String key = zygardePart.isEmpty() ? ZaBosses.getFormKey(pokemon) : zygardePart;
        updateBossForm(BossMaker.pickMoves(pokemon, key));
        fight.boss.statMultipliers = health.statMultipliers();
        fight.boss.maxHp = BossMaker.getMaxHp(pokemon, key, fight.startingPlayers) * fight.hpMultiplier;
        refillHp();
        fight.formChanges++;
        fight.hasNextForm = fight.bossKey.equals(ZaBosses.CELLS_50);
        fight.usedMegaMove = fight.wasStunned = false;
        canStagger = true;
        staggerStep = 9;
        staggerDamage = 0;
        fight.isBigMoveDue = false;
        fight.nextBigMoveAt = fight.tick + MegaFight.FIRST_BIG_MOVE_TICKS;
        fight.bossCooldowns.clear();
        fight.nextBossMoveAt = fight.tick + 40;
        fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.GET_UP);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_ROAR);
    }

    boolean hasBossTag(String tag) {
        if (brain != null) return brain.hasTag(tag, fight.tick);
        return tagsWithoutBrain.contains(tag) || tag.equals("BeforeClearMega");
    }

    void setBossTag(String tag, boolean shouldAdd) {
        if (brain == null) {
            if (shouldAdd) tagsWithoutBrain.add(tag);
            else tagsWithoutBrain.remove(tag);
            return;
        }

        if (!shouldAdd) {
            brain.removeTag(tag);
            return;
        }

        // These are Legends Z-A's own names
        switch (tag) {
            case "TuraraDestroyed" -> fight.helpers.clearStands();
            case "BombRockFired" -> {
                ZaBosses.ShotDefinition blast = new ZaBosses.ShotDefinition(-1, 0, 0.5, 0, 0, 4, 0, 0, 0, false, 0, 0, 0, false, 0, 3, 35, 1,
                        0, "", true);
                for (Vec3 pos : fight.helpers.blowUpRocks()) {
                    if (fight.boss.action != null) {
                        fight.stageShots.spawnBossShot(fight.boss.action, blast, pos, pos.add(0, 0.5, 0), fight.boss.forward());
                    }
                }
                brain.removeTag("BombRockDeployed");
            }
            case "BombRockDeployed" -> brain.setTag(tag, Long.MAX_VALUE);
            default -> {
                if (tag.equals("MegaWazaEnd")) {
                    fight.isBigMoveDue = false;
                    fight.nextBigMoveAt = fight.tick + (fight.isZygarde ? MegaFight.ZYGARDE_BIG_MOVE_INTERVAL
                            : MegaFight.BIG_MOVE_INTERVAL);
                }
                if (ROUND_TAG.matcher(tag).matches()) brain.removeTags(tag.substring(0, tag.length() - 1), tag);
                boolean isTemporary = tag.endsWith("Deployed") || tag.endsWith("_Interval") || tag.endsWith("_Houkou");
                long until = Long.MAX_VALUE;
                if (tag.equals("BosoMega_Timer_10")) until = fight.tick + 200;
                else if (isTemporary) until = fight.tick + 300;
                brain.setTag(tag, until);
            }
        }
    }

    void startDamageCheck(String successTag) {
        if (fight.damageCheck != null && !fight.damageCheck.isEmpty()) return;
        fight.damageCheck = successTag;
        fight.checkHpShare = getCheckShare(successTag.replace("DPSCheck_", "").replace("_Success", "") + (fight.isHeated ? "_2" : "_1"));
        fight.checkDamage = 0;
        if (!successTag.isEmpty()) {
            setBossTag(successTag, false);
            setBossTag(successTag.replace("_Success", "_Fail"), false);
        }
    }

    double getCheckShare(String checkName) {
        Map<String, Double> checkShares = health.damageChecks();
        return checkShares.getOrDefault(checkName, checkShares.getOrDefault(checkName.replaceAll("_\\d$", ""), 0.05)) * getActiveShare();
    }

    double getCheckProgress() {
        if (fight.damageCheck == null) return 0;
        return Mth.clamp(fight.checkDamage / Math.max(1, fight.boss.maxHp * fight.checkHpShare), 0, 1);
    }

    void onCheckPassed() {
        String successTag = fight.damageCheck;
        fight.damageCheck = null;
        if (successTag.isEmpty()) {
            stunBoss();
        } else {
            setBossTag(successTag, true);
            FightPackets.playAnimation(fight.boss.entity, List.of("recoil", "hurt"));
            fight.orbs.drop(fight.boss, MegaFight.ORB_MAX, fight.tick, fight.random);
        }
    }

    void bossRoar() {
        fight.boss.entity.cry();
        fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.ROAR);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_ROAR);
    }

    boolean shouldHeatUp(Combatant combatant) {
        return !fight.isHeated && combatant.hp <= combatant.maxHp * 0.5;
    }

    void checkHeatUp(Combatant combatant) { if (shouldHeatUp(combatant)) heatUp(); }

    private void heatUp() {
        fight.isHeated = fight.isBigMoveDue = true;
        fight.boss.entity.cry();
        fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.ROAR);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_HEAT_UP);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_ROAR);
        fight.log(fight.boss, "heat_up");
    }

    private void stunBoss() {
        fight.moves.cancelMove(fight.boss, false);
        fight.turns.stopActs(false);
        fight.packets.sendPose(fight.boss, "", -1);
        fight.damageCheck = null;
        fight.boss.aloft = false;
        fight.turns.resetBossPlans();
        fight.shots.endShots(shot -> shot.action.user == fight.boss);
        fight.stunStage = STUN_DOWN;
        fight.helpers.onBossStunned();
        if (brain != null) {
            for (String tag : List.of("BosoMega_Control_1A", "BosoMega_Control_1B", "BosoMega_Control_1C", "all_attack", "rush_stun",
                    "BombRockDeployed")) brain.removeTag(tag);
        }

        fight.boss.stunnedUntil = fight.tick + 140;
        fight.bossAim = null;
        fight.nextBossMoveAt = Long.MAX_VALUE;
        fight.boss.entity.cry();
        FightPackets.playAnimation(fight.boss.entity, List.of("recoil", "hurt"));
        fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.DOWN);
        fight.orbs.drop(fight.boss, STUN_ORBS, fight.tick, fight.random);
        fight.packets.playBossSound(fight.boss.centre(), MegaFightSounds.BOSS_STUN);
        fight.packets.playHitSound(fight.boss.centre(), MegaFightSounds.ORB_DROP);
        fight.log(fight.boss, "stunned");
    }

    void tickStun() {
        fight.footwork.holdInPlace(fight.boss, null);
        if (fight.stunStage == STUN_DOWN && fight.tick >= fight.boss.stunnedUntil) {
            fight.stunStage = STUN_RISING;
            standsUpAt = fight.tick + 20;
            fight.packets.sendBodyAnimation(fight.boss, MegaFightAnims.GET_UP);
            fight.boss.entity.cry();
        } else if (fight.stunStage == STUN_RISING && fight.tick >= standsUpAt) {
            fight.stunStage = 0;
            canStagger = true;
            staggerDamage = 0;
            fight.nextBossMoveAt = fight.tick + MegaFight.BOSS_MIN_PAUSE;
            if (fight.heatUpAfterStun) checkHeatUp(fight.boss);
            fight.heatUpAfterStun = fight.isBigMoveDue = false;
            if (brain != null) fight.wasStunned = true;
            else fight.nextBigMoveAt = Math.max(fight.nextBigMoveAt, fight.tick + 200);
        }
    }
}
