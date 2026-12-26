package dev.raiddenplus.arena;

import dev.raiddenplus.RaidDenPlus;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Network payloads for the transformation sequences. */
public final class ArenaNet {
    public static final int MEGA = 0;
    public static final int TERA = 1;
    public static final int DYNAMAX = 2;
    public static final int FORM = 3;
    public static final int HELD = 0;
    public static final int RIGHT_WRIST = 1;
    public static final int LEFT_WRIST = 2;
    public static final int WORN_ELSEWHERE = 3;

    private ArenaNet() {
    }

    public record Transform(int token, int kind, int trainer, int pokemon, float reveal, boolean held, String item, int wrist,
            String teraType, boolean drawn, float fromScale, float toScale, boolean gmax, @Nullable Vec3 behind, boolean quick)
            implements CustomPacketPayload {
        public static final Type<Transform> TYPE = new Type<>(RaidDenPlus.id("arena_transform"));
        public static final StreamCodec<FriendlyByteBuf, Transform> CODEC = StreamCodec.of((buf, t) -> {
            buf.writeVarInt(t.token);
            buf.writeVarInt(t.kind);
            buf.writeVarInt(t.trainer);
            buf.writeVarInt(t.pokemon);
            buf.writeFloat(t.reveal);
            buf.writeBoolean(t.held);
            buf.writeUtf(t.item);
            buf.writeVarInt(t.wrist);
            buf.writeUtf(t.teraType);
            buf.writeBoolean(t.drawn);
            buf.writeFloat(t.fromScale);
            buf.writeFloat(t.toScale);
            buf.writeBoolean(t.gmax);
            buf.writeBoolean(t.behind != null);
            if (t.behind != null) {
                buf.writeDouble(t.behind.x);
                buf.writeDouble(t.behind.y);
                buf.writeDouble(t.behind.z);
            }
            buf.writeBoolean(t.quick);
        }, buf -> new Transform(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readBoolean(),
                buf.readUtf(), buf.readVarInt(), buf.readUtf(), buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readBoolean(),
                buf.readBoolean() ? new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()) : null, buf.readBoolean()));

        @Override
        public Type<Transform> type() {
            return TYPE;
        }
    }

    public record TransformGo(int token, float delay) implements CustomPacketPayload {
        public static final Type<TransformGo> TYPE = new Type<>(RaidDenPlus.id("arena_transform_go"));
        public static final StreamCodec<ByteBuf, TransformGo> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, TransformGo::token,
                ByteBufCodecs.FLOAT, TransformGo::delay, TransformGo::new);

        @Override
        public Type<TransformGo> type() {
            return TYPE;
        }
    }

    public record TransformPlan(int token, float delay) implements CustomPacketPayload {
        public static final Type<TransformPlan> TYPE = new Type<>(RaidDenPlus.id("arena_transform_plan"));
        public static final StreamCodec<ByteBuf, TransformPlan> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, TransformPlan::token,
                ByteBufCodecs.FLOAT, TransformPlan::delay, TransformPlan::new);

        @Override
        public Type<TransformPlan> type() {
            return TYPE;
        }
    }

    public record MegaStyle(boolean old) implements CustomPacketPayload {
        public static final Type<MegaStyle> TYPE = new Type<>(RaidDenPlus.id("mega_style"));
        public static final StreamCodec<ByteBuf, MegaStyle> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, MegaStyle::old,
                MegaStyle::new);

        @Override
        public Type<MegaStyle> type() {
            return TYPE;
        }
    }

    public record MegaSeen(int trainer, int pokemon, int wrist, boolean drawn) implements CustomPacketPayload {
        public static final Type<MegaSeen> TYPE = new Type<>(RaidDenPlus.id("mega_seen"));
        public static final StreamCodec<ByteBuf, MegaSeen> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, MegaSeen::trainer,
                ByteBufCodecs.VAR_INT, MegaSeen::pokemon, ByteBufCodecs.VAR_INT, MegaSeen::wrist, ByteBufCodecs.BOOL, MegaSeen::drawn,
                MegaSeen::new);

        @Override
        public Type<MegaSeen> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(MegaStyle.TYPE, MegaStyle.CODEC);
        PayloadTypeRegistry.playS2C().register(MegaSeen.TYPE, MegaSeen.CODEC);
        PayloadTypeRegistry.playS2C().register(Transform.TYPE, Transform.CODEC);
        PayloadTypeRegistry.playC2S().register(TransformGo.TYPE, TransformGo.CODEC);
        PayloadTypeRegistry.playS2C().register(TransformPlan.TYPE, TransformPlan.CODEC);
    }
}
