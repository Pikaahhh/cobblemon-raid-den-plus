package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Dev builds only, under /crd dev and /raiddenplus. */
public final class BodyActsDev {
    private static final String CRY = "cry";
    private static final String CLIP = "clip.";
    private static final List<String> ACTS = List.of("physical", "special", "status", "recoil", "faint", CRY);

    private BodyActsDev() {
    }

    public static void register() {
        DevCommands.register(dev -> dev.then(command()));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> event.getDispatcher()
                .register(Commands.literal("raiddenplus").requires(source -> source.hasPermission(2)).then(command())));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("bodyact")
                .then(Commands.argument("act", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(ACTS, b))
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            String act = StringArgumentType.getString(c, "act");
                            PokemonEntity near = p.level()
                                    .getEntitiesOfClass(PokemonEntity.class, p.getBoundingBox().inflate(32))
                                    .stream()
                                    .min(Comparator.comparingDouble(e -> e.distanceToSqr(p)))
                                    .orElse(null);
                            if (near == null) {
                                c.getSource().sendFailure(Component.literal("[bodyact] no Pokémon near"));
                                return 0;
                            }
                            if (act.startsWith(CLIP)) {
                                new PlayPosableAnimationPacket(near.getId(), Set.of("q.bedrock_primary('raid_den_plus_acts', '"
                                        + act.substring(CLIP.length()) + "', q.curve('symmetrical'))"), List.of()).sendToPlayer(p);
                                return 1;
                            }
                            new PlayPosableAnimationPacket(near.getId(), Set.of(act.equals(CRY) ? act : BodyActs.TEST + act), List.of())
                                    .sendToPlayer(p);
                            c.getSource()
                                    .sendSuccess(
                                            () -> Component.literal("[bodyact] " + near.getPokemon().getSpecies().getName() + " " + act),
                                            false);
                            return 1;
                        }));
    }
}
