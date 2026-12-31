package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.world.phys.Vec3;

import java.util.*;

import static dev.raiddenplus.megafight.MegaFightNet.*;

final class ObstaclesClient {
    private static final class Stand {
        int kind;
        int step;
        Vec3 pos = Vec3.ZERO;
        Vec3 direction = Vec3.ZERO;
        double height;
        double startedAt;
        double seconds;
        double wear;
        double hitAt = -1;
    }

    private static final Map<Integer, Stand> STANDS = new HashMap<>();
    private static final ActsPainter PAINTER = new ActsPainter(false);

    private ObstaclesClient() {}

    static void register() { RaidRender.addCollector(false, ObstaclesClient::submit); }
    static void clear() { STANDS.clear(); }

    static void handle(MegaFightNet.Fx fx) {
        int step = fx.flags() & STAND_STEPS;
        if (step == STAND_OFF) {
            STANDS.remove(fx.target());
            return;
        }

        Stand stand = STANDS.computeIfAbsent(fx.target(), k -> new Stand());
        if (step == STAND_WORN) {
            stand.wear = fx.grow();
            stand.hitAt = HandFxClient.now();
            return;
        }

        stand.kind = fx.flags() & ~STAND_STEPS;
        stand.step = step;
        stand.pos = ActView.getPos(fx);
        stand.direction = ActView.getDirection(fx);
        stand.height = fx.radius();
        stand.startedAt = HandFxClient.now();
        stand.seconds = Math.max(1, fx.ticks()) / 20.0;
    }

    private static void draw(GuardPen pen, int id, Stand stand, double now) {
        double age = now - stand.startedAt;
        boolean isStanding = stand.step == STAND_UP;
        switch (stand.kind & STAND_THINGS) {
            case STAND_ICICLE -> {
                if (isStanding) ObstacleFx.drawIcicle(pen, stand.pos, id, age);
                else ObstacleFx.drawBrokenIcicle(pen, stand.pos, id, age);
            }
            case STAND_ROCK -> {
                if (isStanding) ObstacleFx.drawRock(pen, stand.pos, id, age, now);
                else if (stand.step == STAND_THROWN) {
                    ObstacleFx.drawThrownRock(pen, stand.pos.add(stand.direction), stand.pos, age / stand.seconds, id, now);
                } else {
                    ObstacleFx.drawBrokenRock(pen, stand.pos, id, age, stand.step == STAND_BLOWN);
                }
            }
            default -> {
                double halfLength = Math.hypot(stand.direction.x, stand.direction.z);
                ObstacleFx.Wall wall = new ObstacleFx.Wall(stand.pos, stand.direction.x / halfLength, stand.direction.z / halfLength,
                        halfLength, stand.height, (stand.kind & STAND_HEATED) != 0, (stand.kind & STAND_FRONT) != 0);
                if (isStanding) ObstacleFx.drawWall(pen, wall, stand.wear, stand.hitAt < 0 ? 1 : now - stand.hitAt, age, now);
                else ObstacleFx.drawBrokenWall(pen, wall, age);
            }
        }
    }

    private static void submit(WorldRenderContext context) {
        if (STANDS.isEmpty() || !MegaFightClient.isActive()) return;

        double now = HandFxClient.now();
        STANDS.values().removeIf(stand -> stand.step >= STAND_BROKEN && now - stand.startedAt > ObstacleFx.BREAK_SECONDS);
        GuardPen pen = PAINTER.createPen(context);
        Vec3 cameraPos = context.camera().getPosition();
        List<Map.Entry<Integer, Stand>> furthestFirst = new ArrayList<>(STANDS.entrySet());
        furthestFirst.sort(Comparator.comparingDouble(entry -> -entry.getValue().pos.distanceToSqr(cameraPos)));

        for (Map.Entry<Integer, Stand> entry : furthestFirst) {
            try {
                draw(pen, entry.getKey(), entry.getValue(), now);
            } catch (RuntimeException e) {
                STANDS.remove(entry.getKey());
                RaidDenPlus.LOGGER.error("Mega fight: drawing what stands in the arena failed and was stopped", e);
            }
        }
        PAINTER.submit();
    }
}
