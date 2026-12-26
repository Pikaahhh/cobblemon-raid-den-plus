package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** The raid cheer animation on the cheering trainer, sent to every player within CHEER_RANGE. */
public final class SvRaidCheerAnim {
    static final double CHEER_RANGE = 96;
    static final int NO_LIGHT = -1;

    public record Cheer(int entity, int kind) implements CustomPacketPayload {
        public static final Type<Cheer> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer_anim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cheer> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Cheer::entity,
                ByteBufCodecs.VAR_INT, Cheer::kind, Cheer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private SvRaidCheerAnim() {
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Cheer.TYPE, Cheer.CODEC);
        SvRaidCheer.listen((player, kind) -> play(player, "raid menu cheer " + kind, kind));
        DevCommands.register(dev -> dev.then(Commands.literal("svfx").then(Commands.literal("cheer").executes(c -> {
            play(c.getSource().getPlayerOrException(), "dev command", SvRaidCheer.HEAL);
            return 1;
        }))));
    }

    public static void play(Entity trainer, String why, int kind) {
        if (!(trainer.level() instanceof ServerLevel level)) return;
        int sent = 0;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(trainer) > CHEER_RANGE * CHEER_RANGE || !ServerPlayNetworking.canSend(p, Cheer.TYPE)) continue;
            ServerPlayNetworking.send(p, new Cheer(trainer.getId(), kind));
            sent++;
        }
        RaidDenPlus.LOGGER.debug("{} cheers ({}), sent to {} players", trainer.getName().getString(), why, sent);
    }
}
