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

/**
 * Network payloads for the transformation sequences. Server to client: Transform announces a coming transformation (token, kind,
 * trainer, Pokémon, seconds from the effect's start to the reveal, and whether the battle is held for it), and TransformPlan gives the
 * hold the server settled on (seconds after Transform until the effect starts, or for an unheld Dynamax until the battle goes on).
 * Client to server: TransformGo is this client's preferred timing for a Transform.
 */
public final class ArenaNet {
    /** Transform kinds: Mega Evolution, Terastallization, Dynamax, another form change (Primal Reversion, Ultra Burst, Zygarde Complete,
     *  Ash-Greninja). */
    public static final int MEGA = 0, TERA = 1, DYNAMAX = 2, FORM = 3;
    /** Transform.wrist: the item is held in the right hand, worn on the right or left wrist (that arm leads the gesture), or worn
     *  elsewhere. Only HELD puts anything in the hand. */
    public static final int HELD = 0, RIGHT_WRIST = 1, LEFT_WRIST = 2, WORN_ELSEWHERE = 3;

    private ArenaNet() {
    }

    /** A coming transformation (ArenaTransform to ArenaShow). teraType is the Tera type in Showdown's lower case ("fire", "stellar"), or
     *  "" if unknown or not a Tera, for ArenaFx's colours. drawn: the trainer doesn't wear the item, so the client draws a Mega Bracelet
     *  on that wrist. fromScale, toScale, gmax: for a Dynamax, the Pokémon's scale before and after and whether it Gigantamaxes; 1, 1,
     *  false otherwise. behind: where a Dynamaxed Pokémon comes out behind its trainer (DynamaxBehind), or null for where it stands. */
    public record Transform(int token, int kind, int trainer, int pokemon, float reveal, boolean held, String item, int wrist, String teraType, boolean drawn,
                            float fromScale, float toScale, boolean gmax, @Nullable Vec3 behind) implements CustomPacketPayload {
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
        }, buf -> new Transform(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readBoolean(), buf.readUtf(),
                buf.readVarInt(), buf.readUtf(), buf.readBoolean(), buf.readFloat(), buf.readFloat(), buf.readBoolean(),
                buf.readBoolean() ? new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()) : null));

        @Override
        public Type<Transform> type() {
            return TYPE;
        }
    }

    /** Client to server: how long after receiving Transform this client wants the effect to start (for an unheld Dynamax, the battle to
     *  go on). */
    public record TransformGo(int token, float delay) implements CustomPacketPayload {
        public static final Type<TransformGo> TYPE = new Type<>(RaidDenPlus.id("arena_transform_go"));
        public static final StreamCodec<ByteBuf, TransformGo> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, TransformGo::token, ByteBufCodecs.FLOAT,
                TransformGo::delay, TransformGo::new);

        @Override
        public Type<TransformGo> type() {
            return TYPE;
        }
    }

    /** Server to client: the timing the server settled on for Transform token (the first client's answer, or its default). */
    public record TransformPlan(int token, float delay) implements CustomPacketPayload {
        public static final Type<TransformPlan> TYPE = new Type<>(RaidDenPlus.id("arena_transform_plan"));
        public static final StreamCodec<ByteBuf, TransformPlan> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, TransformPlan::token, ByteBufCodecs.FLOAT,
                TransformPlan::delay, TransformPlan::new);

        @Override
        public Type<TransformPlan> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Transform.TYPE, Transform.CODEC);
        PayloadTypeRegistry.playC2S().register(TransformGo.TYPE, TransformGo.CODEC);
        PayloadTypeRegistry.playS2C().register(TransformPlan.TYPE, TransformPlan.CODEC);
    }
}
