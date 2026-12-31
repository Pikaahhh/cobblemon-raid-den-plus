package dev.raiddenplus.arena;

import dev.raiddenplus.PacketsClient;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.*;
import dev.raiddenplus.megafight.MegaEvolveFx;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

public final class TransformTiming {
    static final double QUICK_CUT_DELAY = 0.32;
    private static final double START_DELAY = 0.3;
    private static final double MIN_GESTURE_DELAY = 0.15;
    private static final double MAX_DYNAMAX_SECONDS = ArenaTransform.MAX_DYNAMAX_SECONDS - 0.1;
    private static final double CLOSE_UP_LEAD = 0.55;
    private static @Nullable Show currentShow;

    static final class Show {
        final TransformPackets.Transform info;
        final Gesture handGesture;
        final double receivedAt;
        final double releaseDelay;
        final double minHoldSeconds;
        double gestureStart;
        double holdSeconds;
        double effectStart;
        double endTime;
        boolean hasGestured;
        boolean hasPlayedMega;

        Show(TransformPackets.Transform info, double now) {
            this.info = info;
            receivedAt = now;
            handGesture = Gestures.fromKind(info.isQuick() ? Gestures.MEGA_RING : info.kind());
            if (info.isQuick()) {
                releaseDelay = 0.45;
            } else {
                double untilShown = 0;
                if (isDynamax()) untilShown = DynamaxFx.SECONDS_TO_BURST;
                else if (info.waitsForItem()) untilShown = TransformStreaks.FLIGHT_SECONDS;
                releaseDelay = handGesture.releaseAt() + untilShown;
            }

            if (!info.waitsForItem() || info.isQuick()) minHoldSeconds = 0;
            else if (info.kind() == TransformPackets.MEGA) minHoldSeconds = 0.60;
            else minHoldSeconds = 0.25;
            effectStart = gestureStart = now;
            if (isTimed()) {
                effectStart = now + (START_DELAY + releaseDelay + minHoldSeconds);
                gestureStart = effectStart - releaseDelay - minHoldSeconds;
                if (info.waitsForItem()) holdSeconds = minHoldSeconds;
            }
            endTime = computeEndTime();
        }

        boolean isDynamax() { return info.kind() == TransformPackets.DYNAMAX; }
        boolean isTimed() { return info.waitsForItem() || isDynamax(); }
        double getCloseUpStart() { return Math.max(receivedAt, gestureStart - CLOSE_UP_LEAD); }
        double getRaisedTime() { return gestureStart + handGesture.holdAt(); }
        double getReleaseTime() { return gestureStart + holdSeconds + handGesture.releaseAt(); }
        double getBurstTime() { return gestureStart + DynamaxGesture.RELEASE + DynamaxFx.SECONDS_TO_BURST; }

        double computeEndTime() {
            if (isDynamax()) {
                return Math.min(effectStart + DynamaxFx.EMERGE_SECONDS + DynamaxFx.SECONDS_AFTER, receivedAt + MAX_DYNAMAX_SECONDS);
            }
            double revealTime = effectStart + info.revealDelay();
            if (info.isQuick()) return revealTime + 2.2;
            double secondsAfter = 1.5;
            if (info.kind() == TransformPackets.MEGA) secondsAfter = 2.0;
            else if (info.kind() == TransformPackets.TERA) secondsAfter = 1.4;
            double latestEnd = Math.max(revealTime + secondsAfter, effectStart + EffectSizes.getSeconds(info.kind(), info.item()));
            if (info.waitsForItem()) return latestEnd;
            return Math.min(latestEnd, receivedAt + MAX_DYNAMAX_SECONDS);
        }
    }

    static double now() { return System.nanoTime() / 1e9; }

    static @Nullable Entity getEntity(int id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || id < 0) return null;
        return mc.level.getEntity(id);
    }

    static @Nullable Show getCurrent() {
        Show show = currentShow;
        if (show != null && now() < show.endTime) return show;
        return null;
    }

    static void start(TransformPackets.Transform info) {
        double now = now();
        Show show = new Show(info, now);
        currentShow = show;
        ArenaFx.hasFailed = false;
        if (show.isDynamax()) DynamaxShow.start(show);
        if (PacketsClient.canSend(TransformPackets.TransformAnswer.TYPE)) {
            PacketDistributor.sendToServer(new TransformPackets.TransformAnswer(info.token(),
                    (float) ((info.waitsForItem() ? show.effectStart : show.endTime) - now)));
        }
        update();
    }

    static void followPlan(TransformPackets.TransformPlan plan) {
        Show show = currentShow;
        if (show == null || show.info.token() != plan.token()) return;

        double now = now();
        double plannedTime = show.receivedAt + plan.delay();
        if (!show.info.waitsForItem()) {
            if (plannedTime >= show.endTime - 0.05) return;
            if (show.isDynamax() && !show.hasGestured) {
                double delay = Math.max(now - show.gestureStart, plannedTime - show.endTime);
                show.gestureStart += delay;
                show.effectStart += delay;
                show.endTime = plannedTime;
            } else {
                double settledAt = now;
                if (show.isDynamax()) settledAt = show.effectStart + DynamaxFx.EMERGE_SECONDS + DynamaxFx.SETTLED_AT;
                show.endTime = Math.max(Math.max(now, plannedTime), settledAt);
            }
            return;
        }

        if (Math.abs(plannedTime - show.effectStart) < 0.04) return;
        show.effectStart = plannedTime;
        double latestGesture = plannedTime - show.releaseDelay;
        if (!show.hasGestured) {
            show.gestureStart = Math.max(now, Math.min(Math.max(show.receivedAt + MIN_GESTURE_DELAY, latestGesture - show.minHoldSeconds),
                    latestGesture));
        }

        show.holdSeconds = Math.max(0, plannedTime - show.gestureStart - show.releaseDelay);
        if (show.hasGestured) BattleAnims.changeHold(show.info.trainer(), show.holdSeconds);
        show.endTime = show.computeEndTime();
    }

    static void update() {
        Show show = currentShow;
        if (show == null) return;

        TransformPackets.Transform info = show.info;
        double now = now();
        if (!show.hasGestured && now >= show.gestureStart) {
            show.hasGestured = true;
            BattleAnims.startGesture(info.trainer(), info.pokemon(), info.isQuick() ? Gestures.MEGA_RING : info.kind(), show.holdSeconds,
                    info.item(), info.wrist(), info.drawsBracelet(), info.behindTrainer() != null);
            if (info.isQuick()) MegaEvolveFx.addRing(info.trainer(), info.pokemon(), info.wrist(), show.holdSeconds);
        }

        if (info.isQuick() && !show.hasPlayedMega && now >= show.effectStart) {
            show.hasPlayedMega = true;
            MegaEvolveFx.play(info.pokemon());
        }
        ShowSounds.update(show, now);
        if (now >= show.endTime) currentShow = null;
    }

    static void clear() {
        currentShow = null;
        ShowSounds.clear();
        DynamaxShow.clear();
    }
}
