package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.stream.IntStream;

final class LiftAct extends MindAct {
    static final int WARN = 1;
    static final int LIFT = 2;
    static final int GRABBED = 3;
    static final int SLAMMED = 4;
    static final int LET_GO = 5;
    static final int MISSED = 6;

    static final int WARN_TICKS = 42;
    static final int LIFT_TICKS = 16;
    static final int HANG_TICKS = 12;
    static final int SLAM_TICKS = 4;
    static final int BETWEEN_TICKS = 12;
    static final int END_TICKS = 16;
    private static final int DISPLAY_DELAY_TICKS = 2;

    private static final int LIFT_COUNT = 3;
    private static final int SLOW_FALL_TICKS = 50;
    private static final int HELD_TICKS = LIFT_TICKS + HANG_TICKS + SLAM_TICKS + DISPLAY_DELAY_TICKS;

    static final double RING_RADIUS = 6;
    static final double LIFT_HEIGHT = 5;
    private static final double[] SLAM_DAMAGE = {32, 32, 45};

    private static final double PARTNER_DAMAGE_SCALE = 0.8;
    private static final double ROOM_TO_RINGS = 4;
    private static final double BACK_OFF_SPEED = 0.3;
    private static final ResourceLocation NO_FALL_DAMAGE = RaidDenPlus.id("megafight_lifted");

    private boolean targetsPokemon;
    private final List<Vec3> rings = new ArrayList<>();
    private final Map<Fighter, ServerPlayer> heldTrainers = new LinkedHashMap<>();
    private final Map<Combatant, Vec3> heldPokemon = new LinkedHashMap<>();
    private final Set<ServerPlayer> trainersWithoutFallDamage = new HashSet<>();
    private int liftIndex;

    LiftAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        fight.turns.onBigMoveStart();
        logMove(move);
        startWarning();
    }

    private boolean isLastLift() { return liftIndex == LIFT_COUNT - 1; }

    private void playLiftPose(String poseName, int fallbackMotion) {
        fight.packets.sendPose(boss, (isLastLift() ? "psychicboth_" : "psychic_") + poseName, fallbackMotion);
    }

    private void startWarning() {
        rings.clear();
        Fighter target = pickTarget();
        Vec3 trainerPos = positionOf(target);
        Combatant combatant = target == null ? null : target.activePartner();
        Vec3 pokemonPos = combatant == null ? null : combatant.entity.position();
        if (!isLastLift()) {
            aimedTrainer = target;
            targetsPokemon = pokemonPos != null && (trainerPos == null || fight.random.nextBoolean());
        }

        if (trainerPos != null && (isLastLift() || !targetsPokemon)) rings.add(getRingCentre(trainerPos));
        if (pokemonPos != null && (isLastLift() || targetsPokemon)) rings.add(getRingCentre(pokemonPos));
        if (rings.isEmpty()) rings.add(getArenaCentre());
        playChargeSound(move);
        playLiftPose("aim", MegaFightAnims.STATUS);
        beginPhaseAtRings(WARN, WARN_TICKS);
    }

    private Vec3 getRingCentre(Vec3 pos) { return onFloor(fight.arena.keepInArena(pos, 0.5)); }

    private void beginPhaseAtRings(int newPhase, int ticks) {
        for (int i = 0; i < rings.size(); i++) beginPhase(newPhase, rings.get(i), Vec3.ZERO, RING_RADIUS, ticks, i, 0);
    }

    private Vec3 getMiddleOfRings() {
        return rings.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / rings.size());
    }

    @Override
    boolean step() {
        if (phase != WARN || walkTo(findSpotAwayFrom(getMiddleOfRings(), getFrontLength() + ROOM_TO_RINGS), getMiddleOfRings(),
                BACK_OFF_SPEED)) {
            standFacing(getMiddleOfRings());
        }
        switch (phase) {
            case WARN -> {
                if (phaseTicks >= WARN_TICKS) grabTargets();
            }
            case LIFT -> {
                heldTrainers.values().forEach(ServerPlayer::resetFallDistance);
                heldPokemon.forEach((combatant, groundPos) -> {
                    if (combatant.isAlive()) fight.arena.moveTo(combatant, groundPos.add(0, MindShape.getLiftHeight(phaseTicks), 0));
                });
                if (phaseTicks == LIFT_TICKS + HANG_TICKS) {
                    playLiftPose("slam", MegaFightAnims.RELEASE_SPECIAL);
                    playReleaseSound(move, getMiddleOfRings());
                }
                if (phaseTicks >= HELD_TICKS) slamDown();
            }
            default -> {
                if (phaseTicks < (isLastLift() ? END_TICKS : BETWEEN_TICKS)) return false;
                if (isLastLift() || pickTarget() == null) return finish();
                liftIndex++;
                startWarning();
            }
        }
        return false;
    }

    private boolean isInRing(Vec3 pos) {
        return rings.stream().anyMatch(ring -> horizontalDistance(ring, pos) <= RING_RADIUS);
    }

    private void grabTargets() {
        playReleaseSound(move, getMiddleOfRings());
        boolean takesEveryone = isLastLift() || aimedTrainer == null;
        for (Fighter fighter : fight.fighters.values()) {
            Combatant combatant = fighter.activePartner();
            if ((takesEveryone || targetsPokemon && fighter == aimedTrainer) && combatant != null
                    && isInRing(combatant.entity.position())) {
                Vec3 pos = onFloor(combatant.entity.position());
                fight.damage.freeze(combatant, HELD_TICKS);
                heldPokemon.put(combatant, pos);
                sendPhaseOn(GRABBED, combatant.entity.getId(), pos, HELD_TICKS);
            }
            ServerPlayer player = getExposedPlayer(fighter);
            if (player == null || !takesEveryone && (targetsPokemon || fighter != aimedTrainer) || !isInRing(player.position())) continue;
            fighter.ailments.hold(TrainerStatuses.HELD, player, fight.tick, HELD_TICKS);
            setNoFallDamage(player, true);
            trainersWithoutFallDamage.add(player);
            heldTrainers.put(fighter, player);
            sendPhaseOn(GRABBED, player.getId(), onFloor(player.position()), HELD_TICKS);
        }

        boolean hasMissed = heldTrainers.isEmpty() && heldPokemon.isEmpty();
        if (!hasMissed) playLiftPose("lift", MegaFightAnims.STATUS);
        int newPhase = hasMissed ? MISSED : LIFT;
        int ticks = hasMissed ? END_TICKS : LIFT_TICKS + HANG_TICKS + SLAM_TICKS;
        beginPhaseAtRings(newPhase, ticks);
    }

    private void slamDown() {
        beginPhaseAtRings(MISSED, END_TICKS);
        Map.copyOf(heldPokemon).forEach((combatant, pos) -> {
            if (!combatant.isAlive()) return;
            fight.arena.moveTo(combatant, pos);
            combatant.aloft = false;
            sendPhaseOn(SLAMMED, combatant.entity.getId(), pos, END_TICKS);
            hitPokemon(pos, PARTNER_DAMAGE_SCALE, box -> box.intersects(combatant.getHitbox()));
        });

        heldPokemon.clear();
        // Copied because the last trainer going down drops this act
        Map.copyOf(heldTrainers).forEach((fighter, player) -> {
            if (fight.isOver) return;
            fighter.ailments.end(TrainerStatuses.HELD, fight.tick);
            if (fight.trainers.getTrainerPos(fighter) == null) return;
            sendPhaseOn(SLAMMED, player.getId(), player.position(), END_TICKS);
            hurtHeldTrainer(fighter, SLAM_DAMAGE[liftIndex], bossPos());
        });
        heldTrainers.clear();
    }

    // Only the slam should hurt them and not the fall
    private static void setNoFallDamage(ServerPlayer player, boolean isEnabled) {
        player.resetFallDistance();
        AttributeInstance fallDamage = player.getAttribute(Attributes.FALL_DAMAGE_MULTIPLIER);
        if (fallDamage == null) return;
        if (isEnabled) {
            fallDamage.addOrUpdateTransientModifier(new AttributeModifier(NO_FALL_DAMAGE, -1,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else {
            fallDamage.removeModifier(NO_FALL_DAMAGE);
        }
    }

    @Override
    List<MegaFightNet.Mark> getMarks() {
        if (phase != WARN) return List.of();
        return IntStream.range(0, rings.size()).mapToObj(i -> createRingMark(-(action.id * 64 + liftIndex * 4 + i), rings.get(i),
                rings.get(i).y, RING_RADIUS, phaseTicks, WARN_TICKS)).toList();
    }

    @Override
    void cleanUp() {
        heldTrainers.forEach((fighter, player) -> {
            fighter.ailments.end(TrainerStatuses.HELD, fight.tick);
            if (phase != LIFT || player.onGround()) return;
            sendPhaseOn(LET_GO, player.getId(), player.position(), 1);
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, true, false, false));
        });
        heldTrainers.clear();
        trainersWithoutFallDamage.forEach(player -> setNoFallDamage(player, false));
        trainersWithoutFallDamage.clear();
        heldPokemon.forEach((combatant, groundPos) -> {
            if (combatant.isAlive()) fight.arena.moveTo(combatant, groundPos);
            combatant.aloft = false;
        });
        heldPokemon.clear();
        super.cleanUp();
    }
}
