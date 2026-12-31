package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokeball.PokeBallCaptureCalculatedEvent;
import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

// Times here are in frames at 60 a second
public final class MaxCatch {
    public static final int SECOND_SHOT_START = 399;
    public static final int THIRD_SHOT_START = 509;
    public static final int FOURTH_SHOT_START = 695;
    public static final int THROW_END = 816;
    public static final int BALL_RELEASE = 348;
    public static final int SUCCESS_FRAMES = 201;
    public static final int FAILURE_FRAMES = 122;
    public static final int[] SHAKE_FRAMES = {159, 161, 179};
    public static final int SCENE_START = BALL_RELEASE - (int) ((DynamaxGesture.RELEASE - DynamaxGesture.GRIPPED) * 60 + 0.5);

    public record Play(int entityId, String ballId, Vec3 throwPos, int shakes, boolean isSuccess, boolean isCritical, boolean isPreview)
            implements CustomPacketPayload {
        public static final Type<Play> TYPE = new Type<>(RaidDenPlus.id("max_catch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.of((buf, play) -> {
            buf.writeVarInt(play.entityId);
            buf.writeUtf(play.ballId);
            buf.writeVec3(play.throwPos);
            buf.writeVarInt(play.shakes);
            buf.writeBoolean(play.isSuccess);
            buf.writeBoolean(play.isCritical);
            buf.writeBoolean(play.isPreview);
        }, buf -> new Play(buf.readVarInt(), buf.readUtf(), buf.readVec3(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                buf.readBoolean()));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register() { Packets.registerToClient(Play.TYPE, Play.CODEC); }

    public static int getSceneFrames(int shakes, boolean success) {
        int frames = THROW_END - SCENE_START + (success ? SUCCESS_FRAMES : FAILURE_FRAMES);
        for (int i = 0; i < Math.min(3, shakes); i++) frames += SHAKE_FRAMES[i];
        return frames;
    }

    // A few ticks spare since players start the scene a bit later
    static int getSceneTicks(int shakes, boolean success) {
        return (int) Math.ceil(getSceneFrames(shakes, success) / 3.0) + 4;
    }

    static int getShakes(CaptureContext result) {
        if (result.isSuccessfulCapture()) {
            return result.isCriticalCapture() ? 1 : 3;
        }
        return Math.clamp(result.getNumberOfShakes(), 0, 3);
    }

    static boolean isInMaxDen(Level level, Vec3 pos) { return MaxRaids.isMaxDen(level, pos); }

    static CaptureContext calculateCapture(ServerPlayer player, EmptyPokeBallEntity ball, PokemonEntity target) {
        ball.setCapturingPokemon(target);
        CaptureContext result = Cobblemon.INSTANCE.getConfig().getCaptureCalculator().processCapture(player, ball, target);
        PokeBallCaptureCalculatedEvent event = new PokeBallCaptureCalculatedEvent(player, target, ball, result);
        // Lets other mods change it
        CobblemonEvents.POKE_BALL_CAPTURE_CALCULATED.post(event);
        return event.getCaptureResult();
    }

    static void send(ServerPlayer player, PokemonEntity target, String ball, Vec3 from, CaptureContext result, boolean preview) {
        ServerPlayNetworking.send(player, new Play(target.getId(), ball, from, getShakes(result), result.isSuccessfulCapture(),
                result.isCriticalCapture(), preview));
    }

    static LiteralArgumentBuilder<CommandSourceStack> createDevCommand() {
        return Commands.literal("maxcatch")
                .executes(context -> playPreview(context, true))
                .then(Commands.literal("success").executes(context -> playPreview(context, true)))
                .then(Commands.literal("fail").executes(context -> playPreview(context, false)));
    }

    private static int playPreview(CommandContext<CommandSourceStack> context, boolean success) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) return 0;

        PokemonEntity target = findPreviewTarget(player);
        if (target == null) {
            context.getSource().sendFailure(Component.literal("[max catch] no Pokémon within 48 blocks"));
            return 0;
        }
        PokeBall ball;
        if (player.getMainHandItem().getItem() instanceof PokeBallItem item) ball = item.getPokeBall();
        else ball = PokeBalls.INSTANCE.getPOKE_BALL();
        send(player, target, ball.getName().toString(), player.getEyePosition().add(player.getLookAngle().scale(0.4)),
                success ? new CaptureContext(3, true, false) : new CaptureContext(2, false, false), true);
        String speciesName = target.getPokemon().getSpecies().getName();
        context.getSource().sendSuccess(() -> Component.literal("[max catch] " + (success ? "success" : "fail") + " on " + speciesName),
                false);
        return 1;
    }

    private static @Nullable PokemonEntity findPreviewTarget(ServerPlayer player) {
        PokemonEntity bossCopy = SvRaidWin.getCopy(player.getUUID());
        if (bossCopy != null) return bossCopy;
        List<PokemonEntity> nearby = player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(48),
                pokemon -> !player.getUUID().equals(pokemon.getOwnerUUID()));
        return nearby.stream().filter(pokemon -> getHeight(pokemon) >= 4).max(Comparator.comparingDouble(MaxCatch::getHeight))
                .orElseGet(() -> nearby.stream().min(Comparator.comparingDouble(pokemon -> pokemon.distanceToSqr(player))).orElse(null));
    }

    private static double getHeight(PokemonEntity pokemon) {
        return pokemon.getPokemon().getForm().getHitbox().height() * pokemon.getPokemon().getForm().getBaseScale()
                * pokemon.getPokemon().getScaleModifier();
    }

    static String getBallId(EmptyPokeBallEntity ball) { return ball.getPokeBall().getName().toString(); }
}
