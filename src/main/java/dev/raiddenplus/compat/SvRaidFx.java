package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevCommands;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Server side of the Tera raid's scenes: tells one player's client to play one. */
public final class SvRaidFx {
    public static final String BEATEN = "beaten";
    public static final String NO_CATCH = "nocatch";
    public static final String REVIVE = "revive";
    public static final String RESEND = "resend";
    public static final String TERA = "tera";
    public static final String GAME_OVER = "gameover";
    public static final String LOSE = "lose";
    public static final String WHITE = "whiteout";
    public static final String STOP = "stop";
    static final List<String> KINDS = List.of(BEATEN, NO_CATCH, REVIVE, RESEND, TERA, GAME_OVER, LOSE, WHITE, STOP);

    public record Play(String kind, int entity, Vec3 at, String tera, Component name, int number) implements CustomPacketPayload {
        public static final Type<Play> TYPE = new Type<>(RaidDenPlus.id("sv_raid_fx"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUtf(p.kind);
            buf.writeVarInt(p.entity);
            buf.writeDouble(p.at.x);
            buf.writeDouble(p.at.y);
            buf.writeDouble(p.at.z);
            buf.writeUtf(p.tera);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.name);
            buf.writeVarInt(p.number);
        }, buf -> new Play(buf.readUtf(), buf.readVarInt(), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readUtf(),
                ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private SvRaidFx() {
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(Play.TYPE, Play.CODEC);
        DevCommands.register(dev -> dev.then(Commands.literal("svfx")
                .then(Commands.argument("kind", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(KINDS, b))
                        .executes(c -> dev(c, 10))
                        .then(Commands.argument("number", IntegerArgumentType.integer(0, 600))
                                .executes(c -> dev(c, IntegerArgumentType.getInteger(c, "number")))))));
    }

    public static void play(ServerPlayer player, String kind, @Nullable Entity entity, Vec3 at, String tera, Component name, int number) {
        if (!ServerPlayNetworking.canSend(player, Play.TYPE)) return;
        ServerPlayNetworking.send(player, new Play(kind, entity == null ? -1 : entity.getId(), at, tera, name, number));
    }

    private static int dev(CommandContext<CommandSourceStack> ctx, int number) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String kind = StringArgumentType.getString(ctx, "kind");
        if (!KINDS.contains(kind)) {
            ctx.getSource().sendFailure(Component.literal("[svfx] kinds: " + KINDS));
            return 0;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        boolean own = kind.equals(RESEND) || kind.equals(TERA);
        PokemonEntity best = own ? null : SvRaidWin.copyOf(player.getUUID());
        String from = best != null ? "their copy of the won boss" : "";
        RaidInstance raid = SvRaidAccess.raidOf(player);
        PokemonEntity raidBoss = raid != null ? SvRaidAccess.boss(raid) : null;
        if (best == null && !own && raidBoss != null && !raidBoss.isRemoved()) {
            best = raidBoss;
            from = "the raid's boss";
        }
        if (best == null) {
            double bestScore = Double.MAX_VALUE;
            for (PokemonEntity e : player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(32))) {
                if (own ? !player.getUUID().equals(e.getOwnerUUID()) : e.getOwnerUUID() != null) continue;
                Vec3 to = e.position().add(0, e.getBbHeight() / 2, 0).subtract(eye);
                double score = to.length() * (2 - to.normalize().dot(look));
                if (score < bestScore) {
                    bestScore = score;
                    best = e;
                }
            }
            if (best != null) from = own ? "their own Pokémon" : "the nearest wild Pokémon";
        }
        Vec3 spot = SvRaidWin.lastBossSpot(player.getUUID());
        Vec3 at = best != null ? best.position() : spot != null ? spot : eye.add(look.scale(8));
        if (own) {
            at = raidBoss != null ? raidBoss.position() : spot != null ? spot : eye.add(look.scale(12));
        }
        if (best == null) from = spot != null ? "nothing near: the last won boss's place" : "nothing near: 8 ahead";
        String tera = "normal";
        if (best != null) {
            tera = best.getPokemon()
                    .getAspects()
                    .stream()
                    .filter(a -> a.startsWith("msd:tera_"))
                    .map(a -> a.substring(9))
                    .findFirst()
                    .orElse(best.getPokemon().getTeraType().showdownId());
        }
        Component name = best != null ? best.getPokemon().getSpecies().getTranslatedName() : Component.literal("Pokémon");
        play(player, kind, best, at, tera, name, number);
        RaidDenPlus.LOGGER.debug("Dev scene {} by {} on {} ({}), at {} {} {}", kind, player.getName().getString(),
                best == null ? "-" : best.getName().getString(), from, Math.round(at.x), Math.round(at.y), Math.round(at.z));
        ctx.getSource().sendSuccess(() -> Component.literal("[svfx] " + kind + " on " + name.getString()), false);
        return 1;
    }
}
