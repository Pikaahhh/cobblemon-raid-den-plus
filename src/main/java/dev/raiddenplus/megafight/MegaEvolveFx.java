package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaFx;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class MegaEvolveFx {
    private static final int MEGA_DELAY_FRAMES = 8; // The Mega can take a bit to show up on the client
    private static final double MAX_SHELL_RADIUS = 4.5;
    private static final double BURST_SHELL_SCALE = 1.2;

    private static final class Ring {
        final int trainerId;
        final int pokemonId;
        final int wrist;
        final double startSeconds;
        Vec3 wristPos;
        Vec3 toPokemon;

        Ring(int trainerId, int pokemonId, int wrist, double startSeconds) {
            this.trainerId = trainerId;
            this.pokemonId = pokemonId;
            this.wrist = wrist;
            this.startSeconds = startSeconds;
        }

        double getFrame() { return (StormShow.getSeconds() - startSeconds) * 30; }
    }

    private static final StormShow SHOW = new StormShow(MegaEvolveScene.EFFECT_PARTS, MegaEvolveScene.END_FRAME, 30,
            MegaEvolveFx::startEffect);
    private static final List<Ring> RINGS = new ArrayList<>();
    private static final MegaEvolveScene SCENE = new MegaEvolveScene();
    private static boolean hasWarned;
    private static boolean drawFailed;

    static void register() { WorldRenderEvents.LAST.register(MegaEvolveFx::render); }
    public static void play(int pokemonId) { SHOW.play(pokemonId); }

    public static void addRing(int trainerId, int pokemonId, int wrist, double delaySeconds) {
        RINGS.removeIf(ring -> ring.trainerId == trainerId);
        RINGS.add(new Ring(trainerId, pokemonId, wrist, StormShow.getSeconds() + delaySeconds));
    }

    static void clear() {
        SHOW.clear();
        RINGS.clear();
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        RINGS.removeIf(ring -> ring.getFrame() > MegaEvolveScene.END_FRAME || mc.level.getEntity(ring.trainerId) == null);
        SHOW.tick();
        if (SHOW.plays.isEmpty() && RINGS.isEmpty()) drawFailed = false;
    }

    static void startEffect(LivingEntity pokemon, String effectName, Consumer<ParticleStorm> onStarted) {
        ResourceLocation id = getEffectId(effectName);
        try {
            if (StormShow.startEffect(pokemon, id, "root", onStarted)) return;
            if (!hasWarned) {
                RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown's particle effect {} isn't loaded, so Mega Evolution shows less", id);
            }
        } catch (RuntimeException | LinkageError e) {
            if (!hasWarned) RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown's Mega Evolution effect couldn't play ({})", effectName, e);
        }
        hasWarned = true;
    }

    static ResourceLocation getEffectId(String effectName) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", "mega_evolution_" + effectName);
    }

    public static float getLight(Entity entity) {
        StormShow.Play play = SHOW.getPlay(entity);
        if (play == null) return 0;
        return (float) MegaEvolveScene.getLight(play.getAge());
    }

    public static float getEdgeLight(Entity entity) {
        StormShow.Play play = SHOW.getPlay(entity);
        if (play == null) return 0;
        return (float) MegaEvolveScene.getEdgeLight(play.getAge());
    }

    public static boolean shouldHide(Entity entity) {
        StormShow.Play play = SHOW.getPlay(entity);
        if (play == null) return false;
        double frame = play.getAge();
        return frame >= MegaEvolveScene.HIDE_FRAME
                && (frame < MegaEvolveScene.BURST_FRAME || frame < MegaEvolveScene.BURST_FRAME + MEGA_DELAY_FRAMES
                && !isMega((PokemonEntity) entity));
    }

    private static boolean isMega(PokemonEntity entity) {
        return entity.getExposedAspects().stream()
                .anyMatch(aspect -> aspect.equals("primal") || aspect.substring(aspect.indexOf('=') + 1).startsWith("mega"));
    }

    static Vec3 getCameraShake() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return Vec3.ZERO;
        for (StormShow.Play play : SHOW.plays) {
            PokemonEntity pokemon = play.getPokemon();
            if (pokemon == null || !mc.player.getUUID().equals(pokemon.getOwnerUUID())) continue;
            double frame = play.getAge();
            double strength = MegaEvolveScene.getShakeStrength(frame);
            double angle = frame / 30 * 2 * Math.PI * (frame < 20 ? 20 : 10);
            return new Vec3(Math.sin(angle) * strength, Math.sin(angle * 1.37 + 1.1) * strength, Math.cos(angle * 0.83) * strength * 0.5);
        }
        return Vec3.ZERO;
    }

    private static void render(WorldRenderContext context) {
        if (SHOW.plays.isEmpty() && RINGS.isEmpty() || drawFailed || Minecraft.getInstance().level == null) return;
        try {
            SCENE.begin(ScenePen.toArray(context.camera().getPosition()));
            for (StormShow.Play play : SHOW.plays) drawShell(play, context.tickCounter().getGameTimeDeltaPartialTick(false));
            RINGS.forEach(MegaEvolveFx::drawRing);
            SCENE.sortSquares();
            SCENE.glow.draw("mega_evolve_light", ScenePen.TEXTURE, RaidRender.Blend.LIGHTNING, 1);
            SCENE.pixels.draw("mega_evolve_light", ScenePen.TEXTURE, RaidRender.Blend.TRANSLUCENT, 1);
        } catch (RuntimeException e) {
            drawFailed = true;
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't draw Mega Evolution, so its light is turned off", e);
        }
    }

    private static void drawShell(StormShow.Play play, float partial) {
        double frame = play.getAge();
        PokemonEntity pokemon = frame < MegaEvolveScene.RING_FRAME ? null : play.getPokemon();
        if (pokemon == null) return;
        if (play.normalShell == null) play.normalShell = measureShell(pokemon, partial);
        if (play.megaShell == null && frame >= MegaEvolveScene.BURST_FRAME && isMega(pokemon)) {
            play.megaShell = measureShell(pokemon, partial);
        }
        double[] shell = play.megaShell == null ? play.normalShell : play.megaShell;
        Vec3 pos = UserMoves.getDrawnPos(pokemon, partial);
        SCENE.draw(frame, new MegaEvolveScene.Mon(pos.x, pos.y + shell[0], pos.z, shell[1], pos.y + 1,
                BURST_SHELL_SCALE * Math.max(1, Math.max(pokemon.getBbWidth(), pokemon.getBbHeight())), play.entityId & 255));
    }

    private static double[] measureShell(PokemonEntity pokemon, float partial) {
        BodyShape shape = BodyShape.capture(pokemon, partial);
        double[] bounds;
        if (shape == null) bounds = new double[]{0, 0, 0, pokemon.getBbWidth(), Math.max(0.4, pokemon.getBbHeight()), 0};
        else bounds = shape.getBounds();
        double width = Math.max(bounds[3] - bounds[0], bounds[5] - bounds[2]);
        double height = Math.max(0.3, bounds[4] - bounds[1]);
        return new double[]{(bounds[1] + bounds[4]) / 2,
                Math.min(MAX_SHELL_RADIUS, Math.max(0.7, 0.62 * Math.max(height, Math.min(width, 1.5 * height))))};
    }

    private static void drawRing(Ring ring) {
        double frame = ring.getFrame();
        if (frame < MegaEvolveScene.RING_FRAME) return;
        if (ring.wristPos == null) {
            ring.wristPos = ArenaFx.getWristPos(ring.trainerId, ring.pokemonId, ring.wrist);
            if (ring.wristPos == null) return;
            Entity pokemon = Minecraft.getInstance().level.getEntity(ring.pokemonId);
            if (pokemon == null) ring.toPokemon = new Vec3(0, 0, 1);
            else ring.toPokemon = pokemon.position().add(0, pokemon.getBbHeight() * 0.6, 0).subtract(ring.wristPos);
        }
        SCENE.drawRing(frame, ring.wristPos.x, ring.wristPos.y, ring.wristPos.z, ScenePen.toArray(ring.toPokemon), ring.trainerId & 255);
    }
}
