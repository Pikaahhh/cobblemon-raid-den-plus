package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaFx;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Mega Evolution in a Mega fight and in battles, timed like the quick one in Legends Z-A. */
public final class MegaEvolveFx {
    private static final int LATE = 8;
    private static final double LARGEST = 4.5;
    private static final double SHELL = 1.2;

    private static final class Play {
        final int pokemon;
        final double start;
        double[] plain, mega;
        int next;
        final List<Going> storms = new ArrayList<>();

        Play(int pokemon, double start) {
            this.pokemon = pokemon;
            this.start = start;
        }

        double frame() {
            return (now() - start) * 30;
        }
    }

    private record Going(ParticleStorm storm, double gone) {
        void end() {
            storm.setStopped(true);
            for (SnowstormParticle particle : List.copyOf(storm.getParticles())) {
                particle.remove();
            }
        }
    }

    private static final class Ring {
        final int trainer, pokemon, wrist;
        final double start;
        Vec3 at, to;

        Ring(int trainer, int pokemon, int wrist, double start) {
            this.trainer = trainer;
            this.pokemon = pokemon;
            this.wrist = wrist;
            this.start = start;
        }
    }

    private static final List<Play> PLAYS = new ArrayList<>();
    private static final List<Ring> RINGS = new ArrayList<>();
    private static final MegaEvolveScene SCENE = new MegaEvolveScene();
    private static final ResourceLocation TEXTURE = ResourceLocation.parse(MegaEvolveScene.TEXTURE);
    private static boolean warned, failed;

    private MegaEvolveFx() {
    }

    static void register() {
        WorldRenderEvents.LAST.register(MegaEvolveFx::draw);
    }

    private static double now() {
        return MegaFightClock.millis() / 1000.0;
    }

    public static void play(int pokemon) {
        for (Iterator<Play> it = PLAYS.iterator(); it.hasNext();) {
            Play p = it.next();
            if (p.pokemon != pokemon) continue;
            drop(p);
            it.remove();
        }
        PLAYS.add(new Play(pokemon, now()));
    }

    public static void ring(int trainer, int pokemon, int wrist, double late) {
        RINGS.removeIf(r -> r.trainer == trainer);
        RINGS.add(new Ring(trainer, pokemon, wrist, now() + late));
    }

    static void clear() {
        PLAYS.forEach(MegaEvolveFx::drop);
        PLAYS.clear();
        RINGS.clear();
    }

    private static void drop(Play p) {
        p.storms.forEach(Going::end);
        p.storms.clear();
    }

    static void tick() {
        if (PLAYS.isEmpty() && RINGS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        RINGS.removeIf(r -> (now() - r.start) * 30 > MegaEvolveScene.END || mc.level.getEntity(r.trainer) == null);
        for (Iterator<Play> it = PLAYS.iterator(); it.hasNext();) {
            Play p = it.next();
            double f = p.frame();
            PokemonEntity mon = there(mc, p);
            if (mon == null) {
                drop(p);
                it.remove();
                continue;
            }
            while (p.next < MegaEvolveScene.PARTS.size() && MegaEvolveScene.PARTS.get(p.next).at() <= f) {
                spawn(mc, p, mon, MegaEvolveScene.PARTS.get(p.next++));
            }
            p.storms.removeIf(g -> {
                if (f < g.gone) return false;
                g.end();
                return true;
            });
            if (f >= MegaEvolveScene.END) it.remove();
        }
    }

    private static @Nullable PokemonEntity there(Minecraft mc, Play p) {
        return mc.level != null && mc.level.getEntity(p.pokemon) instanceof PokemonEntity mon && !mon.isRemoved() && mon.getHealth() > 0
                ? mon
                : null;
    }

    private static void spawn(Minecraft mc, Play p, PokemonEntity mon, MegaEvolveScene.Part which) {
        String part = which.name();
        try {
            BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(id(part));
            if (effect == null) {
                if (!warned) {
                    RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown's particle effect {} isn't loaded, so Mega Evolution shows less",
                            id(part));
                }
                warned = true;
                return;
            }
            List<ParticleStorm> made = ParticleStorm.Companion.createAtEntity(mc.level, effect, mon, List.of("root"));
            for (ParticleStorm storm : made) {
                storm.spawn();
            }
            for (ParticleStorm storm : made) {
                p.storms.add(new Going(storm, which.gone()));
            }
        } catch (RuntimeException | LinkageError e) {
            if (!warned) {
                RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown's Mega Evolution effect couldn't play ({})", part, e);
            }
            warned = true;
        }
    }

    static ResourceLocation id(String part) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", "mega_evolution_" + part);
    }

    private static @Nullable Play of(@Nullable Entity e) {
        if (e == null || PLAYS.isEmpty()) return null;
        for (Play p : PLAYS) {
            if (p.pokemon == e.getId()) return there(Minecraft.getInstance(), p) == null ? null : p;
        }
        return null;
    }

    public static float light(Entity e) {
        Play p = of(e);
        return p == null ? 0 : (float) MegaEvolveScene.light(p.frame());
    }

    public static float edge(Entity e) {
        Play p = of(e);
        return p == null ? 0 : (float) MegaEvolveScene.edge(p.frame());
    }

    public static boolean hides(Entity e) {
        Play p = of(e);
        if (p == null) return false;
        double f = p.frame();
        return f >= MegaEvolveScene.HIDE && (f < MegaEvolveScene.BURST || f < MegaEvolveScene.BURST + LATE && !mega((PokemonEntity) e));
    }

    private static boolean mega(PokemonEntity e) {
        for (String aspect : e.getExposedAspects()) {
            if (aspect.substring(aspect.indexOf('=') + 1).startsWith("mega")) return true;
        }
        return false;
    }

    static Vec3 shake() {
        Minecraft mc = Minecraft.getInstance();
        if (PLAYS.isEmpty() || mc.player == null) return Vec3.ZERO;
        for (Play p : PLAYS) {
            PokemonEntity mon = there(mc, p);
            if (mon == null || !mc.player.getUUID().equals(mon.getOwnerUUID())) continue;
            double f = p.frame();
            double k = MegaEvolveScene.shake(f);
            double t = f / 30 * 2 * Math.PI * MegaEvolveScene.shakes(f);
            return new Vec3(Math.sin(t) * k, Math.sin(t * 1.37 + 1.1) * k, Math.cos(t * 0.83) * k * 0.5);
        }
        return Vec3.ZERO;
    }

    private static void draw(WorldRenderContext ctx) {
        if (PLAYS.isEmpty() && RINGS.isEmpty() || failed) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        try {
            float partial = ctx.tickCounter().getGameTimeDeltaPartialTick(false);
            Vec3 cam = ctx.camera().getPosition();
            SCENE.begin(new double[]{cam.x, cam.y, cam.z});
            for (Play p : PLAYS) {
                double f = p.frame();
                PokemonEntity mon = f < MegaEvolveScene.RING ? null : there(mc, p);
                if (mon == null) continue;
                if (p.plain == null) p.plain = shell(mon, partial);
                if (p.mega == null && f >= MegaEvolveScene.BURST && mega(mon)) p.mega = shell(mon, partial);
                double[] s = f >= MegaEvolveScene.BURST && p.mega != null ? p.mega : p.plain;
                Vec3 at = UserMoves.at(mon, partial);
                SCENE.draw(f, new MegaEvolveScene.Mon(at.x, at.y + s[0], at.z, s[1], at.y + 1,
                        SHELL * Math.max(1, Math.max(mon.getBbWidth(), mon.getBbHeight())), p.pokemon & 255));
            }
            for (Ring r : RINGS) {
                double f = (now() - r.start) * 30;
                if (f < MegaEvolveScene.RING) continue;
                if (r.at == null) {
                    r.at = ArenaFx.wrist(r.trainer, r.pokemon, r.wrist);
                    if (r.at == null) continue;
                    Entity mon = mc.level.getEntity(r.pokemon);
                    r.to = mon == null ? new Vec3(0, 0, 1) : mon.position().add(0, mon.getBbHeight() * 0.6, 0).subtract(r.at);
                }
                SCENE.ring(f, r.at.x, r.at.y, r.at.z, new double[]{r.to.x, r.to.y, r.to.z}, r.trainer & 255);
            }
            SCENE.end();
            for (int i = 0; i < MegaEvolveScene.BATCHES; i++) {
                EntranceFx.Batch b = SCENE.batches[i];
                if (b.n > 0) {
                    RaidRender.over(
                            RaidRender.texColor("mega_evolve_light", TEXTURE,
                                    MegaEvolveScene.ADDED[i] ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, false),
                            to -> corners(b, to));
                }
            }
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't draw Mega Evolution, so its light is turned off", e);
        }
    }

    private static void corners(EntranceFx.Batch b, VertexConsumer to) {
        for (int k = 0; k < b.n; k++) {
            to.addVertex(b.at[k * 5], b.at[k * 5 + 1], b.at[k * 5 + 2]).setUv(b.at[k * 5 + 3], b.at[k * 5 + 4]).setColor(b.colour[k]);
        }
    }

    private static double[] shell(PokemonEntity mon, float partial) {
        double low = 0;
        double high = Math.max(0.4, mon.getBbHeight());
        double wide = mon.getBbWidth();
        BodyShape shape = BodyShape.of(mon, partial);
        if (shape != null) {
            double[] b = shape.bounds();
            low = b[1];
            high = b[4];
            wide = Math.max(b[3] - b[0], b[5] - b[2]);
        }
        double tall = Math.max(0.3, high - low);
        return new double[]{(low + high) / 2, Math.min(LARGEST, Math.max(0.7, 0.62 * Math.max(tall, Math.min(wide, 1.5 * tall))))};
    }
}
