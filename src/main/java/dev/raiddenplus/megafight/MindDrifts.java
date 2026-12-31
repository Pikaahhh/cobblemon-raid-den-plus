package dev.raiddenplus.megafight;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class MindDrifts {
    static final int DRIFT_MOVED = 20;
    static final int DRIFT_GONE = 21;
    private static final int SEND_INTERVAL = 2;

    interface Touch {
        boolean onTouch(Fighter fighter, @Nullable Combatant pokemon);
    }

    private record ActiveDrift(MindShape.Drift drift, Fighter target, boolean followsPokemon, int id) {}

    private final MindAct act;
    private final double radius;
    private final double height;
    private final boolean touchesPokemon;
    private final Touch touch;
    private final List<ActiveDrift> activeDrifts = new ArrayList<>();
    private int nextId;

    MindDrifts(MindAct act, double radius, double height, boolean touchesPokemon, Touch touch) {
        this.act = act;
        this.radius = radius;
        this.height = height;
        this.touchesPokemon = touchesPokemon;
        this.touch = touch;
    }

    boolean isEmpty() { return activeDrifts.isEmpty(); }
    void clear() { activeDrifts.clear(); }

    void launch(Vec3 from, Vec3 direction, double speed, double turnDegrees, int lifetime, int fadeTicks, Fighter target,
            boolean followsPokemon) {
        ActiveDrift launched = new ActiveDrift(new MindShape.Drift(from.x, from.z, direction.x, direction.z, speed, turnDegrees, lifetime,
                fadeTicks), target, followsPokemon, nextId++ & 63);
        activeDrifts.add(launched);
        sendPosition(launched);
    }

    private Vec3 getPosition(MindShape.Drift drift) {
        return new Vec3(drift.x, act.fight.arena.getFloorY(new Vec3(drift.x, 0, drift.z)) + height, drift.z);
    }

    private void sendPosition(ActiveDrift active) {
        MindShape.Drift drift = active.drift;
        act.sendPhase(DRIFT_MOVED, getPosition(drift), new Vec3(drift.wayX * drift.speed, 0, drift.wayZ * drift.speed), radius,
                drift.lifetime - drift.age, active.id, drift.age);
    }

    void tick() {
        MegaFight fight = act.fight;
        for (Iterator<ActiveDrift> iterator = activeDrifts.iterator(); iterator.hasNext();) {
            ActiveDrift active = iterator.next();
            MindShape.Drift drift = active.drift;
            Combatant targetPokemon = active.followsPokemon ? active.target.activePartner() : null;
            Vec3 targetPos;
            if (targetPokemon != null) targetPos = targetPokemon.entity.position();
            else targetPos = fight.trainers.getTrainerPos(active.target);
            boolean isFlying;
            if (targetPos == null) isFlying = drift.step(drift.x + drift.wayX, drift.z + drift.wayZ);
            else isFlying = drift.step(targetPos.x, targetPos.z);
            Vec3 pos = getPosition(drift);
            boolean hasTouched = touchesAnyone(pos);
            if (!hasTouched && isFlying && pos.subtract(fight.wallCentre).horizontalDistance() < fight.wallRadius + 0.5) {
                if (drift.age % SEND_INTERVAL == 0) sendPosition(active);
                continue;
            }
            iterator.remove();
            act.sendPhase(DRIFT_GONE, pos, new Vec3(0, hasTouched ? 1 : 0, 0), radius, 0, active.id, 0);
        }
    }

    private boolean touchesAnyone(Vec3 pos) {
        for (Fighter fighter : act.fight.fighters.values()) {
            ServerPlayer player = act.getExposedPlayer(fighter);
            if (player == null) continue;
            if (MindAct.touches(pos, radius, player.getBoundingBox()) && touch.onTouch(fighter, null)) return true;
            Combatant combatant = touchesPokemon ? fighter.activePartner() : null;
            if (combatant != null && MindAct.touches(pos, radius, combatant.getHitbox()) && touch.onTouch(fighter, combatant)) return true;
        }
        return false;
    }
}
