package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.*;

public final class BodyActsDev {
    private static final List<String> ACTS = List.of("physical", "special", "status", "recoil", "faint", "cry");
    private static final String CLIP_PREFIX = "clip.";

    private BodyActsDev() {}

    public static void register() {
        DevCommands.register(dev -> dev.then(command()));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> event.getDispatcher()
                .register(Commands.literal("raiddenplus").requires(source -> source.hasPermission(2)).then(command())));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("bodyact")
                .then(Commands.argument("act", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(ACTS, builder))
                        .executes(BodyActsDev::play));
    }

    private static int play(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String act = StringArgumentType.getString(context, "act");
        PokemonEntity nearest = player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(32)).stream()
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(player))).orElse(null);
        if (nearest == null) {
            context.getSource().sendFailure(Component.literal("[bodyact] no Pokémon near"));
            return 0;
        }

        boolean isClip = act.startsWith(CLIP_PREFIX);
        String animation;
        if (isClip) {
            animation = "q.bedrock_primary('raid_den_plus_acts', '" + act.substring(CLIP_PREFIX.length())
                + "', q.curve('symmetrical'))";
        } else if (act.equals("cry")) {
            animation = act;
        } else {
            animation = BodyActs.TEST_PREFIX + act;
        }

        new PlayPosableAnimationPacket(nearest.getId(), Set.of(animation), List.of()).sendToPlayer(player);
        if (!isClip) {
            context.getSource().sendSuccess(() -> Component.literal("[bodyact] " + nearest.getPokemon().getSpecies().getName() + " " + act),
                    false);
        }
        return 1;
    }
}
