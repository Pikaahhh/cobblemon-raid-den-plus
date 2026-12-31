package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

final class LastingFx {
    private static final double LOOP_START = 0.5;
    private static final double LOOP_END = 1.6;
    private static final double FADED_OUT = 2.6;
    private static final double USER_HEIGHT = 2.6;
    private static final Map<Integer, LastingEffect> ACTIVE = new HashMap<>();

    private static final class LastingEffect {
        final HandFx.Use use;
        final boolean isTrickRoom;
        final double startTime;
        double endTime;

        LastingEffect(HandFx.Use use, boolean isTrickRoom, double startTime, double endTime) {
            this.use = use;
            this.isTrickRoom = isTrickRoom;
            this.startTime = startTime;
            this.endTime = endTime;
        }

        // -1 once it's over. Trick Room keeps repeating the part where its walls are up until it ends
        double getEffectTime(double now) {
            double time = now - startTime;
            double loopStart = use.releaseTime + LOOP_START;
            double sinceEnd = now - Math.max(endTime, startTime + use.releaseTime);
            if (!isTrickRoom) {
                return time > use.effect.getDuration(use) ? -1 : time;
            }
            if (sinceEnd > 0) {
                if (sinceEnd > FADED_OUT - LOOP_END) return -1;
                return use.releaseTime + LOOP_END + sinceEnd;
            }
            if (time < loopStart) return time;
            return loopStart + (time - loopStart) % (LOOP_END - LOOP_START);
        }
    }

    private LastingFx() {}

    static void register() {
        HandFxRenderer.EXTRAS.add(new HandFxClient.Extra() {
            @Override public boolean isActive() { return !ACTIVE.isEmpty() && MegaFightClient.isActive(); }

            @Override
            public void draw(double now, MaxMoveFx.Painter painter) {
                try {
                    ACTIVE.values().removeIf(lasting -> lasting.getEffectTime(now) < 0);
                    for (LastingEffect lasting : ACTIVE.values()) {
                        painter.clock = lasting.getEffectTime(now);
                        painter.phase = 0;
                        lasting.use.effect.draw(lasting.use, painter.clock, painter);
                    }
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.error("Mega fight: what a move left in the arena couldn't be drawn and was stopped", e);
                    clear();
                }
            }
        });
    }

    static void clear() { ACTIVE.clear(); }

    static void handle(MegaFightNet.Fx fx, HandFx.@Nullable Use partnerUse, double effectTime) {
        double now = HandFxClient.now();
        double seconds = fx.ticks() / 20.0;
        if (fx.ticks() <= 0) {
            LastingEffect previous = ACTIVE.get(fx.target());
            if (previous != null) previous.endTime = Math.min(previous.endTime, now);
            if (partnerUse != null && partnerUse.isMegaFight) partnerUse.shots.clear();
            return;
        }

        if (partnerUse == null || !partnerUse.isMegaFight) return;

        boolean isTrickRoom = partnerUse.move.equals("trickroom");
        if (isTrickRoom && partnerUse.shots.isEmpty()) return;
        HandFx.Use use = new HandFx.Use(partnerUse.move, partnerUse.moveNumber, partnerUse.type, false, false, partnerUse.isArea,
                partnerUse.seed, partnerUse.effect);
        use.isStaged = true;
        use.radius = partnerUse.radius;
        if (isTrickRoom) {
            use.chargeSeconds = use.releaseTime = partnerUse.releaseTime;
            use.loopSeconds = seconds + FADED_OUT;
            use.targetPos = partnerUse.targetPos;
            if (partnerUse.user != null) use.user = partnerUse.user;
            else use.user = new Body(fx.x(), fx.y(), fx.z(), 1.8, 0.6);
            use.shots.addAll(partnerUse.shots);
            partnerUse.shots.clear();
        } else {
            use.chargeSeconds = use.stopTime = seconds;
            use.targetPos = new double[]{fx.x() + fx.dx() * 4, fx.y(), fx.z() + fx.dz() * 4};
            use.user = new Body(fx.x(), fx.y(), fx.z(), USER_HEIGHT, 1);
        }
        use.ownBody = use.user;
        ACTIVE.put(fx.target(), new LastingEffect(use, isTrickRoom, isTrickRoom ? now - effectTime : now, now + seconds));
    }
}
