package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.pokemon.feature.StringSpeciesFeature;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.github.yajatkaul.mega_showdown.datapack.MegaShowdownDatapackRegister;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.config.TierConfig;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.network.RaidDenNetworkMessages;
import com.necro.raid.dens.common.party.RaidStoreFactory;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.*;
import com.necro.raid.dens.common.util.IRaidAccessor;
import com.necro.raid.dens.common.util.IShinyRate;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.megaden.UnsetMegas;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class MegaRaids {
    public static final int MAX_PLAYERS = MegaFight.MAX_PLAYERS;
    private static final double PLAYER_SPACING = 2.5;
    private static final int SETTLE_TICKS = 2;

    public record Inside(String arena) implements CustomPacketPayload {
        public static final Type<Inside> TYPE = new Type<>(RaidDenPlus.id("mega_arena"));
        public static final StreamCodec<ByteBuf, Inside> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Inside::arena,
                Inside::new);

        @Override public Type<Inside> type() { return TYPE; }
    }

    private static final class Running {
        final RaidSession session;
        final @Nullable BossMaker.Body body;
        final List<UUID> playerIds = new ArrayList<>();
        int waitedTicks;
        @Nullable
        MegaFight fight;
        @Nullable
        MegaWin win;
        boolean isWon;
        boolean hasNormalBattles;
        double healthMultiplier = 1;
        BossFile bossFile = BossFile.NOTHING;
        boolean isCancelled;
        boolean isClosing;

        Running(RaidSession session, @Nullable BossMaker.Body body) {
            this.session = session;
            this.body = body;
        }
    }

    private static final Map<UUID, Running> RUNNING = new LinkedHashMap<>();
    private static final Map<UUID, BlockPos> CENTRES = new ConcurrentHashMap<>();
    private static final Map<UUID, String> SENT_ARENAS = new HashMap<>();
    private static boolean isEndingRaid;

    private MegaRaids() {}

    public static void register() {
        Packets.registerToClient(Inside.TYPE, Inside.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (Running running : RUNNING.values()) if (running.isWon) closeWonRaid(running);
            RUNNING.clear();
        });

        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            CENTRES.clear();
            SENT_ARENAS.clear();
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            if (RaidUtils.isRaidDimension(player.server.getLevel(event.getFrom()))
                    && !RaidUtils.isRaidDimension(player.server.getLevel(event.getTo()))) sendArena(player, "");
        });

        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> SENT_ARENAS.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                    && (isInArena(player) || isInFight(player) && event.getSource().getEntity() instanceof Player)) event.setCanceled(true);
        });
    }

    public static boolean isMegaRaid(@Nullable RaidSession session) {
        RaidRegion region = session == null ? null : RaidRegionHelper.getRegion(session.getRaid());
        return region != null && MegaDens.isMega(session.boss()) && !StandardDens.isStandard(session);
    }

    public static boolean isMegaRaid(@Nullable RaidInstance raid) {
        return raid != null && isMegaRaid(raid.session());
    }

    public static boolean hasNormalBattles(@Nullable RaidInstance raid) {
        Running running = raid == null ? null : RUNNING.get(raid.session().getRaid());
        return running != null && running.hasNormalBattles && running.session == raid.session();
    }

    public static boolean hasNormalBattles(@Nullable Entity boss) {
        return RUNNING.values().stream().anyMatch(running -> running.hasNormalBattles && !running.isWon && running.body != null
                && running.body.entity() == boss);
    }

    public static boolean isInDuel(ServerPlayer player) {
        MegaFight fight = MegaFights.BY_PLAYER.get(player.getUUID());
        return fight != null && fight.duel != null && !fight.isOver;
    }

    public static @Nullable RaidInstance getDuelRaid(ServerPlayer player) {
        if (isInDuel(player)) return MegaFights.BY_PLAYER.get(player.getUUID()).duel.raid;
        return null;
    }

    public static boolean canRevive(@Nullable RaidInstance raid) {
        if (!hasNormalBattles(raid)) return false;
        MegaFight fight = RUNNING.get(raid.session().getRaid()).fight;
        return fight != null && fight.duel != null && !fight.isOver && !fight.duel.knockouts.isEnding();
    }

    public static boolean failDuel(ServerPlayer player) {
        if (!isInDuel(player)) return false;
        MegaFights.BY_PLAYER.get(player.getUUID()).duel.onStartFailed(player);
        return true;
    }

    public static boolean runFromDuel(ServerPlayer player) {
        if (!isInDuel(player)) return false;
        MegaFights.BY_PLAYER.get(player.getUUID()).duel.runAway(player);
        return true;
    }

    public static void onMoveUsed(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target) {
        for (ServerPlayer player : battle.getPlayers()) {
            if (isInDuel(player)) {
                BattlePokemon user = move.getUserPokemon();
                if (user != null) {
                    MegaFights.BY_PLAYER.get(player.getUUID())
                            .duel.onMoveUsed(user.getEntity(), target == null ? null : target.getEntity());
                }
                return;
            }
        }
    }

    public static boolean shouldHoldStop(RaidInstance raid, boolean success) {
        if (isEndingRaid || !hasNormalBattles(raid)) return false;
        Running running = RUNNING.get(raid.session().getRaid());
        if (running.isWon) return false;
        if (success && running.fight != null && running.fight.duel != null) running.fight.duel.onBossBeaten();
        return true;
    }

    public static boolean isInArena(Level level, @Nullable Vec3 pos) {
        if (level.isClientSide()) return MegaArena.isInArena(level);
        if (pos == null || CENTRES.isEmpty() || !RaidUtils.isRaidDimension(level)) return false;
        Vec3 arenaCentre = MegaArena.getPlotCentre(pos.x, pos.z);
        for (Map.Entry<UUID, BlockPos> entry : CENTRES.entrySet()) {
            RaidRegion region = RaidRegionHelper.getRegion(entry.getKey());
            BlockPos centre = entry.getValue();
            if (region == null || !region.centre().equals(centre)) CENTRES.remove(entry.getKey());
            else if (centre.getX() == (int) arenaCentre.x && centre.getZ() == (int) arenaCentre.z) return true;
        }
        return false;
    }

    public static boolean isInArena(Entity entity) { return isInArena(entity.level(), entity.position()); }

    public static boolean isInFight(ServerPlayer player) {
        return MegaFights.BY_PLAYER.containsKey(player.getUUID());
    }

    public static boolean isHeld(ServerPlayer player) {
        if (RUNNING.values().stream().anyMatch(running -> running.playerIds.contains(player.getUUID()))) return true;
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
        return participant != null && isMegaRaid(RaidHelper.ACTIVE_RAIDS.get(participant.raid()));
    }

    public static boolean canJoin(ServerPlayer player) {
        return RaidJoinHelper.getParticipant(player) == null && !SvRaidWin.hasWin(player.getUUID()) && canFight(player);
    }

    private static boolean canFight(ServerPlayer player) {
        if (player.isDeadOrDying() || player.isSpectator() || isInFight(player)
                || BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
            return false;
        }
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null && pokemon.getCurrentHealth() > 0 && !LevelCap.isAboveCap(pokemon)) return true;
        }
        return false;
    }

    public static List<Species> getMegaSpecies() {
        Map<String, Species> speciesByPath = new LinkedHashMap<>();
        Registry<MegaGimmick> megas = MegaShowdownDatapackRegister.MEGA_REGISTRY;
        if (megas == null) return List.of();
        for (MegaGimmick mega : megas) {
            for (String name : mega.pokemons()) {
                Species species = PokemonSpecies.getByName(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""));
                if (species != null && species.getImplemented() && BossMaker.getMegaAspect(species) != null) {
                    speciesByPath.putIfAbsent(species.getResourceIdentifier().getPath(), species);
                }
            }
        }
        return List.copyOf(speciesByPath.values());
    }

    public static @Nullable ResourceLocation findMegaStone(Species species, @Nullable String form) {
        Registry<MegaGimmick> megas = MegaShowdownDatapackRegister.MEGA_REGISTRY;
        String aspect = form == null ? BossMaker.getMegaAspect(species) : form;
        if (megas == null || aspect == null) return null;
        for (MegaGimmick mega : megas) {
            if (mega.pokemons().contains(species.getName()) && mega.aspect_conditions().aspectApply().aspects().contains(aspect)) {
                return megas.getKey(mega);
            }
        }
        return null;
    }

    public static void onRaidStarted(UUID raid, RaidRegion region) {
        if (!isMegaRaid(RaidHelper.ACTIVE_RAIDS.get(raid))) return;
        CENTRES.put(raid, region.centre().immutable());
    }

    public static void onPlayerEntering(ServerPlayer player, RaidRegion region) {
        boolean isMegaRaid = false;
        for (UUID raid : CENTRES.keySet()) isMegaRaid |= RaidRegionHelper.getRegion(raid) == region;
        sendArena(player, isMegaRaid ? MegaArena.getForRegion(player.server, region).serialize() : "");
    }

    private static void sendArena(ServerPlayer player, String arena) {
        String lastArena;
        if (arena.isEmpty()) lastArena = SENT_ARENAS.remove(player.getUUID());
        else lastArena = SENT_ARENAS.put(player.getUUID(), arena);
        if (arena.equals(lastArena == null ? "" : lastArena)) return;
        if (Packets.canSend(player, Inside.TYPE)) PacketDistributor.sendToPlayer(player, new Inside(arena));
    }

    public static @Nullable PokemonEntity createBoss(RaidSession session, RaidBoss raidBoss, ServerLevel level) {
        if (!isMegaRaid(session)) return null;

        BossMaker.Body body = null;
        try {
            PokemonProperties properties = raidBoss.getBossProperties().copy();
            PokemonProperties bossProperties = raidBoss.getBoss();
            properties.setAbility(bossProperties.getAbility());
            properties.setNature(bossProperties.getNature());
            properties.setEvs(bossProperties.getEvs());
            properties.setHeldItem(bossProperties.getHeldItem());
            properties.setMoves(bossProperties.getMoves());
            properties.setTeraType(bossProperties.getTeraType());
            properties.setMinPerfectIVs(bossProperties.getMinPerfectIVs());
            if (properties.getLevel() == null) properties.setLevel(Math.max(1, SvRaidTiers.getBossLevel(raidBoss)));
            // The boss is never shiny if rewards aren't synced, each player's catch gets its own roll instead
            if (properties.getShiny() == null && !CobblemonRaidDens.CONFIG.sync_rewards) properties.setShiny(false);
            Pokemon pokemon = new Pokemon();
            properties.apply(pokemon);
            pokemon.initialize();
            ((IShinyRate) pokemon).crd_setRaidShinyRate(raidBoss.getShinyRate());
            properties.roll(pokemon);
            pokemon.setHeldItemVisible(false);
            String form = getMegaAspect(pokemon);
            boolean isUnsetMega = UnsetMegas.markBaseForm(pokemon, raidBoss.getId());
            String baseFormProperties;
            if (isUnsetMega || form == null) baseFormProperties = "";
            else baseFormProperties = BossMaker.getBaseForm(pokemon.getSpecies(), form);
            if (!baseFormProperties.isEmpty()) PokemonProperties.Companion.parse(baseFormProperties.trim()).apply(pokemon);
            body = BossMaker.createBody(level, pokemon, getMegaAspect(pokemon));
            ((IRaidAccessor) body.entity()).crd_setRaidBoss(raidBoss.getId());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't make the Mega raid boss {}", raidBoss.getId(), e);
        }

        Running running = new Running(session, body);
        running.hasNormalBattles = body != null && !MegaChoice.isRealTime(session.getHost());
        running.healthMultiplier = getHealthMultiplier(raidBoss);
        running.bossFile = BossFile.load(level.getServer(), raidBoss,
                body == null ? List.of() : BossActs.getActs(body.entity().getPokemon(), true));
        RUNNING.put(session.getRaid(), running);
        if (body == null) return null;
        return body.entity();
    }

    private static double getHealthMultiplier(RaidBoss raidBoss) {
        TierConfig tier = CobblemonRaidDens.TIER_CONFIG.get(raidBoss.getTier());
        Integer bossMultiplier = raidBoss.getHealthMulti();
        if (bossMultiplier == null || tier == null || tier.healthMultiplier() <= 0) return 1;
        return Math.max(0.1, bossMultiplier / (double) tier.healthMultiplier());
    }

    private static @Nullable String getMegaAspect(Pokemon pokemon) {
        StringSpeciesFeature form = pokemon.getFeature("mega_evolution");
        if (form == null || form.getValue().isEmpty() || form.getValue().equals("none")) return null;
        return "mega_evolution=" + form.getValue();
    }

    private static void startFight(Running running) {
        RaidInstance raid = running.session.getActive();
        PokemonEntity boss = raid.getBossEntity();
        List<ServerPlayer> present = new ArrayList<>();
        List<ServerPlayer> fighters = new ArrayList<>();
        for (ServerPlayer player : running.session.activePlayers()) {
            if (!player.hasDisconnected() && !player.isRemoved() && player.level() == boss.level()) present.add(player);
        }
        for (ServerPlayer player : present) {
            running.playerIds.add(player.getUUID());
            if (!canFight(player) || fighters.size() >= MAX_PLAYERS) continue;
            if (player.getUUID().equals(running.session.getHost())) fighters.addFirst(player);
            else fighters.add(player);
        }

        IRaidAccessor raidAccessor = (IRaidAccessor) boss;
        if (!running.hasNormalBattles) {
            // Raid Dens would handle the boss as one of its own if it still had these
            raidAccessor.crd_setRaidId(null);
            raidAccessor.crd_setRaidBoss(null);
        }
        List<String> messages = new ArrayList<>();
        if (running.body != null && running.body.entity() == boss && !fighters.isEmpty()) {
            try {
                MegaArena arena = MegaArena.getForRegion(boss.level().getServer(), RaidRegionHelper.getRegion(running.session.getRaid()));
                Vec3 arenaCentre = arena.getCentre(boss.getX(), boss.getZ());
                for (int i = 0; i < fighters.size(); i++) {
                    Vec3 pos = MegaArena.getSpot(arenaCentre, -MegaArena.TRAINER_DISTANCE,
                            (i % 2 == 0 ? -i / 2 : i / 2 + 1) * PLAYER_SPACING);
                    fighters.get(i).teleportTo((ServerLevel) boss.level(), pos.x, pos.y, pos.z, MegaArena.YAW, 0f);
                }
                running.fight = MegaFight.startRaid(running.body, fighters, messages, arenaCentre, running.hasNormalBattles ? raid : null,
                        running.healthMultiplier, arena.radius);
                running.fight.setBossFile(running.bossFile);
                MegaFights.FIGHTS.add(running.fight);
                running.win = new MegaWin(running.fight);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't start a Mega raid's fight", e);
            }
        }

        SvRaidIntro.endHandoff(present);
        if (running.fight == null) {
            for (ServerPlayer player : present) {
                player.displayClientMessage(Component.translatable("raid_den_plus.raid_lobby.start_failed"), true);
            }
            boss.discard();
            loseRaid(running);
        }
    }

    static boolean winRaid(MegaFight fight) {
        for (Running running : RUNNING.values()) {
            if (running.fight != fight || running.isWon || !isActive(running)) continue;
            running.isWon = true;
            ((IRaidAccessor) fight.boss.entity).crd_setRaidId(null);
            ((IRaidAccessor) fight.boss.entity).crd_setRaidBoss(null);
            try {
                RaidInstance raid = running.session.getActive();
                running.session.activePlayers().removeIf(player -> player.hasDisconnected()
                        || !running.playerIds.contains(player.getUUID()));
                // Raid Dens goes off damage for the rewards but it doesn't see any of the damage in our fights. Give everyone the same amount
                for (ServerPlayer player : running.session.activePlayers()) running.session.getDamageRecord(player).addDamage(1e9f);
                raid.stopInstance(true);
                releasePlayers(running);
                return running.win.startScene();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't end a Mega raid as won", e);
            }
        }
        return false;
    }

    private static void releasePlayers(Running running) {
        for (ServerPlayer player : running.session.activePlayers()) {
            RaidJoinHelper.removeParticipant(player);
            RaidStoreFactory.removePlayerParty(player);
        }
        if (running.session.getHost() != null) RaidHelper.removeRequests(running.session.getHost());
    }

    public static boolean isHeld(RaidSession session) {
        return RUNNING.values().stream().anyMatch(running -> running.isWon && running.session == session);
    }

    // Raid Dens clears the den as soon as the raid's over but we still need it for the catch and the rewards
    public static boolean shouldKeepRegion(UUID raid) {
        Running running = RUNNING.get(raid);
        return running != null && running.isWon && !running.isClosing;
    }

    public static void onRaidCancelled(UUID raid) {
        Running running = RUNNING.get(raid);
        if (running != null) running.isCancelled = true;
    }

    private static void closeWonRaid(Running running) {
        running.isClosing = true;
        try {
            running.win.removeBoss();
            RaidSession session = running.session;
            RaidSession activeSession = RaidHelper.ACTIVE_RAIDS.get(session.getRaid());
            if (activeSession != null && activeSession != session) return;
            if (activeSession != null) {
                RaidInstance raid = session.getActive();
                if (raid != null) raid.closeInstance();
                stopRaid(session, true, running.fight.level.getServer());
            }
            if (!running.isCancelled && activeSession != null) return;
            RaidHelper.getRaidState(session.getRaid());
            RaidRegionHelper.clearRegion(session.getRaid(), running.fight.level);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't close a won Mega raid", e);
        }
    }

    private static void stopRaid(RaidSession session, boolean isWon, MinecraftServer server) {
        // Leave out anyone who's already in another raid or stopping this one would kick them out of it
        List<ServerPlayer> elsewhere = new ArrayList<>(session.activePlayers());
        elsewhere.removeIf(player -> {
            RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
            return participant == null || participant.raid().equals(session.getRaid());
        });
        session.activePlayers().removeAll(elsewhere);
        UUID host = session.getHost();
        var requests = elsewhere.stream().anyMatch(player -> player.getUUID().equals(host)) ? RaidHelper.REQUEST_QUEUE.get(host) : null;
        session.stopRaid(isWon);
        if (session.activePlayers().isEmpty()) session.closeRaid(server);
        if (session.shouldClearRaid()) RaidHelper.clearRaid(session.getRaid(), elsewhere);
        // stopRaid clears the host's join requests but those are for the new raid now
        if (requests != null) RaidHelper.REQUEST_QUEUE.put(host, requests);
    }

    public static @Nullable SvRaidWin.CustomWinScene getWinScene(RaidInstance raid) {
        for (Running running : RUNNING.values()) {
            if (running.isWon && running.session == raid.session()) return running.win;
        }
        return null;
    }

    static boolean isBeaten(MegaFight fight) {
        return RUNNING.values().stream().anyMatch(running -> running.fight == fight && running.isWon);
    }

    static boolean startCatching(MegaFight fight) {
        try {
            for (Running running : RUNNING.values()) {
                if (running.fight == fight && running.isWon) return running.win.startCatching();
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't go on to the catch after a Mega fight", e);
        }
        return false;
    }

    static void onPlayerLeft(ServerPlayer player) {
        if (isInArena(player) && !player.isDeadOrDying()) return;
        for (Running running : RUNNING.values()) {
            if (running.fight != null && running.playerIds.remove(player.getUUID())) {
                RaidJoinHelper.removeParticipant(player);
                RaidDenNetworkMessages.JOIN_RAID.accept(player, false);
            }
        }
    }

    private static boolean isActive(Running running) {
        return RaidHelper.ACTIVE_RAIDS.get(running.session.getRaid()) == running.session && !running.session.isFinished()
                && running.session.getActive() != null;
    }

    private static void loseRaid(Running running) {
        if (isActive(running)) {
            RaidInstance raid = running.session.getActive();
            isEndingRaid = true;
            try {
                if (!raid.isFinished()) raid.stopInstance(false);
                raid.closeInstance();
                stopRaid(running.session, false, raid.getBossEntity().getServer());
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't end a Mega raid as lost", e);
            } finally {
                isEndingRaid = false;
            }
        }

        for (ServerPlayer player : running.session.activePlayers()) {
            if (running.playerIds.contains(player.getUUID()) && !player.hasDisconnected()) sendHome(player, "the Mega raid is over");
        }
        running.playerIds.clear();
    }

    public static boolean isQuiet() { return isEndingRaid; }

    private static void sendHome(ServerPlayer player, String reason) {
        if (player.isRemoved() || player.isDeadOrDying() || RaidJoinHelper.getParticipant(player) != null) return;
        if (isInArena(player)) SvRaidReturn.sendHome(player, reason);
        RaidDenNetworkMessages.JOIN_RAID.accept(player, false);
    }

    private static void tick(MinecraftServer server) {
        if (RUNNING.isEmpty()) return;
        for (Map.Entry<UUID, Running> entry : List.copyOf(RUNNING.entrySet())) {
            Running running = entry.getValue();
            try {
                if (tickRaid(server, running)) RUNNING.remove(entry.getKey(), running);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("A Mega raid failed, ending it", e);
                RUNNING.remove(entry.getKey(), running);
                if (running.isWon) closeWonRaid(running);
                else loseRaid(running);
            }
        }
    }

    private static boolean tickRaid(MinecraftServer server, Running running) {
        if (running.fight == null) {
            if (!isActive(running)) return true;
            if (++running.waitedTicks < SETTLE_TICKS) return false;
            startFight(running);
            return running.fight == null;
        }

        if (running.isWon) running.win.tick();
        if (!running.isWon && !running.fight.isOver && !isActive(running)) {
            running.fight.end(Component.translatable("raid_den_plus.megafight.stopped"), false);
        }
        if (!running.fight.isCleanedUp) return false;
        if (!running.isWon) {
            loseRaid(running);
            return true;
        }
        running.playerIds.removeIf(id -> {
            if (running.win.isWaiting(id)) return false;
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && !isInFight(player)) sendHome(player, "the Mega raid is over");
            return true;
        });

        if (!running.playerIds.isEmpty()) return false;
        closeWonRaid(running);
        return true;
    }
}
