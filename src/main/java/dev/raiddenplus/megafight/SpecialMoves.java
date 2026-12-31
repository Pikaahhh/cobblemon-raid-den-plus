package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class SpecialMoves {
    static final String FIGHT_LOOK = "fight";
    static final int BIDE_TICKS = 60;
    private static final Set<String> NO_EFFECT_MOVES = Set.of("roar", "whirlwind", "smokescreen", "perishsong", "healblock");
    private static final Set<String> TARGET_EFFECT_MOVES = Set.of("leechseed", "confuseray", "supersonic", "taunt", "torment", "octolock",
            "topsyturvy", "trickortreat", "forestscurse", "conversion2");
    private static final Set<String> COPY_MOVES = Set.of("copycat", "mirrormove", "mimic");
    private static final int SCREEN_TICKS = 700;
    private static final int MIST_TICKS = 200;
    private static final int ENDURE_TICKS = 20;
    private static final int FOCUS_ENERGY_TICKS = 600;
    private static final int LONG_EFFECT_TICKS = 400;
    private static final int TRAP_TICKS = 400;
    private static final int MIND_EFFECT_TICKS = 200;
    private static final int CURSE_TICKS = 300;
    private static final int RESIDUAL_EVERY_TICKS = 40;
    private static final int GRAVITY_TICKS = 100;
    private static final int LURE_TICKS = 120;
    private static final int DISABLE_TICKS = 200;
    private static final int ENCORE_TICKS = 160;
    private static final int GUARD_TICKS = 120;
    private static final int MAGNET_RISE_TICKS = 80;
    private static final int TELEKINESIS_TICKS = 70;
    private static final int TRICK_ROOM_TICKS = 200;
    private static final int PIN_TICKS = 80;
    private static final int AIM_TICKS = 200;
    private static final int TAILWIND_TICKS = 240;

    private static final int GROUND_TYPE = 4;
    private static final int ROCK_TYPE = 5;
    private static final int GUARD_COLOUR = 0xE8C070;

    private static final double RESIDUAL_DAMAGE_SHARE = 0.08;
    private static final double AQUA_RING_HEAL_SHARE = 1 / 16.0;
    private static final double SUBSTITUTE_COST_SHARE = 0.15;
    private static final double SHED_TAIL_COST_SHARE = 0.2;
    private static final double CONFUSED_DAMAGE_SHARE = 0.08;
    private static final double CONFUSED_CHANCE = 1 / 3.0;
    private static final double SCREEN_DAMAGE_SCALE = 0.5;
    private static final double TRAP_RADIUS = 2.5;
    private static final double GUARD_RADIUS = 5;
    private static final double GUARD_AHEAD = 0.8;
    private static final double TAILWIND_RADIUS = 3.5;
    private static final double TAILWIND_AHEAD = 0.8;

    private record Wind(MoveAction action, Vec3 pos, long endsAt) {}

    private record Trap(MoveAction action, Vec3 pos, long endsAt, boolean isStealthRock) {}

    private final MegaFight fight;
    private final List<Wind> winds = new ArrayList<>();
    private final List<Trap> traps = new ArrayList<>();

    private long gravityUntil;
    private long lureUntil;
    private long disabledUntil;
    private long encoreUntil;
    private long guardUntil;
    private long magnetRiseUntil;
    private long telekinesisUntil;
    private long trickRoomUntil;
    private long pinnedUntil;
    private long lightScreenUntil;
    private long reflectUntil;
    private long safeguardUntil;
    private long mistUntil;
    private long seedUntil;
    private long curseUntil;
    private long confusedUntil;
    private long tauntUntil;
    private long tormentUntil;
    private int trickRoomId;
    private @Nullable Combatant lureUser;
    private @Nullable Combatant guardUser;
    private @Nullable Combatant magnetRiseUser;
    private @Nullable Combatant seedUser;
    private ZaMoves.@Nullable Move lastBossMove;
    private ZaMoves.@Nullable Move disabledMove;
    private ZaMoves.@Nullable Move encoreMove;
    private ZaMoves.@Nullable Move copiedMove;
    private ZaMoves.@Nullable Move metronomeMove;
    private @Nullable MoveAction guardedAction, confusionRolledFor;
    private String lastBossMoveTarget = "";
    private String encoreTarget = "";
    private Vec3 guardPos = Vec3.ZERO;
    private Vec3 guardDirection = Vec3.ZERO;
    private boolean isQuickGuard;

    SpecialMoves(MegaFight fight) { this.fight = fight; }
    static boolean isCopyMove(String move) { return COPY_MOVES.contains(move); }
    static boolean hasNoEffect(String move) { return NO_EFFECT_MOVES.contains(move); }
    static boolean affectsTarget(String move) { return TARGET_EFFECT_MOVES.contains(move); }
    static boolean isBide(MoveAction action) { return action.move.id.equals("bide"); }
    static boolean isFeint(MoveAction action) { return action.move.id.equals("feint"); }

    void onBossMove(ZaMoves.Move move, String targetName, boolean isStaged) {
        lastBossMove = move;
        lastBossMoveTarget = targetName;
        if (!isStaged && ZaMoves.getUsable(move.id) instanceof ZaMoves.Move usableMove) copiedMove = usableMove;
    }

    ZaMoves.@Nullable Move getCopiedMove() { return copiedMove; }

    ZaMoves.@Nullable Move getMetronomeMove() {
        if (metronomeMove != null) return metronomeMove;
        List<ZaMoves.Move> choices = ZaMoves.getUsableIds().stream().filter(id -> !id.equals("bide")).map(ZaMoves::getUsable)
                .filter(move -> move != null && !move.isStatus() && move.power > 0 && move.extras.hpCost() <= 0).toList();
        if (!choices.isEmpty()) metronomeMove = choices.get(fight.level.random.nextInt(choices.size()));
        return metronomeMove;
    }

    void onMetronomeUsed() { metronomeMove = null; }

    void tick() {
        applyResidualEffects();
        winds.removeIf(wind -> fight.tick >= wind.endsAt);
        for (Fighter fighter : fight.fighters.values()) {
            Combatant combatant = fighter.activePartner();
            if (combatant == null) continue;
            Vec3 pos = combatant.entity.position();
            if (winds.stream().noneMatch(wind -> pos.subtract(wind.pos).horizontalDistance() <= TAILWIND_RADIUS)) {
                continue;
            }
            for (int i = 0; i < fighter.cooldownUntil.length; i++) if (fighter.cooldownUntil[i] > fight.tick) fighter.cooldownUntil[i]--;
        }
    }

    private void applyResidualEffects() {
        long now = fight.tick;
        Combatant boss = fight.boss;
        double maxHp = boss.pokemon.getMaxHealth();
        traps.removeIf(trap -> now >= trap.endsAt);
        if (now % RESIDUAL_EVERY_TICKS == 0) {
            if (now < seedUntil && seedUser != null && seedUser.isAlive() && !fight.damage.isBossUntouchable()) {
                fight.damage.hurtBoss(maxHp * RESIDUAL_DAMAGE_SHARE);
                if (fight.isOver) return;
                fight.damage.heal(seedUser, maxHp * RESIDUAL_DAMAGE_SHARE);
            }
            if (now < curseUntil) fight.damage.hurtBoss(maxHp * RESIDUAL_DAMAGE_SHARE);
            if (fight.isOver) return;
            for (Trap trap : traps) {
                boolean isInTrap = boss.entity.position().subtract(trap.pos).horizontalDistance() <= TRAP_RADIUS + boss.halfWidth();
                if (!isInTrap || boss.aloft) continue;
                int effectiveness = 0;
                if (trap.isStealthRock) effectiveness = ZaDamage.getEffectiveness(ROCK_TYPE, boss.getTypes());
                fight.damage.hurtBoss(maxHp * RESIDUAL_DAMAGE_SHARE * Math.pow(1.5, effectiveness));
                if (fight.isOver) return;
            }
            for (Fighter fighter : fight.fighters.values()) {
                if (fighter.activePartner() instanceof Combatant combatant && now < combatant.aquaRingUntil) {
                    fight.damage.heal(combatant, combatant.maxHp * AQUA_RING_HEAL_SHARE);
                }
            }
        }

        MoveAction action = boss.action;
        if (now < confusedUntil && action != null && action != confusionRolledFor && action.phase == MoveAction.Phase.CHARGE
                && !action.isBigMove && action.stage == null) {
            confusionRolledFor = action;
            if (fight.level.random.nextDouble() < CONFUSED_CHANCE) fight.damage.interruptBoss(maxHp * CONFUSED_DAMAGE_SHARE);
        }
    }

    double getScreenMultiplier(Combatant victim, ZaMoves.Move move) {
        if (victim.owner != null && fight.tick < (move.isPhysical() ? reflectUntil : lightScreenUntil)) {
            return SCREEN_DAMAGE_SCALE;
        }
        return 1;
    }

    boolean hitSubstitute(Combatant victim, double damage) {
        if (victim.substituteHp <= 0) return false;
        victim.substituteHp -= damage;
        showBlocked(victim);
        return true;
    }

    private void showBlocked(Combatant combatant) {
        fight.packets.showCue(MegaFightNet.CUE_BLOCKED, combatant, GUARD_COLOUR, 8);
        fight.packets.playHitSound(combatant.centre(), MegaFightSounds.HIT_BLOCKED);
    }

    void disable(ZaMoves.Move move) {
        disabledMove = fight.turns.bossMoves.stream().filter(bossMove -> bossMove.number == move.number).findFirst().orElse(move);
        disabledUntil = fight.tick + DISABLE_TICKS;
    }

    boolean hasSafeguard(Combatant victim) { return victim.owner != null && fight.tick < safeguardUntil; }
    boolean hasMist(Combatant victim) { return victim.owner != null && fight.tick < mistUntil; }

    void affectBoss(Combatant user, ZaMoves.Move move) {
        long now = fight.tick;
        Combatant boss = fight.boss;
        switch (move.id) {
            case "leechseed" -> {
                if (boss.getTypes().contains(ElementalTypes.GRASS)) return;
                seedUser = user;
                seedUntil = now + LONG_EFFECT_TICKS;
            }
            case "confuseray", "supersonic" -> confusedUntil = now + MIND_EFFECT_TICKS;
            case "taunt" -> tauntUntil = now + MIND_EFFECT_TICKS;
            case "torment" -> tormentUntil = now + MIND_EFFECT_TICKS;
            case "octolock" -> {
                pinBoss();
                fight.traits.changeStage(boss, 2, -1, FightMoves.DEFAULT_EFFECT_SECONDS, user);
                fight.traits.changeStage(boss, 4, -1, FightMoves.DEFAULT_EFFECT_SECONDS, user);
            }
            case "topsyturvy" -> boss.invertStages();
            case "trickortreat" -> boss.addedType = ElementalTypes.GHOST;
            case "forestscurse" -> boss.addedType = ElementalTypes.GRASS;
            case "conversion2" -> {
                if (lastBossMove == null) return;
                int lowest = 0;
                for (ElementalType type : ElementalTypes.all()) {
                    int effectiveness = ZaDamage.getEffectiveness(lastBossMove.type, List.of(type));
                    if (effectiveness >= lowest) continue;
                    lowest = effectiveness;
                    user.changedType = type;
                }
            }
        }
    }

    private void pinBoss() {
        pinnedUntil = fight.tick + PIN_TICKS;
        fight.footwork.cancelLunge();
    }

    void addMarks(List<MegaFightNet.Mark> marks) {
        for (Trap trap : traps) marks.add(fight.marks.createAreaMark(trap.action, MegaFightNet.MARK_AREA, trap.pos, TRAP_RADIUS, 0));
        for (Wind wind : winds) marks.add(fight.marks.createAreaMark(wind.action, MegaFightNet.MARK_AREA, wind.pos, TAILWIND_RADIUS, 0));
    }

    void onMoveUsed(Combatant user, MoveAction action) {
        if (user.owner == null) return;

        long now = fight.tick;
        switch (action.move.id) {
            case "gravity" -> {
                gravityUntil = now + GRAVITY_TICKS;
                fight.phases.knockFromAir();
            }
            case "followme" -> startLure(user);
            case "trickroom" -> {
                boolean isEnding = isTrickRoomActive();
                trickRoomUntil = isEnding ? now : now + TRICK_ROOM_TICKS;
                if (!isEnding) trickRoomId = action.id;
                fight.packets.showLastingEffect(action, trickRoomId, user.entity.position(), user.forward(), 1,
                        isEnding ? 0 : TRICK_ROOM_TICKS);
            }
            case "tailwind" -> {
                Vec3 direction = user.directionTo(fight.boss.entity.position());
                Vec3 pos = user.entity.position().add(direction.scale(user.halfWidth() + TAILWIND_AHEAD));
                winds.add(new Wind(action, fight.arena.moveToFloor(pos), now + TAILWIND_TICKS));
                fight.packets.showLastingEffect(action, action.id, pos, direction, TAILWIND_RADIUS, TAILWIND_TICKS);
            }
            case "lightscreen" -> lightScreenUntil = now + (long) (SCREEN_TICKS * fight.traits.getNumber(user, "screens", 1));
            case "reflect" -> reflectUntil = now + (long) (SCREEN_TICKS * fight.traits.getNumber(user, "screens", 1));
            case "safeguard" -> safeguardUntil = now + LONG_EFFECT_TICKS;
            case "mist" -> mistUntil = now + MIST_TICKS;
            case "endure" -> user.endureUntil = now + ENDURE_TICKS;
            case "focusenergy" -> {
                user.critStages = 2;
                user.critStagesUntil = now + FOCUS_ENERGY_TICKS;
            }
            case "aquaring" -> user.aquaRingUntil = now + LONG_EFFECT_TICKS;
            case "substitute" -> {
                if (user.substituteHp <= 0 && fight.damage.payHp(user, SUBSTITUTE_COST_SHARE)) {
                    user.substituteHp = user.maxHp * SUBSTITUTE_COST_SHARE;
                }
            }
            case "shedtail" -> {
                if (fight.damage.payHp(user, SHED_TAIL_COST_SHARE)) user.owner.shedTailHp = user.maxHp * SHED_TAIL_COST_SHARE;
            }
            case "curse" -> {
                if (!user.getTypes().contains(ElementalTypes.GHOST)) {
                    user.addStage(1, 1, now, CURSE_TICKS / 20.0);
                    user.addStage(2, 1, now, CURSE_TICKS / 20.0);
                    user.addStage(5, -1, now, CURSE_TICKS / 20.0);
                } else if (fight.damage.payHp(user, 0.5)) curseUntil = now + CURSE_TICKS;
            }
            case "haze" -> {
                fight.boss.clearStages();
                for (Fighter fighter : fight.fighters.values()) {
                    if (fighter.activePartner() instanceof Combatant combatant) combatant.clearStages();
                }
            }
            case "spikes", "stealthrock" -> {
                boolean isStealthRock = action.move.id.equals("stealthrock");
                traps.removeIf(trap -> trap.isStealthRock == isStealthRock);
                traps.add(new Trap(action, fight.arena.moveToFloor(fight.boss.entity.position()), now + TRAP_TICKS, isStealthRock));
            }
            case "conversion" -> {
                if (user.pokemon.getMoveSet().get(0) != null) user.changedType = user.pokemon.getMoveSet().get(0).getType();
            }
            case "teleport" -> fight.trainers.returnToTrainer(user);
            case "mindreader" -> user.sureHitUntil = now + AIM_TICKS;
            case "laserfocus" -> user.plusMoveUntil = now + AIM_TICKS;
            case "healingwish" -> user.owner.healingWishId = user.pokemon.getUuid();
            case "revivalblessing" -> fight.partners.reviveFainted(user.owner);
            case "magnetrise" -> {
                magnetRiseUser = user;
                magnetRiseUntil = now + MAGNET_RISE_TICKS;
            }
            case "wideguard", "matblock", "quickguard" -> {
                isQuickGuard = action.move.id.equals("quickguard");
                guardDirection = user.directionTo(fight.boss.entity.position());
                guardPos = user.entity.position().add(guardDirection.scale(user.halfWidth() + GUARD_AHEAD));
                guardUser = user;
                guardUntil = now + GUARD_TICKS;
                guardedAction = null;
                fight.packets.showCue(MegaFightNet.CUE_PROTECT, user, GUARD_COLOUR, GUARD_TICKS);
            }
        }
    }

    void onMoveOver(Combatant user, MoveAction action) {
        if (action.move.id.equals("healingwish") && user.pokemon.getUuid().equals(user.owner.healingWishId)) fight.damage.faint(user);
    }

    boolean applyOnHit(Combatant user, Combatant boss, ZaMoves.Move move) {
        long now = fight.tick;
        switch (move.id) {
            case "spotlight" -> startLure(user);
            case "lockon" -> user.sureHitUntil = now + AIM_TICKS;
            case "meanlook", "block", "spiderweb" -> pinBoss();
            case "disable" -> {
                if (lastBossMove == null) return false;
                disabledMove = lastBossMove;
                disabledUntil = now + DISABLE_TICKS;
                if (encoreMove == lastBossMove) encoreUntil = 0;
            }
            case "encore" -> {
                if (lastBossMove == null || isBlocked(lastBossMove)) return false;
                encoreMove = lastBossMove;
                encoreTarget = lastBossMoveTarget;
                encoreUntil = now + ENCORE_TICKS;
            }
            case "telekinesis" -> {
                if (!fight.phases.canLiftBoss()) return false;
                telekinesisUntil = now + TELEKINESIS_TICKS;
            }
            case "psychoshift" -> {
                if (user.status == 0 || !fight.traits.inflictStatus(boss, user.status, FightDamage.STATUS_SECONDS, user)) return false;
                user.status = 0;
            }
            case "purify" -> {
                if (boss.status == 0) return false;
                boss.status = 0;
                fight.damage.heal(user, user.maxHp / 2);
            }
            case "venomdrench" -> {
                return boss.status == ZaDamage.POISON;
            }
        }
        return true;
    }

    private void startLure(Combatant user) {
        lureUser = user;
        lureUntil = fight.tick + LURE_TICKS;
        fight.turns.aimAtLure(user);
    }

    @Nullable
    Combatant getLure() {
        if (lureUser != null && fight.tick < lureUntil && lureUser.isOnField()) return lureUser;
        return null;
    }

    boolean isBlocked(ZaMoves.Move move) {
        long now = fight.tick;
        if (move == disabledMove && now < disabledUntil || move.isStatus() && now < tauntUntil) return true;
        if (lastBossMove != null && move.id.equals(lastBossMove.id) && now < tormentUntil && fight.turns.bossMoves.size() > 2) return true;
        if (now < gravityUntil && leavesGround(move)) return true;
        return isBossPinned() && (move.origin == ZaMoves.ORIGIN_UNDERGROUND || move.origin == ZaMoves.ORIGIN_SKY)
                && ZaBosses.getStage(move.number) == null;
    }

    boolean isBossPinned() { return fight.tick < pinnedUntil; }

    private static boolean leavesGround(ZaMoves.Move move) {
        if (move.origin == ZaMoves.ORIGIN_SKY) return true;
        ZaBosses.Stage stage = ZaBosses.getStage(move.number);
        return stage != null && move.origin != ZaMoves.ORIGIN_UNDERGROUND && !stage.hiddenSpans().isEmpty();
    }

    ZaMoves.@Nullable Move getEncoreMove() {
        if (fight.tick < encoreUntil && !isBlocked(encoreMove)) return encoreMove;
        return null;
    }

    String getEncoreTarget() { return encoreTarget; }
    boolean isTrickRoomActive() { return fight.tick < trickRoomUntil; }
    boolean isBossLifted() { return fight.tick < telekinesisUntil; }

    boolean shouldMiss(Shot shot, Combatant target) {
        if (!shot.action.user.isBoss() || target.isBoss()) return false;
        int origin = shot.action.move.origin;
        boolean isGroundMove = shot.action.move.type == GROUND_TYPE || origin == ZaMoves.ORIGIN_USER_FLOOR
                || origin == ZaMoves.ORIGIN_TARGET_FLOOR || origin == ZaMoves.ORIGIN_UNDERGROUND;
        return target == magnetRiseUser && fight.tick < magnetRiseUntil && isGroundMove || tryGuard(shot, target.entity.position());
    }

    boolean tryGuard(Shot shot, Vec3 targetPos) {
        MoveAction action = shot.action;
        if (guardUser == null || guardedAction != null && guardedAction != action) return false;
        if (guardedAction == null) {
            if (fight.tick >= guardUntil || !guardUser.isAlive()) return false;
            if (!(isQuickGuard ? shot.rider == action.user : action.isBigMove || AreaMoves.isAreaMove(action.move))) return false;
        }
        Vec3 offset = targetPos.subtract(guardPos).multiply(1, 0, 1);
        if (offset.dot(guardDirection) > 0 || offset.length() > GUARD_RADIUS) return false;
        if (guardedAction == null) {
            guardedAction = action;
            fight.packets.showCue(MegaFightNet.CUE_PROTECT, guardUser, GUARD_COLOUR, 8);
            showBlocked(guardUser);
        }
        return true;
    }
}
