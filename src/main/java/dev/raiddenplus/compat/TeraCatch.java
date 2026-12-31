package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.cobblemon.mod.common.pokemon.Species;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.SoloEntities;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

public final class TeraCatch {
    private static final int EXTRA_TICKS = 4;
    private static final String PREVIEW_KEY = "tera_catch_preview";
    private static final CaptureContext CAUGHT = new CaptureContext(3, true, false);
    private static final Map<UUID, Preview> PREVIEWS = new HashMap<>();
    private static long now;

    public record Play(int entityId, String ball, String tera, int shakes, boolean success, boolean critical, boolean preview)
            implements CustomPacketPayload {
        public static final Type<Play> TYPE = new Type<>(RaidDenPlus.id("tera_catch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.of((buf, play) -> {
            buf.writeVarInt(play.entityId).writeUtf(play.ball).writeUtf(play.tera).writeVarInt(play.shakes);
            buf.writeBoolean(play.success).writeBoolean(play.critical).writeBoolean(play.preview);
        }, buf -> new Play(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                buf.readBoolean()));

        TeraCatchPlan.CatchResult toShow() {
            ResourceLocation ballId = ResourceLocation.tryParse(ball);
            PokeBall pokeBall = ballId == null ? null : PokeBalls.getPokeBall(ballId);
            return new TeraCatchPlan.CatchResult(shakes, success, critical, pokeBall != null && pokeBall.getAncient());
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private record Preview(String ball, String tera, CaptureContext result, long startsAt, long endsAt) {}

    static void register() {
        Packets.registerToClient(Play.TYPE, Play.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> PREVIEWS.clear());
    }

    static int send(ServerPlayer player, PokemonEntity target, String ball, String tera, CaptureContext result, boolean preview) {
        Play play = new Play(target.getId(), ball, tera, MaxCatch.getShakes(result), result.isSuccessfulCapture(),
                result.isCriticalCapture(), preview);
        PacketDistributor.sendToPlayer(player, play);
        return (int) Math.ceil(play.toShow().getSeconds() * 20) + EXTRA_TICKS;
    }

    private static void tick(MinecraftServer server) {
        if (PREVIEWS.isEmpty()) return;

        now++;
        PREVIEWS.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Preview preview = entry.getValue();
            if (player == null) return true;
            if (now == preview.startsAt) {
                if (!(SoloEntities.get(entry.getKey(), PREVIEW_KEY) instanceof PokemonEntity pokemon)) return true;
                entry.setValue(new Preview(preview.ball, preview.tera, preview.result, preview.startsAt,
                        now + send(player, pokemon, preview.ball, preview.tera, preview.result, true)));
                return false;
            }
            if (now < preview.endsAt) return false;
            SoloEntities.remove(entry.getKey(), PREVIEW_KEY);
            return true;
        });
    }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        var ball = Commands.argument("ball", ResourceLocationArgument.id())
                .suggests((context, builder) ->
                        SharedSuggestionProvider.suggestResource(PokeBalls.all().stream().map(PokeBall::getName), builder))
                .executes(context -> previewCommand(context, 3, CAUGHT))
                .then(Commands.literal("critical")
                        .executes(context -> previewCommand(context, 3, new CaptureContext(1, true, true))))
                .then(Commands.literal("fail")
                        .executes(context -> previewCommand(context, 3, new CaptureContext(1, false, false))));
        var type = Commands.argument("type", StringArgumentType.word())
                .suggests((context, builder) ->
                        SharedSuggestionProvider.suggest(ElementalTypes.all().stream().map(ElementalType::getShowdownId), builder))
                .executes(context -> previewCommand(context, 2, CAUGHT))
                .then(ball);
        var species = Commands.argument("species", StringArgumentType.string())
                .suggests((context, builder) ->
                        SharedSuggestionProvider.suggest(PokemonSpecies.getSpecies().stream().map(Species::showdownId), builder))
                .executes(context -> previewCommand(context, 1, CAUGHT))
                .then(type);
        return Commands.literal("teracatch").executes(context -> previewCommand(context, 0, CAUGHT)).then(species);
    }

    private static int previewCommand(CommandContext<CommandSourceStack> context, int argumentCount, CaptureContext result) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) return 0;

        String species = "gardevoir";
        String tera = "fairy";
        ResourceLocation ballId = PokeBalls.INSTANCE.getPOKE_BALL().getName();
        if (argumentCount > 0) species = StringArgumentType.getString(context, "species");
        if (argumentCount > 1) tera = StringArgumentType.getString(context, "type");
        if (argumentCount > 2) ballId = ResourceLocationArgument.getId(context, "ball");
        // Ids without a namespace come through as minecraft
        if (ballId.getNamespace().equals("minecraft")) ballId = ResourceLocation.fromNamespaceAndPath("cobblemon", ballId.getPath());
        PokemonProperties properties = PokemonProperties.Companion.parse(species);
        if (PokeBalls.getPokeBall(ballId) == null || properties.getSpecies() == null
                || ElementalTypes.get(tera) == null && !MaxRaids.STELLAR.equals(tera)) {
            context.getSource()
                    .sendFailure(Component.literal("[tera catch] no such species, type or ball: " + species + " " + tera + " " + ballId));
            return 0;
        }

        PokemonEntity pokemon = new PokemonEntity(player.serverLevel(), properties.create(), CobblemonEntities.POKEMON);
        Vec3 ahead = player.getLookAngle().multiply(1, 0, 1);
        ahead = ahead.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : ahead.normalize();
        Vec3 spawnPos = player.position().add(ahead.scale(9));
        for (int i = 0; i < 3; i++) {
            BlockPos pos = BlockPos.containing(spawnPos);
            if (!player.serverLevel().getBlockState(pos).getCollisionShape(player.serverLevel(), pos).isEmpty()) {
                spawnPos = new Vec3(spawnPos.x, pos.getY() + 1, spawnPos.z);
            }
        }

        float yaw = (float) Math.toDegrees(Math.atan2(ahead.x, -ahead.z));
        pokemon.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, yaw, 0);
        pokemon.setYHeadRot(yaw);
        pokemon.setYBodyRot(yaw);
        pokemon.setNoAi(true);
        pokemon.setNoGravity(true);
        pokemon.setInvulnerable(true);
        pokemon.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
        if (SoloEntities.spawnFor(player.getUUID(), player.serverLevel(), PREVIEW_KEY, pokemon) == null) return 0;
        PREVIEWS.put(player.getUUID(), new Preview(ballId.toString(), tera, result, now + 10, Long.MAX_VALUE));
        String message = "[tera catch] " + species + ", Tera " + tera + ", "
                + ballId + (result.isSuccessfulCapture() ? "" : ", breaks free");
        context.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }
}
