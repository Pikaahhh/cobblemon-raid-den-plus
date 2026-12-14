package dev.raiddenplus.dialogue;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dialogue.DialogueStyle;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * The talk box's network side. The server sends a line (Talk: the speaker, the line, the answers and the style) and TalkScreen shows
 * it. The answer comes back as Answer: the option picked, LEFT when the box was closed without one, or STALE when the client dropped it.
 * The raids' lines ask nothing, so an answer is only logged.
 */
public final class Talks {
    public static final String LEFT = "left", CLOSE = "close";
    /** A box the client dropped as stale (from another world): no scene is told it closed. */
    public static final String STALE = "stale";

    public record Option(String id, Component label) {
        static final StreamCodec<RegistryFriendlyByteBuf, Option> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Option::id,
                ComponentSerialization.STREAM_CODEC, Option::label,
                Option::new);
    }

    public record Talk(int entity, Component name, Component line, List<Option> options, DialogueStyle style) implements CustomPacketPayload {
        public static final Type<Talk> TYPE = new Type<>(RaidDenPlus.id("talk"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Talk> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Talk::entity,
                ComponentSerialization.STREAM_CODEC, Talk::name,
                ComponentSerialization.STREAM_CODEC, Talk::line,
                Option.CODEC.apply(ByteBufCodecs.list()), Talk::options,
                DialogueStyle.CODEC.cast(), Talk::style,
                Talk::new);

        public Talk(int entity, Component name, Component line, List<Option> options) {
            this(entity, name, line, options, DialogueStyle.NORMAL);
        }

        @Override
        public Type<Talk> type() {
            return TYPE;
        }
    }

    public record Answer(int entity, String option) implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(RaidDenPlus.id("answer"));
        public static final StreamCodec<ByteBuf, Answer> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Answer::entity,
                ByteBufCodecs.STRING_UTF8, Answer::option,
                Answer::new);

        @Override
        public Type<Answer> type() {
            return TYPE;
        }
    }

    private Talks() {
    }

    /** Main init (both sides): the payloads and the answers' receiver. */
    public static void register() {
        PayloadTypeRegistry.playS2C().register(Talk.TYPE, Talk.CODEC);
        PayloadTypeRegistry.playC2S().register(Answer.TYPE, Answer.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Answer.TYPE, (payload, context) -> answer(context.player(), payload));
    }

    /** A line to this player (dialogue.Dialogue sends every one). */
    public static void line(ServerPlayer player, int entity, Component name, Component line, List<Option> options, DialogueStyle style) {
        if (!ServerPlayNetworking.canSend(player, Talk.TYPE)) {
            RaidDenPlus.LOGGER.warn("Can't send a talk box to {}: the mod isn't on their client", player.getName().getString());
            return;
        }
        ServerPlayNetworking.send(player, new Talk(entity, name, line, List.copyOf(options), style));
    }

    private static void answer(ServerPlayer player, Answer payload) {
        String option = payload.option();
        if (option.equals(STALE)) {
            RaidDenPlus.LOGGER.debug("{} dropped the talk box from entity {} as stale", player.getName().getString(), payload.entity());
            return;
        }
        if (option.equals(LEFT) || option.equals(CLOSE)) return;
        RaidDenPlus.LOGGER.warn("{} answered {} to entity {}, but nothing handles that answer", player.getName().getString(), option, payload.entity());
    }
}
