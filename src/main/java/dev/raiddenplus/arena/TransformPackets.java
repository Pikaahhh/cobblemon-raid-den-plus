package dev.raiddenplus.arena;

import dev.raiddenplus.RaidDenPlus;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class TransformPackets {
    public static final int MEGA = 0;
    public static final int TERA = 1;
    public static final int DYNAMAX = 2;
    public static final int FORM_CHANGE = 3;
    public static final int IN_HAND = 0;
    public static final int RIGHT_WRIST = 1;
    public static final int LEFT_WRIST = 2;

    public record Transform(int token, int kind, int trainer, int pokemon, float revealDelay, boolean waitsForItem, String item, int wrist,
            String teraType, boolean drawsBracelet, float fromScale, float toScale, boolean isGigantamax, @Nullable Vec3 behindTrainer,
            boolean isQuick) implements CustomPacketPayload {
        public static final Type<Transform> TYPE = new Type<>(RaidDenPlus.id("arena_transform"));
        public static final StreamCodec<FriendlyByteBuf, Transform> CODEC = StreamCodec.of((buf, transform) -> {
            buf.writeVarInt(transform.token);
            buf.writeVarInt(transform.kind);
            buf.writeVarInt(transform.trainer);
            buf.writeVarInt(transform.pokemon);
            buf.writeFloat(transform.revealDelay);
            buf.writeBoolean(transform.waitsForItem);
            buf.writeUtf(transform.item);
            buf.writeVarInt(transform.wrist);
            buf.writeUtf(transform.teraType);
            buf.writeBoolean(transform.drawsBracelet);
            buf.writeFloat(transform.fromScale);
            buf.writeFloat(transform.toScale);
            buf.writeBoolean(transform.isGigantamax);
            buf.writeNullable(transform.behindTrainer, FriendlyByteBuf::writeVec3);
            buf.writeBoolean(transform.isQuick);
        }, buf -> new Transform(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readBoolean(),
                buf.readUtf(), buf.readVarInt(), buf.readUtf(), buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readBoolean(),
                buf.readNullable(FriendlyByteBuf::readVec3), buf.readBoolean()));

        @Override public Type<Transform> type() { return TYPE; }
    }

    public record TransformAnswer(int token, float delay) implements CustomPacketPayload {
        public static final Type<TransformAnswer> TYPE = new Type<>(RaidDenPlus.id("arena_transform_go"));
        public static final StreamCodec<ByteBuf, TransformAnswer> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TransformAnswer::token,
                ByteBufCodecs.FLOAT, TransformAnswer::delay,
                TransformAnswer::new);

        @Override public Type<TransformAnswer> type() { return TYPE; }
    }

    public record TransformPlan(int token, float delay) implements CustomPacketPayload {
        public static final Type<TransformPlan> TYPE = new Type<>(RaidDenPlus.id("arena_transform_plan"));
        public static final StreamCodec<ByteBuf, TransformPlan> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TransformPlan::token,
                ByteBufCodecs.FLOAT, TransformPlan::delay,
                TransformPlan::new);

        @Override public Type<TransformPlan> type() { return TYPE; }
    }

    public record MegaStyle(boolean usesOld) implements CustomPacketPayload {
        public static final Type<MegaStyle> TYPE = new Type<>(RaidDenPlus.id("mega_style"));
        public static final StreamCodec<ByteBuf, MegaStyle> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, MegaStyle::usesOld,
                MegaStyle::new);

        @Override public Type<MegaStyle> type() { return TYPE; }
    }

    public record MegaSeen(int trainer, int pokemon, int wrist, boolean drawsBracelet) implements CustomPacketPayload {
        public static final Type<MegaSeen> TYPE = new Type<>(RaidDenPlus.id("mega_seen"));
        public static final StreamCodec<ByteBuf, MegaSeen> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MegaSeen::trainer,
                ByteBufCodecs.VAR_INT, MegaSeen::pokemon,
                ByteBufCodecs.VAR_INT, MegaSeen::wrist,
                ByteBufCodecs.BOOL, MegaSeen::drawsBracelet,
                MegaSeen::new);

        @Override public Type<MegaSeen> type() { return TYPE; }
    }
}
