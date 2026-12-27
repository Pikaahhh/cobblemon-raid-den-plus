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
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleheal.BattleHeal;
import dev.raiddenplus.compat.mixin.RaidCrystalBlockInvoker;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megafight.MegaChoice;
import dev.raiddenplus.megafight.MegaRaids;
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
import net.minecraft.network.chat.ComponentSerialization;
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
import java.util.function.Predicate;

/** Server side of the Scarlet/Violet style Tera Raid lobby. */
public final class SvRaidLobby {
    public static final int MAX = 4;
    public static final int CHOOSE_TICKS = 300 * 20;
    public static final int CHOOSE = 0;
    public static final int OPEN = 1;
    public static final int CLOSED = 2;
    public static final int GROUP = 0;
    public static final int ALONE = 1;
    public static final int CHANGE = 2;
    public static final int READY = 3;
    public static final int START = 4;
    public static final int CANCEL = 5;
    static final String KEY = "raid_den_plus.raid_lobby.";
    public static final String JOIN_COMMAND = "/crd join ";

    public static int most(String card) {
        return card.equals(MegaDens.CARD) ? MegaRaids.MAX_PLAYERS : MAX;
    }

    public record Seat(UUID id, String name, boolean human, boolean host, boolean ready, String species, List<String> aspects,
            String pokemon, int level, boolean shiny) {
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
            return new Seat(buf.readUUID(), buf.readUtf(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(),
                    strings(buf), buf.readUtf(), buf.readVarInt(), buf.readBoolean());
        }
    }

    public record State(UUID lobby, int phase, boolean host, boolean group, String boss, List<String> bossAspects, int bossLevel, int stars,
            String tera, List<Seat> seats, boolean change, String reason, int blockingCap) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.lobby);
            buf.writeVarInt(p.phase);
            buf.writeBoolean(p.host);
            buf.writeBoolean(p.group);
            buf.writeUtf(p.boss);
            strings(buf, p.bossAspects);
            buf.writeVarInt(p.bossLevel);
            buf.writeVarInt(p.stars);
            buf.writeUtf(p.tera);
            buf.writeVarInt(p.seats.size());
            for (Seat s : p.seats) {
                Seat.write(buf, s);
            }
            buf.writeBoolean(p.change);
            buf.writeUtf(p.reason);
            buf.writeVarInt(p.blockingCap);
        }, buf -> {
            UUID lobby = buf.readUUID();
            int phase = buf.readVarInt();
            boolean host = buf.readBoolean();
            boolean group = buf.readBoolean();
            String boss = buf.readUtf();
            List<String> aspects = strings(buf);
            int bossLevel = buf.readVarInt();
            int stars = buf.readVarInt();
            String tera = buf.readUtf();
            int n = buf.readVarInt();
            List<Seat> seats = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                seats.add(Seat.read(buf));
            }
            return new State(lobby, phase, host, group, boss, aspects, bossLevel, stars, tera, seats, buf.readBoolean(), buf.readUtf(),
                    buf.readVarInt());
        });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Note(Component line) implements CustomPacketPayload {
        public static final Type<Note> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_note"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Note> CODEC = StreamCodec
                .composite(ComponentSerialization.TRUSTED_STREAM_CODEC, Note::line, Note::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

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

    public record OpenPc(UUID lobby, UUID store, @Nullable UUID pick, int cap) implements CustomPacketPayload {
        public static final Type<OpenPc> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_open_pc"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPc> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeUUID(p.lobby);
            buf.writeUUID(p.store);
            buf.writeBoolean(p.pick != null);
            if (p.pick != null) buf.writeUUID(p.pick);
            buf.writeVarInt(p.cap);
        }, buf -> new OpenPc(buf.readUUID(), buf.readUUID(), buf.readBoolean() ? buf.readUUID() : null, buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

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
        @Nullable
        UUID pokemon;
        boolean ready;
        int blockingCap;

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
        final int bossLevel;
        final int stars;
        final String tera;
        final Map<UUID, Member> members = new LinkedHashMap<>();
        List<SvRaidHelpers.Helper> helpers = List.of();
        int phase = CHOOSE;
        boolean group;
        long endsAt;

        Lobby(ServerPlayer host, RaidCrystalBlockEntity crystal, UUID raid, String boss, List<String> bossAspects, int bossLevel, int stars,
                String tera, long now) {
            this.host = host.getUUID();
            this.level = (ServerLevel) crystal.getLevel();
            this.pos = crystal.getBlockPos();
            this.crystal = crystal;
            this.raid = raid;
            this.boss = boss;
            this.bossAspects = bossAspects;
            this.bossLevel = bossLevel;
            this.stars = stars;
            this.tera = tera;
            this.endsAt = now + CHOOSE_TICKS;
        }

        boolean mega() {
            return tera.equals(MegaDens.CARD);
        }

        boolean realTime() {
            return mega() && MegaChoice.za(host);
        }

        List<String> foe() {
            ResourceLocation id = boss.isEmpty() ? null : ResourceLocation.tryParse(boss);
            Species species = id == null ? null : PokemonSpecies.getByIdentifier(id);
            return SvRaidHelpers.foe(tera, species == null ? null : species.getForm(new HashSet<>(bossAspects)));
        }

        String describe() {
            return "lobby " + id.toString().substring(0, 8) + " at " + pos.toShortString() + " (" + stars + " stars, " + tera + " Tera "
                    + boss + ")";
        }
    }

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
    private static final Map<UUID, String> REFUSED = new HashMap<>();
    private static final Map<UUID, Set<UUID>> INVITED = new HashMap<>();
    private static final ThreadLocal<Boolean> STARTING = ThreadLocal.withInitial(() -> false);
    private static long tick;

    private record Going(Lobby lobby, List<ServerPlayer> people, UUID host, long until) {
    }

    private static final List<Going> GOING = new ArrayList<>();
    private static final int GOING_TICKS = 60 * 20;

    public static void register() {
        PayloadTypeRegistry.playS2C().register(State.TYPE, State.CODEC);
        PayloadTypeRegistry.playS2C().register(Note.TYPE, Note.CODEC);
        PayloadTypeRegistry.playS2C().register(OpenPc.TYPE, OpenPc.CODEC);
        PayloadTypeRegistry.playC2S().register(Act.TYPE, Act.CODEC);
        PayloadTypeRegistry.playC2S().register(Pick.TYPE, Pick.CODEC);
        PayloadTypeRegistry.playC2S().register(Invite.TYPE, Invite.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> act(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, context) -> pick(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(Invite.TYPE,
                (payload, context) -> invite(context.player(), payload.lobby(), payload.player()));
        ServerTickEvents.END_SERVER_TICK.register(SvRaidLobby::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> left(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LOBBIES.clear();
            GOING.clear();
            BY_PLAYER.clear();
            REFUSED.clear();
            INVITED.clear();
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, env) -> dispatcher.register(Commands.literal("crd")
                .then(Commands.literal("join").then(Commands.argument("lobby", UuidArgument.uuid()).executes(context -> {
                    if (context.getSource().getEntity() instanceof ServerPlayer player)
                        joinInvite(player, UuidArgument.getUuid(context, "lobby"));
                    return 1;
                })))));
        SvRaidCheer.register();
        if (DevBuild.on()) SvRaidUiDev.register();
    }

    public static @Nullable Boolean clicked(Player who, RaidCrystalBlockEntity be) {
        RaidsConfig.reread();
        if (StandardDens.is(be) && who instanceof ServerPlayer raider && LevelCap.keepsOut(raider)) return false;
        if (STARTING.get() || StandardDens.is(be) || !(who instanceof ServerPlayer player) || !(be.getLevel() instanceof ServerLevel))
            return null;
        try {
            int stars = 1 + ordinal(be.getBlockState(), "raid_tier");
            if ((!SvRaidStars.offered(stars) || !SvRaidStars.keeps(stars, be.getRaidBossLocation()))
                    && SvRaidCycle.redo((ServerLevel) be.getLevel(), be.getBlockPos(), be, be.getBlockState())) {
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
                    RaidDenPlus.LOGGER.debug("{} clicked the crystal of their {}: the screen again", player.getName().getString(),
                            there.describe());
                    return false;
                }
                if (mine != null) {
                    tell(player, "in_other");
                    return false;
                }
                if (there.phase == OPEN && there.group && humans(there) < most(there.tera)) {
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
            String tera = MegaDens.is(raidBoss) ? MegaDens.CARD : name(state, "raid_type");
            if (MaxRaids.isMax(state) && Boolean.TRUE.equals(props.getGmaxFactor()) && !aspects.contains(MaxRaids.GMAX_LOOK)) {
                List<String> withGmax = new ArrayList<>(aspects);
                withGmax.add(MaxRaids.GMAX_LOOK);
                aspects = List.copyOf(withGmax);
            }
            Lobby lobby = new Lobby(player, be, raid, species, aspects, SvRaidTiers.levelOf(raidBoss), Math.max(1, Math.min(7, stars)),
                    tera, tick);
            Member host = new Member(player);
            host.pokemon = defaultPick(lobby, player);
            lobby.members.put(host.id, host);
            LOBBIES.put(lobby.id, lobby);
            BY_PLAYER.put(host.id, lobby.id);
            RaidDenPlus.LOGGER.debug("{} opened {}: picks {}", player.getName().getString(), lobby.describe(),
                    describe(player, host.pokemon));
            send(lobby);
            tellIfPickChanged(lobby, player, host);
            return false;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't open a raid lobby for {}; the raid starts the Raid Dens way", player.getName().getString(),
                    e);
            return null;
        }
    }

    static boolean hasLobby(@Nullable BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal && !LOBBIES.isEmpty() && lobbyAt(raidCrystal.getUuid()) != null;
    }

    private static @Nullable Lobby lobbyAt(UUID raid) {
        for (Lobby lobby : LOBBIES.values()) {
            if (lobby.raid.equals(raid)) return lobby;
        }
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

    private static void act(ServerPlayer player, Act act) {
        Lobby lobby = LOBBIES.get(act.lobby());
        Member member = lobby == null ? null : lobby.members.get(player.getUUID());
        if (member == null) {
            ServerPlayNetworking.send(player, closed(act.lobby(), ""));
            return;
        }
        boolean host = lobby.host.equals(player.getUUID());
        String who = player.getName().getString();
        boolean starting = act.action() == GROUP || act.action() == ALONE || act.action() == READY;
        if (starting && replacePickAboveCap(lobby, player, member) && member.pokemon != null) {
            send(lobby);
            return;
        }
        if (starting && !able(lobby, player, member)) {
            if (blockingCap(lobby, player, member) > 0) {
                send(lobby, player);
            } else {
                say(player, Component.translatable("cobblemon.challenge.error.insufficient_pokemon.self"));
            }
            RaidDenPlus.LOGGER.debug("{} has no Pokémon able to battle: option {} refused in {}", who, act.action(), lobby.describe());
            return;
        }
        switch (act.action()) {
            case GROUP, ALONE -> {
                if (!host || lobby.phase != CHOOSE) return;
                lobby.phase = OPEN;
                lobby.group = act.action() == GROUP;
                if (lobby.group) {
                    RaidDenPlus.LOGGER.debug("{} challenges {} as a group: open for invites", who, lobby.describe());
                } else {
                    lobby.helpers = lobby.mega() ? List.of() : SvRaidHelpers.roll(lobby.level, lobby.stars, MAX - 1, lobby.foe());
                    RaidDenPlus.LOGGER.debug("{} challenges {} alone, with helpers {}", who, lobby.describe(), helperNames(lobby.helpers));
                    start(lobby, "challenged alone");
                    return;
                }
                send(lobby);
            }
            case CHANGE -> {
                if (!lobby.realTime()) openPc(player, lobby, member);
            }
            case READY -> {
                if (lobby.phase != OPEN || member.ready) return;
                member.ready = true;
                RaidDenPlus.LOGGER.debug("{} is ready in {} ({} of {} ready)", who, lobby.describe(), ready(lobby), humans(lobby));
                send(lobby);
            }
            case START -> {
                if (!host || lobby.phase != OPEN) return;
                if (ready(lobby) < humans(lobby)) {
                    RaidDenPlus.LOGGER.debug("{} asked to start {} with {} of {} ready: refused", who, lobby.describe(), ready(lobby),
                            humans(lobby));
                    send(lobby);
                    return;
                }
                for (Member each : lobby.members.values()) {
                    ServerPlayer them = lobby.level.getServer().getPlayerList().getPlayer(each.id);
                    if (them == null || !replacePickAboveCap(lobby, them, each) && able(lobby, them, each)) continue;
                    each.ready = false;
                    RaidDenPlus.LOGGER.debug("{} has no Pokémon able to battle now, or another than they picked: {} not started", each.name,
                            lobby.describe());
                }
                if (ready(lobby) < humans(lobby)) {
                    send(lobby);
                    return;
                }
                start(lobby, "everyone ready, the host started it");
            }
            case CANCEL -> {
                if (host) {
                    close(lobby, "closed_host", "the host cancelled");
                } else {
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

    public static void battleChanged(ServerPlayer player) {
        UUID id = BY_PLAYER.get(player.getUUID());
        Lobby lobby = id == null ? null : LOBBIES.get(id);
        if (lobby != null && lobby.mega() && lobby.host.equals(player.getUUID())) send(lobby);
    }

    private static void openPc(ServerPlayer player, Lobby lobby, Member member) {
        if (PlayerExtensionsKt.isInBattle(player) || !ServerPlayNetworking.canSend(player, OpenPc.TYPE)) return;
        PCStore pc = PlayerExtensionsKt.pc(player);
        PCLinkManager.INSTANCE.addLink(new LobbyPcLink(pc, player.getUUID()));
        ServerPlayNetworking.send(player, new OpenPc(lobby.id, pc.getUuid(), member.pokemon, LevelCap.of(player)));
        RaidDenPlus.LOGGER.debug("{}: the PC opens to change their Pokémon for {}", player.getName().getString(), lobby.describe());
    }

    private static void pick(ServerPlayer player, Pick pick) {
        Lobby lobby = LOBBIES.get(pick.lobby());
        Member member = lobby == null ? null : lobby.members.get(player.getUUID());
        if (member == null) return;
        Pokemon pokemon = find(player, pick.pokemon());
        if (!canBattle(pokemon)) {
            RaidDenPlus.LOGGER.debug("Refused {}'s raid pick {} (not theirs, fainted, pastured or above their level cap)",
                    player.getName().getString(), pick.pokemon());
            if (LevelCap.above(pokemon)) LevelCap.tell(player, pokemon);
            send(lobby, player);
            return;
        }
        if (Objects.equals(member.pokemon, pokemon.getUuid())) return;
        member.pokemon = pokemon.getUuid();
        member.ready = false;
        RaidDenPlus.LOGGER.debug("{} picks {} for {}", player.getName().getString(), describe(player, member.pokemon), lobby.describe());
        send(lobby);
    }

    private static void closePc(MinecraftServer server, UUID id) {
        if (!(PCLinkManager.INSTANCE.getLink(id) instanceof LobbyPcLink link)) return;
        PCLinkManager.INSTANCE.removeLink(id);
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player != null) new ClosePCPacket(link.getPc().getUuid()).sendToPlayer(player);
    }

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
        if (humans(lobby) >= most(lobby.tera)) {
            RaidDenPlus.LOGGER.debug("{} invited {} to {}: full", who, name, lobby.describe());
            return false;
        }
        INVITED.computeIfAbsent(lobby.id, k -> new HashSet<>()).add(to.getUUID());
        boolean max = lobby.tera.equals(MaxRaids.STELLAR);
        Component here = Component.translatable(KEY + "invited.here")
                .withStyle(style -> style.withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, JOIN_COMMAND + lobby.id)));
        String line = lobby.mega() ? "raid_den_plus.mega_raid.lobby.invited"
                : max ? "raid_den_plus.max_raid.lobby.invited" : KEY + "invited";
        to.sendSystemMessage(Component.translatable(line, who, here));
        RaidDenPlus.LOGGER.debug("{} invited {} to {}", who, to.getName().getString(), lobby.describe());
        return true;
    }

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
        if (BY_PLAYER.containsKey(player.getUUID()) || MegaRaids.inFight(player) || StandardDens.at(player)) {
            REFUSED.put(id, "in_other");
            RaidDenPlus.LOGGER.debug("{} took up the invite to {}: already in another lobby", player.getName().getString(),
                    lobby.describe());
            return false;
        }
        if (!SvRaidStars.open(player, lobby.stars)) {
            REFUSED.put(id, lobby.stars == 7 ? "seven_off" : "champions");
            RaidDenPlus.LOGGER.debug("{} took up the invite to {}: not for them", player.getName().getString(), lobby.describe());
            return false;
        }
        if (humans(lobby) >= most(lobby.tera)) {
            REFUSED.put(id, "full");
            RaidDenPlus.LOGGER.debug("{} took up the invite to {}: full", player.getName().getString(), lobby.describe());
            return false;
        }
        join(lobby, player, "took up an invite");
        return true;
    }

    private static void join(Lobby lobby, ServerPlayer player, String how) {
        Member member = new Member(player);
        member.pokemon = defaultPick(lobby, player);
        lobby.members.put(member.id, member);
        BY_PLAYER.put(member.id, lobby.id);
        RaidDenPlus.LOGGER.debug("{} joined {} ({}): picks {}; {} of {} people", player.getName().getString(), lobby.describe(), how,
                describe(player, member.pokemon), humans(lobby), most(lobby.tera));
        send(lobby);
        tellIfPickChanged(lobby, player, member);
    }

    private static void tick(MinecraftServer server) {
        tick++;
        if (!GOING.isEmpty()) {
            for (Going going : List.copyOf(GOING)) {
                going(server, going);
            }
        }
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
            if (LevelCap.RCT && tick % 20 == 0) {
                for (Member member : lobby.members.values()) {
                    if (blockingCap(lobby, server.getPlayerList().getPlayer(member.id), member) == member.blockingCap) continue;
                    send(lobby);
                    break;
                }
            }
            if (lobby.phase == CHOOSE && tick >= lobby.endsAt) close(lobby, "", "the first screen waited too long");
        }
    }

    private static boolean crystalOk(Lobby lobby) {
        if (lobby.crystal.isRemoved() || !lobby.level.isLoaded(lobby.pos) || lobby.level.getBlockEntity(lobby.pos) != lobby.crystal)
            return false;
        BlockState state = lobby.level.getBlockState(lobby.pos);
        Property<?> active = state.getBlock().getStateDefinition().getProperty("is_active");
        if (active != null && Boolean.FALSE.equals(state.getValue(active))) return false;
        return !RaidHelper.ACTIVE_RAIDS.containsKey(lobby.raid);
    }

    static void leaves(ServerPlayer player) {
        if (BY_PLAYER.containsKey(player.getUUID())) left(player);
    }

    private static void left(ServerPlayer player) {
        UUID id = BY_PLAYER.get(player.getUUID());
        Lobby lobby = id == null ? null : LOBBIES.get(id);
        if (lobby == null) return;
        if (lobby.host.equals(player.getUUID())) {
            close(lobby, "closed_host", "the host left the server");
        } else {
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
            if (player != null) {
                ServerPlayNetworking.send(player, closed(lobby.id, reason.isEmpty() || own ? "" : KEY + reason));
            }
        }
        RaidDenPlus.LOGGER.debug("{} closed: {}", lobby.describe(), why);
    }

    private static State closed(UUID lobby, String reason) {
        return new State(lobby, CLOSED, false, false, "", List.of(), 0, 0, "", List.of(), false, reason, 0);
    }

    private static void start(Lobby lobby, String why) {
        MinecraftServer server = lobby.level.getServer();
        ServerPlayer host = server.getPlayerList().getPlayer(lobby.host);
        if (host == null || !crystalOk(lobby)) {
            close(lobby, host == null ? "closed_host" : "start_failed",
                    "couldn't start: " + (host == null ? "no host" : "the crystal changed"));
            return;
        }
        List<ServerPlayer> people = new ArrayList<>();
        boolean realTime = lobby.realTime();
        for (Member member : lobby.members.values()) {
            ServerPlayer player = server.getPlayerList().getPlayer(member.id);
            if (player == null) continue;
            people.add(player);
            if (realTime) continue;
            Pokemon pokemon = member.pokemon == null ? null : find(player, member.pokemon);
            if (!canBattle(pokemon)) pokemon = find(player, defaultPick(lobby, player));
            if (pokemon != null && toParty(player, pokemon)) SvRaidIntro.lead(player, pokemon.getUuid());
        }
        RaidDenPlus.LOGGER.debug("{} starts ({}): {}", lobby.describe(), why, people.stream().map(p -> p.getName().getString()).toList());
        close(lobby, "", "started");
        SvRaidIntro.handoff(people, lobby.tera.equals(MaxRaids.STELLAR), lobby.mega(), () -> begin(lobby, people));
    }

    private static void begin(Lobby lobby, List<ServerPlayer> people) {
        MinecraftServer server = lobby.level.getServer();
        ServerPlayer host = server.getPlayerList().getPlayer(lobby.host);
        if (lobby.mega()) {
            List<ServerPlayer> all = people;
            people = new ArrayList<>();
            for (ServerPlayer each : all) {
                ServerPlayer player = server.getPlayerList().getPlayer(each.getUUID());
                if (player != null && MegaRaids.able(player)) {
                    people.add(player);
                } else if (player != null) {
                    SvRaidIntro.handoffOff(List.of(player));
                    tell(player, "start_failed");
                }
            }
            if (!people.contains(host)) host = people.isEmpty() ? null : people.getFirst();
        }
        if (host == null || !crystalOk(lobby)) {
            SvRaidIntro.handoffOff(people);
            for (ServerPlayer player : people) {
                if (!player.hasDisconnected()) tell(player, "start_failed");
            }
            RaidDenPlus.LOGGER.debug("{}: couldn't start after the hand-off ({})", lobby.describe(),
                    host == null ? "no host" : "the crystal changed");
            return;
        }
        boolean in;
        STARTING.set(true);
        SvRaidReturn.denAt(lobby.level, lobby.pos);
        SvRaidReturn.denLater(host, lobby.raid, lobby.level, lobby.pos);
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
            for (ServerPlayer player : people) {
                tell(player, "start_failed");
            }
            RaidDenPlus.LOGGER.debug("{}: Raid Dens didn't start it (its message went to the host)", lobby.describe());
            return;
        }
        if (!lobby.mega()) BattleHeal.raidStart(host);
        GOING.add(new Going(lobby, people, host.getUUID(), tick + GOING_TICKS));
    }

    private static void going(MinecraftServer server, Going going) {
        Lobby lobby = going.lobby();
        List<ServerPlayer> people = going.people();
        ServerPlayer host = server.getPlayerList().getPlayer(going.host());
        RaidSession session = RaidHelper.ACTIVE_RAIDS.get(lobby.raid);
        if (host != null && session != null && !session.isFinished() && session.getActive() == null && tick < going.until()) return;
        GOING.remove(going);
        if (host == null || session == null || session.isFinished() || session.getActive() == null) {
            SvRaidIntro.handoffOff(people);
            for (ServerPlayer player : people) {
                if (!player.hasDisconnected() && player != host) tell(player, "start_failed");
            }
            RaidDenPlus.LOGGER.debug("{}: the raid didn't get going ({})", lobby.describe(), host == null ? "the host left"
                    : session == null || session.isFinished() ? "Raid Dens closed it" : "no boss after " + GOING_TICKS / 20 + " s");
            return;
        }
        int inside = 1;
        for (ServerPlayer player : people) {
            if (player == host) continue;
            if (joinRaid(lobby, player)) {
                if (!lobby.mega()) BattleHeal.raidStart(player);
                inside++;
            } else if (lobby.mega()) {
                SvRaidIntro.handoffOff(List.of(player));
            }
        }
        if (lobby.mega()) {
            if (!MegaRaids.is(session)) SvRaidIntro.handoffCheck(people);
            return;
        }
        int free = Math.max(0, MAX - inside);
        List<SvRaidHelpers.Helper> helpers = new ArrayList<>();
        for (SvRaidHelpers.Helper helper : lobby.helpers) {
            if (helpers.size() < free) helpers.add(helper);
        }
        if (helpers.size() < free) {
            helpers.addAll(SvRaidHelpers.roll(lobby.level, lobby.stars, free - helpers.size(), lobby.foe()));
        }
        RaidDenPlus.LOGGER.debug("{}: {} people in the den, helpers {} take the other places", lobby.describe(), inside,
                helperNames(helpers));
        if (!helpers.isEmpty()) SvRaidHelpers.join(host, helpers);
        SvRaidIntro.handoffCheck(people);
    }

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

    private static boolean toParty(ServerPlayer player, Pokemon pokemon) {
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(player);
        for (int i = 0; i < party.size(); i++) {
            if (party.get(i) == pokemon) return true;
        }
        PCStore pc = Cobblemon.INSTANCE.getStorage().getPC(player);
        PCPosition at = null;
        for (int b = 0; b < pc.getBoxes().size() && at == null; b++) {
            for (Map.Entry<Integer, Pokemon> slot : pc.getBoxes().get(b).getNonEmptySlots().entrySet()) {
                if (slot.getValue() == pokemon) at = new PCPosition(b, slot.getKey());
            }
        }
        if (at == null || BattleRegistry.getBattleByParticipatingPlayer(player) != null) return false;
        String who = player.getName().getString();
        if (party.getFirstAvailablePosition() != null) {
            if (!pc.remove(pokemon)) return false;
            if (!party.add(pokemon)) {
                pc.set(at, pokemon);
                return false;
            }
            RaidDenPlus.LOGGER.debug("{}'s {} came out of the PC (box {} slot {}) into the party", who, pokemon.getSpecies().getName(),
                    at.getBox() + 1, at.getSlot() + 1);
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
        RaidDenPlus.LOGGER.debug("{}'s {} came out of the PC (box {} slot {}), swapped with {} from party slot {}", who,
                pokemon.getSpecies().getName(), at.getBox() + 1, at.getSlot() + 1, out.getSpecies().getName(), last + 1);
        return true;
    }

    private static @Nullable UUID defaultPick(Lobby lobby, ServerPlayer player) {
        Pokemon pick = defaultPick(lobby, player, SvRaidLobby::canBattle);
        return pick == null ? null : pick.getUuid();
    }

    private static @Nullable Pokemon defaultPick(Lobby lobby, ServerPlayer player, Predicate<Pokemon> able) {
        if (lobby.realTime()) {
            for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                if (able.test(pokemon) && pokemon.getCurrentHealth() > 0) return pokemon;
            }
            return null;
        }
        Pokemon starter = find(player, Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getStarterUUID());
        if (able.test(starter)) return starter;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (able.test(pokemon)) return pokemon;
        }
        return null;
    }

    private static void tellIfPickChanged(Lobby lobby, ServerPlayer player, Member member) {
        Pokemon first = defaultPick(lobby, player, SvRaidLobby::untethered);
        if (member.pokemon != null && LevelCap.above(first)) LevelCap.tell(player, first);
    }

    private static int blockingCap(Lobby lobby, ServerPlayer player, Member member) {
        if (!lobby.realTime() && canBattle(find(player, member.pokemon)) || defaultPick(lobby, player) != null) return 0;
        return LevelCap.above(defaultPick(lobby, player, SvRaidLobby::untethered)) ? LevelCap.of(player) : 0;
    }

    private static boolean replacePickAboveCap(Lobby lobby, ServerPlayer player, Member member) {
        Pokemon pick = lobby.realTime() ? null : find(player, member.pokemon);
        if (!LevelCap.above(pick)) return false;
        member.pokemon = defaultPick(lobby, player);
        if (member.pokemon != null) LevelCap.tell(player, pick);
        return true;
    }

    private static @Nullable Pokemon find(ServerPlayer player, @Nullable UUID id) {
        if (id == null) return null;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null && pokemon.getUuid().equals(id)) return pokemon;
        }
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getPC(player)) {
            if (pokemon != null && pokemon.getUuid().equals(id)) return pokemon;
        }
        return null;
    }

    private static boolean canBattle(@Nullable Pokemon pokemon) {
        return untethered(pokemon) && !LevelCap.above(pokemon);
    }

    private static boolean untethered(@Nullable Pokemon pokemon) {
        return pokemon != null && pokemon.getTetheringId() == null;
    }

    private static boolean able(Lobby lobby, ServerPlayer player, Member member) {
        if (lobby.realTime() || !canBattle(find(player, member.pokemon))) member.pokemon = defaultPick(lobby, player);
        return member.pokemon != null;
    }

    private static String describe(ServerPlayer player, @Nullable UUID id) {
        Pokemon pokemon = find(player, id);
        return pokemon == null ? "nothing (no Pokémon able to battle)" : pokemon.getSpecies().getName() + " Lv." + pokemon.getLevel();
    }

    private static int humans(Lobby lobby) {
        return lobby.members.size();
    }

    private static int ready(Lobby lobby) {
        int n = 0;
        for (Member member : lobby.members.values()) {
            if (member.ready) n++;
        }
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
            if (them != null && (lobby.realTime() || replacePickAboveCap(lobby, them, member) || !canBattle(pokemon))) {
                member.pokemon = defaultPick(lobby, them);
                pokemon = find(them, member.pokemon);
            }
            seats.add(new Seat(member.id, member.name, true, member.id.equals(lobby.host), member.ready,
                    pokemon == null ? "" : pokemon.getSpecies().getResourceIdentifier().toString(),
                    pokemon == null ? List.of() : List.copyOf(pokemon.getAspects()),
                    pokemon == null ? "" : pokemon.getDisplayName(false).getString(), pokemon == null ? 0 : pokemon.getLevel(),
                    pokemon != null && pokemon.getShiny()));
        }
        Member me = lobby.members.get(player.getUUID());
        int cap = me == null ? 0 : blockingCap(lobby, player, me);
        if (me != null) me.blockingCap = cap;
        ServerPlayNetworking.send(player, new State(lobby.id, lobby.phase, lobby.host.equals(player.getUUID()), lobby.group, lobby.boss,
                lobby.bossAspects, lobby.bossLevel, lobby.stars, lobby.tera, seats, !lobby.realTime(), "", cap));
    }

    private static void tell(ServerPlayer player, String key) {
        say(player, Component.translatable(KEY + key));
    }

    static void say(ServerPlayer player, Component line) {
        if (BY_PLAYER.containsKey(player.getUUID()) && ServerPlayNetworking.canSend(player, Note.TYPE)) {
            ServerPlayNetworking.send(player, new Note(line));
        } else {
            player.displayClientMessage(line, true);
        }
    }

    private static List<String> helperNames(List<SvRaidHelpers.Helper> helpers) {
        List<String> out = new ArrayList<>();
        for (SvRaidHelpers.Helper helper : helpers) {
            out.add(helper.name() + " (" + helper.species() + " Lv." + helper.level() + ")");
        }
        return out;
    }

    static void strings(RegistryFriendlyByteBuf buf, List<String> list) {
        buf.writeVarInt(list.size());
        for (String s : list) {
            buf.writeUtf(s);
        }
    }

    static List<String> strings(RegistryFriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(buf.readUtf());
        }
        return out;
    }
}
