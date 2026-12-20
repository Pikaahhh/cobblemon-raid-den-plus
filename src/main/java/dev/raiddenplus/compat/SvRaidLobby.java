package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.api.storage.pc.PCPosition;
import com.cobblemon.mod.common.api.storage.pc.PCStore;
import com.cobblemon.mod.common.api.storage.pc.link.PCLink;
import com.cobblemon.mod.common.api.storage.pc.link.PCLinkManager;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.net.messages.client.storage.pc.ClosePCPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.events.RaidEvents;
import com.necro.raid.dens.common.events.RaidJoinEvent;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.raids.helpers.RaidRegionHelper;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.mixin.RaidCrystalBlockInvoker;
import dev.raiddenplus.dev.DevBuild;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Server side of the Scarlet/Violet style Tera Raid lobby. The screens are screen.RaidLobbyScreen, driven by SvRaidLobbyClient.
 * <ul>
 * <li>Clicking an active raid crystal where Raid Dens would start a raid (RaidCrystalBlock.startRaid, through RaidLobbyMixin)
 *     opens a lobby instead. The first screen offers Challenge as a Group, Challenge Alone and Change Pokémon, with the boss's
 *     silhouette, the stars (raid_tier) and the Tera type (the crystal's raid_type, SvRaidTypes). Rejoining a started raid is left
 *     to Raid Dens; asking to join one in progress is refused (RaidNoLateJoinMixin). Clicking a crystal that already has a lobby
 *     reopens a member's screen, or joins a group lobby with room, or tells the player it's full.</li>
 * <li>Challenge Alone adds 3 helpers (SvRaidHelpers.roll) and goes straight to the battle. Challenge as a Group opens the lobby
 *     with the host. Members invite people by name from the Invite screen (invite), up to MAX people, and anyone clicking the
 *     crystal joins too. The members screen has Ready for each person and a tick on each ready row; once everyone is ready the
 *     host's top option becomes "All ready to go!", which starts the raid. There is no time limit. The host's Cancel closes the
 *     lobby for everyone, anyone else's just leaves. The lobby also closes when the crystal is gone or no longer startable, or the
 *     host leaves the server; a first screen left unanswered for CHOOSE_TICKS is closed quietly.</li>
 * <li>Change Pokémon opens Cobblemon's own PC screen, view only, with no PC block needed (OpenPc; the client half is
 *     SvRaidLobbyClient.openPc). Nothing in it can be moved (LobbyPcLink refuses every change). Double-clicking a Pokémon able to
 *     battle, in a box or the party, picks it (Pick). The default is their starter (Cobblemon's starter record) if they still have it
 *     and it can battle, else the first in their party that can.</li>
 * <li>Starting: each pick is moved into the party (from the PC into a free slot, or swapped with the party's last Pokémon so
 *     nothing is lost) and leads (SvRaidIntro.lead). The host goes in through Raid Dens' own startOrJoinRaid, with all its checks,
 *     and everyone else through the same Raid Dens calls its RequestResponsePacket makes for a joiner (joinRaid), once Raid Dens has
 *     placed the den and brought the boss out (GOING). Free places then go to helpers (SvRaidHelpers.join) so it is always 4
 *     against 1. SvRaidIntro plays the intro and starts each battle.</li>
 * </ul>
 */
public final class SvRaidLobby {
    /** The most people in a raid (4, as in Scarlet and Violet), and how long the first screen waits (the members screen has no limit). */
    public static final int MAX = 4, CHOOSE_TICKS = 300 * 20;
    public static final int CHOOSE = 0, OPEN = 1, CLOSED = 2;
    public static final int GROUP = 0, ALONE = 1, CHANGE = 2, READY = 3, START = 4, CANCEL = 5;
    static final String KEY = "raid_den_plus.raid_lobby.";
    /** The command the invite message's HERE link runs, with the lobby's id after it: /crd join &lt;lobby&gt;. */
    public static final String JOIN_COMMAND = "/crd join ";

    /** One row of Battle Members: a player (human) or a helper trainer, and the Pokémon they battle with. */
    public record Seat(UUID id, String name, boolean human, boolean host, boolean ready, String species, List<String> aspects, String pokemon, int level,
                       boolean shiny) {
        static void write(RegistryFriendlyByteBuf buf, Seat s) {
            buf.writeUUID(s.id);
            buf.writeUtf(s.name);
            buf.writeBoolean(s.human);
            buf.writeBoolean(s.host);
            buf.writeBoolean(s.ready);
            buf.writeUtf(s.species);
            strings(buf, s.aspects);
            buf.writeUtf(s.pokemon);
            buf.writeVarInt(s.level);
            buf.writeBoolean(s.shiny);
        }

        static Seat read(RegistryFriendlyByteBuf buf) {
            return new Seat(buf.readUUID(), buf.readUtf(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(), strings(buf), buf.readUtf(),
                    buf.readVarInt(), buf.readBoolean());
        }
    }

    /** Server to client: the lobby as this player sees it (host is whether they host it), or CLOSED with the reason's lang key ("" for none). */
    public record State(UUID lobby, int phase, boolean host, boolean group, String boss, List<String> bossAspects, int stars, String tera,
                        List<Seat> seats, String reason) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.lobby);
            buf.writeVarInt(p.phase);
            buf.writeBoolean(p.host);
            buf.writeBoolean(p.group);
            buf.writeUtf(p.boss);
            strings(buf, p.bossAspects);
            buf.writeVarInt(p.stars);
            buf.writeUtf(p.tera);
            buf.writeVarInt(p.seats.size());
            for (Seat s : p.seats) Seat.write(buf, s);
            buf.writeUtf(p.reason);
        }, buf -> {
            UUID lobby = buf.readUUID();
            int phase = buf.readVarInt();
            boolean host = buf.readBoolean(), group = buf.readBoolean();
            String boss = buf.readUtf();
            List<String> aspects = strings(buf);
            int stars = buf.readVarInt();
            String tera = buf.readUtf();
            int n = buf.readVarInt();
            List<Seat> seats = new ArrayList<>();
            for (int i = 0; i < n; i++) seats.add(Seat.read(buf));
            return new State(lobby, phase, host, group, boss, aspects, stars, tera, seats, buf.readUtf());
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: an option picked on a lobby's screen. */
    public record Act(UUID lobby, int action) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.lobby);
            buf.writeVarInt(p.action);
        }, buf -> new Act(buf.readUUID(), buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server to client: open the PC store view only for this lobby's Change Pokémon, showing the current pick (null for none). */
    public record OpenPc(UUID lobby, UUID store, @Nullable UUID pick) implements CustomPacketPayload {
        public static final Type<OpenPc> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_open_pc"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPc> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.lobby);
            buf.writeUUID(p.store);
            buf.writeBoolean(p.pick != null);
            if (p.pick != null) buf.writeUUID(p.pick);
        }, buf -> new OpenPc(buf.readUUID(), buf.readUUID(), buf.readBoolean() ? buf.readUUID() : null));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: the Pokémon double-clicked in the lobby's PC. */
    public record Pick(UUID lobby, UUID pokemon) implements CustomPacketPayload {
        public static final Type<Pick> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_pick"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.lobby);
            buf.writeUUID(p.pokemon);
        }, buf -> new Pick(buf.readUUID(), buf.readUUID()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server, from the Invite screen: invite the online player with this name to this lobby (invite). */
    public record Invite(UUID lobby, String player) implements CustomPacketPayload {
        public static final Type<Invite> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_invite"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Invite> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.lobby);
            buf.writeUtf(p.player, 64);
        }, buf -> new Invite(buf.readUUID(), buf.readUtf(64)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final class Member {
        final UUID id;
        final String name;
        @Nullable UUID pokemon;
        boolean ready;

        Member(ServerPlayer player) {
            this.id = player.getUUID();
            this.name = player.getName().getString();
        }
    }

    private static final class Lobby {
        final UUID id = UUID.randomUUID();
        final UUID host;
        final ServerLevel level;
        final BlockPos pos;
        final RaidCrystalBlockEntity crystal;
        final UUID raid;
        final String boss;
        final List<String> bossAspects;
        final int stars;
        final String tera;
        final Map<UUID, Member> members = new LinkedHashMap<>();
        List<SvRaidHelpers.Helper> helpers = List.of();
        int phase = CHOOSE;
        boolean group;
        long endsAt;

        Lobby(ServerPlayer host, RaidCrystalBlockEntity crystal, UUID raid, String boss, List<String> bossAspects, int stars, String tera, long now) {
            this.host = host.getUUID();
            this.level = (ServerLevel) crystal.getLevel();
            this.pos = crystal.getBlockPos();
            this.crystal = crystal;
            this.raid = raid;
            this.boss = boss;
            this.bossAspects = bossAspects;
            this.stars = stars;
            this.tera = tera;
            this.endsAt = now + CHOOSE_TICKS;
        }

        /** The types its boss battles with. */
        List<String> foe() {
            ResourceLocation id = boss.isEmpty() ? null : ResourceLocation.tryParse(boss);
            Species species = id == null ? null : PokemonSpecies.getByIdentifier(id);
            return SvRaidHelpers.foe(tera, species == null ? null : species.getForm(new HashSet<>(bossAspects)));
        }

        String describe() {
            return "lobby " + id.toString().substring(0, 8) + " at " + pos.toShortString() + " (" + stars + " stars, " + tera + " Tera " + boss + ")";
        }
    }

    /** Change Pokémon's PC link. The PC is view only, so Cobblemon refuses every move, swap, release or other change through it; it
     *  also takes the place of any other PC link the player had open. */
    private static final class LobbyPcLink extends PCLink {
        LobbyPcLink(PCStore pc, UUID player) {
            super(pc, player);
        }

        @Override
        public boolean isPermitted(ServerPlayer player) {
            return false;
        }
    }

    private static final Map<UUID, Lobby> LOBBIES = new LinkedHashMap<>();
    private static final Map<UUID, UUID> BY_PLAYER = new HashMap<>();
    /** Why the last invite accept for a lobby was refused (the end of a lang key), for the red chat message (joinInvite). */
    private static final Map<UUID, String> REFUSED = new HashMap<>();
    /** By lobby: the people invited to it (invite), who may join through the chat message's HERE link (joinInvite). */
    private static final Map<UUID, Set<UUID>> INVITED = new HashMap<>();
    /** Set while the lobby itself starts the raid, so RaidLobbyMixin lets Raid Dens' start through. */
    private static final ThreadLocal<Boolean> STARTING = ThreadLocal.withInitial(() -> false);
    private static long tick;
    /**
     * Raids the host has started, waiting for Raid Dens to place the den and bring the boss out before everyone else goes in. Raid
     * Dens places a den over several ticks and moves the host in when it's done. GOING_TICKS is the longest wait.
     */
    private record Going(Lobby lobby, List<ServerPlayer> people, UUID host, long until) {
    }

    private static final List<Going> GOING = new ArrayList<>();
    private static final int GOING_TICKS = 60 * 20;

    public static void register() {
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
        PayloadTypeRegistry.playS2C().register(OpenPc.TYPE, OpenPc.CODEC);
        PayloadTypeRegistry.playC2S().register(Act.TYPE, Act.CODEC);
        PayloadTypeRegistry.playC2S().register(Pick.TYPE, Pick.CODEC);
        PayloadTypeRegistry.playC2S().register(Invite.TYPE, Invite.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> act(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, context) -> pick(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(Invite.TYPE, (payload, context) -> invite(context.player(), payload.lobby(), payload.player()));
        ServerTickEvents.END_SERVER_TICK.register(SvRaidLobby::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> left(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LOBBIES.clear();
            GOING.clear();
            BY_PLAYER.clear();
            REFUSED.clear();
            INVITED.clear();
        });
        // the invite message's HERE link: anyone can run it, but it only lets in someone invited to that lobby (joinInvite)
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, env) -> dispatcher.register(Commands.literal("crd")
                .then(Commands.literal("join").then(Commands.argument("lobby", UuidArgument.uuid()).executes(context -> {
                    if (context.getSource().getEntity() instanceof ServerPlayer player) joinInvite(player, UuidArgument.getUuid(context, "lobby"));
                    return 1;
                })))));
        SvRaidCheer.register();
        if (DevBuild.on()) SvRaidUiDev.register();
    }

    // ------------------------------------------------------------------------------------------------ the crystal click

    /**
     * Called from RaidLobbyMixin at the start of RaidCrystalBlock.startRaid. Returns null to let Raid Dens start the raid, or the
     * result to return when a lobby has taken the click.
     */
    public static @Nullable Boolean clicked(Player who, RaidCrystalBlockEntity be) {
        if (STARTING.get() || !(who instanceof ServerPlayer player) || !(be.getLevel() instanceof ServerLevel)) return null;
        try {
            int stars = 1 + ordinal(be.getBlockState(), "raid_tier");
            if ((!SvRaidStars.offered(stars) || !SvRaidStars.keeps(stars, be.getRaidBossLocation()))
                    && SvRaidCycle.redo((ServerLevel) be.getLevel(), be.getBlockPos(), be, be.getBlockState())) {
                // re-rolled (a turned-off star level, or a 7 star den whose boss doesn't fit 7 stars): open it as the new raid
                stars = 1 + ordinal(be.getLevel().getBlockState(be.getBlockPos()), "raid_tier");
            }
            if (!SvRaidStars.open(player, stars)) {
                tell(player, stars == 7 ? "seven_off" : "champions");
                RaidDenPlus.LOGGER.debug("{} clicked a {} star crystal: not for them", player.getName().getString(), stars);
                return false;
            }
            UUID raid = be.getUuid();
            Lobby there = lobbyAt(raid);
            UUID mine = BY_PLAYER.get(player.getUUID());
            if (there != null) {
                if (there.members.containsKey(player.getUUID())) {
                    send(there, player);
                    RaidDenPlus.LOGGER.debug("{} clicked the crystal of their {}: the screen again", player.getName().getString(), there.describe());
                    return false;
                }
                if (mine != null) {
                    tell(player, "in_other");
                    return false;
                }
                if (there.phase == OPEN && there.group && humans(there) < MAX) {
                    join(there, player, "clicked its crystal");
                    return false;
                }
                tell(player, "busy");
                RaidDenPlus.LOGGER.debug("{} clicked the crystal of {}: taken", player.getName().getString(), there.describe());
                return false;
            }
            if (mine != null) {
                tell(player, "in_other");
                return false;
            }
            RaidBoss raidBoss = be.getRaidBoss();
            if (raidBoss == null) return null;
            PokemonProperties props = raidBoss.getBossProperties();
            String species;
            List<String> aspects;
            try {
                Pokemon shape = props.create();
                species = shape.getSpecies().getResourceIdentifier().toString();
                aspects = List.copyOf(shape.getAspects());
            } catch (RuntimeException e) {
                String named = props.getSpecies() == null ? "" : props.getSpecies().toLowerCase(Locale.ROOT);
                species = named.isEmpty() || named.contains(":") ? named : "cobblemon:" + named;
                aspects = List.copyOf(props.getAspects());
            }
            BlockState state = be.getBlockState();
            String tera = name(state, "raid_type");
            // a 6 star Max den's G-Max boss drawn in its Gigantamax look (its Gigantamax Factor; the form comes with the aspect)
            if (MaxRaids.isMax(state) && Boolean.TRUE.equals(props.getGmaxFactor()) && !aspects.contains(MaxRaids.GMAX_LOOK)) {
                List<String> withGmax = new ArrayList<>(aspects);
                withGmax.add(MaxRaids.GMAX_LOOK);
                aspects = List.copyOf(withGmax);
            }
            Lobby lobby = new Lobby(player, be, raid, species, aspects, Math.max(1, Math.min(7, stars)), tera, tick);
            Member host = new Member(player);
            host.pokemon = defaultPick(player);
            lobby.members.put(host.id, host);
            LOBBIES.put(lobby.id, lobby);
            BY_PLAYER.put(host.id, lobby.id);
            RaidDenPlus.LOGGER.debug("{} opened {}: picks {}", player.getName().getString(), lobby.describe(), describe(player, host.pokemon));
            send(lobby);
            return false;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't open a raid lobby for {}; the raid starts the Raid Dens way", player.getName().getString(), e);
            return null;
        }
    }

    /** SvRaidCycle: whether this crystal has a lobby open. */
    static boolean hasLobby(@Nullable BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal && !LOBBIES.isEmpty() && lobbyAt(raidCrystal.getUuid()) != null;
    }

    private static @Nullable Lobby lobbyAt(UUID raid) {
        for (Lobby lobby : LOBBIES.values()) if (lobby.raid.equals(raid)) return lobby;
        return null;
    }

    private static int ordinal(BlockState state, String property) {
        Property<?> prop = state.getBlock().getStateDefinition().getProperty(property);
        return prop != null && state.getValue(prop) instanceof Enum<?> e ? e.ordinal() : 0;
    }

    private static String name(BlockState state, String property) {
        Property<?> prop = state.getBlock().getStateDefinition().getProperty(property);
        return prop != null && state.getValue(prop) instanceof Enum<?> e ? e.name().toLowerCase(Locale.ROOT) : "stellar";
    }

    // ------------------------------------------------------------------------------------------------ the screens' options

    private static void act(ServerPlayer player, Act act) {
        Lobby lobby = LOBBIES.get(act.lobby());
        Member member = lobby == null ? null : lobby.members.get(player.getUUID());
        if (member == null) {
            ServerPlayNetworking.send(player, closed(act.lobby(), ""));
            return;
        }
        boolean host = lobby.host.equals(player.getUUID());
        String who = player.getName().getString();
        // nobody goes in without a Pokémon able to battle, so every raid battle has a lead; uses Cobblemon's own message for it
        if ((act.action() == GROUP || act.action() == ALONE || act.action() == READY) && !able(player, member)) {
            player.displayClientMessage(Component.translatable("cobblemon.challenge.error.insufficient_pokemon.self"), true);
            RaidDenPlus.LOGGER.debug("{} has no Pokémon able to battle: option {} refused in {}", who, act.action(), lobby.describe());
            return;
        }
        switch (act.action()) {
            case GROUP, ALONE -> {
                if (!host || lobby.phase != CHOOSE) return;
                lobby.phase = OPEN;
                lobby.group = act.action() == GROUP;
                if (lobby.group) {
                    // no broadcast; the Invite screen sends an Invite per person
                    RaidDenPlus.LOGGER.debug("{} challenges {} as a group: open for invites", who, lobby.describe());
                } else {
                    lobby.helpers = SvRaidHelpers.roll(lobby.level, lobby.stars, MAX - 1, lobby.foe());
                    RaidDenPlus.LOGGER.debug("{} challenges {} alone, with helpers {}", who, lobby.describe(), helperNames(lobby.helpers));
                    start(lobby, "challenged alone"); // straight to the battle, no members screen
                    return;
                }
                send(lobby);
            }
            case CHANGE -> openPc(player, lobby, member);
            case READY -> {
                if (lobby.phase != OPEN || member.ready) return;
                member.ready = true;
                RaidDenPlus.LOGGER.debug("{} is ready in {} ({} of {} ready)", who, lobby.describe(), ready(lobby), humans(lobby));
                send(lobby);
            }
            case START -> {
                if (!host || lobby.phase != OPEN) return;
                if (ready(lobby) < humans(lobby)) {
                    RaidDenPlus.LOGGER.debug("{} asked to start {} with {} of {} ready: refused", who, lobby.describe(), ready(lobby), humans(lobby));
                    send(lobby);
                    return;
                }
                for (Member each : lobby.members.values()) {
                    ServerPlayer them = lobby.level.getServer().getPlayerList().getPlayer(each.id);
                    if (them == null || able(them, each)) continue;
                    each.ready = false;
                    RaidDenPlus.LOGGER.debug("{} has no Pokémon able to battle now: {} not started", each.name, lobby.describe());
                }
                if (ready(lobby) < humans(lobby)) {
                    send(lobby);
                    return;
                }
                start(lobby, "everyone ready, the host started it");
            }
            case CANCEL -> {
                if (host) close(lobby, "closed_host", "the host cancelled");
                else {
                    remove(lobby, player.getUUID());
                    ServerPlayNetworking.send(player, closed(lobby.id, ""));
                    RaidDenPlus.LOGGER.debug("{} left {}", who, lobby.describe());
                    send(lobby);
                }
            }
            default -> {
            }
        }
    }

    /** Change Pokémon: Cobblemon's own PC screen, view only. The server links the PC as Cobblemon's /pc command does (through
     *  LobbyPcLink) and the client opens it in pick mode (SvRaidLobbyClient.openPc). */
    private static void openPc(ServerPlayer player, Lobby lobby, Member member) {
        if (PlayerExtensionsKt.isInBattle(player) || !ServerPlayNetworking.canSend(player, OpenPc.TYPE)) return;
        PCStore pc = PlayerExtensionsKt.pc(player);
        PCLinkManager.INSTANCE.addLink(new LobbyPcLink(pc, player.getUUID()));
        ServerPlayNetworking.send(player, new OpenPc(lobby.id, pc.getUuid(), member.pokemon));
        RaidDenPlus.LOGGER.debug("{}: the PC opens to change their Pokémon for {}", player.getName().getString(), lobby.describe());
    }

    /** A Pokémon double-clicked in the lobby's PC becomes their pick, if it's theirs and able to battle. A boxed pick goes into the
     *  party when the raid starts (toParty). */
    private static void pick(ServerPlayer player, Pick pick) {
        Lobby lobby = LOBBIES.get(pick.lobby());
        Member member = lobby == null ? null : lobby.members.get(player.getUUID());
        if (member == null) return;
        Pokemon pokemon = find(player, pick.pokemon());
        if (!canBattle(pokemon)) {
            RaidDenPlus.LOGGER.debug("Refused {}'s raid pick {} (not theirs, fainted or pastured)", player.getName().getString(), pick.pokemon());
            send(lobby, player);
            return;
        }
        if (Objects.equals(member.pokemon, pokemon.getUuid())) return;
        member.pokemon = pokemon.getUuid();
        member.ready = false;
        RaidDenPlus.LOGGER.debug("{} picks {} for {}", player.getName().getString(), describe(player, member.pokemon), lobby.describe());
        send(lobby);
    }

    /** Shuts the lobby's PC for this player if it's open: the link goes and their PC screen closes. */
    private static void closePc(MinecraftServer server, UUID id) {
        if (!(PCLinkManager.INSTANCE.getLink(id) instanceof LobbyPcLink link)) return;
        PCLinkManager.INSTANCE.removeLink(id);
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player != null) new ClosePCPacket(link.getPc().getUuid()).sendToPlayer(player);
    }

    /**
     * Handles the Invite screen's Invite payload: a member of an open group lobby invites the online player with this name. The
     * invited player gets "&lt;inviter&gt; invited you to join their Tera Raid Den. Click HERE to join!" (Max Raid Den for a Max raid)
     * in chat, where HERE runs /raiddenplus join &lt;lobby&gt; (joinInvite). Returns false and sends nothing when the inviter isn't in
     * that lobby, it isn't a group lobby, it's full, or no such player is online (or it's the inviter or someone already in it).
     */
    public static boolean invite(ServerPlayer from, UUID id, String name) {
        Lobby lobby = LOBBIES.get(id);
        String who = from.getName().getString();
        if (lobby == null || !lobby.members.containsKey(from.getUUID()) || lobby.phase != OPEN || !lobby.group) {
            RaidDenPlus.LOGGER.debug("{} invited {} to {}: not a group lobby of theirs open now", who, name, id);
            return false;
        }
        ServerPlayer to = from.server.getPlayerList().getPlayerByName(name);
        if (to == null || to == from || lobby.members.containsKey(to.getUUID())) {
            RaidDenPlus.LOGGER.debug("{} invited {} to {}: {}", who, name, lobby.describe(), to == null ? "not online" : "already in it");
            return false;
        }
        if (humans(lobby) >= MAX) {
            RaidDenPlus.LOGGER.debug("{} invited {} to {}: full", who, name, lobby.describe());
            return false;
        }
        INVITED.computeIfAbsent(lobby.id, k -> new HashSet<>()).add(to.getUUID());
        boolean max = lobby.tera.equals(MaxRaids.STELLAR);
        Component here = Component.translatable(KEY + "invited.here").withStyle(style -> style.withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, JOIN_COMMAND + lobby.id)));
        to.sendSystemMessage(Component.translatable(max ? "raid_den_plus.max_raid.lobby.invited" : KEY + "invited", who, here));
        RaidDenPlus.LOGGER.debug("{} invited {} to {}", who, to.getName().getString(), lobby.describe());
        return true;
    }

    /**
     * Runs the invite message's HERE link (/raiddenplus join &lt;lobby&gt;): joins the lobby if they were invited, or else tells them
     * why not in red (the raid closed, it's full, they're already in a raid, or the invite wasn't for them).
     */
    public static boolean joinInvite(ServerPlayer player, UUID id) {
        Set<UUID> invited = INVITED.get(id);
        if (invited == null || !invited.contains(player.getUUID())) {
            RaidDenPlus.LOGGER.debug("{} asked to join {} uninvited (or it closed)", player.getName().getString(), id);
            player.sendSystemMessage(Component.translatable(KEY + "gone").withStyle(ChatFormatting.RED));
            return false;
        }
        if (invited(player, id)) return true;
        player.sendSystemMessage(Component.translatable(KEY + REFUSED.getOrDefault(id, "gone")).withStyle(ChatFormatting.RED));
        return false;
    }

    /** Accepts an invite and joins the lobby, or returns false with the reason in REFUSED. */
    private static boolean invited(ServerPlayer player, UUID id) {
        Lobby lobby = LOBBIES.get(id);
        if (lobby == null || lobby.phase != OPEN) {
            RaidDenPlus.LOGGER.debug("{} took up the invite to {}: no such lobby open", player.getName().getString(), id);
            return false;
        }
        if (lobby.members.containsKey(player.getUUID())) {
            send(lobby, player);
            return true;
        }
        if (BY_PLAYER.containsKey(player.getUUID())) {
            REFUSED.put(id, "in_other");
            RaidDenPlus.LOGGER.debug("{} took up the invite to {}: already in another lobby", player.getName().getString(), lobby.describe());
            return false;
        }
        if (!SvRaidStars.open(player, lobby.stars)) {
            REFUSED.put(id, lobby.stars == 7 ? "seven_off" : "champions");
            RaidDenPlus.LOGGER.debug("{} took up the invite to {}: not for them", player.getName().getString(), lobby.describe());
            return false;
        }
        if (humans(lobby) >= MAX) {
            REFUSED.put(id, "full");
            RaidDenPlus.LOGGER.debug("{} took up the invite to {}: full", player.getName().getString(), lobby.describe());
            return false;
        }
        join(lobby, player, "took up an invite");
        return true;
    }

    private static void join(Lobby lobby, ServerPlayer player, String how) {
        Member member = new Member(player);
        member.pokemon = defaultPick(player);
        lobby.members.put(member.id, member);
        BY_PLAYER.put(member.id, lobby.id);
        RaidDenPlus.LOGGER.debug("{} joined {} ({}): picks {}; {} of {} people", player.getName().getString(), lobby.describe(), how,
                describe(player, member.pokemon), humans(lobby), MAX);
        send(lobby);
    }

    // ------------------------------------------------------------------------------------------------ time, leaving, closing

    private static void tick(MinecraftServer server) {
        tick++;
        if (!GOING.isEmpty()) for (Going going : List.copyOf(GOING)) going(server, going);
        if (LOBBIES.isEmpty()) return;
        for (Lobby lobby : List.copyOf(LOBBIES.values())) {
            if (!LOBBIES.containsKey(lobby.id)) continue;
            if (server.getPlayerList().getPlayer(lobby.host) == null) {
                close(lobby, "closed_host", "the host left the server");
                continue;
            }
            for (UUID id : List.copyOf(lobby.members.keySet())) {
                if (server.getPlayerList().getPlayer(id) == null) {
                    remove(lobby, id);
                    RaidDenPlus.LOGGER.debug("{} left {}: not on the server", id, lobby.describe());
                    send(lobby);
                }
            }
            if (tick % 20 == 0 && !crystalOk(lobby)) {
                close(lobby, "gone", "its crystal is gone or not startable");
                continue;
            }
            if (lobby.phase == CHOOSE && tick >= lobby.endsAt) close(lobby, "", "the first screen waited too long");
        }
    }

    private static boolean crystalOk(Lobby lobby) {
        if (lobby.crystal.isRemoved() || !lobby.level.isLoaded(lobby.pos) || lobby.level.getBlockEntity(lobby.pos) != lobby.crystal) return false;
        BlockState state = lobby.level.getBlockState(lobby.pos);
        Property<?> active = state.getBlock().getStateDefinition().getProperty("is_active");
        if (active != null && Boolean.FALSE.equals(state.getValue(active))) return false;
        return !RaidHelper.ACTIVE_RAIDS.containsKey(lobby.raid);
    }

    private static void left(ServerPlayer player) {
        UUID id = BY_PLAYER.get(player.getUUID());
        Lobby lobby = id == null ? null : LOBBIES.get(id);
        if (lobby == null) return;
        if (lobby.host.equals(player.getUUID())) close(lobby, "closed_host", "the host left the server");
        else {
            remove(lobby, player.getUUID());
            RaidDenPlus.LOGGER.debug("{} left {}: disconnected", player.getName().getString(), lobby.describe());
            send(lobby);
        }
    }

    private static void remove(Lobby lobby, UUID player) {
        lobby.members.remove(player);
        BY_PLAYER.remove(player, lobby.id);
        closePc(lobby.level.getServer(), player);
    }

    /** Closes the lobby for everyone in it, telling them why (reason is a lang key, or "" for no message). */
    private static void close(Lobby lobby, String reason, String why) {
        if (LOBBIES.remove(lobby.id) == null) return;
        REFUSED.remove(lobby.id);
        INVITED.remove(lobby.id);
        MinecraftServer server = lobby.level.getServer();
        for (UUID id : lobby.members.keySet()) {
            BY_PLAYER.remove(id, lobby.id);
            closePc(server, id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            boolean own = id.equals(lobby.host) && reason.equals("closed_host");
            if (player != null) ServerPlayNetworking.send(player, closed(lobby.id, reason.isEmpty() || own ? "" : KEY + reason));
        }
        RaidDenPlus.LOGGER.debug("{} closed: {}", lobby.describe(), why);
    }

    private static State closed(UUID lobby, String reason) {
        return new State(lobby, CLOSED, false, false, "", List.of(), 0, "", List.of(), reason);
    }

    // ------------------------------------------------------------------------------------------------ starting the raid

    private static void start(Lobby lobby, String why) {
        MinecraftServer server = lobby.level.getServer();
        ServerPlayer host = server.getPlayerList().getPlayer(lobby.host);
        if (host == null || !crystalOk(lobby)) {
            close(lobby, host == null ? "closed_host" : "start_failed", "couldn't start: " + (host == null ? "no host" : "the crystal changed"));
            return;
        }
        List<ServerPlayer> people = new ArrayList<>();
        for (Member member : lobby.members.values()) {
            ServerPlayer player = server.getPlayerList().getPlayer(member.id);
            if (player == null) continue;
            people.add(player);
            Pokemon pokemon = member.pokemon == null ? null : find(player, member.pokemon);
            if (!canBattle(pokemon)) pokemon = find(player, defaultPick(player));
            if (pokemon != null && toParty(player, pokemon)) SvRaidIntro.lead(player, pokemon.getUuid());
        }
        RaidDenPlus.LOGGER.debug("{} starts ({}): {}", lobby.describe(), why, people.stream().map(p -> p.getName().getString()).toList());
        close(lobby, "", "started");
        // the screen goes white first, and Raid Dens moves everyone behind it
        SvRaidIntro.handoff(people, lobby.tera.equals(MaxRaids.STELLAR), () -> begin(lobby, people));
    }

    /** Starts the raid itself once the hand-off's white is up (SvRaidIntro.HANDOFF_TICKS after start). */
    private static void begin(Lobby lobby, List<ServerPlayer> people) {
        MinecraftServer server = lobby.level.getServer();
        ServerPlayer host = server.getPlayerList().getPlayer(lobby.host);
        if (host == null || !crystalOk(lobby)) {
            SvRaidIntro.handoffOff(people);
            for (ServerPlayer player : people) if (!player.hasDisconnected()) tell(player, "start_failed");
            RaidDenPlus.LOGGER.debug("{}: couldn't start after the hand-off ({})", lobby.describe(), host == null ? "no host" : "the crystal changed");
            return;
        }
        boolean in;
        STARTING.set(true);
        SvRaidReturn.denAt(lobby.level, lobby.pos);   // fallback home for anyone not standing on the ground (flying, over the void)
        SvRaidReturn.denLater(host, lobby.raid, lobby.level, lobby.pos);   // Raid Dens moves the host in once the den is placed
        try {
            BlockState state = lobby.crystal.getBlockState();
            in = ((RaidCrystalBlockInvoker) state.getBlock()).raid_den_plus$startOrJoinRaid(host, state, lobby.crystal, null);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start raid {} through Raid Dens", lobby.describe(), e);
            in = false;
        } finally {
            STARTING.set(false);
            SvRaidReturn.denAt(null, null);
        }
        if (!in) {
            SvRaidIntro.handoffOff(people);
            for (ServerPlayer player : people) tell(player, "start_failed");
            RaidDenPlus.LOGGER.debug("{}: Raid Dens didn't start it (its message went to the host)", lobby.describe());
            return;
        }
        // snapshot the party and fully heal it as each raider goes in, restored when they leave (battleheal.BattleHeal), as in the games
        BattleHeal.raidStart(host);
        GOING.add(new Going(lobby, people, host.getUUID(), tick + GOING_TICKS));
    }

    /** Each tick while the host's raid gets ready: once its boss is out, everyone else goes in and helpers take the free places. */
    private static void going(MinecraftServer server, Going going) {
        Lobby lobby = going.lobby();
        List<ServerPlayer> people = going.people();
        ServerPlayer host = server.getPlayerList().getPlayer(going.host());
        RaidSession session = RaidHelper.ACTIVE_RAIDS.get(lobby.raid);
        if (host != null && session != null && !session.isFinished() && session.getActive() == null && tick < going.until()) return;
        GOING.remove(going);
        if (host == null || session == null || session.isFinished() || session.getActive() == null) {
            SvRaidIntro.handoffOff(people);
            for (ServerPlayer player : people) if (!player.hasDisconnected() && player != host) tell(player, "start_failed");
            RaidDenPlus.LOGGER.debug("{}: the raid didn't get going ({})", lobby.describe(), host == null ? "the host left"
                    : session == null || session.isFinished() ? "Raid Dens closed it" : "no boss after " + GOING_TICKS / 20 + " s");
            return;
        }
        int inside = 1;
        for (ServerPlayer player : people) {
            if (player == host) continue;
            if (joinRaid(lobby, player)) {
                BattleHeal.raidStart(player);
                inside++;
            }
        }
        int free = Math.max(0, MAX - inside);
        List<SvRaidHelpers.Helper> helpers = new ArrayList<>();
        for (SvRaidHelpers.Helper helper : lobby.helpers) if (helpers.size() < free) helpers.add(helper);
        if (helpers.size() < free) helpers.addAll(SvRaidHelpers.roll(lobby.level, lobby.stars, free - helpers.size(), lobby.foe()));
        RaidDenPlus.LOGGER.debug("{}: {} people in the den, helpers {} take the other places", lobby.describe(), inside, helperNames(helpers));
        if (!helpers.isEmpty()) SvRaidHelpers.join(host, helpers);
        SvRaidIntro.handoffCheck(people);
    }

    /**
     * Adds one more person to the started raid with the same Raid Dens calls RequestResponsePacket.acceptRequest makes for an
     * accepted joiner. That method itself isn't used: it is private, expects the player in Raid Dens' join queue with a request
     * pending, and reports nothing back.
     */
    private static boolean joinRaid(Lobby lobby, ServerPlayer player) {
        String who = player.getName().getString();
        try {
            if (lobby.crystal.isFull()) {
                tell(player, "full");
                RaidDenPlus.LOGGER.debug("{} couldn't go in: the raid is full", who);
                return false;
            }
            if (!RaidEvents.RAID_JOIN.postWithResult(new RaidJoinEvent(player, false, lobby.crystal.getRaidBoss()))) {
                RaidDenPlus.LOGGER.debug("{} couldn't go in: Raid Dens' join event refused", who);
                return false;
            }
            RaidRegion region = RaidRegionHelper.getRegion(lobby.raid);
            RaidSession raid = RaidHelper.ACTIVE_RAIDS.get(lobby.raid);
            if (region == null || raid == null) {
                RaidDenPlus.LOGGER.debug("{} couldn't go in: the raid has no region or session", who);
                return false;
            }
            if (!RaidJoinHelper.addParticipant(player, lobby.raid, false, true)) {
                RaidDenPlus.LOGGER.debug("{} couldn't go in: already in a raid or its queue", who);
                return false;
            }
            raid.addPlayer(player);
            // An invited joiner may be anywhere, even flying over the End's void. SvRaidReturn keeps their home safe, falling back to
            // the den's crystal when there's no ground under them.
            SvRaidReturn.denAt(lobby.level, lobby.pos);
            try {
                RaidUtils.teleportPlayerToRaid(player, player.level().getServer(), region);
            } finally {
                SvRaidReturn.denAt(null, null);
            }
            lobby.crystal.syncAspects(player);
            RaidDenPlus.LOGGER.debug("{} went into the raid with the host", who);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't add {} to the raid", who, e);
            return false;
        }
    }

    /**
     * Puts the pick into the party: it's already there, or it moves from the PC into a free slot, or it swaps with the party's last
     * Pokémon (which takes its place in the PC), so nothing is lost. False when it can't be moved.
     */
    private static boolean toParty(ServerPlayer player, Pokemon pokemon) {
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(player);
        for (int i = 0; i < party.size(); i++) if (party.get(i) == pokemon) return true;
        PCStore pc = Cobblemon.INSTANCE.getStorage().getPC(player);
        PCPosition at = null;
        for (int b = 0; b < pc.getBoxes().size() && at == null; b++)
            for (Map.Entry<Integer, Pokemon> slot : pc.getBoxes().get(b).getNonEmptySlots().entrySet())
                if (slot.getValue() == pokemon) at = new PCPosition(b, slot.getKey());
        if (at == null || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return false;
        String who = player.getName().getString();
        if (party.getFirstAvailablePosition() != null) {
            if (!pc.remove(pokemon)) return false;
            if (!party.add(pokemon)) {
                pc.set(at, pokemon);
                return false;
            }
            RaidDenPlus.LOGGER.debug("{}'s {} came out of the PC (box {} slot {}) into the party", who, pokemon.getSpecies().getName(), at.getBox() + 1, at.getSlot() + 1);
            return true;
        }
        int last = party.size() - 1;
        Pokemon out = party.get(last);
        if (out == null) return false;
        if (out.getEntity() != null) out.recall();
        if (!pc.remove(pokemon)) return false;
        party.remove(out);
        party.set(last, pokemon);
        pc.set(at, out);
        RaidDenPlus.LOGGER.debug("{}'s {} came out of the PC (box {} slot {}), swapped with {} from party slot {}", who, pokemon.getSpecies().getName(),
                at.getBox() + 1, at.getSlot() + 1, out.getSpecies().getName(), last + 1);
        return true;
    }

    // ------------------------------------------------------------------------------------------------ Pokémon

    /** Their starter if they still have it and it can battle, else the first in their party that can, else null. */
    private static @Nullable UUID defaultPick(ServerPlayer player) {
        UUID starter = Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getStarterUUID();
        if (starter != null && canBattle(find(player, starter))) return starter;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) if (canBattle(pokemon)) return pokemon.getUuid();
        return null;
    }

    private static @Nullable Pokemon find(ServerPlayer player, @Nullable UUID id) {
        if (id == null) return null;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) if (pokemon != null && pokemon.getUuid().equals(id)) return pokemon;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getPC(player)) if (pokemon != null && pokemon.getUuid().equals(id)) return pokemon;
        return null;
    }

    /** Whether a Pokémon can be the raid Pokémon: any not out in a pasture, fainted or not, since the party is healed for the raid
     *  (battleheal.BattleHeal). */
    private static boolean canBattle(@Nullable Pokemon pokemon) {
        return pokemon != null && pokemon.getTetheringId() == null;
    }

    /** Whether this member has a Pokémon to battle with: their pick, or else a fresh default. */
    private static boolean able(ServerPlayer player, Member member) {
        if (!canBattle(find(player, member.pokemon))) member.pokemon = defaultPick(player);
        return member.pokemon != null;
    }

    private static String describe(ServerPlayer player, @Nullable UUID id) {
        Pokemon pokemon = find(player, id);
        return pokemon == null ? "nothing (no Pokémon able to battle)" : pokemon.getSpecies().getName() + " Lv." + pokemon.getLevel();
    }

    // ------------------------------------------------------------------------------------------------ what the screens get

    private static int humans(Lobby lobby) {
        return lobby.members.size();
    }

    private static int ready(Lobby lobby) {
        int n = 0;
        for (Member member : lobby.members.values()) if (member.ready) n++;
        return n;
    }

    private static void send(Lobby lobby) {
        MinecraftServer server = lobby.level.getServer();
        for (UUID id : lobby.members.keySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) send(lobby, player);
        }
    }

    private static void send(Lobby lobby, ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player, State.TYPE)) return;
        MinecraftServer server = lobby.level.getServer();
        List<Seat> seats = new ArrayList<>();
        for (Member member : lobby.members.values()) {
            ServerPlayer them = server.getPlayerList().getPlayer(member.id);
            Pokemon pokemon = them == null ? null : find(them, member.pokemon);
            if (them != null && !canBattle(pokemon)) {
                member.pokemon = defaultPick(them);
                pokemon = find(them, member.pokemon);
            }
            seats.add(new Seat(member.id, member.name, true, member.id.equals(lobby.host), member.ready,
                    pokemon == null ? "" : pokemon.getSpecies().getResourceIdentifier().toString(),
                    pokemon == null ? List.of() : List.copyOf(pokemon.getAspects()),
                    pokemon == null ? "" : pokemon.getDisplayName(false).getString(), pokemon == null ? 0 : pokemon.getLevel(),
                    pokemon != null && pokemon.getShiny()));
        }
        // players only: helper trainers are never shown in the lobby
        ServerPlayNetworking.send(player, new State(lobby.id, lobby.phase, lobby.host.equals(player.getUUID()), lobby.group, lobby.boss, lobby.bossAspects,
                lobby.stars, lobby.tera, seats, ""));
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(KEY + key), true);
    }

    private static List<String> helperNames(List<SvRaidHelpers.Helper> helpers) {
        List<String> out = new ArrayList<>();
        for (SvRaidHelpers.Helper helper : helpers) out.add(helper.name() + " (" + helper.species() + " Lv." + helper.level() + ")");
        return out;
    }

    static void strings(RegistryFriendlyByteBuf buf, List<String> list) {
        buf.writeVarInt(list.size());
        for (String s : list) buf.writeUtf(s);
    }

    static List<String> strings(RegistryFriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(buf.readUtf());
        return out;
    }

}
