package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/** Plays a battle move's sounds along with its effect. */
final class MoveSoundsClient {
    record Blow(double at, Vec3 point, Entity on) {
    }

    private static final float SAME_TIME_VOLUME = 0.4f;

    private MoveSoundsClient() {
    }

    static void used(String move, String look, Entity user, int turn, double release, double hit, List<Blow> blows,
            BiConsumer<Double, Runnable> later) {
        Map<String, MoveSounds.Cue> its = MoveSounds.of(move, look);
        if (its.isEmpty()) return;
        boolean lingers = BattleParts.LINGERS.contains(move);
        boolean hasGoSound = its.containsKey(MoveSounds.GO);
        if (turn == UserPath.GO && !lingers) {
            MoveSounds.Cue c = its.getOrDefault(MoveSounds.GO, its.get(MoveSounds.CHARGE));
            if (c != null) {
                later.accept(c.to() == MoveSounds.To.START ? Math.max(0, c.at()) : 0, () -> play(c, middle(user), user, 1));
            }
            return;
        }
        if (turn == UserPath.COME && lingers) return;
        its.forEach((slot, c) -> {
            if (slot.equals(MoveSounds.GO) || slot.equals(MoveSounds.HIT)
                    || slot.equals(MoveSounds.CHARGE) && turn == UserPath.COME && !hasGoSound)
                return;
            later.accept(Math.max(0, c.at() + switch (c.to()) {
                case START -> 0;
                case RELEASE -> release;
                case HIT -> hit;
            }), () -> play(c, middle(user), user, 1));
        });
        MoveSounds.Cue c = its.get(MoveSounds.HIT);
        double last = -1;
        if (c != null) {
            for (Blow b : blows) {
                float loudness = Math.abs(b.at - last) < 0.01 ? SAME_TIME_VOLUME : 1;
                last = b.at;
                later.accept(Math.max(0, b.at + c.at()), () -> play(c, b.point, b.on, loudness));
            }
        }
    }

    private static Vec3 middle(Entity e) {
        return e.position().add(0, e.getBbHeight() / 2, 0);
    }

    private static void play(MoveSounds.Cue c, Vec3 at, Entity by, float loudness) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || by.level() != mc.level) return;
        mc.level.playLocalSound(at.x, at.y, at.z, c.sound(), by.getSoundSource(), c.volume() * loudness, 1, false);
    }
}
