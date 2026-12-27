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
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.raids.helpers.RaidRegionHelper;
import com.necro.raid.dens.common.util.IRaidAccessor;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.LevelCap;
import dev.raiddenplus.compat.StandardDens;
import dev.raiddenplus.compat.SvRaidIntro;
import dev.raiddenplus.compat.SvRaidReturn;
import dev.raiddenplus.compat.SvRaidTiers;
import dev.raiddenplus.compat.SvRaidWin;
import dev.raiddenplus.megaden.MegaDens;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Runs the raids at Mega Raid Dens as Mega fights. */
public final class MegaRaids {
    public static final int MAX_PLAYERS = MegaFight.MAX_PLAYERS;
    private static final double SIDE_STEP = 2.5;
    private static final int SETTLE = 2;

    public record Inside(String arena) implements CustomPacketPayload {
        public static final Type<Inside> TYPE = new Type<>(RaidDenPlus.id("mega_arena"));
        public static final StreamCodec<ByteBuf, Inside> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Inside::arena,
                Inside::new);

        @Override
        public Type<Inside> type() {
            return TYPE;
        }
    }

    private static final class Running {
        final RaidSession session;
        final @Nullable MegaFight.Body body;
        final List<UUID> people = new ArrayList<>();
        int waited;
        @Nullable
        MegaFight fight;
        @Nullable
        MegaWin win;
        boolean won;
        boolean regular;
        double health = 1;
        BossFile file = BossFile.NOTHING;
        boolean broken, closing;

        Running(RaidSession session, @Nullable MegaFight.Body body) {
            this.session = session;
            this.body = body;
        }
    }

    private static final Map<UUID, Running> RUNNING = new LinkedHashMap<>();
    private static final Map<UUID, BlockPos> CENTRES = new ConcurrentHashMap<>();
    private static final Map<UUID, String> TOLD = new HashMap<>();
    private static boolean quiet;

    private MegaRaids() {
    }

    public static void register() {
        Packets.toClient(Inside.TYPE, Inside.CODEC);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> MegaRaids.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            for (Running r : RUNNING.values()) {
                if (r.won) close(r);
            }
            RUNNING.clear();
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            CENTRES.clear();
            TOLD.clear();
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> {
            ServerPlayer player = (ServerPlayer) event.getEntity();
            if (RaidUtils.isRaidDimension(player.server.getLevel(event.getFrom()))
                    && !RaidUtils.isRaidDimension(player.server.getLevel(event.getTo())))
                tell(player, "");
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> TOLD.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer p && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                    && (at(p) || inFight(p) && event.getSource().getEntity() instanceof Player))
                event.setCanceled(true);
        });
    }

    public static boolean is(@Nullable RaidSession session) {
        RaidRegion region = session == null ? null : RaidRegionHelper.getRegion(session.getRaid());
        return region != null && MegaDens.is(session.boss()) && !StandardDens.is(session);
    }

    public static boolean is(@Nullable RaidInstance raid) {
        return raid != null && is(raid.session());
    }

    public static boolean regular(@Nullable RaidInstance raid) {
        Running r = raid == null ? null : RUNNING.get(raid.session().getRaid());
        return r != null && r.regular && r.session == raid.session();
    }

    public static boolean regular(@Nullable Entity boss) {
        for (Running r : RUNNING.values()) {
            if (r.regular && !r.won && r.body != null && r.body.entity() == boss) return true;
        }
        return false;
    }

    public static boolean duelling(ServerPlayer player) {
        MegaFight fight = MegaFights.BY_PLAYER.get(player.getUUID());
        return fight != null && fight.duel != null && !fight.over;
    }

    public static @Nullable RaidInstance duelOf(ServerPlayer player) {
        return duelling(player) ? MegaFights.BY_PLAYER.get(player.getUUID()).duel.raid : null;
    }

    public static boolean revives(@Nullable RaidInstance raid) {
        if (!regular(raid)) return false;
        MegaFight fight = RUNNING.get(raid.session().getRaid()).fight;
        return fight != null && fight.duel != null && !fight.over && !fight.duel.knockouts.ending();
    }

    public static boolean duelFailed(ServerPlayer player) {
        if (!duelling(player)) return false;
        MegaFights.BY_PLAYER.get(player.getUUID()).duel.failed(player);
        return true;
    }

    public static boolean run(ServerPlayer player) {
        if (!duelling(player)) return false;
        MegaFights.BY_PLAYER.get(player.getUUID()).duel.run(player);
        return true;
    }

    public static void moved(MoveInstruction move, PokemonBattle battle, @Nullable BattlePokemon target) {
        for (ServerPlayer p : battle.getPlayers()) {
            if (duelling(p)) {
                BattlePokemon user = move.getUserPokemon();
                if (user != null) {
                    MegaFights.BY_PLAYER.get(p.getUUID()).duel.moved(user.getEntity(), target == null ? null : target.getEntity());
                }
                return;
            }
        }
    }

    public static boolean holdsStop(RaidInstance raid, boolean success) {
        if (quiet || !regular(raid)) return false;
        Running r = RUNNING.get(raid.session().getRaid());
        if (r.won) return false;
        if (success && r.fight != null && r.fight.duel != null) r.fight.duel.won();
        return true;
    }

    public static boolean at(Level level, @Nullable Vec3 pos) {
        if (level.isClientSide()) return MegaArena.in(level);
        if (pos == null || CENTRES.isEmpty() || !RaidUtils.isRaidDimension(level)) return false;
        Vec3 middle = MegaArena.middle(pos.x, pos.z);
        for (Map.Entry<UUID, BlockPos> each : CENTRES.entrySet()) {
            RaidRegion region = RaidRegionHelper.getRegion(each.getKey());
            BlockPos centre = each.getValue();
            if (region == null || !region.centre().equals(centre)) {
                CENTRES.remove(each.getKey());
            } else if (centre.getX() == (int) middle.x && centre.getZ() == (int) middle.z) {
                return true;
            }
        }
        return false;
    }

    public static boolean at(Entity entity) {
        return at(entity.level(), entity.position());
    }

    public static boolean inFight(ServerPlayer player) {
        return MegaFights.BY_PLAYER.containsKey(player.getUUID());
    }

    public static boolean holds(ServerPlayer player) {
        for (Running r : RUNNING.values()) {
            if (r.people.contains(player.getUUID())) return true;
        }
        RaidJoinHelper.Participant in = RaidJoinHelper.getParticipant(player);
        return in != null && is(RaidHelper.ACTIVE_RAIDS.get(in.raid()));
    }

    public static boolean able(ServerPlayer p) {
        return RaidJoinHelper.getParticipant(p) == null && !SvRaidWin.going(p.getUUID()) && fit(p);
    }

    private static boolean fit(ServerPlayer p) {
        if (p.isDeadOrDying() || p.isSpectator() || inFight(p) || BattleRegistry.getBattleByParticipatingPlayer(p) != null) return false;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(p)) {
            if (pokemon != null && pokemon.getCurrentHealth() > 0 && !LevelCap.above(pokemon)) return true;
        }
        return false;
    }

    public static List<Species> megaSpecies() {
        Map<String, Species> out = new LinkedHashMap<>();
        Registry<MegaGimmick> megas = MegaShowdownDatapackRegister.MEGA_REGISTRY;
        if (megas == null) return List.of();
        for (MegaGimmick g : megas) {
            for (String name : g.pokemons()) {
                Species s = PokemonSpecies.getByName(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""));
                if (s != null && s.getImplemented() && MegaFight.megaAspect(s) != null)
                    out.putIfAbsent(s.getResourceIdentifier().getPath(), s);
            }
        }
        return List.copyOf(out.values());
    }

    public static @Nullable ResourceLocation stone(Species species, @Nullable String form) {
        Registry<MegaGimmick> megas = MegaShowdownDatapackRegister.MEGA_REGISTRY;
        String aspect = form != null ? form : MegaFight.megaAspect(species);
        if (megas == null || aspect == null) return null;
        for (MegaGimmick g : megas) {
            if (g.pokemons().contains(species.getName()) && g.aspect_conditions().aspectApply().aspects().contains(aspect))
                return megas.getKey(g);
        }
        return null;
    }

    public static void started(UUID raid, RaidRegion region) {
        if (!is(RaidHelper.ACTIVE_RAIDS.get(raid))) return;
        CENTRES.put(raid, region.centre().immutable());
        RaidDenPlus.LOGGER.debug("A Mega raid starts in {} at {}, {}", region.structure(), region.centre().getX(), region.centre().getZ());
    }

    public static void entering(ServerPlayer player, RaidRegion region) {
        boolean mega = false;
        for (UUID raid : CENTRES.keySet()) {
            mega |= RaidRegionHelper.getRegion(raid) == region;
        }
        tell(player, mega ? MegaArena.in(player.server, region).told() : "");
    }

    private static void tell(ServerPlayer player, String arena) {
        String was = arena.isEmpty() ? TOLD.remove(player.getUUID()) : TOLD.put(player.getUUID(), arena);
        if (arena.equals(was == null ? "" : was)) return;
        if (Packets.canSend(player, Inside.TYPE)) PacketDistributor.sendToPlayer(player, new Inside(arena));
    }

    public static @Nullable PokemonEntity boss(RaidSession session, RaidBoss file, ServerLevel level) {
        if (!is(session)) return null;
        MegaFight.Body body = null;
        try {
            PokemonProperties all = file.getBossProperties().copy();
            PokemonProperties own = file.getBoss();
            all.setAbility(own.getAbility());
            all.setNature(own.getNature());
            all.setEvs(own.getEvs());
            all.setHeldItem(own.getHeldItem());
            all.setMoves(own.getMoves());
            all.setTeraType(own.getTeraType());
            all.setMinPerfectIVs(own.getMinPerfectIVs());
            if (all.getLevel() == null) all.setLevel(Math.max(1, SvRaidTiers.levelOf(file)));
            Pokemon pokemon = all.create();
            pokemon.setHeldItemVisible(false);
            String form = aspect(pokemon);
            String from = form == null ? "" : MegaFight.megaFrom(pokemon.getSpecies(), form);
            if (!from.isEmpty()) PokemonProperties.Companion.parse(from.trim()).apply(pokemon);
            body = MegaFight.body(level, pokemon, aspect(pokemon));
            ((IRaidAccessor) body.entity()).crd_setRaidBoss(file.getId());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't make the Mega raid boss {}", file.getId(), e);
        }
        Running r = new Running(session, body);
        r.regular = body != null && !MegaChoice.za(session.getHost());
        r.health = health(file);
        r.file = BossFile.of(level.getServer(), file, body == null ? List.of() : BossActs.of(body.entity().getPokemon(), true));
        RUNNING.put(session.getRaid(), r);
        return body == null ? null : body.entity();
    }

    private static double health(RaidBoss file) {
        TierConfig stars = CobblemonRaidDens.TIER_CONFIG.get(file.getTier());
        Integer own = file.getHealthMulti();
        return own == null || stars == null || stars.healthMultiplier() <= 0 ? 1 : Math.max(0.1, own / (double) stars.healthMultiplier());
    }

    private static @Nullable String aspect(Pokemon pokemon) {
        StringSpeciesFeature form = pokemon.getFeature("mega_evolution");
        return form == null || form.getValue().isEmpty() || form.getValue().equals("none") ? null : "mega_evolution=" + form.getValue();
    }

    private static void begin(Running r) {
        RaidInstance raid = r.session.getActive();
        PokemonEntity boss = raid.getBossEntity();
        List<ServerPlayer> all = new ArrayList<>();
        List<ServerPlayer> going = new ArrayList<>();
        for (ServerPlayer p : r.session.activePlayers()) {
            if (!p.hasDisconnected() && !p.isRemoved() && p.level() == boss.level()) all.add(p);
        }
        for (ServerPlayer p : all) {
            r.people.add(p.getUUID());
            if (!fit(p) || going.size() >= MAX_PLAYERS) continue;
            if (p.getUUID().equals(r.session.getHost())) {
                going.addFirst(p);
            } else {
                going.add(p);
            }
        }
        IRaidAccessor marks = (IRaidAccessor) boss;
        if (!r.regular) {
            marks.crd_setRaidId(null);
            marks.crd_setRaidBoss(null);
        }
        List<String> said = new ArrayList<>();
        if (r.body != null && r.body.entity() == boss && !going.isEmpty()) {
            try {
                MegaArena arena = MegaArena.in(boss.level().getServer(), RaidRegionHelper.getRegion(r.session.getRaid()));
                Vec3 middle = arena.middleBy(boss.getX(), boss.getZ());
                for (int i = 0; i < going.size(); i++) {
                    Vec3 at = MegaArena.spot(middle, -MegaArena.TRAINER, (i % 2 == 0 ? -i / 2 : i / 2 + 1) * SIDE_STEP);
                    going.get(i).teleportTo((ServerLevel) boss.level(), at.x, at.y, at.z, MegaArena.YAW, 0f);
                }
                r.fight = MegaFight.raid(r.body, going, said, middle, r.regular ? raid : null, r.health, arena.radius);
                r.fight.fightsBy(r.file);
                MegaFights.FIGHTS.add(r.fight);
                r.win = new MegaWin(r.fight);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't start a Mega raid's fight", e);
            }
        }
        RaidDenPlus.LOGGER.debug("Mega raid {}: {}", r.session.boss().getId(), r.fight == null ? "no fight" : String.join("; ", said));
        SvRaidIntro.handoffOff(all);
        if (r.fight == null) {
            for (ServerPlayer p : all) {
                p.displayClientMessage(Component.translatable("raid_den_plus.raid_lobby.start_failed"), true);
            }
            boss.discard();
            lost(r);
        }
    }

    static boolean won(MegaFight fight) {
        for (Running r : RUNNING.values()) {
            if (r.fight != fight || r.won || !active(r)) continue;
            r.won = true;
            ((IRaidAccessor) fight.boss.entity).crd_setRaidId(null);
            ((IRaidAccessor) fight.boss.entity).crd_setRaidBoss(null);
            try {
                RaidInstance raid = r.session.getActive();
                r.session.activePlayers().removeIf(p -> p.hasDisconnected() || !r.people.contains(p.getUUID()));
                for (ServerPlayer p : r.session.activePlayers()) {
                    r.session.getDamageRecord(p).addDamage(1e9f);
                }
                raid.stopInstance(true);
                release(r);
                return r.win.won();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't end a Mega raid as won", e);
            }
        }
        return false;
    }

    private static void release(Running r) {
        for (ServerPlayer p : r.session.activePlayers()) {
            RaidJoinHelper.removeParticipant(p);
            RaidStoreFactory.removePlayerParty(p);
        }
        if (r.session.getHost() != null) RaidHelper.removeRequests(r.session.getHost());
    }

    public static boolean holds(RaidSession session) {
        for (Running r : RUNNING.values()) {
            if (r.won && r.session == session) return true;
        }
        return false;
    }

    public static boolean keeps(UUID raid) {
        Running r = RUNNING.get(raid);
        return r != null && r.won && !r.closing;
    }

    public static void broken(UUID raid) {
        Running r = RUNNING.get(raid);
        if (r != null) r.broken = true;
    }

    private static void close(Running r) {
        r.closing = true;
        try {
            r.win.over();
            RaidSession session = r.session;
            RaidSession now = RaidHelper.ACTIVE_RAIDS.get(session.getRaid());
            if (now != null && now != session) return;
            if (now != null) {
                RaidInstance raid = session.getActive();
                if (raid != null) raid.closeInstance();
                stop(session, true, r.fight.level.getServer());
            }
            if (!r.broken && now != null) return;
            RaidHelper.getRaidState(session.getRaid());
            RaidRegionHelper.clearRegion(session.getRaid(), r.fight.level);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't close a won Mega raid", e);
        }
    }

    private static void stop(RaidSession session, boolean won, MinecraftServer server) {
        List<ServerPlayer> elsewhere = new ArrayList<>(session.activePlayers());
        elsewhere.removeIf(p -> {
            RaidJoinHelper.Participant in = RaidJoinHelper.getParticipant(p);
            return in == null || in.raid().equals(session.getRaid());
        });
        session.activePlayers().removeAll(elsewhere);
        UUID host = session.getHost();
        var requests = elsewhere.stream().anyMatch(p -> p.getUUID().equals(host)) ? RaidHelper.REQUEST_QUEUE.get(host) : null;
        session.stopRaid(won);
        if (session.activePlayers().isEmpty()) session.closeRaid(server);
        if (session.shouldClearRaid()) RaidHelper.clearRaid(session.getRaid(), elsewhere);
        if (requests != null) RaidHelper.REQUEST_QUEUE.put(host, requests);
    }

    public static @Nullable SvRaidWin.Outside staging(RaidInstance raid) {
        for (Running r : RUNNING.values()) {
            if (r.won && r.session == raid.session()) return r.win;
        }
        return null;
    }

    static boolean beaten(MegaFight fight) {
        for (Running r : RUNNING.values()) {
            if (r.fight == fight && r.won) return true;
        }
        return false;
    }

    static boolean takes(MegaFight fight) {
        try {
            for (Running r : RUNNING.values()) {
                if (r.fight == fight && r.won) return r.win.takes();
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't go on to the catch after a Mega fight", e);
        }
        return false;
    }

    static void left(ServerPlayer p) {
        if (at(p) && !p.isDeadOrDying()) return;
        for (Running r : RUNNING.values()) {
            if (r.fight != null && r.people.remove(p.getUUID())) {
                RaidJoinHelper.removeParticipant(p);
                RaidDenNetworkMessages.JOIN_RAID.accept(p, false);
            }
        }
    }

    private static boolean active(Running r) {
        return RaidHelper.ACTIVE_RAIDS.get(r.session.getRaid()) == r.session && !r.session.isFinished() && r.session.getActive() != null;
    }

    private static void lost(Running r) {
        if (active(r)) {
            RaidInstance raid = r.session.getActive();
            quiet = true;
            try {
                if (!raid.isFinished()) raid.stopInstance(false);
                raid.closeInstance();
                stop(r.session, false, raid.getBossEntity().getServer());
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't end a Mega raid as lost", e);
            } finally {
                quiet = false;
            }
        }
        for (ServerPlayer p : r.session.activePlayers()) {
            if (r.people.contains(p.getUUID()) && !p.hasDisconnected()) home(p, "the Mega raid is over");
        }
        r.people.clear();
    }

    public static boolean quiet() {
        return quiet;
    }

    private static void home(ServerPlayer p, String why) {
        if (p.isRemoved() || p.isDeadOrDying() || RaidJoinHelper.getParticipant(p) != null) return;
        if (at(p)) SvRaidReturn.home(p, why);
        RaidDenNetworkMessages.JOIN_RAID.accept(p, false);
    }

    private static void tick(MinecraftServer server) {
        if (RUNNING.isEmpty()) return;
        for (Map.Entry<UUID, Running> each : List.copyOf(RUNNING.entrySet())) {
            Running r = each.getValue();
            try {
                if (over(server, r)) RUNNING.remove(each.getKey(), r);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("A Mega raid failed, ending it", e);
                RUNNING.remove(each.getKey(), r);
                if (r.won) {
                    close(r);
                } else {
                    lost(r);
                }
            }
        }
    }

    private static boolean over(MinecraftServer server, Running r) {
        if (r.fight == null) {
            if (!active(r)) return true;
            if (++r.waited < SETTLE) return false;
            begin(r);
            return r.fight == null;
        }
        if (r.won) r.win.tick();
        if (!r.won && !r.fight.over && !active(r)) {
            r.fight.end(Component.translatable("raid_den_plus.megafight.stopped"), false);
        }
        if (!r.fight.done) return false;
        if (!r.won) {
            lost(r);
            return true;
        }
        r.people.removeIf(id -> {
            if (r.win.waiting(id)) return false;
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && !inFight(p)) home(p, "the Mega raid is over");
            return true;
        });
        if (!r.people.isEmpty()) return false;
        close(r);
        return true;
    }
}
