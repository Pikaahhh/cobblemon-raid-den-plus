package dev.raiddenplus.megafight;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

record TestStepPacket(String step) implements CustomPacketPayload {
    static final Type<TestStepPacket> TYPE = new Type<>(RaidDenPlus.id("mega_fight_tell"));
    private static final StreamCodec<RegistryFriendlyByteBuf, TestStepPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, TestStepPacket::step,
            TestStepPacket::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    static void register() { Packets.registerToClient(TYPE, CODEC); }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("tell")
                .then(Commands.argument("players", EntityArgument.players())
                        .then(Commands.argument("step", StringArgumentType.greedyString()).executes(context -> {
                            List<ServerPlayer> targets = EntityArgument.getPlayers(context, "players").stream()
                                    .filter(player -> ServerPlayNetworking.canSend(player, TYPE)).toList();
                            targets.forEach(player -> ServerPlayNetworking.send(player,
                                    new TestStepPacket(StringArgumentType.getString(context, "step"))));
                            return targets.size();
                        })));
    }
}
