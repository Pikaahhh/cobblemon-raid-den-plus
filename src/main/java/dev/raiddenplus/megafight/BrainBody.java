package dev.raiddenplus.megafight;

import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;

final class BrainBody implements BossBrain.Body {
    private final MegaFight fight;

    BrainBody(MegaFight fight) { this.fight = fight; }

    @Override
    public boolean isBusy() {
        return fight.isOver || fight.boss.action != null || fight.tick < fight.nextBossMoveAt || fight.tick < fight.runUntil
                || fight.boss.isSliding(fight.tick);
    }

    @Override
    public boolean isInState(String what) {
        if (what.startsWith("tag:")) return fight.phases.hasBossTag(what.substring(4));
        return what.equals("rogue") || what.equals("started") || what.equals("after_stun") && fight.wasStunned;
    }

    @Override
    public @Nullable Boolean getTag(String tag) {
        if (tag.startsWith("MegaWazaFalse")) return !fight.isBigMoveDue && fight.tick < fight.nextBigMoveAt;
        if (tag.startsWith("WazaMultiFalse")) return null;
        if (tag.startsWith("MultiTagCount")) {
            return (fight.bossArena.equals(MegaFight.BEEDRILL_ARENA) ? fight.helpers.countSpecies()
                    : fight.helpers.getCount()) == tag.charAt(tag.length() - 1) - '0';
        }
        if (tag.startsWith("Poke")) return tag.substring(4).equals(fight.bossArena);

        return switch (tag) {
            case "Heat2_Performed", "HeatUp:HeatUp2" -> fight.isHeated;
            case "Heat2_Not_Performed", "MultiHeatUp1", "HeatUp:HeatUp1" -> !fight.isHeated;
            case "Mega_Not_Performed" -> !fight.usedMegaMove;
            case "Uncontrollable", "BeforeClearMega" -> true;
            case "BosoMegaRekkuuza" -> fight.bossArena.equals("0384");
            case "BosoRekkuuza" -> !fight.bossArena.equals("0384");
            case "BosoMegaDaakurai" -> fight.bossArena.equals("0491");
            case "BosoMegaAbusoruZ" -> fight.bossKey.equals("absolz");
            case "Nyaonikusu_Single_Bullet" -> fight.bossArena.equals("0678") ? null : true;
            case "BosoGensiGuraadon" -> fight.bossArena.equals("0383");
            case "BosoGensiKaiooga" -> fight.bossArena.equals("0382");
            case "AfterClearMega" -> false;
            case "Zigarude_10%" -> fight.bossKey.equals(ZaBosses.CELLS_10);
            case "Zigarude_50%" -> fight.bossKey.equals(ZaBosses.CELLS_50);
            case "Zigarude_100%" -> fight.bossKey.equals(ZaBosses.COMPLETE);
            case "FollowerCoolTime" -> fight.tick < fight.nextHelperCallAt;
            case "Reflector_False" -> fight.tick >= fight.reflectUntil;
            case "Hikarinokabe_False" -> fight.tick >= fight.lightScreenUntil;
            default -> null;
        };
    }

    @Override
    public double getDistance(String point) {
        Vec3 pos = point.isEmpty() ? fight.reach.getAimPos(fight.bossAim) : fight.arena.getArenaPoint("", point);
        double distance = fight.boss.horizontalDistance(pos);
        if (point.isEmpty()) return Math.max(0, distance - fight.boss.halfWidth());
        return distance;
    }

    @Override
    public boolean useMove(int moveNumber, String point) {
        ZaMoves.Move move = ZaMoves.getByNumber(moveNumber);
        if (move == null || fight.bossAim == null) return false;

        BossTurns.BossTarget aim = fight.bossAim;
        if (moveNumber == MegaFight.DARK_FIELD) {
            fight.turns.startBigMove();
            return fight.boss.action != null;
        }
        if (fight.specialMoves.isBlocked(move)) return false;
        ZaBosses.Stage stage = ZaBosses.getStage(moveNumber);
        fight.damage.startScreen(moveNumber);
        if (stage == null && move.isStatus() && moveNumber != MegaFight.LIGHT_SCREEN && moveNumber != MegaFight.REFLECT
                && !fight.turns.canUse(move, aim)) {
            return false;
        }
        fight.turns.startBossMove(aim, move, point, stage);
        return true;
    }

    @Override
    public boolean playAnimation(int animationId) {
        switch (animationId) {
            case MegaFight.NEXT_ROUND -> fight.phases.setBossTag("BosoMega_Control_1B", true);
            case MegaFight.LAST_ROUND -> fight.phases.setBossTag("BosoMega_Control_1C", true);
            case MegaFight.ALL_STRIKE -> {
                if (fight.phases.hasBossTag("BosoMega_Control_1C")) fight.phases.setBossTag("all_attack", true);
            }
            case MegaFight.SHAKEN, MegaFight.DAZED -> {
                fight.packets.sendBodyAnimation(fight.boss, animationId == MegaFight.DAZED ? MegaFightAnims.DOWN : MegaFightAnims.FLINCH);
                fight.nextBossMoveAt = fight.tick + (animationId == MegaFight.DAZED ? 90 : MegaFight.ROAR_TICKS);
                return true;
            }
            default -> {
                boolean isSidestep = animationId >= MegaFight.FIRST_SIDESTEP && animationId <= MegaFight.LAST_SIDESTEP;
                boolean isRoar = animationId == MegaFight.ROAR || animationId >= MegaFight.FIRST_ROAR && animationId <= MegaFight.LAST_ROAR;
                if (isSidestep && !fight.boss.aloft && !fight.specialMoves.isBossPinned()) {
                    Vec3 forward = fight.boss.forward();
                    fight.boss.slide(new Vec3(-forward.z, 0, forward.x).scale(fight.random.nextBoolean() ? 1 : -1), 3.5, 12, fight.tick);
                    return true;
                }
                if (!isRoar && animationId != MegaFight.CALL_HELPERS) return false;
                fight.phases.bossRoar();
                fight.nextBossMoveAt = fight.tick + (animationId == MegaFight.DROP_ROCKS ? MegaFight.ROAR_TICKS * 2 : MegaFight.ROAR_TICKS);
                if (animationId == MegaFight.CALL_HELPERS || animationId == MegaFight.CALL_MORE
                        && fight.bossArena.equals(MegaFight.BEEDRILL_ARENA)) {
                    fight.helpers.callOthers(fight.isHeated);
                    fight.nextHelperCallAt = fight.tick + 900;
                } else if (animationId == MegaFight.SPLIT) {
                    fight.helpers.callCopies(fight.isHeated ? 4 : 2);
                    fight.phases.setBossTag("BosoMega_Control_1A", true);
                } else if (animationId == MegaFight.DROP_ROCKS) fight.stageShots.dropRocks();
                return true;
            }
        }
        return false;
    }

    @Override public boolean runTo(double stopDistance, double speed) {
        return startRun(null, stopDistance, speed);
    }

    @Override public boolean goTo(String point, double speed) {
        return startRun(fight.arena.getArenaPoint("", point), 1, speed);
    }

    private boolean startRun(@Nullable Vec3 target, double stopDistance, double speed) {
        if (fight.boss.aloft || fight.specialMoves.isBossPinned()) return false;
        fight.runTarget = target;
        fight.runStopDistance = Math.max(stopDistance, target == null ? 1.5 : 1);
        fight.runSpeed = speed;
        fight.runUntil = fight.tick + 80;
        return true;
    }

    @Override
    public boolean waitFor(double seconds) {
        fight.nextBossMoveAt = fight.tick + fight.turns.scalePause(Math.round(seconds * 20));
        return true;
    }

    @Override
    public void setTag(String tag) {
        switch (tag) {
            case "Mega_Performed" -> fight.usedMegaMove = true;
            case "Before_Bousou_stan" -> fight.wasStunned = false;
            case "all_attack_false" -> fight.phases.setBossTag("all_attack", false);
            case "Tosshin_kizetsu_Out" -> fight.phases.setBossTag("rush_stun", false);
            case "AimPlayer", "AimPlayerPartner", "AimAlliedPartner" -> {
                if (fight.specialMoves.getLure() instanceof Combatant combatant) {
                    fight.bossAim = new BossTurns.BossTarget(combatant, null);
                    return;
                }
                Fighter focus = fight.turns.pickFocus();
                if (focus == null) return;
                Combatant combatant = focus.activePartner();
                if (tag.equals("AimPlayer") && fight.getPlayer(focus) != null || combatant == null) {
                    fight.bossAim = new BossTurns.BossTarget(null, focus);
                } else {
                    fight.bossAim = new BossTurns.BossTarget(combatant, null);
                }
            }
            default -> {
                Matcher staggerMatch = MegaFight.STAGGER_TAG.matcher(tag);
                if (staggerMatch.matches()) fight.phases.setStaggerStep(staggerMatch.group(1));
                else fight.phases.setBossTag(tag, true);
            }
        }
    }

    @Override public double nextRandom() { return fight.random.nextDouble(); }
    @Override public boolean keepsToPoints() { return fight.isZygarde; }
}
