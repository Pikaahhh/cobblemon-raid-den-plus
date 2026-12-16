package dev.raiddenplus.maxmove;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.battles.dispatch.BattleDispatch;
import com.cobblemon.mod.common.battles.dispatch.UntilDispatch;
import com.cobblemon.mod.common.battles.interpreter.instructions.DamageInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.FailInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.MissInstruction;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.RaidCam;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayerConnection;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server side of the Max Move effects. Mega Showdown gives the battle its Max Moves; when one is used (compat.mixin.
 * RaidMoveDispatchMixin, as Cobblemon's MoveInstruction dispatch starts and "X used Max Flare!" is sent), everyone who can see the user
 * is sent Play: the move, the user and target entities, and whether it landed (nothing it caused was a miss or failure). The
 * battle's players and spectators also get the camera; everyone else just sees the effect. The battle is then held, with a dispatch
 * pushed to the front, for the move's length (2.7 to 6.5 s, from MaxMoveFx), so the damage, messages and weather or terrain land
 * after it as in Sword. Only Max raid battles get this; every other battle keeps Cobblemon's own move animations, as do G-Max Moves.
 * <p>In dev builds the maxmove command plays a move outside battle: maxmove &lt;move&gt; [target] uses the Pokémon nearest the player
 * (aimed at the given entity, else the Pokémon nearest the user, else a spot ahead), maxmove &lt;move&gt; boss aims at the biggest
 * Pokémon within BOSS_REACH blocks, and maxmove all [boss] plays every move in turn. Nothing is held.
 */
public final class MaxMoves {
    /** A Max Move to play: a token, the Showdown id, the user's entity id, the targets' ids (if none, the spot x y z), whether it
     *  landed, whether this client's camera follows it, the user's attack animation (physical, special or status) and whether it is
     *  part of a battle, in which case the client drops Cobblemon's own attack and hurt animations for it (MaxMovesClient.swallow). */
    public record Play(int token, String move, int user, int[] targets, double x, double y, double z, boolean hit, boolean camera, String anim,
                       boolean battle) implements CustomPacketPayload {
        public static final Type<Play> TYPE = new Type<>(RaidDenPlus.id("max_move"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.token);
            buf.writeUtf(p.move);
            buf.writeVarInt(p.user);
            buf.writeVarInt(p.targets.length);
            for (int id : p.targets) buf.writeVarInt(id);
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
            buf.writeBoolean(p.hit);
            buf.writeBoolean(p.camera);
            buf.writeUtf(p.anim);
            buf.writeBoolean(p.battle);
        }, buf -> {
            int token = buf.readVarInt();
            String move = buf.readUtf();
            int user = buf.readVarInt();
            int[] targets = new int[Math.min(8, buf.readVarInt())];
            for (int i = 0; i < targets.length; i++) targets[i] = buf.readVarInt();
            return new Play(token, move, user, targets, buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean(), buf.readBoolean(),
                    buf.readUtf(), buf.readBoolean());
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Extra hold beyond the move's own length, in seconds, to cover the packet's trip and a frame or two. */
    static final double SLACK = 0.2;
    /** The gap between moves for the dev "maxmove all" command, in seconds. */
    static final double GAP = 1.5;
    private static int tokens;
    private static final List<Queued> QUEUE = new ArrayList<>();

    private record Queued(UUID player, String move, long at, boolean boss) {
    }

    /** How far from the player the dev "maxmove ... boss" command looks for the biggest Pokémon, in blocks. */
    static final double BOSS_REACH = 64;

    public static void register() {
        Packets.toClient(Play.TYPE, Play.CODEC);
        if (!DevBuild.on()) return;
        DevCommands.register(dev -> dev
                        .then(Commands.literal("maxmove")
                                .then(Commands.argument("move", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(suggestions(), b))
                                        .executes(c -> dev(c, null, false))
                                        .then(Commands.literal("boss").executes(c -> dev(c, null, true)))
                                        .then(Commands.argument("target", EntityArgument.entity()).executes(c -> dev(c, EntityArgument.getEntity(c, "target"), false))))));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (QUEUE.isEmpty()) return;
            long now = System.nanoTime();
            for (Queued q : new ArrayList<>(QUEUE)) {
                if (now < q.at) continue;
                QUEUE.remove(q);
                ServerPlayer p = event.getServer().getPlayerList().getPlayer(q.player);
                if (p != null) devPlay(p, q.move, null, null, q.boss);
            }
        });
    }

    private static List<String> suggestions() {
        List<String> out = new ArrayList<>();
        for (String id : MaxMoveList.ids()) out.add(id.substring(3));
        out.add("all");
        return out;
    }

    /** Called by compat.mixin.RaidMoveDispatchMixin at the start of a move's dispatch, on the server thread. For a Max Move in a Max
     *  raid, tells everyone who can see it and holds the battle for its length; other moves and battles are ignored. */
    public static void used(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target) {
        try {
            if (MaxRaids.raidOf(battle) == null) return;
            String id = move.getEffect().getId().toLowerCase(Locale.ROOT);
            // a G-Max Move (a 6 star Max den's Gigantamax boss, compat.SvRaidStars) has no look of its own: its type's Max Move's
            MaxMoveFx.Move own = MaxMoveList.of(id);
            String typed = own == null ? gmaxFallback(id) : null;
            MaxMoveFx.Move m = own != null ? own : typed == null ? null : MaxMoveList.of(typed);
            if (m == null) return;
            if (own == null) {
                RaidDenPlus.LOGGER.debug("{}: shown as {} (its type's Max Move)", id, m.name);
                id = typed;
            }
            BattlePokemon user = move.getUserPokemon();
            PokemonEntity at = user == null ? null : user.getEntity();
            if (at == null) {
                RaidDenPlus.LOGGER.debug("{}: the user has no entity, so nothing is shown or held", m.name);
                return;
            }
            List<Integer> ids = new ArrayList<>();
            for (String pnx : move.getSpreadTargets())
                for (var slot : battle.getActivePokemon())
                    if (pnx.equals(slot.getPNX()) && slot.getBattlePokemon() != null && slot.getBattlePokemon().getEntity() != null) {
                        int e = slot.getBattlePokemon().getEntity().getId();
                        if (e != at.getId() && !ids.contains(e)) ids.add(e);
                    }
            if (ids.isEmpty() && target != null && target != user && target.getEntity() != null) ids.add(target.getEntity().getId());
            boolean hit = landed(move);
            int token = ++tokens;
            Vec3 spot = at.position().add(at.getLookAngle().multiply(1, 0, 1).normalize().scale(8));
            int[] targets = ids.stream().mapToInt(Integer::intValue).toArray();
            String anim = category(id, user.getEffectedPokemon());
            // in a Max raid every raider gets the camera, not only the players in this battle (compat.RaidCam.maxWatchers)
            Set<ServerPlayer> cam = watchers(at, battle);
            RaidCam.maxWatchers(battle, at, id, cam);
            int sent = send(at, cam, new Play(token, id, at.getId(), targets, spot.x, spot.y, spot.z, hit, true, anim, true));
            long start = System.nanoTime();
            double hold = m.length + SLACK;
            battle.dispatchToFront((BattleDispatch) b -> new UntilDispatch(() -> {
                boolean done = (System.nanoTime() - start) / 1e9 >= hold;
                if (done) {
                    RaidDenPlus.LOGGER.debug("{} by {}: the battle goes on after {} s", m.name, user.getName().getString(),
                            String.format(Locale.ROOT, "%.2f", (System.nanoTime() - start) / 1e9));
                }
                return done;
            }));
            RaidDenPlus.LOGGER.debug("{} by {} on {} target(s){}: sent to {}, battle held {} s, attack animation {}", m.name, user.getName().getString(), targets.length,
                    hit ? "" : " (missed or failed)", sent, String.format(Locale.ROOT, "%.2f", hold), anim);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't play a Max Move effect", e);
        }
    }

    /** Plays a Max Move outside a battle, such as a Max raid boss hitting a helper's Pokémon (compat.SvRaidHelpers). Everyone who can
     *  see the user gets the effect and the players in cam also get the camera; the Pokémon play their own attack and hurt animations
     *  on its beats. Returns the move's length in seconds, or -1 when there is no such move. */
    public static double playOn(PokemonEntity user, Entity target, String id, Set<ServerPlayer> cam) {
        MaxMoveFx.Move m = MaxMoveList.of(id);
        if (m == null && gmaxFallback(id) != null) m = MaxMoveList.of(gmaxFallback(id));   // a G-Max Move: its type's look
        if (m == null || user == null || target == null) return -1;
        Vec3 spot = target.position();
        String anim = category(m.id, user.getPokemon());
        int sent = send(user, cam, new Play(++tokens, m.id, user.getId(), new int[]{target.getId()}, spot.x, spot.y, spot.z, true, true, anim, false));
        RaidDenPlus.LOGGER.debug("{} by {} on {} outside battle: sent to {}, {} with the camera, attack animation {}", m.name,
                user.getPokemon().getSpecies().getName(), target.getName().getString(), sent, cam.size(), anim);
        return m.length;
    }

    /** Each species' G-Max Move (Mega Showdown's gmaxMap in its battle-actions.js). */
    private static final Map<String, String> GMAX = Map.ofEntries(Map.entry("venusaur", "gmaxvinelash"),
            Map.entry("charizard", "gmaxwildfire"), Map.entry("blastoise", "gmaxcannonade"), Map.entry("butterfree", "gmaxbefuddle"),
            Map.entry("pikachu", "gmaxvoltcrash"), Map.entry("meowth", "gmaxgoldrush"), Map.entry("machamp", "gmaxchistrike"),
            Map.entry("gengar", "gmaxterror"), Map.entry("kingler", "gmaxfoamburst"), Map.entry("lapras", "gmaxresonance"),
            Map.entry("eevee", "gmaxcuddle"), Map.entry("snorlax", "gmaxreplenish"), Map.entry("garbodor", "gmaxmalodor"),
            Map.entry("melmetal", "gmaxmeltdown"), Map.entry("copperajah", "gmaxsteelsurge"), Map.entry("duraludon", "gmaxdepletion"),
            Map.entry("corviknight", "gmaxwindrage"), Map.entry("orbeetle", "gmaxgravitas"), Map.entry("toxtricity", "gmaxstunshock"),
            Map.entry("centiskorch", "gmaxcentiferno"), Map.entry("hatterene", "gmaxsmite"), Map.entry("grimmsnarl", "gmaxsnooze"),
            Map.entry("alcremie", "gmaxfinale"), Map.entry("drednaw", "gmaxstonesurge"), Map.entry("coalossal", "gmaxvolcalith"),
            Map.entry("flapple", "gmaxtartness"), Map.entry("appletun", "gmaxsweetness"), Map.entry("sandaconda", "gmaxsandblast"),
            Map.entry("inteleon", "gmaxhydrosnipe"), Map.entry("cinderace", "gmaxfireball"), Map.entry("rillaboom", "gmaxdrumsolo"));

    /** The Max Move a Dynamaxed Pokémon's move of this type becomes: its G-Max Move when it has the Gigantamax Factor and that Move
     *  is of this type (a 6 star Max den's boss on a helper, compat.SvRaidHelpers), otherwise the type's Max Move (ofType). */
    public static @Nullable String ofType(@Nullable Pokemon user, String type) {
        String gmax = user != null && user.getGmaxFactor() ? GMAX.get(user.getSpecies().getResourceIdentifier().getPath()) : null;
        if (gmax != null) {
            MoveTemplate template = Moves.getByName(gmax);
            if (template != null && template.getElementalType().getName().equalsIgnoreCase(type)) return gmax;
        }
        return ofType(type);
    }

    /** A G-Max Move's ("gmaxwildfire") Max Move of its type ("maxflare"), from Cobblemon's move data; null for anything else. */
    static @Nullable String gmaxFallback(String id) {
        if (!id.startsWith("gmax")) return null;
        MoveTemplate template = Moves.getByName(id);
        return template == null ? null : ofType(template.getElementalType().getName());
    }

    /** The Max Move for a type ("Fire" or "fire" gives maxflare), or null. */
    public static @Nullable String ofType(String type) {
        for (Map.Entry<String, String> e : TYPES.entrySet()) if (e.getValue().equalsIgnoreCase(type)) return e.getKey();
        return null;
    }

    /** Each Max Move's type. Max Guard has none, since every status move becomes it. */
    private static final Map<String, String> TYPES = Map.ofEntries(Map.entry("maxflare", "fire"), Map.entry("maxgeyser", "water"),
            Map.entry("maxlightning", "electric"), Map.entry("maxovergrowth", "grass"), Map.entry("maxhailstorm", "ice"),
            Map.entry("maxknuckle", "fighting"), Map.entry("maxooze", "poison"), Map.entry("maxquake", "ground"), Map.entry("maxairstream", "flying"),
            Map.entry("maxmindstorm", "psychic"), Map.entry("maxflutterby", "bug"), Map.entry("maxrockfall", "rock"), Map.entry("maxphantasm", "ghost"),
            Map.entry("maxwyrmwind", "dragon"), Map.entry("maxdarkness", "dark"), Map.entry("maxsteelspike", "steel"), Map.entry("maxstarfall", "fairy"),
            Map.entry("maxstrike", "normal"));

    /** The user's attack animation for a Max Move: its damage category, which follows the base move. The battle doesn't say which
     *  move that was, so the user's own moves of the Max Move's type decide, then whichever attack stat is higher. Max Guard is
     *  "status". */
    static String category(String id, @Nullable Pokemon pokemon) {
        if (id.equals("maxguard")) return "status";
        String type = TYPES.get(id);
        int physical = 0, special = 0;
        if (pokemon != null && type != null)
            for (Move move : pokemon.getMoveSet().getMoves()) {
                if (!type.equalsIgnoreCase(move.getTemplate().getElementalType().getName())) continue;
                String c = move.getTemplate().getDamageCategory().getName().toLowerCase(Locale.ROOT);
                if (c.equals("physical")) physical++;
                else if (c.equals("special")) special++;
            }
        if (physical != special) return physical > special ? "physical" : "special";
        return pokemon == null || pokemon.getAttack() >= pokemon.getSpecialAttack() ? "physical" : "special";
    }

    /** Whether the move landed: nothing it caused was a failure, and it either hurt someone or missed nobody. */
    private static boolean landed(MoveInstruction move) {
        boolean missed = false, hurt = false;
        for (Object i : move.getInstructionSet().findInstructionsCausedBy(move)) {
            if (i instanceof FailInstruction) return false;
            if (i instanceof MissInstruction) missed = true;
            if (i instanceof DamageInstruction) hurt = true;
        }
        return hurt || !missed;
    }

    /** The battle's players and spectators, who get the camera. */
    private static Set<ServerPlayer> watchers(Entity user, PokemonBattle battle) {
        Set<ServerPlayer> cam = new LinkedHashSet<>(battle.getPlayers());
        if (user.level().getServer() != null)
            for (UUID u : battle.getSpectators()) {
                ServerPlayer p = user.level().getServer().getPlayerList().getPlayer(u);
                if (p != null) cam.add(p);
            }
        return cam;
    }

    /** Sends Play with the camera to cam, and without it to everyone else tracking the user. Returns how many were sent. */
    private static int send(Entity user, Set<ServerPlayer> cam, Play play) {
        int sent = 0;
        for (ServerPlayer p : cam) {
            if (!Packets.canSend(p, Play.TYPE)) continue;
            PacketDistributor.sendToPlayer(p, play);
            sent++;
        }
        Play onlook = new Play(play.token, play.move, play.user, play.targets, play.x, play.y, play.z, play.hit, false, play.anim, play.battle);
        for (ServerPlayer p : tracking(user)) {
            if (cam.contains(p) || !Packets.canSend(p, Play.TYPE)) continue;
            PacketDistributor.sendToPlayer(p, onlook);
            sent++;
        }
        return sent;
    }

    /** The players whose clients are tracking this entity (not the entity itself). */
    private static List<ServerPlayer> tracking(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return List.of();
        ChunkMap.TrackedEntity tracked = level.getChunkSource().chunkMap.entityMap.get(entity.getId());
        if (tracked == null) return List.of();
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayerConnection connection : tracked.seenBy) players.add(connection.getPlayer());
        return players;
    }

    private static int dev(CommandContext<CommandSourceStack> ctx, @Nullable Entity target, boolean boss) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String move = StringArgumentType.getString(ctx, "move").toLowerCase(Locale.ROOT);
        if (move.equals("all")) {
            long at = System.nanoTime();
            for (MaxMoveFx.Move m : MaxMoveList.all()) {
                QUEUE.add(new Queued(player.getUUID(), m.id, at, boss));
                at += Math.round((m.length + GAP) * 1e9);
            }
            ctx.getSource().sendSuccess(() -> Component.literal("[maxmove] every Max Move in turn, " + MaxMoveList.ids().size() + " of them" + (boss ? ", on the biggest Pokémon near" : "")), false);
            return 1;
        }
        if (!move.startsWith("max")) move = "max" + move;
        if (MaxMoveList.of(move) == null) {
            ctx.getSource().sendFailure(Component.literal("[maxmove] moves: " + String.join(", ", suggestions())));
            return 0;
        }
        String said = devPlay(player, move, target, ctx.getSource(), boss);
        return said == null ? 0 : 1;
    }

    /** Plays a move by the Pokémon nearest the player (with boss, aimed at the biggest Pokémon nearby). Returns null if there is none. */
    private static @Nullable String devPlay(ServerPlayer player, String move, @Nullable Entity target, @Nullable CommandSourceStack source, boolean boss) {
        MaxMoveFx.Move m = MaxMoveList.of(move);
        if (boss && m != null && !m.id.equals("maxguard")) {
            // the tallest, preferring a wild one among those close to its height, so a den's boss wins over the player's own Dynamax
            List<PokemonEntity> near = player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(BOSS_REACH));
            double tallest = 0;
            for (PokemonEntity e : near) tallest = Math.max(tallest, e.getBbHeight());
            PokemonEntity big = null;
            for (PokemonEntity e : near) {
                if (e.getBbHeight() < tallest * 0.8) continue;
                boolean wild = e.getOwnerUUID() == null, bigWild = big != null && big.getOwnerUUID() == null;
                if (big == null || wild && !bigWild || wild == bigWild && e.getBbHeight() > big.getBbHeight()) big = e;
            }
            if (big == null) {
                if (source != null) source.sendFailure(Component.literal("[maxmove] no Pokémon within " + (int) BOSS_REACH + " blocks to aim at"));
                return null;
            }
            target = big;
        }
        PokemonEntity user = null;
        double best = Double.MAX_VALUE;
        for (PokemonEntity e : player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(32))) {
            if (e == target) continue;
            double d = e.distanceToSqr(player);
            if (d < best) {
                best = d;
                user = e;
            }
        }
        if (user == null || m == null) {
            if (source != null) source.sendFailure(Component.literal("[maxmove] no Pokémon within 32 blocks to use it"));
            return null;
        }
        Entity aim = target;
        String from = target != null ? (boss ? "the biggest Pokémon near" : "the given target") : "";
        if (aim == null && !m.id.equals("maxguard")) {
            best = 40 * 40;
            for (PokemonEntity e : user.level().getEntitiesOfClass(PokemonEntity.class, user.getBoundingBox().inflate(40))) {
                if (e == user) continue;
                double d = e.distanceToSqr(user);
                if (d < best) {
                    best = d;
                    aim = e;
                }
            }
            from = aim != null ? "the Pokémon nearest the user" : "nothing near: a spot ahead of the user";
        }
        Vec3 ahead = player.getLookAngle().multiply(1, 0, 1);
        if (ahead.lengthSqr() < 1e-4) ahead = new Vec3(0, 0, 1);
        Vec3 spot = user.position().add(ahead.normalize().scale(Math.max(8, user.getBbHeight() * 2.5)));
        int[] targets = aim == null || m.id.equals("maxguard") ? new int[0] : new int[]{aim.getId()};
        // the player who asked gets the camera
        int sent = send(user, Set.of(player), new Play(++tokens, m.id, user.getId(), targets, spot.x, spot.y, spot.z, true, true, category(m.id, user.getPokemon()), false));
        String what = m.name + " by " + user.getPokemon().getSpecies().getName() + (targets.length > 0 ? " on " + aim.getName().getString() : m.id.equals("maxguard") ? "" : " at a spot ahead");
        RaidDenPlus.LOGGER.debug("Dev Max Move {} by {}: {} ({}; user {} blocks tall{}), sent to {}", move, player.getName().getString(), what, from,
                String.format(Locale.ROOT, "%.1f", user.getBbHeight()), aim == null ? "" : ", target " + String.format(Locale.ROOT, "%.1f", aim.getBbHeight()) + " blocks tall, "
                        + String.format(Locale.ROOT, "%.1f", aim.distanceTo(user)) + " away", sent);
        if (source != null) source.sendSuccess(() -> Component.literal("[maxmove] " + what), false);
        return what;
    }
}
