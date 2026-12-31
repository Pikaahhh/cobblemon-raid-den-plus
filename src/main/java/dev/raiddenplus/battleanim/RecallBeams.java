package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.client.CobblemonResources;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.RenderHelperKt;
import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaFx;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.IdentityHashMap;
import java.util.Map;

// Cobblemon only draws a recall beam if the Pokemon is on screen and close to the trainer, this does the rest
public final class RecallBeams {
    private static final float EXTEND_SECONDS = PokemonClientDelegate.BEAM_EXTEND_TIME;
    private static final float SHRINK_SECONDS = PokemonClientDelegate.BEAM_SHRINK_TIME;
    private static final float BEAM_SECONDS = EXTEND_SECONDS + SHRINK_SECONDS + EXTEND_SECONDS;
    private static final double COBBLEMON_RANGE = 20;
    private static final double MAX_WATCH_SECONDS = 4;

    private static final Map<PokemonEntity, Watch> WATCHES = new IdentityHashMap<>();
    private static long frame;
    private static boolean failed;

    private static final class Watch {
        final boolean hasOurTrainer;
        final double startedAt = BattleAnims.now();
        Vec3 ballPosition;
        long firstFrame = -1, cobblemonFrame = -2;

        Watch(boolean hasOurTrainer) { this.hasOurTrainer = hasOurTrainer; }
    }

    static void onFrameStart() { frame++; }

    static void startWatching(PokemonEntity pokemon, @Nullable Entity trainer, boolean hasOurTrainer) {
        if (trainer != null && pokemon.getDelegate() instanceof PokemonClientDelegate delegate && delegate.getPhaseTarget() == null) {
            delegate.setPhaseTarget(trainer);
        }
        WATCHES.put(pokemon, new Watch(hasOurTrainer));
    }

    static void setBallPosition(PokemonEntity pokemon, Vec3 position) {
        Watch watch = WATCHES.get(pokemon);
        if (watch != null) watch.ballPosition = position;
    }

    public static void markDrawnByCobblemon(PokemonEntity pokemon) {
        Watch watch = WATCHES.get(pokemon);
        if (watch != null) watch.cobblemonFrame = frame;
    }

    private static Vec3 getMiddle(PokemonEntity pokemon, PokemonClientDelegate delegate, float partialTick) {
        return pokemon.getPosition(partialTick).add(0, pokemon.getBbHeight() / 2.0 * delegate.getActiveSendoutScale(), 0);
    }

    static void draw(WorldRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (WATCHES.isEmpty() || failed || mc.level == null || mc.isPaused()) return;

        float partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
        WATCHES.forEach((pokemon, watch) -> {
            if (pokemon.isRemoved() || !isRecalling(pokemon) || !(pokemon.getDelegate() instanceof PokemonClientDelegate delegate)) return;
            if (watch.firstFrame < 0) watch.firstFrame = frame;
            if (!watch.hasOurTrainer || watch.ballPosition == null) return;
            float seconds = delegate.getSecondsSinceBeamEffectStarted();
            Vec3 middle = getMiddle(pokemon, delegate, partialTick);
            if (seconds < 0 || seconds > BEAM_SECONDS) return;
            boolean cobblemonDraws = watch.cobblemonFrame >= frame - 1 || watch.firstFrame == frame;
            if (cobblemonDraws && delegate.getPhaseTarget() != null && watch.ballPosition.distanceTo(middle) <= COBBLEMON_RANGE) return;
            drawBeam(mc.renderBuffers().bufferSource(), context.camera().getPosition(), watch.ballPosition, middle, seconds, partialTick,
                    mc.level.getGameTime());
        });
        ArenaFx.markDrawn();
    }

    public static void drawFarBeam(PokemonEntity pokemon, Vec3 from, MultiBufferSource buffers, Vec3 camera, float partialTick) {
        if (failed || !isRecalling(pokemon) || !(pokemon.getDelegate() instanceof PokemonClientDelegate delegate)) return;
        float seconds = delegate.getSecondsSinceBeamEffectStarted();
        Vec3 middle = getMiddle(pokemon, delegate, partialTick);
        if (seconds >= 0 && seconds <= BEAM_SECONDS && from.distanceTo(middle) > COBBLEMON_RANGE) {
            drawBeam(buffers, camera, from, middle, seconds, partialTick, pokemon.level().getGameTime());
        }
    }

    private static float getReach(float seconds) {
        if (seconds < EXTEND_SECONDS) return seconds / EXTEND_SECONDS;
        if (seconds < EXTEND_SECONDS + SHRINK_SECONDS) return 1f;
        return Math.max(0f, 1 - (seconds - EXTEND_SECONDS - SHRINK_SECONDS) / EXTEND_SECONDS);
    }

    private static void drawBeam(MultiBufferSource buffer, Vec3 camera, Vec3 from, Vec3 to, float seconds, float partialTick,
            long gameTime) {
        float reach = getReach(seconds);
        double length = from.distanceTo(to);
        if (length < 1e-4 || reach <= 0) return;

        PoseStack pose = new PoseStack();
        try {
            pose.translate((float) (from.x - camera.x), (float) (from.y - camera.y), (float) (from.z - camera.z));
            Vector3f direction = to.subtract(from).toVector3f().normalize();
            if (direction.y < -0.9999f) pose.mulPose(Axis.XP.rotationDegrees(180f));
            else pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, direction.x, direction.y, direction.z));
            Vector4f colour = PokemonRenderer.Companion.getRecallBeamColour();
            RenderHelperKt.renderBeaconBeam(pose, buffer, CobblemonResources.INSTANCE.getPHASE_BEAM(), partialTick, gameTime, 0f,
                    (float) (length * reach), colour.x, colour.y, colour.z, colour.w, 0.03f, 0.07f, 0.4f);
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a recall beam, so only Cobblemon's own will show", e);
        }
    }

    static void tick(Minecraft mc) {
        double now = BattleAnims.now();
        WATCHES.entrySet().removeIf(entry -> {
            PokemonEntity pokemon = entry.getKey();
            return pokemon.isRemoved() || !isRecalling(pokemon) || now - entry.getValue().startedAt > MAX_WATCH_SECONDS
                    || pokemon.getDelegate() instanceof PokemonClientDelegate delegate
                    && delegate.getSecondsSinceBeamEffectStarted() > BEAM_SECONDS + 0.1f;
        });
    }

    private static boolean isRecalling(PokemonEntity pokemon) {
        return pokemon.getEntityData().get(PokemonEntity.getBEAM_MODE()) == 3;
    }

    static void clear() { WATCHES.clear(); }
}
