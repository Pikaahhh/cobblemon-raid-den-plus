package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;

abstract class ActView implements BossActsClient.View {
    static final class Eased {
        private final double duration;
        private double from;
        private double changedAt;
        double target;

        Eased(double duration) { this.duration = duration; }

        void set(double value, double now, boolean fresh) {
            from = fresh ? value : get(now);
            target = value;
            changedAt = now;
        }

        double get(double now) { return from + clamp01((now - changedAt) / duration) * (target - from); }
    }

    static float partialTick;
    int step;
    int userId = -1;
    double startedAt;
    double duration;
    Vec3 pos = Vec3.ZERO;
    Vec3 direction = Vec3.ZERO;

    static Vec3 getPos(MegaFightNet.Fx fx) { return new Vec3(fx.x(), fx.y(), fx.z()); }
    static Vec3 getDirection(MegaFightNet.Fx fx) { return new Vec3(fx.dx(), fx.dy(), fx.dz()); }

    static @Nullable Entity getEntity(int id) {
        Minecraft mc = Minecraft.getInstance();
        if (id < 0 || mc.level == null) return null;
        return mc.level.getEntity(id);
    }

    static Vec3 getArenaCentre(double y) {
        MegaFightNet.State state = MegaFightClient.getState();
        return new Vec3(state.wall().x(), y, state.wall().z());
    }

    @Override
    public final void handle(MegaFightNet.Fx fx) {
        userId = fx.user();
        onStep(fx, fx.target(), getPos(fx), getDirection(fx), HandFxClient.now());
    }

    void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
        startStep(nextStep, fx, pos, direction, now);
    }

    abstract void draw(GuardPen pen, double now);

    final void startStep(int nextStep, MegaFightNet.Fx fx, Vec3 pos, Vec3 direction, double now) {
        this.pos = pos;
        this.direction = direction;
        step = nextStep;
        startedAt = now;
        duration = Math.max(1, fx.ticks()) / 20.0;
    }

    final boolean updateStep(int nextStep, MegaFightNet.Fx fx, Vec3 pos, Vec3 direction, double now) {
        boolean fresh = step != nextStep;
        if (fresh) startStep(nextStep, fx, pos, direction, now);
        this.pos = pos;
        this.direction = direction;
        return fresh;
    }

    final double getProgress(double now) { return clamp01((now - startedAt) / duration); }
    @Override public void clear() { step = GuardAct.OFF; }
}
