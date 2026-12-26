package dev.raiddenplus.megafight;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Dev command that tells test games what to do. */
record MegaFightTell(String step) implements CustomPacketPayload {
    static final Type<MegaFightTell> TYPE = new Type<>(RaidDenPlus.id("mega_fight_tell"));
    private static final StreamCodec<RegistryFriendlyByteBuf, MegaFightTell> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8,
            MegaFightTell::step, MegaFightTell::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(TYPE, CODEC);
    }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("tell")
                .then(Commands.argument("players", EntityArgument.players())
                        .then(Commands.argument("step", StringArgumentType.greedyString()).executes(c -> {
                            MegaFightTell tell = new MegaFightTell(StringArgumentType.getString(c, "step"));
                            int n = 0;
                            for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
                                if (!ServerPlayNetworking.canSend(p, TYPE)) continue;
                                ServerPlayNetworking.send(p, tell);
                                n++;
                            }
                            return n;
                        })));
    }
}
