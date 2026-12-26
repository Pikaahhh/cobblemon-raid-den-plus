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

/** What a Max raid cheer looks like on the raiders' Pokémon, one effect for each kind, all with Cobblemon's particle textures and
 * sounds. */
final class RaidCheerFx {
    private static final double PANE_W = 1.25;
    private static final double PANE_H = 5 / 3.0;
    private static final double PANE_GAP = 0.06;
    private static final int PANES = 4;
    private static final double PANE_AHEAD = 0.5;

    private RaidCheerFx() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RaidMaxCheer.Effect.TYPE, (payload, context) -> play(context.client(), payload));
    }

    private static void play(Minecraft mc, RaidMaxCheer.Effect payload) {
        if (mc.level == null) return;
        int shown = 0;
        for (int id : payload.on()) {
            Entity on = mc.level.getEntity(id);
            if (on == null || on.isRemoved()) continue;
            try {
                if (switch (payload.kind()) {
                    case "reflect", "lightscreen" -> wall(mc.level, on, payload.kind());
                    case "status" -> spawn(mc.level, RaidDenPlus.id("cheer_cure"), on, on.position());
                    default -> spawn(mc.level, RaidDenPlus.id("cheer_" + payload.kind()), on, on.position());
                }) shown++;
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't show the cheer effect {}", payload.kind(), e);
            }
        }
        sound(mc, payload.kind());
        RaidDenPlus.LOGGER.debug("Cheer effect {} on {} of {}", payload.kind(), shown, payload.on().size());
    }

    private static void sound(Minecraft mc, String kind) {
        switch (kind) {
            case "heal" -> cobblemon(mc, "block.healing_machine.active", 1f);
            case "status" -> cobblemon(mc, "item.medicine.spray.use", 1f);
            case "lightscreen" -> cobblemon(mc, "move.lightscreen.actor", 1f);
            case "reflect" -> cobblemon(mc, "move.lightscreen.actor", 0.8f);
            case "feeble" -> mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.FIRE_EXTINGUISH, 1.5f, 0.25f));
            default -> cobblemon(mc, "status.up.actor", 1f);
        }
    }

    private static void cobblemon(Minecraft mc, String name, float pitch) {
        mc.getSoundManager()
                .play(SimpleSoundInstance
                        .forUI(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cobblemon", name)), pitch, 1f));
    }

    private static boolean wall(ClientLevel level, Entity on, String move) {
        double w = on.getBbWidth();
        double h = on.getBbHeight();
        int across = Mth.clamp((int) Math.round(w / PANE_W), 1, PANES);
        int up = Mth.clamp((int) Math.round(h / PANE_H), 1, PANES);
        float yaw = on instanceof PokemonEntity mon ? mon.yBodyRot : on.getYRot();
        Vec3 ahead = Vec3.directionFromRotation(0, yaw);
        Vec3 right = new Vec3(-ahead.z, 0, ahead.x);
        Vec3 middle = on.position()
                .add(ahead.scale(Math.max(0, w / 2 + 0.15 - PANE_AHEAD)))
                .add(0, Math.max(h / 2, up * PANE_H / 2 + 0.05), 0);
        boolean any = false;
        for (int i = 0; i < across; i++) {
            for (int j = 0; j < up; j++) {
                Vec3 at = middle.add(right.scale((i - (across - 1) / 2.0) * (PANE_W + PANE_GAP)))
                        .add(0, (j - (up - 1) / 2.0) * (PANE_H + PANE_GAP), 0);
                any |= spawn(level, ResourceLocation.fromNamespaceAndPath("cobblemon", move + "_actor"), null, at, on);
                spawn(level, ResourceLocation.fromNamespaceAndPath("cobblemon", move + "_actoreffect"), null, at, on);
            }
        }
        return any;
    }

    private static boolean spawn(ClientLevel level, ResourceLocation id, Entity on, Vec3 at) {
        return spawn(level, id, on, at, on);
    }

    private static boolean spawn(ClientLevel level, ResourceLocation id, @Nullable Entity sized, Vec3 at, Entity facing) {
        BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
        if (effect == null) {
            RaidDenPlus.LOGGER.debug("No particle effect {}", id);
            return false;
        }
        MatrixWrapper place = new MatrixWrapper().updatePosition(at);
        MatrixWrapper matrix = effect.getEmitter().getSpace().initializeEmitterMatrix(root(facing), place);
        MoLangRuntime runtime = ClientMoLangFunctions.INSTANCE.setupClient(MoLangFunctions.INSTANCE.setup(new MoLangRuntime()));
        if (sized == null) {
            runtime.getEnvironment().query.addFunction("entity_width", params -> new DoubleValue(1.0));
            runtime.getEnvironment().query.addFunction("entity_height", params -> new DoubleValue(1.0));
        }
        new ParticleStorm(effect, matrix, place, level, () -> Vec3.ZERO, () -> !facing.isRemoved(), () -> !facing.isInvisible(), null,
                () -> Unit.INSTANCE, () -> (Vector4f) null, runtime, sized).spawn();
        return true;
    }

    private static MatrixWrapper root(Entity entity) {
        if (entity instanceof PokemonEntity mon && mon.getDelegate() instanceof PosableState state) {
            MatrixWrapper root = state.getLocatorStates().get("root");
            if (root != null) return root;
        }
        return new MatrixWrapper().updateMatrix(new Matrix4f().rotateY((float) Math.toRadians(180 - entity.getYRot())));
    }
}
