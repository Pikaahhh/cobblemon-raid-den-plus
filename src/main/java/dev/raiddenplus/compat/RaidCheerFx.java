package dev.raiddenplus.compat;

import com.bedrockk.molang.runtime.MoLangRuntime;
import com.bedrockk.molang.runtime.value.DoubleValue;
import com.cobblemon.mod.common.api.molang.MoLangFunctions;
import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.ClientMoLangFunctions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.MatrixWrapper;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.List;

import static com.cobblemon.mod.common.util.MiscUtilsKt.cobblemonResource;

final class RaidCheerFx {
    private static final double PANE_WIDTH = 1.25;
    private static final double PANE_HEIGHT = 5 / 3.0;
    private static final double PANE_GAP = 0.06;
    private static final double PANE_AHEAD = 0.5;
    private static final int MAX_PANES = 4;

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RaidMaxCheer.Effect.TYPE, (payload, context) -> playEffect(context.client(), payload));
    }

    private static void playEffect(Minecraft mc, RaidMaxCheer.Effect payload) {
        if (mc.level == null) return;

        String kind = payload.kind();
        for (int id : payload.entityIds()) {
            Entity target = mc.level.getEntity(id);
            if (target == null || target.isRemoved()) continue;
            try {
                if (kind.equals("reflect") || kind.equals("lightscreen")) spawnWall(mc.level, target, kind);
                else spawnParticles(mc.level, RaidDenPlus.id("cheer_" + (kind.equals("status") ? "cure" : kind)), target,
                        target.position(), target);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't show the cheer effect {}", kind, e);
            }
        }

        mc.getSoundManager().play(switch (kind) {
            case "heal" -> createSound("block.healing_machine.active", 1f);
            case "status" -> createSound("item.medicine.spray.use", 1f);
            case "lightscreen" -> createSound("move.lightscreen.actor", 1f);
            case "reflect" -> createSound("move.lightscreen.actor", 0.8f);
            case "feeble" -> SimpleSoundInstance.forUI(SoundEvents.FIRE_EXTINGUISH, 1.5f, 0.25f);
            default -> createSound("status.up.actor", 1f);
        });
    }

    private static SimpleSoundInstance createSound(String name, float pitch) {
        return SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(cobblemonResource(name)), pitch, 1f);
    }

    // Every pane is the same size so big Pokemon need a few of them
    private static void spawnWall(ClientLevel level, Entity target, String move) {
        double width = target.getBbWidth(), height = target.getBbHeight();
        int columns = Mth.clamp((int) Math.round(width / PANE_WIDTH), 1, MAX_PANES);
        int rows = Mth.clamp((int) Math.round(height / PANE_HEIGHT), 1, MAX_PANES);
        Vec3 forward = Vec3.directionFromRotation(0, target instanceof PokemonEntity pokemon ? pokemon.yBodyRot : target.getYRot());
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        Vec3 middle = target.position().add(forward.scale(Math.max(0, width / 2 + 0.15 - PANE_AHEAD)))
                .add(0, Math.max(height / 2, rows * PANE_HEIGHT / 2 + 0.05), 0);
        for (int i = 0; i < columns; i++) {
            for (int j = 0; j < rows; j++) {
                Vec3 pos = middle.add(right.scale((i - (columns - 1) / 2.0) * (PANE_WIDTH + PANE_GAP)))
                        .add(0, (j - (rows - 1) / 2.0) * (PANE_HEIGHT + PANE_GAP), 0);
                spawnParticles(level, cobblemonResource(move + "_actor"), null, pos, target);
                spawnParticles(level, cobblemonResource(move + "_actoreffect"), null, pos, target);
            }
        }
    }

    private static void spawnParticles(ClientLevel level, ResourceLocation id, @Nullable Entity sizedEntity, Vec3 pos, Entity facing) {
        BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
        if (effect == null) return;
        MatrixWrapper position = new MatrixWrapper().updatePosition(pos);
        MatrixWrapper matrix = effect.getEmitter().getSpace().initializeEmitterMatrix(getRootMatrix(facing), position);
        MoLangRuntime runtime = ClientMoLangFunctions.INSTANCE.setupClient(MoLangFunctions.INSTANCE.setup(new MoLangRuntime()));
        if (sizedEntity == null) {
            for (String size : List.of("entity_width", "entity_height")) {
                runtime.getEnvironment().query.addFunction(size, params -> new DoubleValue(1.0));
            }
        }
        new ParticleStorm(effect, matrix, position, level, () -> Vec3.ZERO, () -> !facing.isRemoved(), () -> !facing.isInvisible(), null,
                () -> Unit.INSTANCE, () -> (Vector4f) null, runtime, sizedEntity).spawn();
    }

    private static MatrixWrapper getRootMatrix(Entity entity) {
        if (entity instanceof PokemonEntity pokemon && pokemon.getDelegate() instanceof PosableState state) {
            MatrixWrapper rootMatrix = state.getLocatorStates().get("root");
            if (rootMatrix != null) return rootMatrix;
        }
        return new MatrixWrapper().updateMatrix(new Matrix4f().rotateY((float) Math.toRadians(180 - entity.getYRot())));
    }
}
