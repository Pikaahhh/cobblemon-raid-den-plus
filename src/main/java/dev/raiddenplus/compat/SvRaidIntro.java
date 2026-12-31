package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.properties.AspectPropertyType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.necro.raid.dens.common.events.RaidBattleStartEvent;
import com.necro.raid.dens.common.events.RaidEvents;
import com.necro.raid.dens.common.network.packets.RaidChallengePacket;
import com.necro.raid.dens.common.raids.*;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.util.IRaidAccessor;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.DynamaxBehind;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.megafight.MegaRaids;
import kotlin.Unit;
import net.minecraft.commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.ref.WeakReference;
import java.util.*;

public final class SvRaidIntro {
    // The intro runs at 60 frames a second
    private static final float BOSS_CRY_SECONDS = 302 / 60f;
    private static final float TEAM_CRY_SECONDS = 761 / 60f;
    private static final float RAID_LOOK_SECONDS = 341 / 60f;
    private static final float LOAD_TIMEOUT_SECONDS = 24f;
    private static final float INTRO_TIMEOUT_SECONDS = 11f;

    static final int MAX_OPENING_FRAMES = 531;
    static final int MAX_ROAR_FRAME = 359;
    static final int LINE_SHOT_FRAME = 402;
    static final float MAX_EXTRA_SECONDS = (MAX_OPENING_FRAMES - LINE_SHOT_FRAME) / 60f;

    private static final int HANDOFF_TICKS = 20;
    private static final int MOVE_TIMEOUT_TICKS = 80;
    private static final int REJOIN_TICKS = 40;

    private static final int TICKS_UNTIL_STANDING = 40;
    private static final int TICKS_LEFT_AFTER_MOVE = 104;
    private static final int BOSS_TIMEOUT_TICKS = 200;

    private static final double SV_LINE_DISTANCE = 12.0;
    private static final double FAR_LINE_DISTANCE = 20;
    private static final double NEAR_LINE_DISTANCE = 14;

    private static final double[][] SV_TRAINER_OFFSETS = {{0.3, 12.0}, {-0.9, 12.1}, {1.5, 11.94}, {-2.1, 11.9}};
    static final double ARC_RADIUS = 8.57;
    static final double[] ARC_DEGREES = {12, -12, 38, -38};
    static final int OUTER_RIGHT_ORDER = 2;

    private static final double WIDE_RIGHT_DEGREES = 75;
    private static final double POKEMON_GAP = 1.0;
    private static final double MAX_ARC_DEGREES = 75;
    private static final double DEFAULT_HALF_WIDTH = 0.6;
    private static final double TRAINER_DISTANCE_BEHIND = 5.5;
    private static final double TRAINER_SIDE_OFFSET = 0.3;
    private static final double MIN_DISTANCE_BEHIND = 1.5;
    private static final double BOSS_CLEARANCE = 1.0;

    private static final Map<Long, double[]> HALF_WIDTHS = new HashMap<>();
    private static final Set<Long> WIDE_RIGHT_DENS = new HashSet<>();

    public static final int INTRO_BEGAN = 0;
    public static final int START_BATTLE = 1;

    public static final int SHOW_RAID_LOOK = 2;
    public static final int SHOW_LINE = 3;
    public static final int SHOW_POKEMON = 4;

    private static final List<TimedStep> BEATS = List.of(new TimedStep("handoff", 0, 170), new TimedStep("eye", 0, 160),
            new TimedStep("reveal", 140, 345), new TimedStep("pullback", 325, 410), new TimedStep("line", 395, 615),
            new TimedStep("pops", 600, 725), new TimedStep("final", 715, SvRaidIntroClient.END_FRAME), new TimedStep("opening", 0, 402),
            new TimedStep("all", 0, SvRaidIntroClient.END_FRAME));

    private static final Map<UUID, Pending> PENDING_BATTLES = new HashMap<>();
    private static final Map<UUID, PlayerPlace> PLACES = new HashMap<>();
    private static final Set<UUID> MOVED_TO_BATTLE = new HashSet<>();

    private static final Map<UUID, Long> RAID_MOVE_TICKS = new HashMap<>();
    private static final Map<UUID, Long> BATTLE_START_TICKS = new HashMap<>();
    private static final Map<UUID, Long> LAST_BATTLE_TICKS = new HashMap<>();

    private static final Map<UUID, TeamCry> TEAM_CRIES = new HashMap<>();
    private static final Map<UUID, BossLook> PENDING_LOOKS = new HashMap<>();
    private static final Map<UUID, WeakReference<RaidInstance>> SEEN_RAIDS = new HashMap<>();
    private static final Map<UUID, Long> ARRIVAL_DEADLINES = new HashMap<>();
    private static final Map<UUID, Boolean> HELD_PLAYERS = new HashMap<>();
    private static final Map<UUID, UUID> CHOSEN_LEADS = new HashMap<>();
    private static final List<QueuedJob> DELAYED_TASKS = new ArrayList<>();
    private static final Set<PokemonEntity> TIDIED_BOSSES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<PokemonEntity> STANDING_POKEMON = Collections.newSetFromMap(new IdentityHashMap<>());

    static double getLineScale(double distance) {
        return (distance > FAR_LINE_DISTANCE ? NEAR_LINE_DISTANCE : distance) / SV_LINE_DISTANCE;
    }

    static double getExtraDistance(double distance) {
        if (distance > FAR_LINE_DISTANCE) return distance - NEAR_LINE_DISTANCE;
        return 0;
    }

    static double horizontalDistance(Vec3 a, Vec3 b) { return a.subtract(b).horizontalDistance(); }
    static Vec3 rightOf(Vec3 forward) { return new Vec3(-forward.z, 0, forward.x); }
    private static long denKey(Vec3 bossPos) { return BlockPos.containing(bossPos).asLong(); }

    static Vec3 directionTo(Vec3 from, Vec3 to) {
        Vec3 direction = new Vec3(to.x - from.x, 0, to.z - from.z);
        if (direction.lengthSqr() < 1e-6) return new Vec3(0, 0, -1);
        return direction.normalize();
    }

    static void setWideRight(Vec3 bossPos, boolean isWide) {
        if (isWide) WIDE_RIGHT_DENS.add(denKey(bossPos));
        else WIDE_RIGHT_DENS.remove(denKey(bossPos));
    }

    private static double getDefaultDegrees(int order) {
        if (order < 4) return ARC_DEGREES[order];
        return (order % 2 == 0 ? 1 : -1) * (ARC_DEGREES[2] + 14 * (order / 2 - 1));
    }

    private static double getPlaceDegrees(Vec3 bossPos, double[] halfWidths, double radius, int order) {
        double degrees = getSpreadDegrees(halfWidths, radius, order);
        if (order == OUTER_RIGHT_ORDER && WIDE_RIGHT_DENS.contains(denKey(bossPos))) {
            return Math.max(degrees, WIDE_RIGHT_DEGREES);
        }
        return degrees;
    }

    private static double getSpreadDegrees(double[] halfWidths, double radius, int order) {
        if (order >= halfWidths.length) return getDefaultDegrees(order);
        double degrees = Math.max(ARC_DEGREES[0], getDegreesApart(halfWidths[0], halfWidths[1], radius) / 2);
        for (int i = order % 2 + 2; i <= order; i += 2) {
            degrees = Math.max(Math.abs(getDefaultDegrees(i)), degrees + getDegreesApart(halfWidths[i - 2], halfWidths[i], radius));
        }
        return Math.min(MAX_ARC_DEGREES, degrees) * (order % 2 == 0 ? 1 : -1);
    }

    private static double getDegreesApart(double halfWidth, double otherHalfWidth, double radius) {
        return Math.toDegrees(2 * Math.asin(Math.min(1, (halfWidth + otherHalfWidth + POKEMON_GAP) / (2 * radius))));
    }

    private static double findWidest(double[] halfWidths) {
        return Arrays.stream(halfWidths).max().orElse(0);
    }

    public static Vec3 getTrainerSpot(Vec3 lineSpot, Vec3 forward, Vec3 bossPos, int order) {
        double scale = getLineScale(horizontalDistance(lineSpot, bossPos));
        double[] offset;
        if (order < 4) offset = SV_TRAINER_OFFSETS[order];
        else offset = new double[]{(order % 2 == 0 ? -1 : 1) * (2.1 + 0.9 * (order / 2 - 2)), 12.0};
        return new Vec3(bossPos.x, lineSpot.y, bossPos.z)
                .subtract(forward.scale(offset[1] * scale + getExtraDistance(horizontalDistance(lineSpot, bossPos))))
                .add(rightOf(forward).scale(offset[0]).scale(scale));
    }

    public static Vec3 getPokemonSpot(Vec3 lineSpot, Vec3 forward, Vec3 bossPos, int order, double halfWidth, double bossHalfWidth) {
        double[] halfWidths = HALF_WIDTHS.computeIfAbsent(denKey(bossPos), key -> {
            double[] defaults = new double[8];
            Arrays.fill(defaults, DEFAULT_HALF_WIDTH);
            return defaults;
        });
        if (order >= 0 && order < halfWidths.length) halfWidths[order] = halfWidth;
        double distance = horizontalDistance(lineSpot, bossPos);
        double radius = Math.max(ARC_RADIUS * getLineScale(distance) + getExtraDistance(distance),
                bossHalfWidth + findWidest(halfWidths) + BOSS_CLEARANCE);
        return getArcPoint(lineSpot, forward, bossPos, getPlaceDegrees(bossPos, halfWidths, radius, order), radius, 0);
    }

    public static Vec3 getPokemonSpot(Level level, Vec3 lineSpot, Vec3 forward, Vec3 bossPos, int order, double halfWidth,
            double bossHalfWidth) {
        Vec3 pos = getPokemonSpot(lineSpot, forward, bossPos, order, halfWidth, bossHalfWidth);
        for (int i = 0; i < 6 && !isClear(level, pos); i++) {
            Vec3 towardsBoss = new Vec3(bossPos.x - pos.x, 0, bossPos.z - pos.z);
            double distanceLeft = towardsBoss.length();
            if (distanceLeft - 0.5 < bossHalfWidth + halfWidth + BOSS_CLEARANCE) break;
            pos = pos.add(towardsBoss.scale(0.5 / distanceLeft));
        }
        return pos;
    }

    public static Vec3 getBattleTrainerSpot(Vec3 lineSpot, Vec3 forward, Vec3 bossPos, int order) {
        return getSpotBehindPokemon(lineSpot, forward, bossPos, order, TRAINER_DISTANCE_BEHIND);
    }

    public static Vec3 getBattleTrainerSpot(Level level, Vec3 lineSpot, Vec3 forward, Vec3 bossPos, int order) {
        double distanceBehind = TRAINER_DISTANCE_BEHIND;
        while (distanceBehind > MIN_DISTANCE_BEHIND
                && !isClear(level, getSpotBehindPokemon(lineSpot, forward, bossPos, order, distanceBehind))) {
            distanceBehind -= 0.5;
        }
        return getSpotBehindPokemon(lineSpot, forward, bossPos, order, distanceBehind);
    }

    private static Vec3 getSpotBehindPokemon(Vec3 lineSpot, Vec3 forward, Vec3 bossPos, int order, double distanceBehind) {
        double scale = getLineScale(horizontalDistance(lineSpot, bossPos));
        double extraDistance = getExtraDistance(horizontalDistance(lineSpot, bossPos));
        double[] halfWidths = HALF_WIDTHS.get(denKey(bossPos));
        double degrees;
        if (halfWidths == null) {
            degrees = getDefaultDegrees(order);
        } else {
            degrees = getPlaceDegrees(bossPos, halfWidths, Math.max(ARC_RADIUS * scale + extraDistance, findWidest(halfWidths) + 1), order);
        }
        return getArcPoint(lineSpot, forward, bossPos, degrees, (ARC_RADIUS + distanceBehind) * scale + extraDistance,
                TRAINER_SIDE_OFFSET * scale);
    }

    private static Vec3 getArcPoint(Vec3 lineSpot, Vec3 forward, Vec3 bossPos, double degrees, double radius, double sideOffset) {
        double angle = Math.toRadians(degrees);
        Vec3 awayFromBoss = forward.scale(-Math.cos(angle)).add(rightOf(forward).scale(Math.sin(angle)));
        Vec3 sideways = rightOf(forward).scale(Math.cos(angle)).add(forward.scale(Math.sin(angle)));
        return new Vec3(bossPos.x, lineSpot.y, bossPos.z).add(awayFromBoss.scale(radius))
                .add(sideways.scale(degrees >= 0 ? sideOffset : -sideOffset));
    }

    static boolean isClear(Level level, Vec3 spot) {
        for (int dy = 0; dy < 2; dy++) {
            BlockPos pos = BlockPos.containing(spot.x, spot.y + 0.1 + dy, spot.z);
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return false;
        }
        return true;
    }

    public static double getDrawnHalfWidth(Entity entity) {
        if (!(entity instanceof PokemonEntity pokemon)) return entity.getBbWidth() * 0.5;
        var form = pokemon.getPokemon().getForm();
        return form.getHitbox().width() * form.getBaseScale() * pokemon.getPokemon().getScaleModifier() * 0.5;
    }

    public record Intro(int bossId, String music, Vec3 lineSpot, Vec3 bossPos, int firstFrame, int lastFrame,
            boolean isPreview) implements CustomPacketPayload {
        public static final Type<Intro> TYPE = new Type<>(RaidDenPlus.id("sv_raid_intro"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Intro> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeVarInt(payload.bossId);
            buf.writeUtf(payload.music);
            buf.writeVec3(payload.lineSpot);
            buf.writeVec3(payload.bossPos);
            buf.writeVarInt(payload.firstFrame);
            buf.writeVarInt(payload.lastFrame);
            buf.writeBoolean(payload.isPreview);
        }, buf -> new Intro(buf.readVarInt(), buf.readUtf(), buf.readVec3(), buf.readVec3(), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean()));

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Step(int step) implements CustomPacketPayload {
        public static final Type<Step> TYPE = new Type<>(RaidDenPlus.id("sv_raid_intro_step"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Step> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Step::step,
                Step::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Handoff(boolean isActive, boolean isMaxRaid, boolean isMegaRaid) implements CustomPacketPayload {
        public static final Type<Handoff> TYPE = new Type<>(RaidDenPlus.id("sv_raid_handoff"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Handoff> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Handoff::isActive,
                ByteBufCodecs.BOOL, Handoff::isMaxRaid,
                ByteBufCodecs.BOOL, Handoff::isMegaRaid,
                Handoff::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record LineupPacket(List<Integer> entityIds) implements CustomPacketPayload {
        public static final Type<LineupPacket> TYPE = new Type<>(RaidDenPlus.id("sv_raid_line"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LineupPacket> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), LineupPacket::entityIds,
                LineupPacket::new);

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final class Pending {
        final UUID raidId;
        final int bossId;
        long cryTick = -1;
        long startTick;

        Pending(UUID raidId, int bossId, long startTick) {
            this.raidId = raidId;
            this.bossId = bossId;
            this.startTick = startTick;
        }
    }

    private record PlayerPlace(Vec3 lineSpot, Vec3 forward, int order, Vec3 bossPos, double bossHalfWidth, UUID raidId) {}
    private record TeamCry(long cryTick, int bossId) {}
    private record BossLook(long startTick, int bossId, boolean isReady) {}
    private record QueuedJob(long runTick, Runnable task) {}
    private record TimedStep(String name, int firstFrame, int lastFrame) {}

    private static boolean isChallenging;
    private static long tick;

    public static void register() {
        Packets.registerToClient(Intro.TYPE, Intro.CODEC);
        Packets.registerToClient(Handoff.TYPE, Handoff.CODEC);
        Packets.registerToClient(LineupPacket.TYPE, LineupPacket.CODEC);
        Packets.registerToServer(Step.TYPE, Step.CODEC, (payload, player) -> onStep(player, payload.step()));
        SvRaidCheerAnim.register();
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            for (Map<?, ?> each : List.of(HALF_WIDTHS, PENDING_BATTLES, PLACES, RAID_MOVE_TICKS, BATTLE_START_TICKS, LAST_BATTLE_TICKS,
                    TEAM_CRIES, PENDING_LOOKS, SEEN_RAIDS, ARRIVAL_DEADLINES, HELD_PLAYERS, CHOSEN_LEADS)) each.clear();
            for (Collection<?> each : List.of(TIDIED_BOSSES, WIDE_RIGHT_DENS, MOVED_TO_BATTLE, STANDING_POKEMON, DELAYED_TASKS)) {
                each.clear();
            }
        });

        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("svstage").then(Commands.argument("beat", StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(BEATS.stream().map(TimedStep::name), builder))
                .executes(SvRaidIntro::runStageCommand))));
    }

    static boolean isTeraLook(String aspect) {
        return aspect.startsWith("msd:tera_") || aspect.equals("embody-aspect");
    }

    private static boolean applyRaidLook(PokemonEntity boss, BossLook look) {
        if (MaxRaids.isMaxDen(boss.level(), boss.position())) {
            MaxRaids.applyDynamaxLook(boss);
            return true;
        }
        if (!look.isReady && tick - look.startTick < Math.round((RAID_LOOK_SECONDS + 3) * 20)) return false;

        Pokemon pokemon = boss.getPokemon();
        String type = pokemon.getTeraType().showdownId();
        try {
            AspectPropertyType.INSTANCE.fromString("msd:tera_" + type).apply(pokemon);
            // Gives Ogerpon the big mask it has while it's Terastallized
            if (pokemon.getSpecies().getResourceIdentifier().getPath().equals("ogerpon")) {
                AspectPropertyType.INSTANCE.fromString("embody-aspect").apply(pokemon);
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't apply the raid boss's Tera look (is Mega Showdown installed?): {}", e.toString());
        }
        return true;
    }

    public static float getYawTowards(Vec3 from, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
    }

    public static void faceBoss(PokemonEntity entity, Vec3 bossPos) {
        float yaw = getYawTowards(entity.position(), bossPos);
        if (Mth.degreesDifferenceAbs(entity.getYRot(), yaw) < 2 && Mth.degreesDifferenceAbs(entity.getYHeadRot(), yaw) < 2
                && Mth.degreesDifferenceAbs(entity.yBodyRot, yaw) < 2) {
            return;
        }
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.setYHeadRot(yaw);
        entity.setYBodyRot(yaw);
    }

    private static void placePokemon(ServerPlayer player, PokemonBattle battle) {
        PlayerPlace place = PLACES.get(player.getUUID());
        BattleActor actor = battle.getActor(player);
        if (place == null || actor == null) return;

        for (ActiveBattlePokemon active : actor.getActivePokemon()) {
            BattlePokemon battlePokemon = active.getBattlePokemon();
            PokemonEntity entity = battlePokemon == null ? null : battlePokemon.getEntity();
            if (entity == null || entity.isRemoved() || entity.level() != player.level()) continue;
            var form = entity.getPokemon().getForm();
            double halfWidth = form.getHitbox().width() * form.getBaseScale() * 0.5;
            Vec3 target = getPokemonSpot(player.level(), place.lineSpot, place.forward, place.bossPos, place.order, halfWidth,
                    place.bossHalfWidth);
            Vec3 dynamaxSpot = DynamaxBehind.getSpot(entity);
            if (dynamaxSpot != null) target = dynamaxSpot;
            target = new Vec3(target.x, entity.getY(), target.z);
            if (entity.position().distanceToSqr(target) <= 0.04) {
                standStill(entity);
                faceBoss(entity, place.bossPos);
                continue;
            }
            float yaw = getYawTowards(target, place.bossPos);
            entity.moveTo(target.x, target.y, target.z, yaw, 0f);
            entity.setYHeadRot(yaw);
            entity.setYBodyRot(yaw);
        }
    }

    private static void standStill(PokemonEntity entity) {
        entity.getNavigation().stop();
        for (var memory : List.of(MemoryModuleType.WALK_TARGET, MemoryModuleType.ATTACK_TARGET)) {
            if (entity.getBrain().checkMemory(memory, MemoryStatus.VALUE_PRESENT)) entity.getBrain().eraseMemory(memory);
        }
        if (entity.isNoAi() || entity.tickCount < TICKS_UNTIL_STANDING) return;
        entity.setDeltaMovement(Vec3.ZERO);
        entity.getEntityData().set(PokemonEntity.getMOVING(), false);
        entity.setNoAi(true);
        STANDING_POKEMON.add(entity);
    }

    private static void moveToBattle(ServerPlayer player) {
        PlayerPlace place = PLACES.get(player.getUUID());
        if (place == null || !MOVED_TO_BATTLE.add(player.getUUID())) return;
        RAID_MOVE_TICKS.put(place.raidId, tick);
        Vec3 pos = getBattleTrainerSpot(player.level(), place.lineSpot, place.forward, place.bossPos, place.order);
        player.teleportTo((ServerLevel) player.level(), pos.x, pos.y, pos.z, getYawTowards(pos, place.bossPos), 0f);
    }

    public static boolean hasMovedToBattle(UUID raidId) { return RAID_MOVE_TICKS.containsKey(raidId); }

    static boolean isIntroOver(UUID raidId) {
        Long moveTick = RAID_MOVE_TICKS.get(raidId);
        return moveTick != null && tick >= moveTick + TICKS_LEFT_AFTER_MOVE;
    }

    public static void startHandoff(List<ServerPlayer> players, boolean isMaxRaid, boolean isMegaRaid, Runnable task) {
        for (ServerPlayer player : players) Packets.send(player, new Handoff(true, isMaxRaid, isMegaRaid));
        DELAYED_TASKS.add(new QueuedJob(tick + HANDOFF_TICKS, task));
    }

    public static void endHandoff(List<ServerPlayer> players) {
        for (ServerPlayer player : players) Packets.send(player, new Handoff(false, false, false));
    }

    static void endStuckHandoffs(List<ServerPlayer> players) {
        for (ServerPlayer player : players) {
            UUID id = player.getUUID();
            if (player.hasDisconnected() || PENDING_BATTLES.containsKey(id) || ARRIVAL_DEADLINES.containsKey(id)) continue;
            RaidDenPlus.LOGGER.warn("No raid intro started for {}; clearing their white screen", player.getName().getString());
            endHandoff(List.of(player));
        }
    }

    public static void onArrived(ServerPlayer player) {
        try {
            UUID id = player.getUUID();
            RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
            RaidSession session = participant == null ? null : RaidHelper.ACTIVE_RAIDS.get(participant.raid());
            if (session == null) return;
            RaidInstance raid = session.getActive();
            // The boss isn't out yet, the tick will try again
            if (raid == null) {
                if (!session.isFinished() && SvRaidAccess.isInOurDen(session)) ARRIVAL_DEADLINES.putIfAbsent(id, tick + BOSS_TIMEOUT_TICKS);
                return;
            }
            ARRIVAL_DEADLINES.remove(id);
            PokemonEntity boss = raid.getBossEntity();
            if (boss == null || boss.level() != player.level() || !SvRaidDens.isInOurDen(player.level(), boss.position())
                    || BattleRegistry.getBattleByParticipatingPlayer(player) != null) {
                return;
            }
            WeakReference<RaidInstance> lastSeen = SEEN_RAIDS.put(id, new WeakReference<>(raid));
            if (lastSeen != null && lastSeen.get() == raid) return;
            clearLeftovers(boss);
            MaxRaids.makeGiant(boss);
            Vec3 lineSpot = MaxRaids.getSpacedSpot(boss, player.position());
            ResourceLocation music = raid.boss() == null ? null : raid.boss().getMusic();
            beginIntro(player, boss, lineSpot, directionTo(lineSpot, boss.position()), Math.max(0, session.activePlayers().indexOf(player)),
                    participant.raid(), music == null ? "" : music.toString(), 0);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start the raid intro for {}", player.getName().getString(), e);
        }
    }

    private static void clearLeftovers(PokemonEntity boss) {
        if (!TIDIED_BOSSES.add(boss)) return;
        for (PokemonEntity entity : boss.level().getEntitiesOfClass(PokemonEntity.class, boss.getBoundingBox().inflate(24))) {
            if (entity != boss && entity.getPokemon().getOwnerUUID() == null && entity.getBattleId() == null
                    && !entity.getTags().contains(SvRaidHelpers.TAG)) {
                entity.discard();
            }
        }
    }

    // Mega raids already had an entrance so this starts from the line of trainers
    public static void beginDuel(ServerPlayer player, PokemonEntity boss, Vec3 lineSpot, int order, UUID raidId) {
        HALF_WIDTHS.remove(denKey(boss.position()));
        Vec3 forward = new Vec3(boss.getX() - lineSpot.x, 0, boss.getZ() - lineSpot.z).normalize();
        beginIntro(player, boss, lineSpot, forward, order, raidId, "", LINE_SHOT_FRAME);
    }

    private static void beginIntro(ServerPlayer player, PokemonEntity boss, Vec3 lineSpot, Vec3 forward, int order, UUID raidId,
            String music, int firstFrame) {
        UUID id = player.getUUID();
        Vec3 pos = getTrainerSpot(lineSpot, forward, boss.position(), order);
        player.teleportTo((ServerLevel) player.level(), pos.x, pos.y, pos.z, getYawTowards(Vec3.ZERO, forward), 0f);
        PLACES.put(id, new PlayerPlace(lineSpot, forward, order, boss.position(), getDrawnHalfWidth(boss), raidId));
        MOVED_TO_BATTLE.remove(id);
        BattleHold.lock(player);
        HELD_PLAYERS.put(id, false);
        Packets.send(player, new Intro(boss.getId(), music, lineSpot, boss.position(), firstFrame, SvRaidIntroClient.END_FRAME, false));
        PENDING_BATTLES.put(id, new Pending(raidId, boss.getId(), tick + Math.round(LOAD_TIMEOUT_SECONDS * 20)));
    }

    public static void releasePlayer(ServerPlayer player) {
        UUID id = player.getUUID();
        PENDING_BATTLES.remove(id);
        TEAM_CRIES.remove(id);
        forgetPlace(id);
        if (HELD_PLAYERS.remove(id) != null) BattleHold.unlock(player);
    }

    private static void forgetPlace(UUID id) {
        PlayerPlace place = PLACES.remove(id);
        if (place != null && PLACES.values().stream().noneMatch(other -> other.raidId.equals(place.raidId))) {
            RAID_MOVE_TICKS.remove(place.raidId);
        }
        MOVED_TO_BATTLE.remove(id);
        BATTLE_START_TICKS.remove(id);
        LAST_BATTLE_TICKS.remove(id);
    }

    public static void setLead(ServerPlayer player, UUID pokemonId) {
        CHOSEN_LEADS.put(player.getUUID(), pokemonId);
    }

    private static void onStep(ServerPlayer player, int step) {
        UUID id = player.getUUID();
        Pending pending = PENDING_BATTLES.get(id);
        if (step == SHOW_LINE) sendLine(player);
        else if (step == SHOW_POKEMON && HELD_PLAYERS.containsKey(id)) moveToBattle(player);
        if (pending == null) return;
        if (step == INTRO_BEGAN) onIntroBegan(player, pending);
        else if (step == SHOW_RAID_LOOK) PENDING_LOOKS.computeIfPresent(id, (key, look) -> new BossLook(look.startTick, look.bossId, true));
        else if (step == START_BATTLE) pending.startTick = tick;
    }

    private static void onIntroBegan(ServerPlayer player, Pending pending) {
        boolean isDuel = MegaRaids.isInDuel(player);
        boolean isMaxRaid = !isDuel && MaxRaids.isMaxDen(player.level(), player.position());
        float extraSeconds = 0;
        if (isDuel) extraSeconds = -LINE_SHOT_FRAME / 60f;
        else if (isMaxRaid) extraSeconds = MAX_EXTRA_SECONDS;
        pending.startTick = tick + Math.round((INTRO_TIMEOUT_SECONDS + extraSeconds) * 20);
        TEAM_CRIES.put(player.getUUID(), new TeamCry(tick + Math.round((TEAM_CRY_SECONDS + extraSeconds) * 20), pending.bossId));
        if (isDuel) return;
        pending.cryTick = tick + Math.round((isMaxRaid ? MAX_ROAR_FRAME / 60f : BOSS_CRY_SECONDS) * 20);
        PENDING_LOOKS.put(player.getUUID(), new BossLook(tick, pending.bossId, false));
    }

    private static void sendLine(ServerPlayer player) {
        PlayerPlace place = PLACES.get(player.getUUID());
        Vec3 centre = place == null ? player.position() : place.lineSpot;
        AABB box = new AABB(centre, centre).inflate(16, 6, 16);
        List<Integer> ids = new ArrayList<>();
        for (ServerPlayer other : ((ServerLevel) player.level()).players()) if (box.contains(other.position())) ids.add(other.getId());
        for (HelperNpc npc : player.level().getEntitiesOfClass(HelperNpc.class, box,
                helper -> SvRaidHelpers.KIND.equals(helper.getKind()))) {
            ids.add(npc.getId());
        }
        Packets.send(player, new LineupPacket(ids));
    }

    private static void playCry(ServerPlayer player, Entity pokemon) {
        new PlayPosableAnimationPacket(pokemon.getId(), Set.of("cry"), List.of()).sendToPlayer(player);
    }

    private static void tick(MinecraftServer server) {
        tick++;
        PlayerList players = server.getPlayerList();
        for (UUID id : List.copyOf(ARRIVAL_DEADLINES.keySet())) {
            ServerPlayer player = players.getPlayer(id);
            boolean hasLeft = player == null || RaidJoinHelper.getParticipant(player) == null;
            boolean isBossOut = !hasLeft && SvRaidAccess.getRaidOf(player) != null;
            if (!hasLeft && !isBossOut && tick <= ARRIVAL_DEADLINES.get(id)) continue;
            ARRIVAL_DEADLINES.remove(id);
            if (isBossOut) onArrived(player);
            else if (!hasLeft) {
                RaidDenPlus.LOGGER.warn("{}'s raid boss didn't come out within {} s, skipping the raid intro", player.getName().getString(),
                        BOSS_TIMEOUT_TICKS / 20);
                endHandoff(List.of(player));
            }
        }

        for (QueuedJob delayed : List.copyOf(DELAYED_TASKS)) {
            if (tick < delayed.runTick) continue;
            DELAYED_TASKS.remove(delayed);
            try {
                delayed.task.run();
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("A delayed raid battle start failed", e);
            }
        }

        STANDING_POKEMON.removeIf(entity -> {
            if (!entity.isRemoved() && entity.getBattleId() != null && BattleRegistry.getBattle(entity.getBattleId()) != null) return false;
            if (!entity.isRemoved()) entity.setNoAi(false);
            return true;
        });
        HELD_PLAYERS.entrySet().removeIf(entry -> {
            ServerPlayer player = players.getPlayer(entry.getKey());
            if (player == null) forgetPlace(entry.getKey());
            return player == null || !updateHeld(player, entry);
        });

        PENDING_LOOKS.entrySet().removeIf(entry -> {
            ServerPlayer player = players.getPlayer(entry.getKey());
            return player == null || !(player.level().getEntity(entry.getValue().bossId) instanceof PokemonEntity boss)
                    || applyRaidLook(boss, entry.getValue());
        });
        TEAM_CRIES.entrySet().removeIf(entry -> {
            ServerPlayer player = players.getPlayer(entry.getKey());
            if (player == null) return true;
            if (tick < entry.getValue().cryTick) return false;
            Entity boss = player.level().getEntity(entry.getValue().bossId);
            AABB den = (boss == null ? player : boss).getBoundingBox().inflate(64, 16, 64);
            for (PokemonEntity pokemon : player.level().getEntitiesOfClass(PokemonEntity.class, den)) {
                if (pokemon.getId() != entry.getValue().bossId && !pokemon.isRemoved()) playCry(player, pokemon);
            }
            return true;
        });

        PENDING_BATTLES.entrySet().removeIf(entry -> {
            ServerPlayer player = players.getPlayer(entry.getKey());
            Pending pending = entry.getValue();
            if (player == null) return true;
            if (pending.cryTick >= 0 && tick >= pending.cryTick) {
                pending.cryTick = -1;
                if (player.level().getEntity(pending.bossId) instanceof PokemonEntity boss) playCry(player, boss);
            }
            if (tick < pending.startTick) return false;
            startBattle(player, pending);
            return true;
        });
    }

    private static boolean updateHeld(ServerPlayer player, Map.Entry<UUID, Boolean> hasBattled) {
        UUID id = player.getUUID();
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        boolean inDen = (SvRaidDens.isInOurDen(player.level(), player.position()) || MegaRaids.isInDuel(player))
                && SvRaidReturn.isInRaid(player.level());
        if (battle != null) {
            if (!hasBattled.getValue()) BATTLE_START_TICKS.put(id, tick);
            hasBattled.setValue(true);
            LAST_BATTLE_TICKS.put(id, tick);
            if (inDen) {
                placePokemon(player, battle);
                // Gave up waiting because their client never told us it got there
                if (tick - BATTLE_START_TICKS.getOrDefault(id, tick) > MOVE_TIMEOUT_TICKS) moveToBattle(player);
                return true;
            }
        } else if (inDen) {
            boolean isWaiting;
            if (!hasBattled.getValue()) {
                isWaiting = PENDING_BATTLES.containsKey(id);
            } else {
                isWaiting = SvRaidTimer.isReviving(player)
                    || tick - LAST_BATTLE_TICKS.getOrDefault(id, -100L) < REJOIN_TICKS && SvRaidTimer.canContinue(player);
            }
            if (isWaiting) return true;
        }

        forgetPlace(id);
        BattleHold.unlock(player);
        return false;
    }

    private static void startBattle(ServerPlayer player, Pending pending) {
        if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) return;

        UUID chosenId = CHOSEN_LEADS.remove(player.getUUID());
        Pokemon lead = null;
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon == null || pokemon.isFainted()) continue;
            if (pokemon.getUuid().equals(chosenId)) {
                lead = pokemon;
                break;
            }
            if (lead == null && !LevelCap.isAboveCap(pokemon)) lead = pokemon;
        }

        try {
            if (lead != null) {
                if (tryChallenge(player, pending.bossId, lead)) return;
                unblockBattle(player, pending.bossId, pending.raidId);
                if (tryChallenge(player, pending.bossId, lead) || startBattleDirectly(player, pending.bossId, pending.raidId, lead)) return;
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start {}'s raid battle; sending them home", player.getName().getString(), e);
        }
        SvRaidTimer.onStartFailed(player);
    }

    static boolean resumeBattle(ServerPlayer player, PokemonEntity boss, Pokemon lead) {
        try {
            PlayerPlace place = PLACES.get(player.getUUID());
            UUID raidId = place == null ? ((IRaidAccessor) boss).crd_getRaidId() : place.raidId;
            return tryChallenge(player, boss.getId(), lead) || tryChallenge(player, boss.getId(), lead)
                    || startBattleDirectly(player, boss.getId(), raidId, lead);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't restart {}'s raid battle", player.getName().getString(), e);
            return false;
        }
    }

    public static boolean isChallenging() { return isChallenging; }

    // Raid Dens only takes a challenge if you're looking at the boss
    private static boolean tryChallenge(ServerPlayer player, int bossId, Pokemon lead) {
        Entity boss = player.level().getEntity(bossId);
        float yaw = player.getYRot(), pitch = player.getXRot();
        float headYaw = player.getYHeadRot();
        if (boss != null) {
            Vec3 towardsBoss = boss.getBoundingBox().getCenter().subtract(player.getEyePosition());
            player.setYRot(getYawTowards(Vec3.ZERO, towardsBoss));
            player.setXRot((float) -Math.toDegrees(Math.atan2(towardsBoss.y, towardsBoss.horizontalDistance())));
        }

        isChallenging = true;
        try {
            new RaidChallengePacket(bossId, lead.getUuid()).handle(player);
        } finally {
            isChallenging = false;
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.setYHeadRot(headYaw);
        }
        return BattleRegistry.getBattleByParticipatingPlayer(player) != null;
    }

    private static void unblockBattle(ServerPlayer player, int bossId, UUID raidId) {
        if (!(player.level().getEntity(bossId) instanceof PokemonEntity boss) || boss.getOwner() != null) return;
        IRaidAccessor raidBoss = (IRaidAccessor) boss;
        if (RaidHelper.ACTIVE_RAIDS.get(raidBoss.crd_getRaidId()) == null && RaidHelper.ACTIVE_RAIDS.containsKey(raidId)) {
            raidBoss.crd_setRaidId(raidId);
        }
        boss.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), false);
        boss.getBusyLocks().clear();
        if (boss.getBattleId() != null && BattleRegistry.getBattle(boss.getBattleId()) == null) boss.setBattleId(null);
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null && pokemon.getEntity() != null && pokemon.getEntity().isBusy()) pokemon.recall();
        }
    }

    private static boolean startBattleDirectly(ServerPlayer player, int bossId, UUID raidId, Pokemon lead) {
        if (!(player.level().getEntity(bossId) instanceof PokemonEntity boss)) return false;

        Map<UUID, RaidSession> activeRaids = RaidHelper.ACTIVE_RAIDS;
        RaidSession session = activeRaids.getOrDefault(((IRaidAccessor) boss).crd_getRaidId(), activeRaids.get(raidId));
        RaidInstance raid = session == null ? null : session.getActive();
        if (raid == null) return false;
        RaidBuilder.build(player, boss, lead.getUuid(), session.boss(), raid.boss()).ifSuccessful(battle -> {
            try {
                if (!session.isPlayerIn(player)) session.addPlayer(player);
                raid.addBattle(player, battle);
                RaidEvents.RAID_BATTLE_START.emit(new RaidBattleStartEvent(player, raid.boss(), battle));
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("The raid battle started but Raid Dens' follow-up failed", e);
            }
            return Unit.INSTANCE;
        });
        return BattleRegistry.getBattleByParticipatingPlayer(player) != null;
    }

    private static int runStageCommand(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        String name = StringArgumentType.getString(context, "beat");
        TimedStep beat = BEATS.stream().filter(other -> other.name.equals(name)).findFirst().orElse(null);
        if (player == null || beat == null) {
            context.getSource().sendFailure(Component.literal("Beats: " + String.join(", ", BEATS.stream().map(TimedStep::name).toList())));
            return 0;
        }

        PokemonEntity boss = null;
        for (PokemonEntity entity : player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(48, 16, 48))) {
            if (entity.getOwnerUUID() != null || !SvRaidDens.isInOurDen(player.level(), entity.position())) continue;
            if (boss == null || entity.getBbHeight() > boss.getBbHeight()) boss = entity;
        }
        if (boss == null) {
            context.getSource().sendFailure(Component.literal("No raid boss of our dens within 48 blocks."));
            return 0;
        }
        PlayerPlace place = PLACES.get(player.getUUID());
        Vec3 lineSpot;
        if (place != null) lineSpot = place.lineSpot;
        else lineSpot = new Vec3(boss.getX(), player.getY(), boss.getZ() + 14);
        Intro intro = new Intro(boss.getId(), "", lineSpot, boss.position(), beat.firstFrame, beat.lastFrame, true);
        if (name.equals("handoff")) {
            startHandoff(List.of(player), MaxRaids.isMaxDen(player.level(), player.position()), false, () -> {});
            DELAYED_TASKS.add(new QueuedJob(tick + 80, () -> Packets.send(player, intro)));
        } else {
            Packets.send(player, intro);
        }

        context.getSource().sendSuccess(() -> Component.literal("Playing the raid intro's " + name + " (frames " + beat.firstFrame + " to "
                + beat.lastFrame + ")"), false);
        return 1;
    }
}
