package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.particle.ParticleStorm;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

import java.util.*;

final class OldMegaEvolveFx {
    private static final double REVEAL_SECONDS = MegaFightTags.OLD_MEGA_REVEAL_TICKS / 20.0;
    private static final double END_SECONDS = REVEAL_SECONDS + 1.30;
    private static final double NEVER = 99;

    // Once it stops, any particles it already made stay until they get removed
    private record Part(String name, double startsAt, double stopsAt, double removedAt) {
        Part(String name, double startsAt) { this(name, startsAt, NEVER, NEVER); }
    }

    private static final List<Part> PARTS = List.of(new Part("buildup", 0, 1, REVEAL_SECONDS - 0.15),
            new Part("sphere1", 0.30, 1, REVEAL_SECONDS - 0.15), new Part("trail", 0.30, REVEAL_SECONDS - 0.25, REVEAL_SECONDS - 0.15),
            new Part("inward_godrays", 0.35, 0.95, NEVER), new Part("sphere2", 0.95, REVEAL_SECONDS - 0.20, REVEAL_SECONDS),
            new Part("sphere3", REVEAL_SECONDS - 0.60), new Part("outward_godrays", REVEAL_SECONDS - 0.60),
            new Part("bursttrail", REVEAL_SECONDS - 0.25), new Part("burst2", REVEAL_SECONDS - 0.25),
            new Part("scythe1", REVEAL_SECONDS - 0.10), new Part("scythe2", REVEAL_SECONDS - 0.10),
            new Part("scythe3", REVEAL_SECONDS - 0.10), new Part("sparkleburst", REVEAL_SECONDS - 0.10),
            new Part("dust", REVEAL_SECONDS - 0.10), new Part("disc", REVEAL_SECONDS - 0.10), new Part("disc1", REVEAL_SECONDS - 0.10),
            new Part("disc2", REVEAL_SECONDS - 0.10), new Part("disc3", REVEAL_SECONDS - 0.10), new Part("disc4", REVEAL_SECONDS - 0.10),
            new Part("endtrail", REVEAL_SECONDS - 0.10), new Part("icon", END_SECONDS));

    private static final class PlayingEffect {
        final int entityId;
        final double startedAt = StormShow.getSeconds();
        final Map<Part, List<ParticleStorm>> storms = new HashMap<>();
        double previousAge = -1;

        PlayingEffect(int entityId) { this.entityId = entityId; }
        void endStorms() { storms.values().forEach(partStorms -> partStorms.forEach(StormShow::endStorm)); }
        boolean hasJustReached(double seconds, double age) { return previousAge < seconds && age >= seconds; }

        boolean update(double now) {
            double age = now - startedAt;
            if (!(Minecraft.getInstance().level.getEntity(entityId) instanceof LivingEntity pokemon) || pokemon.isRemoved()
                    || age > END_SECONDS + 0.5) {
                return true;
            }

            for (Part part : PARTS) {
                if (hasJustReached(part.startsAt, age)) {
                    MegaEvolveFx.startEffect(pokemon, part.name, storms.computeIfAbsent(part, k -> new ArrayList<>())::add);
                }
            }
            storms.forEach((part, partStorms) -> {
                if (hasJustReached(part.stopsAt, age)) partStorms.forEach(storm -> storm.setStopped(true));
                if (hasJustReached(part.removedAt, age)) partStorms.forEach(StormShow::endStorm);
            });
            previousAge = age;
            return age >= END_SECONDS;
        }
    }

    private static final List<PlayingEffect> PLAYING = new ArrayList<>();

    static void play(int entityId) {
        for (PlayingEffect play : PLAYING) if (play.entityId == entityId) play.endStorms();
        PLAYING.removeIf(play -> play.entityId == entityId);
        PLAYING.add(new PlayingEffect(entityId));
        tick();
    }

    static void clear() {
        PLAYING.forEach(PlayingEffect::endStorms);
        PLAYING.clear();
    }

    static void tick() {
        if (Minecraft.getInstance().level == null) clear();
        double now = StormShow.getSeconds();
        PLAYING.removeIf(play -> play.update(now));
    }
}
