package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import io.netty.buffer.ByteBuf;
import net.minecraft.commands.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

public final class SvRaidFx {
    public static final String BEATEN = "beaten";
    public static final String NO_CATCH = "nocatch";
    public static final String REVIVE = "revive";
    public static final String RESEND = "resend";
    public static final String TERA = "tera";
    public static final String GAME_OVER = "gameover";
    public static final String LOSE = "lose";
    public static final String WHITE_SCREEN = "whiteout";
    public static final String STOP = "stop";
    private static final List<String> KINDS = List.of(BEATEN, NO_CATCH, REVIVE, RESEND, TERA, GAME_OVER, LOSE, WHITE_SCREEN, STOP);

    public record PlayScenePacket(String kind, int entityId, Vec3 pos, String teraType, Component pokemonName,
            int number) implements CustomPacketPayload {
        public static final Type<PlayScenePacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_fx"));
        private static final StreamCodec<ByteBuf, Vec3> POS_CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Vec3::x,
                ByteBufCodecs.DOUBLE, Vec3::y,
                ByteBufCodecs.DOUBLE, Vec3::z,
                Vec3::new);
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayScenePacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, PlayScenePacket::kind,
                ByteBufCodecs.VAR_INT, PlayScenePacket::entityId,
                POS_CODEC, PlayScenePacket::pos,
                ByteBufCodecs.STRING_UTF8, PlayScenePacket::teraType,
                ComponentSerialization.TRUSTED_STREAM_CODEC, PlayScenePacket::pokemonName,
                ByteBufCodecs.VAR_INT, PlayScenePacket::number,
                PlayScenePacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register() {
        Packets.registerToClient(PlayScenePacket.TYPE, PlayScenePacket.CODEC);
        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("svfx").then(Commands.argument("kind", StringArgumentType.word())
                .suggests((context, suggestions) -> SharedSuggestionProvider.suggest(KINDS, suggestions))
                .executes(context -> runDevCommand(context, 10))
                .then(Commands.argument("number", IntegerArgumentType.integer(0, 600))
                        .executes(context -> runDevCommand(context, IntegerArgumentType.getInteger(context, "number")))))));
    }

    public static void playScene(ServerPlayer player, String kind, @Nullable Entity entity, Vec3 pos, String teraType, Component pokemonName,
            int number) {
        Packets.send(player, new PlayScenePacket(kind, entity == null ? -1 : entity.getId(), pos, teraType, pokemonName, number));
    }

    private static int runDevCommand(CommandContext<CommandSourceStack> context, int number) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String kind = StringArgumentType.getString(context, "kind");
        if (!KINDS.contains(kind)) {
            context.getSource().sendFailure(Component.literal("[svfx] kinds: " + KINDS));
            return 0;
        }

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        boolean onOwnPokemon = kind.equals(RESEND) || kind.equals(TERA);
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        PokemonEntity boss = raid == null ? null : SvRaidAccess.getBoss(raid);
        PokemonEntity target = onOwnPokemon ? null : SvRaidWin.getCopy(player.getUUID());
        if (target == null && !onOwnPokemon && boss != null && !boss.isRemoved()) target = boss;
        if (target == null) {
            target = player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(32),
                    entity -> onOwnPokemon ? player.getUUID().equals(entity.getOwnerUUID()) : entity.getOwnerUUID() == null).stream()
                    .min(Comparator.comparingDouble(entity -> {
                        Vec3 toEntity = entity.position().add(0, entity.getBbHeight() / 2, 0).subtract(eye);
                        return toEntity.length() * (2 - toEntity.normalize().dot(look));
                    })).orElse(null);
        }

        PokemonEntity posSource = onOwnPokemon ? boss : target;
        Vec3 lastBossPos = SvRaidWin.getLastBossPos(player.getUUID());
        Vec3 pos;
        if (posSource != null) pos = posSource.position();
        else if (lastBossPos != null) pos = lastBossPos;
        else pos = eye.add(look.scale(onOwnPokemon ? 12 : 8));
        String teraType = "normal";
        if (target != null) {
            teraType = target.getPokemon().getAspects().stream().filter(aspect -> aspect.startsWith("msd:tera_"))
                    .map(aspect -> aspect.substring(9)).findFirst().orElse(target.getPokemon().getTeraType().showdownId());
        }

        Component pokemonName;
        if (target != null) pokemonName = target.getPokemon().getSpecies().getTranslatedName();
        else pokemonName = Component.literal("Pokémon");
        playScene(player, kind, target, pos, teraType, pokemonName, number);
        context.getSource().sendSuccess(() -> Component.literal("[svfx] " + kind + " on " + pokemonName.getString()), false);
        return 1;
    }
}
