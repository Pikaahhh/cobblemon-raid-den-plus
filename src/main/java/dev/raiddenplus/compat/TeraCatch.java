package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.api.pokeball.catching.CaptureContext;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.solo.SoloEntities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server half of the Tera Raid catch, which follows Scarlet and Violet's scene (ej_raid_hokaku01). When a player throws the
 * ball in a Tera den, SvRaidWin removes it, works out the result with Cobblemon's catch logic (MaxCatch.result) and sends
 * Play. TeraCatchClient plays the scene and the Pokémon is given ticks() later.
 * <p>Dev builds add the teracatch command, which plays it for the caller with any species, Tera type and ball. Nothing is
 * caught.
 */
public final class TeraCatch {
    /** Extra server ticks to cover the payload's trip to the client. */
    private static final int SLACK = 4;
    private static final String PREVIEW = "tera_catch_preview";

    /**
     * Server to client: play the catch on the player's copy of the boss (entity). shakes, success and critical are
     * Cobblemon's result. preview marks a dev command run.
     */
    public record Play(int entity, String ball, String tera, int shakes, boolean success, boolean critical, boolean preview) implements CustomPacketPayload {
        public static final Type<Play> TYPE = new Type<>(RaidDenPlus.id("tera_catch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity);
            buf.writeUtf(p.ball);
            buf.writeUtf(p.tera);
            buf.writeVarInt(p.shakes);
            buf.writeBoolean(p.success);
            buf.writeBoolean(p.critical);
            buf.writeBoolean(p.preview);
        }, buf -> new Play(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean()));

        /** The scene's outcome, which sets its length on both sides. */
        TeraCatchPlan.Show show() {
            ResourceLocation id = ResourceLocation.tryParse(ball);
            PokeBall kind = id == null ? null : PokeBalls.getPokeBall(id);
            return new TeraCatchPlan.Show(shakes, success, critical, kind != null && kind.getAncient());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private TeraCatch() {
    }

    static void register() {
        Packets.toClient(Play.TYPE, Play.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> PREVIEWS.clear());
    }

    /** Starts the scene on this player's client and returns its length in server ticks. */
    static int send(ServerPlayer player, PokemonEntity target, String ball, String tera, CaptureContext result, boolean preview) {
        boolean success = result.isSuccessfulCapture();
        Play play = new Play(target.getId(), ball, tera, MaxCatch.shakes(result), success, result.isCriticalCapture(), preview);
        int ticks = (int) Math.ceil(play.show().seconds() * 20) + SLACK;
        PacketDistributor.sendToPlayer(player, play);
        RaidDenPlus.LOGGER.debug("Tera catch for {} on {} (Tera {}, {}): {}, {} shake(s){}, {} ticks{}", player.getName().getString(), target.getPokemon().getSpecies().getName(),
                tera, ball, success ? "caught" : "breaks free", play.shakes, play.critical ? " (critical)" : "", ticks, preview ? " (preview)" : "");
        return ticks;
    }

    /** A preview: starts when its Pokémon has reached the client, and ends with the scene. */
    private static final class Preview {
        final String ball, tera;
        final CaptureContext result;
        final long starts;
        long ends = Long.MAX_VALUE;

        Preview(String ball, String tera, CaptureContext result, long starts) {
            this.ball = ball;
            this.tera = tera;
            this.result = result;
            this.starts = starts;
        }
    }

    private static final Map<UUID, Preview> PREVIEWS = new HashMap<>();
    private static long now;

    private static void tick(MinecraftServer server) {
        if (PREVIEWS.isEmpty()) return;
        now++;
        PREVIEWS.entrySet().removeIf(e -> {
            ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
            Preview p = e.getValue();
            if (player == null) return true;   // the player has gone, and SoloEntities has dropped their Pokémon
            if (now == p.starts) {
                if (SoloEntities.get(e.getKey(), PREVIEW) instanceof PokemonEntity mon) p.ends = now + send(player, mon, p.ball, p.tera, p.result, true);
                else return true;
            }
            if (now < p.ends) return false;
            SoloEntities.remove(e.getKey(), PREVIEW);
            return true;
        });
    }

    /** The result for a won raid, which is always a catch. */
    private static final CaptureContext CAUGHT = new CaptureContext(3, true, false);

    /**
     * Dev command teracatch [species] [type] [ball] [critical|fail]: plays the scene on a Pokémon only the caller sees, 9
     * blocks ahead. The species can be any Cobblemon property string in quotes ("wailord shiny=true scale_modifier=2").
     */
    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("teracatch").executes(ctx -> dev(ctx, "gardevoir", "fairy", null, CAUGHT))
                .then(Commands.argument("species", StringArgumentType.string())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(PokemonSpecies.getSpecies().stream().map(s -> s.showdownId()), b))
                        .executes(ctx -> dev(ctx, StringArgumentType.getString(ctx, "species"), "fairy", null, CAUGHT))
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(ElementalTypes.all().stream().map(t -> t.getShowdownId()), b))
                                .executes(ctx -> dev(ctx, StringArgumentType.getString(ctx, "species"), StringArgumentType.getString(ctx, "type"), null, CAUGHT))
                                .then(Commands.argument("ball", ResourceLocationArgument.id())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(PokeBalls.all().stream().map(p -> p.getName()), b))
                                        .executes(ctx -> dev(ctx, StringArgumentType.getString(ctx, "species"), StringArgumentType.getString(ctx, "type"),
                                                ResourceLocationArgument.getId(ctx, "ball"), CAUGHT))
                                        .then(Commands.literal("critical").executes(ctx -> dev(ctx, StringArgumentType.getString(ctx, "species"),
                                                StringArgumentType.getString(ctx, "type"), ResourceLocationArgument.getId(ctx, "ball"), new CaptureContext(1, true, true))))
                                        .then(Commands.literal("fail").executes(ctx -> dev(ctx, StringArgumentType.getString(ctx, "species"),
                                                StringArgumentType.getString(ctx, "type"), ResourceLocationArgument.getId(ctx, "ball"), new CaptureContext(1, false, false)))))));
    }

    private static int dev(CommandContext<CommandSourceStack> ctx, String species, String tera, ResourceLocation ball, CaptureContext result) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) return 0;
        // default to Cobblemon's namespace
        ResourceLocation id = ball == null ? PokeBalls.INSTANCE.getPOKE_BALL().getName() : ball.getNamespace().equals("minecraft") ? ResourceLocation.fromNamespaceAndPath("cobblemon", ball.getPath()) : ball;
        PokemonProperties wanted = PokemonProperties.Companion.parse(species);
        if (PokeBalls.getPokeBall(id) == null || wanted.getSpecies() == null || ElementalTypes.get(tera) == null && !MaxRaids.STELLAR.equals(tera)) {
            ctx.getSource().sendFailure(Component.literal("[tera catch] no such species, type or ball: " + species + " " + tera + " " + id));
            return 0;
        }
        PokemonEntity mon = new PokemonEntity(player.serverLevel(), wanted.create(), CobblemonEntities.POKEMON);
        Vec3 ahead = player.getLookAngle().multiply(1, 0, 1);
        ahead = ahead.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : ahead.normalize();
        Vec3 at = player.position().add(ahead.scale(9));
        for (int i = 0; i < 3; i++) {   // up on top of whatever is there
            BlockPos pos = BlockPos.containing(at);
            if (!player.serverLevel().getBlockState(pos).getCollisionShape(player.serverLevel(), pos).isEmpty()) at = new Vec3(at.x, pos.getY() + 1, at.z);
        }
        float yaw = (float) Math.toDegrees(Math.atan2(ahead.x, -ahead.z));   // facing the player
        mon.moveTo(at.x, at.y, at.z, yaw, 0);
        mon.setYHeadRot(yaw);
        mon.setYBodyRot(yaw);
        mon.setNoAi(true);
        mon.setNoGravity(true);
        mon.setInvulnerable(true);
        mon.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
        if (SoloEntities.spawnFor(player.getUUID(), player.serverLevel(), PREVIEW, mon) == null) return 0;
        PREVIEWS.put(player.getUUID(), new Preview(id.toString(), tera, result, now + 10));
        ctx.getSource().sendSuccess(() -> Component.literal("[tera catch] " + species + ", Tera " + tera + ", " + id + (result.isSuccessfulCapture() ? "" : ", breaks free")), false);
        return 1;
    }
}
