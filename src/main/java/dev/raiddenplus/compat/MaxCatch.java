package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.pokeball.PokeBallCaptureCalculatedEvent;
import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** Server half of the Max Raid capture scene. */
public final class MaxCatch {
    public static final int CUT2 = 399;
    public static final int CUT3 = 509;
    public static final int CUT4 = 695;
    public static final int NAGE_END = 816;
    public static final int[] SHAKE = {159, 161, 179};
    public static final int RELEASE = 348;
    public static final int START = RELEASE - (int) ((DynamaxGesture.RELEASE - DynamaxGesture.GRIP_ON) * 60 + 0.5);
    public static final int SUCCESS = 201;
    public static final int FAILURE = 122;
    private static final int SLACK = 4;

    public record Play(int entity, String ball, Vec3 from, int shakes, boolean success, boolean critical, boolean preview)
            implements CustomPacketPayload {
        public static final Type<Play> TYPE = new Type<>(RaidDenPlus.id("max_catch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity);
            buf.writeUtf(p.ball);
            buf.writeDouble(p.from.x);
            buf.writeDouble(p.from.y);
            buf.writeDouble(p.from.z);
            buf.writeVarInt(p.shakes);
            buf.writeBoolean(p.success);
            buf.writeBoolean(p.critical);
            buf.writeBoolean(p.preview);
        }, buf -> new Play(buf.readVarInt(), buf.readUtf(), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private MaxCatch() {
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Play.TYPE, Play.CODEC);
    }

    public static int frames(int shakes, boolean success) {
        int f = NAGE_END - START;
        for (int i = 0; i < Math.min(3, Math.max(0, shakes)); i++) {
            f += SHAKE[i];
        }
        return f + (success ? SUCCESS : FAILURE);
    }

    static int ticks(int shakes, boolean success) {
        return (int) Math.ceil(frames(shakes, success) / 3.0) + SLACK;
    }

    static int shakes(CaptureContext result) {
        if (result.isSuccessfulCapture()) return result.isCriticalCapture() ? 1 : 3;
        return Math.max(0, Math.min(3, result.getNumberOfShakes()));
    }

    static boolean on(Level level, Vec3 at) {
        return MaxRaids.isMaxDen(level, at);
    }

    static CaptureContext result(ServerPlayer player, EmptyPokeBallEntity ball, PokemonEntity target) {
        ball.setCapturingPokemon(target);
        CaptureContext result = Cobblemon.INSTANCE.getConfig().getCaptureCalculator().processCapture(player, ball, target);
        PokeBallCaptureCalculatedEvent event = new PokeBallCaptureCalculatedEvent(player, target, ball, result);
        CobblemonEvents.POKE_BALL_CAPTURE_CALCULATED.post(event);
        return event.getCaptureResult();
    }

    static void send(ServerPlayer player, PokemonEntity target, String ball, Vec3 from, CaptureContext result, boolean preview) {
        int shakes = shakes(result);
        ServerPlayNetworking.send(player,
                new Play(target.getId(), ball, from, shakes, result.isSuccessfulCapture(), result.isCriticalCapture(), preview));
        RaidDenPlus.LOGGER.debug("Max catch for {} on {} ({}): {} shake(s), {}{}, {} frames ({} s){}", player.getName().getString(),
                target.getPokemon().getSpecies().getName(), ball, shakes, result.isSuccessfulCapture() ? "caught" : "breaks free",
                result.isCriticalCapture() ? " (critical)" : "", frames(shakes, result.isSuccessfulCapture()),
                String.format(Locale.ROOT, "%.1f", frames(shakes, result.isSuccessfulCapture()) / 60.0), preview ? " (preview)" : "");
    }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("maxcatch")
                .executes(ctx -> dev(ctx, true))
                .then(Commands.literal("success").executes(ctx -> dev(ctx, true)))
                .then(Commands.literal("fail").executes(ctx -> dev(ctx, false)));
    }

    private static int dev(CommandContext<CommandSourceStack> ctx, boolean success) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return 0;
        PokemonEntity copy = SvRaidWin.copyOf(player.getUUID());
        PokemonEntity best = copy;
        if (best == null) {
            double tallest = 0;
            double nearest = Double.MAX_VALUE;
            PokemonEntity near = null;
            for (PokemonEntity e : player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(48))) {
                if (player.getUUID().equals(e.getOwnerUUID())) continue;
                double h = e.getPokemon().getForm().getHitbox().height() * e.getPokemon().getForm().getBaseScale()
                        * e.getPokemon().getScaleModifier();
                if (h >= 4 && h > tallest) {
                    tallest = h;
                    best = e;
                }
                double d = e.distanceToSqr(player);
                if (d < nearest) {
                    nearest = d;
                    near = e;
                }
            }
            if (best == null) best = near;
        }
        if (best == null) {
            ctx.getSource().sendFailure(Component.literal("[max catch] no Pokémon within 48 blocks"));
            return 0;
        }
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        ResourceLocation ball = held.getItem() instanceof PokeBallItem item ? item.getPokeBall().getName()
                : PokeBalls.INSTANCE.getPOKE_BALL().getName();
        Vec3 from = player.getEyePosition().add(player.getLookAngle().scale(0.4));
        send(player, best, ball.toString(), from, success ? new CaptureContext(3, true, false) : new CaptureContext(2, false, false), true);
        String on = best.getPokemon().getSpecies().getName();
        ctx.getSource().sendSuccess(() -> Component.literal("[max catch] " + (success ? "success" : "fail") + " on " + on), false);
        return 1;
    }

    static String ballId(EmptyPokeBallEntity ball) {
        return ball.getPokeBall().getName().toString();
    }
}
