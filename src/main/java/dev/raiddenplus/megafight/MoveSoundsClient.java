package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

final class MoveSoundsClient {
    record Hit(double seconds, Vec3 point, Entity target) {}

    private static final float SAME_TIME_VOLUME = 0.4f;

    private MoveSoundsClient() {}

    static void playMoveSounds(String move, String look, Entity user, int turn, double releaseSeconds, double hitSeconds, List<Hit> hits,
            BiConsumer<Double, Runnable> scheduler) {
        Map<String, MoveSounds.Cue> cues = MoveSounds.getCues(move, look);
        boolean lingers = BattleParts.DELAYED_EFFECTS.contains(move);
        boolean comesBack = turn == UserPath.COME_ONLY;
        if (cues.isEmpty() || comesBack && lingers) return;

        if (turn == UserPath.GO_ONLY && !lingers) {
            MoveSounds.Cue goCue = cues.getOrDefault(MoveSounds.GO, cues.get(MoveSounds.CHARGE));
            if (goCue != null) {
                scheduler.accept(goCue.countedFrom() == MoveSounds.CountedFrom.START ? Math.max(0, goCue.delaySeconds()) : 0,
                        () -> play(goCue, user));
            }
            return;
        }

        cues.forEach((slot, goCue) -> {
            boolean alreadyPlayed = slot.equals(MoveSounds.CHARGE) && comesBack && !cues.containsKey(MoveSounds.GO);
            if (slot.equals(MoveSounds.GO) || slot.equals(MoveSounds.HIT) || alreadyPlayed) return;
            scheduler.accept(Math.max(0, goCue.delaySeconds() + switch (goCue.countedFrom()) {
                case START -> 0;
                case RELEASE -> releaseSeconds;
                case HIT -> hitSeconds;
            }), () -> play(goCue, user));
        });

        MoveSounds.Cue hitCue = cues.get(MoveSounds.HIT);
        double previousSeconds = -1;
        for (Hit hit : hitCue == null ? List.<Hit>of() : hits) {
            float loudness = Math.abs(hit.seconds - previousSeconds) < 0.01 ? SAME_TIME_VOLUME : 1;
            previousSeconds = hit.seconds;
            scheduler.accept(Math.max(0, hit.seconds + hitCue.delaySeconds()), () -> play(hitCue, hit.point, hit.target, loudness));
        }
    }

    private static void play(MoveSounds.Cue cue, Entity source) {
        play(cue, source.position().add(0, source.getBbHeight() / 2, 0), source, 1);
    }

    private static void play(MoveSounds.Cue cue, Vec3 pos, Entity source, float loudness) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && source.level() == mc.level) {
            mc.level.playLocalSound(pos.x, pos.y, pos.z, cue.sound(), source.getSoundSource(), cue.volume() * loudness, 1, false);
        }
    }
}
