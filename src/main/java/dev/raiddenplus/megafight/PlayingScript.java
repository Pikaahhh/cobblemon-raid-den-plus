package dev.raiddenplus.megafight;

import dev.raiddenplus.maxmove.MaxMoveFx;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

final class PlayingScript {
    final HandFx.Use use;
    final double startedAt;
    private final int entityId;

    PlayingScript(String script, int moveNumber, int type, int entityId, double chargeSeconds, double now) {
        this(script, moveNumber, type, entityId, chargeSeconds, now, (long) (now * 1000) * 31 + moveNumber);
    }

    PlayingScript(String script, int moveNumber, int type, int entityId, double chargeSeconds, double now, long seed) {
        use = new HandFx.Use(script, moveNumber, type, true, false, true, seed, HandFx.getEffect(script, moveNumber, false, true));
        use.chargeSeconds = chargeSeconds;
        if (chargeSeconds <= 0) use.releaseTime = 0;
        this.entityId = entityId;
        startedAt = now;
    }

    static double[] toArray(Vec3 pos) { return new double[]{pos.x, pos.y, pos.z}; }

    HandFx.Shot addShot(double now, Vec3 pos, Vec3 direction, double radius, double lifetime, double floorY) {
        HandFx.Shot shot = new HandFx.Shot(use.shots.size() + 1, now - startedAt, toArray(pos), toArray(direction), radius, lifetime, 0,
                floorY, true);
        use.shots.add(shot);
        return shot;
    }

    boolean draw(double now, MaxMoveFx.Painter painter) {
        Entity entity = ActView.getEntity(entityId);
        if (entityId >= 0 && entity == null || now - startedAt > use.effect.getDuration(use)) return false;
        double[] lastShotPos = use.shots.isEmpty() ? new double[3] : use.shots.getLast().from;
        if (entity != null) use.user = EffectBodies.getBody(entity);
        else use.user = new MaxMoveFx.Body(lastShotPos[0], lastShotPos[1], lastShotPos[2], 1.8, 0.6);
        painter.clock = now - startedAt;
        painter.phase = 0;
        use.effect.draw(use, now - startedAt, painter);
        return true;
    }
}
