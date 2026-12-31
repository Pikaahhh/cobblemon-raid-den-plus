package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.storage.StoreCoordinates;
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
import com.necro.raid.dens.common.blocks.block.RaidCrystalBlock;
import com.necro.raid.dens.common.blocks.entity.RaidCrystalBlockEntity;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.events.RaidEvents;
import com.necro.raid.dens.common.events.RaidJoinEvent;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.*;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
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
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.*;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class SvRaidLobby {
    public static final int MAX_PLAYERS = 4;
    public static final int TIME_LIMIT_TICKS = 300 * 20;

    public static final int PHASE_CHOOSING = 0;
    public static final int PHASE_OPEN = 1;
    public static final int PHASE_CLOSED = 2;

    public static final int ACTION_GROUP = 0;
    public static final int ACTION_ALONE = 1;
    public static final int ACTION_CHANGE_POKEMON = 2;
    public static final int ACTION_READY = 3;
    public static final int ACTION_START = 4;
    public static final int ACTION_CANCEL = 5;

    private static final int JOIN_TIMEOUT_TICKS = 60 * 20;
    private static final String TRANSLATION_PREFIX = "raid_den_plus.raid_lobby.";

    public static int getMaxPlayers(String raidType) {
        return raidType.equals(MegaDens.MAP_CARD) ? MegaRaids.MAX_PLAYERS : MAX_PLAYERS;
    }

    public record Seat(UUID id, String name, boolean isHuman, boolean isHost, boolean isReady, String species, List<String> aspects,
            String pokemonName, int level, boolean isShiny) {
        static void write(FriendlyByteBuf buf, Seat seat) {
            buf.writeUUID(seat.id).writeUtf(seat.name).writeBoolean(seat.isHuman).writeBoolean(seat.isHost).writeBoolean(seat.isReady)
                    .writeUtf(seat.species);
            buf.writeCollection(seat.aspects, FriendlyByteBuf::writeUtf);
            buf.writeUtf(seat.pokemonName).writeVarInt(seat.level).writeBoolean(seat.isShiny);
        }

        static Seat read(FriendlyByteBuf buf) {
            return new Seat(buf.readUUID(), buf.readUtf(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(),
                    buf.readList(FriendlyByteBuf::readUtf), buf.readUtf(), buf.readVarInt(), buf.readBoolean());
        }
    }

    public record State(UUID lobbyId, int phase, boolean isHost, boolean isGroup, String bossSpecies, List<String> bossAspects,
            int bossLevel, int stars, String raidType, List<Seat> seats, boolean canChangePokemon, String reason,
            int blockingCap) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeUUID(payload.lobbyId).writeVarInt(payload.phase).writeBoolean(payload.isHost).writeBoolean(payload.isGroup)
                    .writeUtf(payload.bossSpecies);
            buf.writeCollection(payload.bossAspects, FriendlyByteBuf::writeUtf);
            buf.writeVarInt(payload.bossLevel).writeVarInt(payload.stars).writeUtf(payload.raidType);
            buf.writeCollection(payload.seats, Seat::write);
            buf.writeBoolean(payload.canChangePokemon).writeUtf(payload.reason).writeVarInt(payload.blockingCap);
        }, buf -> new State(buf.readUUID(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readUtf(),
                buf.readList(FriendlyByteBuf::readUtf), buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readList(Seat::read),
                buf.readBoolean(), buf.readUtf(), buf.readVarInt()));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record NotePacket(Component message) implements CustomPacketPayload {
        public static final Type<NotePacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_note"));
        public static final StreamCodec<RegistryFriendlyByteBuf, NotePacket> CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, NotePacket::message,
                NotePacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record LobbyActionPacket(UUID lobbyId, int action) implements CustomPacketPayload {
        public static final Type<LobbyActionPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LobbyActionPacket> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, LobbyActionPacket::lobbyId,
                ByteBufCodecs.VAR_INT, LobbyActionPacket::action,
                LobbyActionPacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record OpenPc(UUID lobbyId, UUID pcId, @Nullable UUID pickedId, int levelCap) implements CustomPacketPayload {
        public static final Type<OpenPc> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_open_pc"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPc> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, OpenPc::lobbyId,
                UUIDUtil.STREAM_CODEC, OpenPc::pcId,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), payload -> Optional.ofNullable(payload.pickedId),
                ByteBufCodecs.VAR_INT, OpenPc::levelCap,
                (lobby, store, pick, cap) -> new OpenPc(lobby, store, pick.orElse(null), cap));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Pick(UUID lobbyId, UUID pokemonId) implements CustomPacketPayload {
        public static final Type<Pick> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_pick"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Pick::lobbyId,
                UUIDUtil.STREAM_CODEC, Pick::pokemonId,
                Pick::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Invite(UUID lobbyId, String playerName) implements CustomPacketPayload {
        public static final Type<Invite> TYPE = new Type<>(RaidDenPlus.id("sv_raid_lobby_invite"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Invite> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Invite::lobbyId,
                ByteBufCodecs.stringUtf8(64), Invite::playerName,
                Invite::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final class Member {
        final UUID id;
        final String name;
        @Nullable
        UUID pokemonId;
        boolean isReady;
        int blockingCap;

        Member(ServerPlayer player) {
            id = player.getUUID();
            name = player.getName().getString();
        }
    }

    private static final class Lobby {
        final UUID id = UUID.randomUUID();
        final UUID hostId;
        final UUID raidId;
        final RaidCrystalBlockEntity crystal;
        final ServerLevel level;
        final BlockPos pos;
        final int stars;
        final int bossLevel;
        final String raidType;
        final long endTick = tick + TIME_LIMIT_TICKS;
        final Map<UUID, Member> members = new LinkedHashMap<>();
        final Set<UUID> invitedPlayers = new HashSet<>();
        String bossSpecies;
        List<String> bossAspects;
        List<SvRaidHelpers.Helper> helpers = List.of();
        int phase = PHASE_CHOOSING;
        boolean isGroup;

        Lobby(ServerPlayer hostId, RaidCrystalBlockEntity crystal, RaidBoss raidBoss, int stars) {
            this.hostId = hostId.getUUID();
            this.crystal = crystal;
            this.stars = Mth.clamp(stars, 1, 7);
            raidId = crystal.getUuid();
            level = (ServerLevel) crystal.getLevel();
            pos = crystal.getBlockPos();
            bossLevel = SvRaidTiers.getBossLevel(raidBoss);
            BlockState state = crystal.getBlockState();
            if (MegaDens.isMega(raidBoss)) raidType = MegaDens.MAP_CARD;
            else raidType = MaxRaids.getPropertyValue(state, "raid_type");
            PokemonProperties properties = raidBoss.getBossProperties();
            try {
                Pokemon pokemon = properties.create();
                bossSpecies = pokemon.getSpecies().getResourceIdentifier().toString();
                bossAspects = List.copyOf(pokemon.getAspects());
            } catch (RuntimeException e) {
                String speciesName = "";
                if (properties.getSpecies() != null) speciesName = properties.getSpecies().toLowerCase(Locale.ROOT);
                if (speciesName.isEmpty() || speciesName.contains(":")) bossSpecies = speciesName;
                else bossSpecies = "cobblemon:" + speciesName;
                bossAspects = List.copyOf(properties.getAspects());
            }

            if (MaxRaids.isMax(state) && Boolean.TRUE.equals(properties.getGmaxFactor()) && !bossAspects.contains(MaxRaids.GMAX_LOOK)) {
                bossAspects = Stream.concat(bossAspects.stream(), Stream.of(MaxRaids.GMAX_LOOK)).toList();
            }
        }

        @Nullable
        ServerPlayer getPlayer(UUID id) { return level.getServer().getPlayerList().getPlayer(id); }

        boolean isFull() { return members.size() >= getMaxPlayers(raidType); }
        boolean isEveryoneReady() { return members.values().stream().allMatch(member -> member.isReady); }
        boolean isMegaRaid() { return raidType.equals(MegaDens.MAP_CARD); }
        boolean isRealTime() { return isMegaRaid() && MegaChoice.isRealTime(hostId); }

        List<String> getBossTypes() {
            ResourceLocation id = ResourceLocation.tryParse(bossSpecies);
            Species species = id == null ? null : PokemonSpecies.getByIdentifier(id);
            return SvRaidHelpers.getBossTypes(raidType, species == null ? null : species.getForm(new HashSet<>(bossAspects)));
        }
    }

    private static final class LobbyPcLink extends PCLink {
        LobbyPcLink(PCStore pc, UUID player) { super(pc, player); }
        // You can only pick a Pokemon in here, not move or release anything
        @Override public boolean isPermitted(ServerPlayer player) { return false; }
    }

    private record StartingRaid(Lobby lobby, List<ServerPlayer> players, UUID hostId, long timeoutTick) {}

    private static final Map<UUID, Lobby> LOBBIES = new LinkedHashMap<>();
    private static final Map<UUID, Lobby> LOBBY_BY_PLAYER = new HashMap<>();
    private static final List<StartingRaid> STARTING_RAIDS = new ArrayList<>();
    private static final ThreadLocal<Boolean> IS_STARTING = ThreadLocal.withInitial(() -> false);
    private static long tick;

    public static void register() {
        Packets.registerToClient(State.TYPE, State.CODEC);
        Packets.registerToClient(NotePacket.TYPE, NotePacket.CODEC);
        Packets.registerToClient(OpenPc.TYPE, OpenPc.CODEC);
        Packets.registerToServer(LobbyActionPacket.TYPE, LobbyActionPacket.CODEC,
                (payload, context) -> onAction(context.player(), payload));
        Packets.registerToServer(Pick.TYPE, Pick.CODEC, (payload, context) -> onPick(context.player(), payload));
        Packets.registerToServer(Invite.TYPE, Invite.CODEC, (payload, context) -> onInvite(context.player(), payload));
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> leaveLobby(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LOBBIES.clear();
            LOBBY_BY_PLAYER.clear();
            STARTING_RAIDS.clear();
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, env) -> dispatcher.register(Commands.literal("crd")
                .then(Commands.literal("join").then(Commands.argument("lobby", UuidArgument.uuid()).executes(context -> {
                    if (context.getSource().getEntity() instanceof ServerPlayer player) {
                        String problem = joinInvite(player, UuidArgument.getUuid(context, "lobby"));
                        if (problem != null) {
                            player.sendSystemMessage(Component.translatable(TRANSLATION_PREFIX + problem).withStyle(ChatFormatting.RED));
                        }
                    }
                    return 1;
                })))));
        SvRaidCheer.register();
        if (DevBuild.isDevBuild()) SvRaidUiDev.register();
    }

    // Null lets Raid Dens handle the click itself
    public static @Nullable Boolean onCrystalClicked(Player clicker, RaidCrystalBlockEntity crystal) {
        RaidsConfig.reloadIfChanged();
        if (StandardDens.isStandard(crystal) && clicker instanceof ServerPlayer raider && LevelCap.keepsOut(raider)) return false;
        if (IS_STARTING.get() || StandardDens.isStandard(crystal) || !(clicker instanceof ServerPlayer player)
                || !(crystal.getLevel() instanceof ServerLevel level)) {
            return null;
        }

        try {
            int stars = getStars(crystal.getBlockState());
            if ((!SvRaidStars.isOffered(stars) || !SvRaidStars.canKeepBoss(stars, crystal.getRaidBossLocation()))
                    && SvRaidCycle.rerollDen(level, crystal.getBlockPos(), crystal, crystal.getBlockState())) {
                // A distortion just went back to its first spot
                if (crystal.isRemoved()) return false;
                stars = getStars(level.getBlockState(crystal.getBlockPos()));
            }
            Lobby openLobby = findLobby(crystal.getUuid());
            if (!SvRaidStars.canOpen(player, stars)) sendNote(player, stars == 7 ? "seven_off" : "champions");
            else if (openLobby != null && openLobby.members.containsKey(player.getUUID())) sendTo(openLobby, player);
            else if (LOBBY_BY_PLAYER.containsKey(player.getUUID())) sendNote(player, "in_other");
            else if (openLobby != null && openLobby.phase == PHASE_OPEN && openLobby.isGroup && !openLobby.isFull()) {
                joinLobby(openLobby, player);
            } else if (openLobby != null) sendNote(player, "busy");
            else {
                RaidBoss boss = crystal.getRaidBoss();
                if (boss == null) return null;
                joinLobby(new Lobby(player, crystal, boss, stars), player);
            }
            return false;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't open a raid lobby for {}; the raid starts the Raid Dens way",
                    player.getName().getString(), e);
            return null;
        }
    }

    private static int getStars(BlockState crystal) {
        return crystal.getValue(RaidCrystalBlock.RAID_TIER).ordinal() + 1;
    }

    public static boolean hasLobby(@Nullable BlockEntity crystal) {
        return crystal instanceof RaidCrystalBlockEntity raidCrystal && !LOBBIES.isEmpty() && findLobby(raidCrystal.getUuid()) != null;
    }

    private static @Nullable Lobby findLobby(UUID raidId) {
        return LOBBIES.values().stream().filter(lobby -> lobby.raidId.equals(raidId)).findFirst().orElse(null);
    }

    private static void onAction(ServerPlayer player, LobbyActionPacket request) {
        Lobby lobby = LOBBIES.get(request.lobbyId());
        Member member = lobby == null ? null : lobby.members.get(player.getUUID());
        if (member == null) {
            Packets.send(player, createClosedState(request.lobbyId(), ""));
            return;
        }

        boolean isHost = lobby.hostId.equals(player.getUUID());
        if (request.action() == ACTION_GROUP || request.action() == ACTION_ALONE || request.action() == ACTION_READY) {
            if (replacePickAboveCap(lobby, player, member) && member.pokemonId != null) {
                sendToAll(lobby);
                return;
            }
            if (!ensureCanBattle(lobby, player, member)) {
                if (getBlockingCap(lobby, player, member) > 0) sendTo(lobby, player);
                else sendMessage(player, Component.translatable("cobblemon.challenge.error.insufficient_pokemon.self"));
                return;
            }
        }

        switch (request.action()) {
            case ACTION_GROUP, ACTION_ALONE -> {
                if (!isHost || lobby.phase != PHASE_CHOOSING) return;
                lobby.phase = PHASE_OPEN;
                lobby.isGroup = request.action() == ACTION_GROUP;
                if (lobby.isGroup) {
                    sendToAll(lobby);
                    return;
                }
                if (!lobby.isMegaRaid()) {
                    lobby.helpers = SvRaidHelpers.rollHelpers(lobby.level, lobby.stars, MAX_PLAYERS - 1, lobby.getBossTypes());
                }
                startRaid(lobby);
            }
            case ACTION_CHANGE_POKEMON -> {
                if (!lobby.isRealTime()) openPc(player, lobby, member);
            }
            case ACTION_READY -> {
                if (lobby.phase != PHASE_OPEN || member.isReady) return;
                member.isReady = true;
                sendToAll(lobby);
            }
            case ACTION_START -> {
                if (!isHost || lobby.phase != PHASE_OPEN) return;
                if (lobby.isEveryoneReady()) {
                    // Their pick could have levelled past the cap since they readied up
                    for (Member other : lobby.members.values()) {
                        ServerPlayer otherPlayer = lobby.getPlayer(other.id);
                        if (otherPlayer != null && (replacePickAboveCap(lobby, otherPlayer, other)
                                || !ensureCanBattle(lobby, otherPlayer, other))) {
                            other.isReady = false;
                        }
                    }
                }
                if (lobby.isEveryoneReady()) startRaid(lobby);
                else sendToAll(lobby);
            }
            case ACTION_CANCEL -> {
                leaveLobby(player);
                if (!isHost) Packets.send(player, createClosedState(lobby.id, ""));
            }
        }
    }

    public static void onBattleModeChanged(ServerPlayer player) {
        Lobby lobby = LOBBY_BY_PLAYER.get(player.getUUID());
        if (lobby != null && lobby.isMegaRaid() && lobby.hostId.equals(player.getUUID())) sendToAll(lobby);
    }

    private static void openPc(ServerPlayer player, Lobby lobby, Member member) {
        if (PlayerExtensionsKt.isInBattle(player) || !ServerPlayNetworking.canSend(player, OpenPc.TYPE)) return;
        PCStore pc = PlayerExtensionsKt.pc(player);
        PCLinkManager.INSTANCE.addLink(new LobbyPcLink(pc, player.getUUID()));
        ServerPlayNetworking.send(player, new OpenPc(lobby.id, pc.getUuid(), member.pokemonId, LevelCap.getLevelCap(player)));
    }

    private static void onPick(ServerPlayer player, Pick pick) {
        Lobby lobby = LOBBIES.get(pick.lobbyId());
        Member member = lobby == null ? null : lobby.members.get(player.getUUID());
        if (member == null) return;
        Pokemon pokemon = findPokemon(player, pick.pokemonId());
        if (!canBattle(pokemon)) {
            if (LevelCap.isAboveCap(pokemon)) LevelCap.sendCapMessage(player, pokemon);
            sendTo(lobby, player);
        } else if (!pokemon.getUuid().equals(member.pokemonId)) {
            member.pokemonId = pokemon.getUuid();
            member.isReady = false;
            sendToAll(lobby);
        }
    }

    private static void onInvite(ServerPlayer inviter, Invite invite) {
        Lobby lobby = LOBBIES.get(invite.lobbyId());
        if (lobby == null || !lobby.members.containsKey(inviter.getUUID()) || lobby.phase != PHASE_OPEN || !lobby.isGroup
                || lobby.isFull()) {
            return;
        }
        ServerPlayer invitee = inviter.server.getPlayerList().getPlayerByName(invite.playerName());
        if (invitee == null || invitee == inviter || lobby.members.containsKey(invitee.getUUID())) return;
        lobby.invitedPlayers.add(invitee.getUUID());
        Component joinLink = Component.translatable(TRANSLATION_PREFIX + "invited.here").withStyle(style -> style.withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/crd join " + lobby.id)));
        String messageKey;
        if (lobby.isMegaRaid()) messageKey = "raid_den_plus.mega_raid.lobby.invited";
        else if (lobby.raidType.equals(MaxRaids.STELLAR)) messageKey = "raid_den_plus.max_raid.lobby.invited";
        else messageKey = TRANSLATION_PREFIX + "invited";
        invitee.sendSystemMessage(Component.translatable(messageKey, inviter.getName().getString(), joinLink));
    }

    private static @Nullable String joinInvite(ServerPlayer player, UUID id) {
        Lobby lobby = LOBBIES.get(id);
        if (lobby == null || !lobby.invitedPlayers.contains(player.getUUID())) return "gone";
        if (lobby.members.containsKey(player.getUUID())) {
            sendTo(lobby, player);
            return null;
        }
        if (LOBBY_BY_PLAYER.containsKey(player.getUUID()) || MegaRaids.isInFight(player) || StandardDens.isInStandardDen(player)) {
            return "in_other";
        }
        if (!SvRaidStars.canOpen(player, lobby.stars)) {
            return lobby.stars == 7 ? "seven_off" : "champions";
        }
        if (lobby.isFull()) return "full";
        joinLobby(lobby, player);
        return null;
    }

    private static void joinLobby(Lobby lobby, ServerPlayer player) {
        Member member = new Member(player);
        member.pokemonId = getDefaultPick(lobby, player);
        lobby.members.put(member.id, member);
        LOBBIES.put(lobby.id, lobby);
        LOBBY_BY_PLAYER.put(member.id, lobby);
        sendToAll(lobby);
        Pokemon bestPick = getDefaultPick(lobby, player, SvRaidLobby::isUntethered);
        if (member.pokemonId != null && LevelCap.isAboveCap(bestPick)) LevelCap.sendCapMessage(player, bestPick);
    }

    private static void tick() {
        tick++;
        for (StartingRaid going : List.copyOf(STARTING_RAIDS)) sendOthersIn(going);
        for (Lobby lobby : List.copyOf(LOBBIES.values())) {
            if (lobby.getPlayer(lobby.hostId) == null) {
                closeLobby(lobby, "closed_host");
                continue;
            }
            for (UUID id : List.copyOf(lobby.members.keySet())) {
                if (lobby.getPlayer(id) != null) continue;
                removeMember(lobby, id);
                sendToAll(lobby);
            }
            if (tick % 20 == 0 && !isCrystalValid(lobby)) {
                closeLobby(lobby, "gone");
                continue;
            }
            if (LevelCap.RCT_INSTALLED && tick % 20 == 0 && lobby.members.values().stream()
                    .anyMatch(member -> getBlockingCap(lobby, lobby.getPlayer(member.id), member) != member.blockingCap)) {
                sendToAll(lobby);
            }
            if (lobby.phase == PHASE_CHOOSING && tick >= lobby.endTick) closeLobby(lobby, "");
        }
    }

    private static boolean isCrystalValid(Lobby lobby) {
        return !lobby.crystal.isRemoved() && lobby.level.isLoaded(lobby.pos) && lobby.level.getBlockEntity(lobby.pos) == lobby.crystal
                && !MaxRaids.getPropertyValue(lobby.level.getBlockState(lobby.pos), "is_active").equals("false")
                && !RaidHelper.ACTIVE_RAIDS.containsKey(lobby.raidId);
    }

    static void leaveLobby(ServerPlayer player) {
        Lobby lobby = LOBBY_BY_PLAYER.get(player.getUUID());
        if (lobby == null) return;
        if (lobby.hostId.equals(player.getUUID())) {
            closeLobby(lobby, "closed_host");
        } else {
            removeMember(lobby, player.getUUID());
            sendToAll(lobby);
        }
    }

    private static void removeMember(Lobby lobby, UUID playerId) {
        lobby.members.remove(playerId);
        unlinkPlayer(lobby, playerId);
    }

    private static void unlinkPlayer(Lobby lobby, UUID playerId) {
        LOBBY_BY_PLAYER.remove(playerId, lobby);
        if (!(PCLinkManager.INSTANCE.getLink(playerId) instanceof LobbyPcLink link)) return;
        PCLinkManager.INSTANCE.removeLink(playerId);
        ServerPlayer player = lobby.getPlayer(playerId);
        if (player != null) new ClosePCPacket(link.getPc().getUuid()).sendToPlayer(player);
    }

    private static void closeLobby(Lobby lobby, String reason) {
        if (LOBBIES.remove(lobby.id) == null) return;
        for (UUID playerId : lobby.members.keySet()) {
            unlinkPlayer(lobby, playerId);
            ServerPlayer player = lobby.getPlayer(playerId);
            boolean isOwnDoing = playerId.equals(lobby.hostId) && reason.equals("closed_host");
            if (player != null) {
                Packets.send(player, createClosedState(lobby.id, reason.isEmpty() || isOwnDoing ? "" : TRANSLATION_PREFIX + reason));
            }
        }
    }

    private static State createClosedState(UUID lobbyId, String reason) {
        return new State(lobbyId, PHASE_CLOSED, false, false, "", List.of(), 0, 0, "", List.of(), false, reason, 0);
    }

    private static void startRaid(Lobby lobby) {
        ServerPlayer host = lobby.getPlayer(lobby.hostId);
        if (host == null || !isCrystalValid(lobby)) {
            closeLobby(lobby, host == null ? "closed_host" : "start_failed");
            return;
        }

        List<ServerPlayer> players = new ArrayList<>();
        boolean isRealTime = lobby.isRealTime();
        for (Member member : lobby.members.values()) {
            ServerPlayer player = lobby.getPlayer(member.id);
            if (player == null) continue;
            players.add(player);
            if (isRealTime) continue;
            Pokemon pokemon = findPokemon(player, member.pokemonId);
            if (!canBattle(pokemon)) pokemon = findPokemon(player, getDefaultPick(lobby, player));
            if (pokemon != null && moveToParty(player, pokemon)) SvRaidIntro.setLead(player, pokemon.getUuid());
        }
        closeLobby(lobby, "");
        SvRaidIntro.startHandoff(players, lobby.raidType.equals(MaxRaids.STELLAR), lobby.isMegaRaid(), () -> sendHostIn(lobby, players));
    }

    private static void sendHostIn(Lobby lobby, List<ServerPlayer> players) {
        ServerPlayer host = lobby.getPlayer(lobby.hostId);
        if (lobby.isMegaRaid()) {
            List<ServerPlayer> ablePlayers = new ArrayList<>();
            for (ServerPlayer oldPlayer : players) {
                ServerPlayer player = lobby.getPlayer(oldPlayer.getUUID());
                if (player == null) continue;
                if (MegaRaids.canJoin(player)) ablePlayers.add(player);
                else sendStartFailed(List.of(player), null);
            }
            players = ablePlayers;
            if (!players.contains(host)) {
                host = players.isEmpty() ? null : players.getFirst();
            }
        }

        if (host == null || !isCrystalValid(lobby)) {
            sendStartFailed(players, null);
            return;
        }

        boolean hasStarted = false;
        IS_STARTING.set(true);
        SvRaidReturn.setJoiningDen(lobby.level, lobby.pos);
        SvRaidReturn.rememberHostDen(host, lobby.raidId, lobby.level, lobby.pos);
        try {
            BlockState state = lobby.crystal.getBlockState();
            hasStarted = ((RaidCrystalBlockInvoker) state.getBlock()).raid_den_plus$startOrJoinRaid(host, state, lobby.crystal, null);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start raid {} through Raid Dens", lobby.bossSpecies + " at " + lobby.pos.toShortString(), e);
        } finally {
            IS_STARTING.set(false);
            SvRaidReturn.setJoiningDen(null, null);
        }

        if (!hasStarted) {
            sendStartFailed(players, null);
            return;
        }
        if (!lobby.isMegaRaid()) BattleHeal.onRaidStart(host);
        STARTING_RAIDS.add(new StartingRaid(lobby, players, host.getUUID(), tick + JOIN_TIMEOUT_TICKS));
    }

    private static void sendStartFailed(List<ServerPlayer> players, @Nullable ServerPlayer skipped) {
        SvRaidIntro.endHandoff(players);
        for (ServerPlayer player : players) if (!player.hasDisconnected() && player != skipped) sendNote(player, "start_failed");
    }

    // Everyone else has to wait until the raid is really there
    private static void sendOthersIn(StartingRaid starting) {
        Lobby lobby = starting.lobby();
        List<ServerPlayer> players = starting.players();
        ServerPlayer host = lobby.getPlayer(starting.hostId());
        RaidSession session = RaidHelper.ACTIVE_RAIDS.get(lobby.raidId);
        boolean isRunning = host != null && session != null && !session.isFinished();
        if (isRunning && session.getActive() == null && tick < starting.timeoutTick()) return;
        STARTING_RAIDS.remove(starting);
        if (!isRunning || session.getActive() == null) {
            sendStartFailed(players, host);
            return;
        }
        int playersInside = 1;
        for (ServerPlayer player : players) {
            if (player == host) continue;
            if (joinRaid(lobby, player)) {
                if (!lobby.isMegaRaid()) BattleHeal.onRaidStart(player);
                playersInside++;
            } else if (lobby.isMegaRaid()) SvRaidIntro.endHandoff(List.of(player));
        }

        if (lobby.isMegaRaid()) {
            if (!MegaRaids.isMegaRaid(session)) SvRaidIntro.endStuckHandoffs(players);
            return;
        }
        int freePlaces = Math.max(0, MAX_PLAYERS - playersInside);
        List<SvRaidHelpers.Helper> helpers = new ArrayList<>(lobby.helpers.stream().limit(freePlaces).toList());
        if (helpers.size() < freePlaces) {
            helpers.addAll(SvRaidHelpers.rollHelpers(lobby.level, lobby.stars, freePlaces - helpers.size(), lobby.getBossTypes()));
        }
        SvRaidHelpers.queueHelpers(host, helpers);
        SvRaidIntro.endStuckHandoffs(players);
    }

    private static boolean joinRaid(Lobby lobby, ServerPlayer player) {
        try {
            if (lobby.crystal.isFull()) {
                sendNote(player, "full");
                return false;
            }
            if (!RaidEvents.RAID_JOIN.postWithResult(new RaidJoinEvent(player, false, lobby.crystal.getRaidBoss()))) return false;
            RaidRegion region = RaidRegionHelper.getRegion(lobby.raidId);
            RaidSession session = RaidHelper.ACTIVE_RAIDS.get(lobby.raidId);
            if (region == null || session == null || !RaidJoinHelper.addParticipant(player, lobby.raidId, false, true)) return false;
            session.addPlayer(player);
            SvRaidReturn.setJoiningDen(lobby.level, lobby.pos);
            try {
                RaidUtils.teleportPlayerToRaid(player, player.level().getServer(), region);
            } finally {
                SvRaidReturn.setJoiningDen(null, null);
            }
            lobby.crystal.syncAspects(player);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't add {} to the raid", player.getName().getString(), e);
            return false;
        }
    }

    // Raid Dens only uses the party so a Pokemon from the PC has to swap with the last slot
    private static boolean moveToParty(ServerPlayer player, Pokemon pokemon) {
        PlayerPartyStore party = Cobblemon.INSTANCE.getStorage().getParty(player);
        for (Pokemon partyPokemon : party) if (partyPokemon == pokemon) return true;
        PCStore pc = Cobblemon.INSTANCE.getStorage().getPC(player);
        StoreCoordinates<?> coordinates = pokemon.getStoreCoordinates().get();
        if (coordinates == null || coordinates.getStore() != pc || BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
            return false;
        }
        PCPosition pcPosition = (PCPosition) coordinates.getPosition();
        if (party.getFirstAvailablePosition() != null) {
            if (!pc.remove(pokemon)) return false;
            if (party.add(pokemon)) return true;
            pc.set(pcPosition, pokemon);
            return false;
        }

        int lastSlot = party.size() - 1;
        Pokemon swappedOut = party.get(lastSlot);
        if (swappedOut == null) return false;
        if (swappedOut.getEntity() != null) swappedOut.recall();
        if (!pc.remove(pokemon)) return false;
        party.remove(swappedOut);
        party.set(lastSlot, pokemon);
        pc.set(pcPosition, swappedOut);
        return true;
    }

    private static @Nullable UUID getDefaultPick(Lobby lobby, ServerPlayer player) {
        Pokemon pick = getDefaultPick(lobby, player, SvRaidLobby::canBattle);
        if (pick == null) return null;
        return pick.getUuid();
    }

    private static @Nullable Pokemon getDefaultPick(Lobby lobby, ServerPlayer player, Predicate<Pokemon> canPick) {
        boolean isRealTime = lobby.isRealTime();
        if (!isRealTime) {
            Pokemon starter = findPokemon(player, Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getStarterUUID());
            if (canPick.test(starter)) return starter;
        }
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (canPick.test(pokemon) && (!isRealTime || pokemon.getCurrentHealth() > 0)) return pokemon;
        }
        return null;
    }

    private static int getBlockingCap(Lobby lobby, ServerPlayer player, Member member) {
        if (!lobby.isRealTime() && canBattle(findPokemon(player, member.pokemonId)) || getDefaultPick(lobby, player) != null) return 0;
        if (LevelCap.isAboveCap(getDefaultPick(lobby, player, SvRaidLobby::isUntethered))) {
            return LevelCap.getLevelCap(player);
        }
        return 0;
    }

    private static boolean replacePickAboveCap(Lobby lobby, ServerPlayer player, Member member) {
        Pokemon pick = lobby.isRealTime() ? null : findPokemon(player, member.pokemonId);
        if (!LevelCap.isAboveCap(pick)) return false;
        member.pokemonId = getDefaultPick(lobby, player);
        if (member.pokemonId != null) LevelCap.sendCapMessage(player, pick);
        return true;
    }

    private static @Nullable Pokemon findPokemon(ServerPlayer player, @Nullable UUID id) {
        if (id == null) return null;
        Pokemon inParty = Cobblemon.INSTANCE.getStorage().getParty(player).get(id);
        if (inParty != null) return inParty;
        return Cobblemon.INSTANCE.getStorage().getPC(player).get(id);
    }

    private static boolean canBattle(@Nullable Pokemon pokemon) {
        return isUntethered(pokemon) && !LevelCap.isAboveCap(pokemon);
    }

    private static boolean isUntethered(@Nullable Pokemon pokemon) {
        return pokemon != null && pokemon.getTetheringId() == null;
    }

    private static boolean ensureCanBattle(Lobby lobby, ServerPlayer player, Member member) {
        if (lobby.isRealTime() || !canBattle(findPokemon(player, member.pokemonId))) member.pokemonId = getDefaultPick(lobby, player);
        return member.pokemonId != null;
    }

    private static void sendToAll(Lobby lobby) {
        for (UUID id : lobby.members.keySet()) {
            ServerPlayer player = lobby.getPlayer(id);
            if (player != null) sendTo(lobby, player);
        }
    }

    private static void sendTo(Lobby lobby, ServerPlayer player) {
        if (!ServerPlayNetworking.canSend(player, State.TYPE)) return;

        List<Seat> seats = new ArrayList<>();
        for (Member member : lobby.members.values()) {
            ServerPlayer memberPlayer = lobby.getPlayer(member.id);
            Pokemon pokemon = memberPlayer == null ? null : findPokemon(memberPlayer, member.pokemonId);
            if (memberPlayer != null && (lobby.isRealTime() || replacePickAboveCap(lobby, memberPlayer, member) || !canBattle(pokemon))) {
                member.pokemonId = getDefaultPick(lobby, memberPlayer);
                pokemon = findPokemon(memberPlayer, member.pokemonId);
            }
            boolean isHost = member.id.equals(lobby.hostId);
            seats.add(pokemon == null ? new Seat(member.id, member.name, true, isHost, member.isReady, "", List.of(), "", 0, false)
                    : new Seat(member.id, member.name, true, isHost, member.isReady, pokemon.getSpecies().getResourceIdentifier().toString(),
                    List.copyOf(pokemon.getAspects()), pokemon.getDisplayName(false).getString(), pokemon.getLevel(), pokemon.getShiny()));
        }

        Member ownMember = lobby.members.get(player.getUUID());
        ownMember.blockingCap = getBlockingCap(lobby, player, ownMember);
        ServerPlayNetworking.send(player, new State(lobby.id, lobby.phase, lobby.hostId.equals(player.getUUID()), lobby.isGroup,
                lobby.bossSpecies, lobby.bossAspects, lobby.bossLevel, lobby.stars, lobby.raidType, seats, !lobby.isRealTime(), "",
                ownMember.blockingCap));
    }

    private static void sendNote(ServerPlayer player, String key) {
        sendMessage(player, Component.translatable(TRANSLATION_PREFIX + key));
    }

    static void sendMessage(ServerPlayer player, Component line) {
        if (LOBBY_BY_PLAYER.containsKey(player.getUUID()) && ServerPlayNetworking.canSend(player, NotePacket.TYPE)) {
            ServerPlayNetworking.send(player, new NotePacket(line));
        } else {
            player.displayClientMessage(line, true);
        }
    }
}
