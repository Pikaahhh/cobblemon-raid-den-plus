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

/**
 * The raid cheer animation on the cheering trainer (CheerGesture, retargeted from the game's p0_00_01348_cheer01), sent to every
 * player within CHEER_RANGE. The client side, with the cheerer's close-up, the gesture and the sound, is SvRaidCheerShow. play() is
 * called for the raid menu's cheers (SvRaidCheer.listen), Raid Dens' own cheer item (RaidCheerMixin) and a dev command.
 */
public final class SvRaidCheerAnim {
    static final double CHEER_RANGE = 96;

    /** Server to client: an entity cheers, and which cheer (SvRaidCheer.ATTACK, DEFENCE, HEAL). */
    public record Cheer(int entity, int kind) implements CustomPacketPayload {
        public static final Type<Cheer> TYPE = new Type<>(RaidDenPlus.id("sv_raid_cheer_anim"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Cheer> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Cheer::entity, ByteBufCodecs.VAR_INT, Cheer::kind,
                Cheer::new);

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
        DevCommands.register(dev -> dev
                        .then(Commands.literal("svfx").then(Commands.literal("cheer").executes(c -> {
                            play(c.getSource().getPlayerOrException(), "dev command", SvRaidCheer.HEAL);
                            return 1;
                        }))));
    }

    /** The cheer on this trainer (a player or a helper), seen by every player within CHEER_RANGE. */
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
