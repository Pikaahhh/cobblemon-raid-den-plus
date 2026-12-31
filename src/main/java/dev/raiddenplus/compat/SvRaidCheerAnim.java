package dev.raiddenplus.compat;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.Commands;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public final class SvRaidCheerAnim {
    private static final double CHEER_RANGE = 96;
    static final int NO_LIGHT = -1;

    public record ShowCheerPacket(int entityId, int kind) implements CustomPacketPayload {
        public static final Type<ShowCheerPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer_anim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShowCheerPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ShowCheerPacket::entityId,
                ByteBufCodecs.VAR_INT, ShowCheerPacket::kind,
                ShowCheerPacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register() {
        Packets.registerToClient(ShowCheerPacket.TYPE, ShowCheerPacket.CODEC);
        SvRaidCheer.addListener((player, kind) -> showCheer(player, kind));
        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("svfx").then(Commands.literal("cheer").executes(context -> {
            showCheer(context.getSource().getPlayerOrException(), SvRaidCheer.HEAL);
            return 1;
        }))));
    }

    public static void showCheer(Entity trainer, int kind) {
        if (!(trainer.level() instanceof ServerLevel level)) return;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(trainer) <= CHEER_RANGE * CHEER_RANGE) {
                Packets.send(player, new ShowCheerPacket(trainer.getId(), kind));
            }
        }
    }
}
