package dev.raiddenplus.maxmove;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.*;
import com.cobblemon.mod.common.battles.dispatch.BattleDispatch;
import com.cobblemon.mod.common.battles.dispatch.UntilDispatch;
import com.cobblemon.mod.common.battles.interpreter.instructions.*;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidCam;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class MaxMoves {
    public record PlayPacket(int token, String move, int userId, int[] targetIds, double x, double y, double z, boolean landed,
            boolean withCamera, String animation, boolean inBattle) implements CustomPacketPayload {
        public static final Type<PlayPacket> TYPE = new Type<>(RaidDenPlus.id("max_move"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayPacket> CODEC = StreamCodec.ofMember(PlayPacket::write,
                PlayPacket::new);

        private PlayPacket(RegistryFriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readUtf(), buf.readVarInt(), buf.readVarIntArray(8), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(), buf.readBoolean());
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeVarInt(token);
            buf.writeUtf(move);
            buf.writeVarInt(userId);
            buf.writeVarIntArray(targetIds);
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
            buf.writeBoolean(landed);
            buf.writeBoolean(withCamera);
            buf.writeUtf(animation);
            buf.writeBoolean(inBattle);
        }

        @Override public Type<PlayPacket> type() { return TYPE; }
    }

    private record QueuedMove(UUID playerId, String move, long startsAt, boolean onBoss) {}

    private static final Map<String, String> MAX_MOVE_TYPES = Map.ofEntries(Map.entry("maxflare", "fire"), Map.entry("maxgeyser", "water"),
            Map.entry("maxlightning", "electric"), Map.entry("maxovergrowth", "grass"), Map.entry("maxhailstorm", "ice"),
            Map.entry("maxknuckle", "fighting"), Map.entry("maxooze", "poison"), Map.entry("maxquake", "ground"),
            Map.entry("maxairstream", "flying"), Map.entry("maxmindstorm", "psychic"), Map.entry("maxflutterby", "bug"),
            Map.entry("maxrockfall", "rock"), Map.entry("maxphantasm", "ghost"), Map.entry("maxwyrmwind", "dragon"),
            Map.entry("maxdarkness", "dark"), Map.entry("maxsteelspike", "steel"), Map.entry("maxstarfall", "fairy"),
            Map.entry("maxstrike", "normal"));
    private static final int BOSS_SEARCH_RANGE = 64;
    private static final List<QueuedMove> DEV_QUEUE = new ArrayList<>();
    private static int lastToken;

    public static void register() {
        Packets.registerToClient(PlayPacket.TYPE, PlayPacket.CODEC);
        MaxMoveStyle.register();
        if (!DevBuild.isDevBuild()) return;

        DevCommands.register(dev -> dev.then(Commands.literal("maxmove")
                .then(Commands.argument("move", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(getSuggestions(), builder))
                        .executes(context -> runCommand(context, null, false))
                        .then(Commands.literal("boss").executes(context -> runCommand(context, null, true)))
                        .then(Commands.argument("target", EntityArgument.entity())
                                .executes(context -> runCommand(context, EntityArgument.getEntity(context, "target"), false))))));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            long now = System.nanoTime();
            for (QueuedMove queued : List.copyOf(DEV_QUEUE)) {
                if (now < queued.startsAt) continue;
                DEV_QUEUE.remove(queued);
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(queued.playerId);
                if (player != null) playForDev(player, MaxMoveList.findMove(queued.move), null, null, queued.onBoss);
            }
        });
    }

    public static void onMoveUsed(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target) {
        try {
            String id = move.getEffect().getId().toLowerCase(Locale.ROOT);
            if (MaxMoveList.findMove(id) == null) id = getPlainMaxMove(id);
            MaxMoveFx.Move effect = MaxMoveList.findMove(id);
            BattlePokemon user = move.getUserPokemon();
            PokemonEntity userEntity = user == null ? null : user.getEntity();
            if (effect == null || userEntity == null) return;
            Set<Integer> targets = new LinkedHashSet<>();
            for (String targetPnx : move.getSpreadTargets()) {
                for (var slot : battle.getActivePokemon()) {
                    BattlePokemon battlePokemon = slot.getBattlePokemon();
                    PokemonEntity targetEntity;
                    if (battlePokemon == null || !targetPnx.equals(slot.getPNX())) targetEntity = null;
                    else targetEntity = battlePokemon.getEntity();
                    if (targetEntity != null && targetEntity != userEntity) targets.add(targetEntity.getId());
                }
            }
            if (targets.isEmpty() && target != null && target != user && target.getEntity() != null) {
                targets.add(target.getEntity().getId());
            }
            Vec3 aimPos = userEntity.position().add(userEntity.getLookAngle().multiply(1, 0, 1).normalize().scale(8));
            PlayPacket play = new PlayPacket(++lastToken, id, userEntity.getId(), targets.stream().mapToInt(i -> i).toArray(), aimPos.x,
                    aimPos.y, aimPos.z, hasLanded(move), true, getAttackAnimation(id, user.getEffectedPokemon()), true);
            Set<ServerPlayer> cameraPlayers = getWatchers(userEntity, battle);
            Set<ServerPlayer> allWatchers = new LinkedHashSet<>(cameraPlayers);
            allWatchers.addAll(RaidCam.getBattleWatchers(battle, userEntity));
            double seconds = MaxMoveStyle.getLongestLength(effect, allWatchers);
            RaidCam.addMaxMoveWatchers(battle, userEntity, id, cameraPlayers);
            MaxMoveStyle.sendWait(effect, play.token, seconds, cameraPlayers);
            send(userEntity, cameraPlayers, play);
            long startedAt = System.nanoTime();
            battle.dispatchToFront((BattleDispatch) dispatched ->
                    new UntilDispatch(() -> (System.nanoTime() - startedAt) / 1e9 >= seconds + 0.2));
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't play a Max Move effect", e);
        }
    }

    // G-Max Moves don't have their own effects yet and use the Max Move of their type
    private static @Nullable String getPlainMaxMove(String id) {
        MoveTemplate gmax = null;
        if (id.startsWith("gmax")) gmax = Moves.getByName(id);
        if (gmax == null) return null;
        String type = gmax.getElementalType().getName();
        return MAX_MOVE_TYPES.keySet().stream().filter(maxMove -> MAX_MOVE_TYPES.get(maxMove).equalsIgnoreCase(type)).findFirst()
                .orElse(null);
    }

    private static String getAttackAnimation(String id, @Nullable Pokemon pokemon) {
        if (id.equals("maxguard")) return "status";
        if (pokemon == null) return "physical";
        int physical = 0, special = 0;
        for (Move move : pokemon.getMoveSet().getMoves()) {
            if (!move.getTemplate().getElementalType().getName().equalsIgnoreCase(MAX_MOVE_TYPES.get(id))) continue;
            String category = move.getTemplate().getDamageCategory().getName();
            if (category.equalsIgnoreCase("physical")) physical++;
            if (category.equalsIgnoreCase("special")) special++;
        }
        if (physical != special) {
            return physical > special ? "physical" : "special";
        }
        if (pokemon.getAttack() >= pokemon.getSpecialAttack()) return "physical";
        return "special";
    }

    private static boolean hasLanded(MoveInstruction move) {
        boolean missed = false, dealtDamage = false;
        for (Object instruction : move.getInstructionSet().findInstructionsCausedBy(move)) {
            if (instruction instanceof FailInstruction) return false;
            missed |= instruction instanceof MissInstruction;
            dealtDamage |= instruction instanceof DamageInstruction;
        }
        return dealtDamage || !missed;
    }

    private static Set<ServerPlayer> getWatchers(Entity user, PokemonBattle battle) {
        Set<ServerPlayer> cameraPlayers = new LinkedHashSet<>(battle.getPlayers());
        if (user.getServer() == null) return cameraPlayers;
        for (UUID id : battle.getSpectators()) {
            ServerPlayer player = user.getServer().getPlayerList().getPlayer(id);
            if (player != null) cameraPlayers.add(player);
        }
        return cameraPlayers;
    }

    private static void send(Entity user, Set<ServerPlayer> cameraPlayers, PlayPacket play) {
        for (ServerPlayer player : cameraPlayers) Packets.send(player, play);
        PlayPacket withoutCamera = new PlayPacket(play.token, play.move, play.userId, play.targetIds, play.x, play.y, play.z, play.landed,
                false, play.animation, play.inBattle);
        for (ServerPlayer player : Packets.getTrackingPlayers(user)) {
            if (!cameraPlayers.contains(player)) Packets.send(player, withoutCamera);
        }
    }

    private static List<String> getSuggestions() {
        List<String> names = new ArrayList<>();
        for (String id : MaxMoveList.MOVES.keySet()) names.add(id.substring(3));
        names.add("all");
        return names;
    }

    private static int runCommand(CommandContext<CommandSourceStack> context, @Nullable Entity target,
            boolean boss) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String move = StringArgumentType.getString(context, "move").toLowerCase(Locale.ROOT);
        if (move.equals("all")) {
            long startsAt = System.nanoTime();
            for (MaxMoveFx.Move effect : MaxMoveList.MOVES.values()) {
                DEV_QUEUE.add(new QueuedMove(player.getUUID(), effect.id, startsAt, boss));
                startsAt += Math.round((effect.length + 1.5) * 1e9);
            }
            context.getSource().sendSuccess(() -> Component.literal("[maxmove] every Max Move in turn, " + MaxMoveList.MOVES.size()
                    + " of them"
                    + (boss ? ", on the biggest Pokémon near" : "")), false);
            return 1;
        }

        MaxMoveFx.Move effect = MaxMoveList.findMove(move.startsWith("max") ? move : "max" + move);
        if (effect != null) return playForDev(player, effect, target, context.getSource(), boss);
        context.getSource().sendFailure(Component.literal("[maxmove] moves: " + String.join(", ", getSuggestions())));
        return 0;
    }

    private static List<PokemonEntity> getPokemonNear(Entity from, double range) {
        return from.level().getEntitiesOfClass(PokemonEntity.class, from.getBoundingBox().inflate(range));
    }

    private static @Nullable PokemonEntity findNearest(Entity from, double range, double maxDistance, @Nullable Entity excluded) {
        return getPokemonNear(from, range).stream()
                .filter(entity -> entity != excluded && entity.distanceToSqr(from) < maxDistance * maxDistance)
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(from))).orElse(null);
    }

    private static @Nullable PokemonEntity findBoss(ServerPlayer player) {
        List<PokemonEntity> nearby = getPokemonNear(player, BOSS_SEARCH_RANGE);
        double tallest = nearby.stream().mapToDouble(Entity::getBbHeight).max().orElse(0);
        return nearby.stream().filter(entity -> entity.getBbHeight() >= tallest * 0.8)
                .max(Comparator.comparing((PokemonEntity entity) -> entity.getOwnerUUID() == null).thenComparing(Entity::getBbHeight))
                .orElse(null);
    }

    private static int fail(@Nullable CommandSourceStack source, String text) {
        if (source != null) source.sendFailure(Component.literal("[maxmove] " + text));
        return 0;
    }

    private static int playForDev(ServerPlayer player, MaxMoveFx.Move effect, @Nullable Entity target, @Nullable CommandSourceStack source,
            boolean boss) {
        boolean isGuard = effect.id.equals("maxguard");
        if (boss && !isGuard) {
            target = findBoss(player);
            if (target == null) return fail(source, "no Pokémon within " + BOSS_SEARCH_RANGE + " blocks to aim at");
        }

        PokemonEntity user = findNearest(player, 32, 1e9, target);
        if (user == null) return fail(source, "no Pokémon within 32 blocks to use it");

        if (target == null) target = findNearest(user, 40, 40, user);
        Vec3 ahead = player.getLookAngle().multiply(1, 0, 1);
        if (ahead.lengthSqr() < 1e-4) ahead = new Vec3(0, 0, 1);
        Vec3 aimPos = user.position().add(ahead.normalize().scale(Math.max(8, user.getBbHeight() * 2.5)));
        int[] targets;
        if (target == null || isGuard) targets = new int[0];
        else targets = new int[]{target.getId()};
        send(user, Set.of(player), new PlayPacket(++lastToken, effect.id, user.getId(), targets, aimPos.x, aimPos.y, aimPos.z, true, true,
                getAttackAnimation(effect.id, user.getPokemon()), false));
        String targetText;
        if (isGuard) targetText = "";
        else if (target == null) targetText = " at a spot ahead";
        else targetText = " on " + target.getName().getString();
        if (source != null) {
            source.sendSuccess(() -> Component.literal("[maxmove] " + effect.name + " by " + user.getPokemon().getSpecies()
                    .getName() + targetText), false);
        }
        return 1;
    }
}
