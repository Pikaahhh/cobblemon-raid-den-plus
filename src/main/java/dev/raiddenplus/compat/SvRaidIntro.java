package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.ActiveBattlePokemon;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.BattleStartResult;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.animation.PlayPosableAnimationPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.properties.AspectPropertyType;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.events.RaidBattleStartEvent;
import com.necro.raid.dens.common.events.RaidEvents;
import com.necro.raid.dens.common.network.packets.RaidChallengePacket;
import com.necro.raid.dens.common.raids.RaidBuilder;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.RaidState;
import com.necro.raid.dens.common.raids.helpers.RaidHelper;
import com.necro.raid.dens.common.raids.helpers.RaidJoinHelper;
import com.necro.raid.dens.common.util.IRaidAccessor;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.DynamaxBehind;
import dev.raiddenplus.battle.BattleHold;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.megafight.MegaRaids;
import kotlin.Unit;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Server side of the Tera raid hand-off, intro and battle positions in our Scarlet/Violet dens. */
public final class SvRaidIntro {
    private static final Set<PokemonEntity> TIDIED = Collections.newSetFromMap(new WeakHashMap<>());

    private static void leftovers(PokemonEntity boss) {
        if (!TIDIED.add(boss)) return;
        for (PokemonEntity e : boss.level().getEntitiesOfClass(PokemonEntity.class, boss.getBoundingBox().inflate(24))) {
            if (e == boss || e.getPokemon().getOwnerUUID() != null || e.getBattleId() != null
                    || e.getTags().contains("raid_den_plus.sv_raid_helper"))
                continue;
            RaidDenPlus.LOGGER.debug("Scarlet/Violet raid: a left-over {} taken out of {}'s den", e.getPokemon().getSpecies().getName(),
                    boss.getPokemon().getSpecies().getName());
            e.discard();
        }
    }

    public static final float CRY = 302 / 60f;
    public static final float TEAM_CRY = 761 / 60f;
    public static final float TIMEOUT = 24f;
    public static final float BEGAN_TIMEOUT = 11f;
    public static final float CROWN = 341 / 60f;
    public static final int MAX_OPENING = 531;
    public static final int MAX_ROAR = 359;
    static final float MAX_LATER = (MAX_OPENING - 402) / 60f;
    public static final int HANDOFF_TICKS = 20;
    static final int MOVE_LATE = 80;
    static final double SV_LINE = 12.0;
    private static final double FAR_LINE = 20;
    private static final double NEAR_LINE = 14;

    static double scale(double gap) {
        return (gap > FAR_LINE ? NEAR_LINE : gap) / SV_LINE;
    }

    static double apart(double gap) {
        return gap > FAR_LINE ? gap - NEAR_LINE : 0;
    }

    private static final double[][] SV_TRAINERS = {{0.3, 12.0}, {-0.9, 12.1}, {1.5, 11.94}, {-2.1, 11.9}};
    static final double ARC_R = 8.57;
    static final double[] ARC_DEG = {12, -12, 38, -38};
    static final int RIGHT = 2;
    private static final double RIGHT_OUT = 75;
    private static final Set<Long> WIDE = new HashSet<>();

    static void rightOut(Vec3 boss, boolean out) {
        long key = BlockPos.containing(boss).asLong();
        if (out) {
            WIDE.add(key);
        } else {
            WIDE.remove(key);
        }
    }

    private static double placeDeg(Vec3 boss, double[] halves, double r, int order) {
        double deg = spread(halves, r, order);
        return order == RIGHT && WIDE.contains(BlockPos.containing(boss).asLong()) ? Math.max(deg, RIGHT_OUT) : deg;
    }

    static final double TRAINER_BACK = 5.5;
    static final double TRAINER_OUT = 0.3;
    static final double TRAINER_MIN = 1.5;
    static final double CLEAR = 1.0;

    private static double[] svPlace(double[][] table, int order, double outer) {
        if (order < table.length) return table[order];
        return new double[]{(order % 2 == 0 ? -1 : 1) * (outer + 0.9 * (order / 2 - 2)), table[0][1]};
    }

    private static double arcDeg(int order) {
        if (order < ARC_DEG.length) return ARC_DEG[order];
        return (order % 2 == 0 ? 1 : -1) * (ARC_DEG[2] + 14 * (order / 2 - 1));
    }

    public static Vec3 trainerSpot(Vec3 spot, Vec3 forward, Vec3 boss, int order) {
        double k = scale(flat(spot, boss));
        double apart = apart(flat(spot, boss));
        double[] at = svPlace(SV_TRAINERS, order, 2.1);
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        return new Vec3(boss.x - forward.x * (at[1] * k + apart) + right.x * at[0] * k, spot.y,
                boss.z - forward.z * (at[1] * k + apart) + right.z * at[0] * k);
    }

    public static Vec3 pokemonSpot(Vec3 spot, Vec3 forward, Vec3 boss, int order, double half, double bossHalf) {
        double k = scale(flat(spot, boss));
        double[] halves = HALVES.computeIfAbsent(BlockPos.containing(boss).asLong(), x -> {
            double[] h = new double[8];
            Arrays.fill(h, DEFAULT_HALF);
            return h;
        });
        if (order >= 0 && order < halves.length) halves[order] = half;
        double big = 0;
        for (double h : halves) {
            big = Math.max(big, h);
        }
        double r = Math.max(ARC_R * k + apart(flat(spot, boss)), bossHalf + big + CLEAR);
        return arcAt(spot, forward, boss, placeDeg(boss, halves, r, order), r, 0);
    }

    private static final Map<Long, double[]> HALVES = new HashMap<>();
    static final double DEFAULT_HALF = 0.6;
    static final double ARC_GAP = 1.0;
    static final double ARC_MOST = 75;

    static double spread(double[] halves, double r, int order) {
        int n = halves.length;
        Integer[] by = new Integer[n];
        for (int i = 0; i < n; i++) {
            by[i] = i;
        }
        Arrays.sort(by, (a, b) -> Double.compare(arcDeg(a), arcDeg(b)));
        double[] at = new double[n];
        for (int i = 0; i < n; i++) {
            at[i] = arcDeg(by[i]);
        }
        int mid = 0;
        while (mid < n && at[mid] < 0) {
            mid++;
        }
        if (mid > 0 && mid < n) {
            double need = need(halves[by[mid - 1]], halves[by[mid]], r);
            if (at[mid] - at[mid - 1] < need) {
                double c = (at[mid] + at[mid - 1]) / 2;
                at[mid - 1] = c - need / 2;
                at[mid] = c + need / 2;
            }
        }
        for (int i = mid + 1; i < n; i++) {
            at[i] = Math.max(at[i], at[i - 1] + need(halves[by[i - 1]], halves[by[i]], r));
        }
        for (int i = mid - 2; i >= 0; i--) {
            at[i] = Math.min(at[i], at[i + 1] - need(halves[by[i + 1]], halves[by[i]], r));
        }
        for (int i = 0; i < n; i++) {
            if (by[i] == order) return Math.max(-ARC_MOST, Math.min(ARC_MOST, at[i]));
        }
        return arcDeg(order);
    }

    private static double need(double a, double b, double r) {
        return Math.toDegrees(2 * Math.asin(Math.min(1, (a + b + ARC_GAP) / (2 * r))));
    }

    public static Vec3 pokemonSpot(Level level, Vec3 spot, Vec3 forward, Vec3 boss, int order, double half, double bossHalf) {
        Vec3 at = pokemonSpot(spot, forward, boss, order, half, bossHalf);
        double least = bossHalf + half + CLEAR;
        for (int i = 0; i < 6 && !clear(level, at); i++) {
            Vec3 in = new Vec3(boss.x - at.x, 0, boss.z - at.z);
            double d = in.length();
            if (d - 0.5 < least) break;
            at = at.add(in.scale(0.5 / d));
        }
        return at;
    }

    public static Vec3 battleTrainerSpot(Vec3 spot, Vec3 forward, Vec3 boss, int order) {
        double k = scale(flat(spot, boss));
        double apart = apart(flat(spot, boss));
        return arcAt(spot, forward, boss, trainerDeg(boss, order, ARC_R * k + apart), (ARC_R + TRAINER_BACK) * k + apart, TRAINER_OUT * k);
    }

    private static double trainerDeg(Vec3 boss, int order, double r) {
        double[] halves = HALVES.get(BlockPos.containing(boss).asLong());
        if (halves == null) return arcDeg(order);
        double big = 0;
        for (double h : halves) {
            big = Math.max(big, h);
        }
        return placeDeg(boss, halves, Math.max(r, big + 1), order);
    }

    public static Vec3 battleTrainerSpot(Level level, Vec3 spot, Vec3 forward, Vec3 boss, int order) {
        double k = scale(flat(spot, boss));
        double apart = apart(flat(spot, boss));
        for (double back = TRAINER_BACK; back >= TRAINER_MIN; back -= 0.5) {
            Vec3 at = arcAt(spot, forward, boss, trainerDeg(boss, order, ARC_R * k + apart), (ARC_R + back) * k + apart, TRAINER_OUT * k);
            if (clear(level, at)) return at;
        }
        return arcAt(spot, forward, boss, trainerDeg(boss, order, ARC_R * k + apart), (ARC_R + TRAINER_MIN) * k + apart, TRAINER_OUT * k);
    }

    static boolean clear(Level level, Vec3 at) {
        for (int dy = 0; dy < 2; dy++) {
            BlockPos p = BlockPos.containing(at.x, at.y + 0.1 + dy, at.z);
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return false;
        }
        return true;
    }

    private static Vec3 arcAt(Vec3 spot, Vec3 forward, Vec3 boss, double deg, double r, double out) {
        double a = Math.toRadians(deg);
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        Vec3 ray = forward.scale(-Math.cos(a)).add(right.scale(Math.sin(a)));
        Vec3 side = right.scale(Math.cos(a)).add(forward.scale(Math.sin(a)));
        double sign = deg >= 0 ? 1 : -1;
        Vec3 at = new Vec3(boss.x, spot.y, boss.z).add(ray.scale(r)).add(side.scale(out * sign));
        return new Vec3(at.x, spot.y, at.z);
    }

    public static double drawnHalf(Entity e) {
        if (!(e instanceof PokemonEntity p)) return e.getBbWidth() * 0.5;
        var mon = p.getPokemon();
        return mon.getForm().getHitbox().width() * mon.getForm().getBaseScale() * mon.getScaleModifier() * 0.5;
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
    }

    public static final int BEGAN = 0;
    public static final int GO = 1;
    public static final int BREAK = 2;
    public static final int LINE = 3;
    public static final int POKES = 4;

    public record Intro(int boss, String music, double cx, double cy, double cz, double bx, double by, double bz, int from, int to,
            boolean preview) implements CustomPacketPayload {
        public static final Type<Intro> TYPE = new Type<>(RaidDenPlus.id("sv_raid_intro"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Intro> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.boss);
            buf.writeUtf(p.music);
            for (double d : new double[]{p.cx, p.cy, p.cz, p.bx, p.by, p.bz}) {
                buf.writeDouble(d);
            }
            buf.writeVarInt(p.from);
            buf.writeVarInt(p.to);
            buf.writeBoolean(p.preview);
        }, buf -> new Intro(buf.readVarInt(), buf.readUtf(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Step(int step) implements CustomPacketPayload {
        public static final Type<Step> TYPE = new Type<>(RaidDenPlus.id("sv_raid_intro_step"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Step> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Step::step,
                Step::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Handoff(boolean on, boolean max, boolean mega) implements CustomPacketPayload {
        public static final Type<Handoff> TYPE = new Type<>(RaidDenPlus.id("sv_raid_handoff"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Handoff> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Handoff::on,
                ByteBufCodecs.BOOL, Handoff::max, ByteBufCodecs.BOOL, Handoff::mega, Handoff::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Line(List<Integer> ids) implements CustomPacketPayload {
        public static final Type<Line> TYPE = new Type<>(RaidDenPlus.id("sv_raid_line"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Line> CODEC = StreamCodec
                .composite(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), Line::ids, Line::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final class Pending {
        final UUID raid;
        final int boss;
        long cryAt = -1;
        long startAt;

        Pending(UUID raid, int boss, long startAt) {
            this.raid = raid;
            this.boss = boss;
            this.startAt = startAt;
        }
    }

    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    private record Place(Vec3 spot, Vec3 forward, int order, Vec3 boss, double bossHalf, UUID raid) {
    }

    private static final Map<UUID, Place> PLACES = new HashMap<>();
    private static final Set<UUID> MOVED = new HashSet<>();
    private static final Map<UUID, Long> RAIDS_MOVED = new HashMap<>();
    private static final Map<UUID, Long> BATTLE_FROM = new HashMap<>();
    private static final Map<UUID, Long> BATTLE_SEEN = new HashMap<>();
    private static final int REJOIN = 40;
    private static final Set<PokemonEntity> STANDING = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final int STAND_AFTER = 40;

    private record TeamCry(long at, int boss) {
    }

    private static final double TEAM_REACH = 64;
    private static final Map<UUID, TeamCry> TEAM_CRIES = new HashMap<>();
    private static final Map<UUID, long[]> TERA = new HashMap<>();

    private record Later(long at, Runnable job) {
    }

    private static final List<Later> LATER = new ArrayList<>();

    static final String BIG_MASK = "embody-aspect";

    static boolean teraLook(String aspect) {
        return aspect.startsWith("msd:tera_") || aspect.equals(BIG_MASK);
    }

    private static boolean tera(PokemonEntity boss, long[] t, long in) {
        if (t[2] > 0) return true;
        boolean max = MaxRaids.isMaxDen(boss.level(), boss.position());
        if (!max && t[3] == 0 && in < Math.round((CROWN + 3) * 20)) return false;
        t[2] = 1;
        if (max) {
            MaxRaids.look(boss);
            return true;
        }
        var mon = boss.getPokemon();
        String type = mon.getTeraType().showdownId();
        try {
            AspectPropertyType.INSTANCE.fromString("msd:tera_" + type).apply(mon);
            if (mon.getSpecies().getResourceIdentifier().getPath().equals("ogerpon"))
                AspectPropertyType.INSTANCE.fromString(BIG_MASK).apply(mon);
            RaidDenPlus.LOGGER.debug("Scarlet/Violet raid intro: {} breaks out, Tera {} (crown and crystal look)",
                    mon.getSpecies().getName(), type);
        } catch (RuntimeException ex) {
            RaidDenPlus.LOGGER.warn("Couldn't apply the raid boss's Tera look (is Mega Showdown installed?): {}", ex.toString());
        }
        return true;
    }

    public static float faceYaw(Vec3 from, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
    }

    private static final Set<Integer> FACED = new HashSet<>();

    public static void faceBoss(PokemonEntity e, Vec3 boss) {
        float yaw = faceYaw(e.position(), boss);
        float off = Math.max(Math.abs(Mth.wrapDegrees(e.getYRot() - yaw)),
                Math.max(Math.abs(Mth.wrapDegrees(e.getYHeadRot() - yaw)), Math.abs(Mth.wrapDegrees(e.yBodyRot - yaw))));
        if (off < 2) return;
        e.setYRot(yaw);
        e.yRotO = yaw;
        e.setYHeadRot(yaw);
        e.setYBodyRot(yaw);
        if (FACED.add(e.getId())) {
            RaidDenPlus.LOGGER.debug("Facing: {} turned to the boss ({} degrees, was {} off)", e.getPokemon().getSpecies().getName(),
                    Math.round(yaw), Math.round(off));
        }
        if (FACED.size() > 512) FACED.clear();
    }

    private static void placePokemon(ServerPlayer player, PokemonBattle battle) {
        Place place = PLACES.get(player.getUUID());
        BattleActor actor = battle.getActor(player);
        if (place == null || actor == null) return;
        for (ActiveBattlePokemon active : actor.getActivePokemon()) {
            BattlePokemon bp = active.getBattlePokemon();
            PokemonEntity e = bp == null ? null : bp.getEntity();
            if (e == null || e.isRemoved() || e.level() != player.level()) continue;
            var form = e.getPokemon().getForm();
            double half = form.getHitbox().width() * form.getBaseScale() * 0.5;
            Vec3 to = pokemonSpot(player.level(), place.spot(), place.forward(), place.boss(), place.order(), half, place.bossHalf());
            Vec3 giant = DynamaxBehind.at(e);
            to = giant != null ? new Vec3(giant.x, e.getY(), giant.z) : new Vec3(to.x, e.getY(), to.z);
            if (e.position().distanceToSqr(to) <= 0.04) {
                stand(e);
                faceBoss(e, place.boss());
                continue;
            }
            float yaw = faceYaw(to, place.boss());
            boolean first = e.position().distanceToSqr(to) > 1;
            e.moveTo(to.x, to.y, to.z, yaw, 0f);
            e.setYHeadRot(yaw);
            e.setYBodyRot(yaw);
            if (first) {
                RaidDenPlus.LOGGER.debug("Scarlet/Violet raid: {}'s {} to its battle place on the arc ({} from the boss, {} degrees)",
                        player.getName().getString(), e.getPokemon().getSpecies().getName(),
                        String.format(Locale.ROOT, "%.1f", Math.sqrt(to.distanceToSqr(place.boss().x, to.y, place.boss().z))),
                        arcDeg(place.order()));
            }
        }
    }

    private static void stand(PokemonEntity e) {
        e.getNavigation().stop();
        var brain = e.getBrain();
        for (var memory : List.of(MemoryModuleType.WALK_TARGET, MemoryModuleType.ATTACK_TARGET)) {
            if (brain.checkMemory(memory, MemoryStatus.VALUE_PRESENT)) brain.eraseMemory(memory);
        }
        if (e.isNoAi() || e.tickCount < STAND_AFTER) return;
        e.setDeltaMovement(Vec3.ZERO);
        e.getEntityData().set(PokemonEntity.getMOVING(), false);
        e.setNoAi(true);
        STANDING.add(e);
    }

    static boolean resume(ServerPlayer player, PokemonEntity boss, Pokemon lead) {
        try {
            Place place = PLACES.get(player.getUUID());
            Pending p = new Pending(place != null ? place.raid() : ((IRaidAccessor) boss).crd_getRaidId(), boss.getId(), 0);
            PokemonBattle battle = challengeOnce(player, p, lead);
            if (battle == null) {
                RaidDenPlus.LOGGER.debug("Scarlet/Violet raid: {}'s battle again: refused by Raid Dens ({}); trying once more",
                        player.getName().getString(), refusal(player, p, lead, true));
                battle = challengeOnce(player, p, lead);
            }
            if (battle == null) battle = startDirect(player, p, lead);
            return battle != null;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't restart {}'s raid battle", player.getName().getString(), e);
            return false;
        }
    }

    private static void moveToBattle(ServerPlayer player, String why) {
        Place place = PLACES.get(player.getUUID());
        if (place == null || !MOVED.add(player.getUUID())) return;
        RAIDS_MOVED.put(place.raid(), tick);
        Vec3 at = battleTrainerSpot(player.level(), place.spot(), place.forward(), place.boss(), place.order());
        float yaw = faceYaw(at, place.boss());
        player.teleportTo((ServerLevel) player.level(), at.x, at.y, at.z, yaw, 0f);
        RaidDenPlus.LOGGER.debug("Scarlet/Violet raid: {} steps to their battle place ({}) at {}", player.getName().getString(), why, at);
    }

    public static boolean inBattlePlaces(UUID raid) {
        return RAIDS_MOVED.containsKey(raid);
    }

    private static final int INTRO_LEFT = 104;

    static boolean introOver(UUID raid) {
        Long moved = RAIDS_MOVED.get(raid);
        return moved != null && tick >= moved + INTRO_LEFT;
    }

    private static final Map<UUID, WeakReference<RaidInstance>> SEEN = new HashMap<>();
    private static final Map<UUID, Long> ARRIVING = new HashMap<>();
    private static final int ARRIVE_WAIT = 10 * 20;
    private static final Map<UUID, Boolean> HELD = new HashMap<>();
    private static final Map<UUID, UUID> LEAD = new HashMap<>();
    private static long tick;

    public static void register() {
        PayloadTypeRegistry.playS2C().register(Intro.TYPE, Intro.CODEC);
        PayloadTypeRegistry.playS2C().register(Handoff.TYPE, Handoff.CODEC);
        PayloadTypeRegistry.playS2C().register(Line.TYPE, Line.CODEC);
        PayloadTypeRegistry.playC2S().register(Step.TYPE, Step.CODEC);
        SvRaidCheerAnim.register();
        ServerPlayNetworking.registerGlobalReceiver(Step.TYPE, (payload, context) -> step(context.player(), payload.step()));
        ServerTickEvents.END_SERVER_TICK.register(SvRaidIntro::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
        DevCommands.register(dev -> dev.then(Commands.literal("svstage")
                .then(Commands.argument("beat", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(BEATS.keySet(), b))
                        .executes(SvRaidIntro::stageCommand))));
    }

    private static void clear() {
        TIDIED.clear();
        HALVES.clear();
        WIDE.clear();
        PENDING.clear();
        PLACES.clear();
        MOVED.clear();
        RAIDS_MOVED.clear();
        BATTLE_FROM.clear();
        BATTLE_SEEN.clear();
        STANDING.clear();
        TEAM_CRIES.clear();
        TERA.clear();
        LATER.clear();
        FACED.clear();
        SEEN.clear();
        ARRIVING.clear();
        HELD.clear();
        LEAD.clear();
    }

    public static void handoff(List<ServerPlayer> people, boolean max, boolean mega, Runnable job) {
        for (ServerPlayer p : people) {
            if (ServerPlayNetworking.canSend(p, Handoff.TYPE)) ServerPlayNetworking.send(p, new Handoff(true, max, mega));
        }
        LATER.add(new Later(tick + HANDOFF_TICKS, job));
        RaidDenPlus.LOGGER.debug("Scarlet/Violet raid hand-off: white for {}; the raid starts in {} ticks",
                people.stream().map(p -> p.getName().getString()).toList(), HANDOFF_TICKS);
    }

    public static void handoffOff(List<ServerPlayer> people) {
        for (ServerPlayer p : people) {
            if (ServerPlayNetworking.canSend(p, Handoff.TYPE)) ServerPlayNetworking.send(p, new Handoff(false, false, false));
        }
    }

    static void handoffCheck(List<ServerPlayer> people) {
        for (ServerPlayer p : people) {
            if (p.hasDisconnected() || PENDING.containsKey(p.getUUID()) || ARRIVING.containsKey(p.getUUID())) continue;
            RaidDenPlus.LOGGER.warn("No raid intro started for {}; clearing their white screen", p.getName().getString());
            handoffOff(List.of(p));
        }
    }

    public static void arrived(ServerPlayer player) {
        try {
            RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
            if (participant == null) return;
            UUID raidId = participant.raid();
            RaidSession session = RaidHelper.ACTIVE_RAIDS.get(raidId);
            if (session == null) return;
            RaidInstance raid = session.getActive();
            if (raid == null) {
                if (!session.isFinished() && SvRaidAccess.ours(session)) ARRIVING.putIfAbsent(player.getUUID(), tick + ARRIVE_WAIT);
                return;
            }
            ARRIVING.remove(player.getUUID());
            PokemonEntity boss = raid.getBossEntity();
            if (boss == null || boss.level() != player.level()) return;
            if (!SvRaidDens.isOurs(player.level(), boss.position())) return;
            if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) return;
            WeakReference<RaidInstance> seen = SEEN.get(player.getUUID());
            if (seen != null && seen.get() == raid) return;
            SEEN.put(player.getUUID(), new WeakReference<>(raid));
            leftovers(boss);
            MaxRaids.giant(boss);
            Vec3 spot = MaxRaids.spacedSpot(boss, player.position());
            Vec3 f = new Vec3(boss.getX() - spot.x, 0, boss.getZ() - spot.z);
            f = f.lengthSqr() < 1e-6 ? new Vec3(0, 0, -1) : f.normalize();
            int order = Math.max(0, session.activePlayers().indexOf(player));
            Vec3 at = trainerSpot(spot, f, boss.position(), order);
            float yaw = (float) Math.toDegrees(Math.atan2(-f.x, f.z));
            player.teleportTo((ServerLevel) player.level(), at.x, at.y, at.z, yaw, 0f);
            PLACES.put(player.getUUID(), new Place(spot, f, order, boss.position(), drawnHalf(boss), raidId));
            MOVED.remove(player.getUUID());
            BattleHold.lock(player);
            HELD.put(player.getUUID(), false);

            RaidBoss raidBoss = raid.boss();
            ResourceLocation music = raidBoss == null ? null : raidBoss.getMusic();
            ServerPlayNetworking.send(player, new Intro(boss.getId(), music == null ? "" : music.toString(), spot.x, spot.y, spot.z,
                    boss.getX(), boss.getY(), boss.getZ(), 0, SvRaidIntroClient.END_FRAME, false));
            PENDING.put(player.getUUID(), new Pending(raidId, boss.getId(), tick + Math.round(TIMEOUT * 20)));
            RaidDenPlus.LOGGER.debug("Scarlet/Violet raid intro for {}: place {} in the line (the game's, at {}), boss {}",
                    player.getName().getString(), order, at, boss.getPokemon().getSpecies().getName());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start the raid intro for {}", player.getName().getString(), e);
        }
    }

    static final int LINE_SHOT = 402;

    public static void duel(ServerPlayer player, PokemonEntity boss, Vec3 spot, int order, UUID raid) {
        Vec3 f = new Vec3(boss.getX() - spot.x, 0, boss.getZ() - spot.z).normalize();
        Vec3 at = trainerSpot(spot, f, boss.position(), order);
        player.teleportTo((ServerLevel) player.level(), at.x, at.y, at.z, faceYaw(spot, boss.position()), 0f);
        HALVES.remove(BlockPos.containing(boss.position()).asLong());
        PLACES.put(player.getUUID(), new Place(spot, f, order, boss.position(), drawnHalf(boss), raid));
        MOVED.remove(player.getUUID());
        BattleHold.lock(player);
        HELD.put(player.getUUID(), false);
        ServerPlayNetworking.send(player, new Intro(boss.getId(), "", spot.x, spot.y, spot.z, boss.getX(), boss.getY(), boss.getZ(),
                LINE_SHOT, SvRaidIntroClient.END_FRAME, false));
        PENDING.put(player.getUUID(), new Pending(raid, boss.getId(), tick + Math.round(TIMEOUT * 20)));
    }

    public static void letGo(ServerPlayer player) {
        UUID id = player.getUUID();
        PENDING.remove(id);
        TEAM_CRIES.remove(id);
        Place place = PLACES.remove(id);
        if (place != null) RAIDS_MOVED.remove(place.raid());
        MOVED.remove(id);
        BATTLE_FROM.remove(id);
        BATTLE_SEEN.remove(id);
        if (HELD.remove(id) != null) BattleHold.unlock(player);
    }

    public static void lead(ServerPlayer player, UUID pokemon) {
        LEAD.put(player.getUUID(), pokemon);
    }

    private static void step(ServerPlayer player, int step) {
        Pending p = PENDING.get(player.getUUID());
        if (step == LINE) {
            sendLine(player);
            return;
        }
        if (step == POKES) {
            if (HELD.containsKey(player.getUUID())) moveToBattle(player, "the intro's Pokémon close-ups");
            return;
        }
        if (p == null) return;
        if (step == BEGAN && MegaRaids.duelling(player)) {
            float before = LINE_SHOT / 60f;
            p.startAt = tick + Math.round((BEGAN_TIMEOUT - before) * 20);
            TEAM_CRIES.put(player.getUUID(), new TeamCry(tick + Math.round((TEAM_CRY - before) * 20), p.boss));
        } else if (step == BEGAN) {
            boolean max = MaxRaids.isMaxDen(player.level(), player.position());
            float later = max ? MAX_LATER : 0;
            p.cryAt = tick + Math.round((max ? MAX_ROAR / 60f : CRY) * 20);
            p.startAt = tick + Math.round((BEGAN_TIMEOUT + later) * 20);
            TEAM_CRIES.put(player.getUUID(), new TeamCry(tick + Math.round((TEAM_CRY + later) * 20), p.boss));
            TERA.put(player.getUUID(), new long[]{tick, p.boss, 0, 0});
        } else if (step == BREAK) {
            long[] t = TERA.get(player.getUUID());
            if (t != null) t[3] = 1;
        } else if (step == GO) {
            p.startAt = tick;
        }
    }

    private static void sendLine(ServerPlayer player) {
        Place place = PLACES.get(player.getUUID());
        Vec3 centre = place != null ? place.spot() : player.position();
        List<Integer> ids = new ArrayList<>();
        AABB box = new AABB(centre, centre).inflate(16, 6, 16);
        for (ServerPlayer other : ((ServerLevel) player.level()).players()) {
            if (!box.contains(other.position())) continue;
            ids.add(other.getId());
        }
        for (HelperNpc helper : player.level().getEntitiesOfClass(HelperNpc.class, box, t -> SvRaidHelpers.KIND.equals(t.kind()))) {
            ids.add(helper.getId());
        }
        if (ServerPlayNetworking.canSend(player, Line.TYPE)) ServerPlayNetworking.send(player, new Line(ids));
    }

    private static void tick(MinecraftServer server) {
        tick++;
        if (!ARRIVING.isEmpty()) {
            for (Map.Entry<UUID, Long> e : List.copyOf(ARRIVING.entrySet())) {
                ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
                if (player == null || RaidJoinHelper.getParticipant(player) == null) {
                    ARRIVING.remove(e.getKey());
                } else if (SvRaidAccess.raidOf(player) != null) {
                    ARRIVING.remove(e.getKey());
                    arrived(player);
                } else if (tick > e.getValue()) {
                    ARRIVING.remove(e.getKey());
                    RaidDenPlus.LOGGER.warn("{}'s raid boss didn't come out within {} s, skipping the raid intro",
                            player.getName().getString(), ARRIVE_WAIT / 20);
                    handoffOff(List.of(player));
                }
            }
        }
        if (!LATER.isEmpty()) {
            for (Later later : List.copyOf(LATER)) {
                if (tick < later.at()) continue;
                LATER.remove(later);
                try {
                    later.job().run();
                } catch (RuntimeException e) {
                    RaidDenPlus.LOGGER.warn("A delayed raid battle start failed", e);
                }
            }
        }
        if (!STANDING.isEmpty()) {
            STANDING.removeIf(e -> {
                if (!e.isRemoved() && e.getBattleId() != null && BattleRegistry.getBattle(e.getBattleId()) != null) return false;
                if (!e.isRemoved()) e.setNoAi(false);
                return true;
            });
        }
        if (!HELD.isEmpty()) {
            HELD.entrySet().removeIf(e -> {
                ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
                if (player == null) return true;
                boolean battling = BattleRegistry.getBattleByParticipatingPlayer(player) != null;
                boolean inDen = (SvRaidDens.isOurs(player.level(), player.position()) || MegaRaids.duelling(player))
                        && player.level().dimension().location().toString().equals("cobblemonraiddens:raid_dimension");
                if (battling && !e.getValue()) BATTLE_FROM.put(e.getKey(), tick);
                if (battling) e.setValue(true);
                if (inDen && battling) {
                    placePokemon(player, BattleRegistry.getBattleByParticipatingPlayer(player));
                    Long from = BATTLE_FROM.get(e.getKey());
                    if (from != null && tick - from > MOVE_LATE) moveToBattle(player, "no word from the intro");
                }
                if (battling) BATTLE_SEEN.put(e.getKey(), tick);
                if (inDen && !battling && e.getValue() && (SvRaidTimer.reviving(player)
                        || tick - BATTLE_SEEN.getOrDefault(e.getKey(), -100L) < REJOIN && SvRaidTimer.goesOn(player)))
                    return false;
                if (inDen && (battling || !e.getValue() && PENDING.containsKey(e.getKey()))) return false;
                Place place = PLACES.remove(e.getKey());
                if (place != null) RAIDS_MOVED.remove(place.raid());
                MOVED.remove(e.getKey());
                BATTLE_FROM.remove(e.getKey());
                BATTLE_SEEN.remove(e.getKey());
                BattleHold.unlock(player);
                RaidDenPlus.LOGGER.debug("Scarlet/Violet raid: {} let go ({})", player.getName().getString(),
                        inDen ? "battle over" : "left the den");
                return true;
            });
        }
        if (!TERA.isEmpty()) {
            TERA.entrySet().removeIf(e -> {
                ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
                long[] t = e.getValue();
                if (player == null || !(player.level().getEntity((int) t[1]) instanceof PokemonEntity boss)) return true;
                return tera(boss, t, tick - t[0]);
            });
        }
        if (!TEAM_CRIES.isEmpty()) {
            TEAM_CRIES.entrySet().removeIf(e -> {
                ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
                if (player == null) return true;
                if (tick < e.getValue().at()) return false;
                Entity boss = player.level().getEntity(e.getValue().boss());
                AABB den = (boss == null ? player : boss).getBoundingBox().inflate(TEAM_REACH, 16, TEAM_REACH);
                for (PokemonEntity mon : player.level().getEntitiesOfClass(PokemonEntity.class, den)) {
                    if (mon.getId() == e.getValue().boss() || mon.isRemoved()) continue;
                    new PlayPosableAnimationPacket(mon.getId(), Set.of("cry"), List.of()).sendToPlayer(player);
                }
                return true;
            });
        }
        if (PENDING.isEmpty()) return;
        PENDING.entrySet().removeIf(e -> {
            ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
            Pending p = e.getValue();
            if (player == null) return true;
            if (p.cryAt >= 0 && tick >= p.cryAt) {
                p.cryAt = -1;
                Entity boss = player.level().getEntity(p.boss);
                if (boss instanceof PokemonEntity) {
                    new PlayPosableAnimationPacket(boss.getId(), Set.of("cry"), List.of()).sendToPlayer(player);
                }
            }
            if (tick < p.startAt) return false;
            start(player, p);
            return true;
        });
    }

    private static void failed(ServerPlayer player) {
        if (!MegaRaids.duelFailed(player)) SvRaidTimer.failedStart(player);
    }

    private static void start(ServerPlayer player, Pending p) {
        if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) return;
        Pokemon lead = null;
        UUID picked = LEAD.remove(player.getUUID());
        for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
            if (pokemon != null && !pokemon.isFainted() && pokemon.getUuid().equals(picked)) lead = pokemon;
        }
        if (lead == null) {
            for (Pokemon pokemon : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                if (pokemon != null && !pokemon.isFainted() && !LevelCap.above(pokemon)) {
                    lead = pokemon;
                    break;
                }
            }
        }
        if (lead == null) {
            RaidDenPlus.LOGGER.debug("Scarlet/Violet raid intro for {}: no Pokémon able to fight; sent home", player.getName().getString());
            failed(player);
            return;
        }
        try {
            PokemonBattle battle = challengeOnce(player, p, lead);
            if (battle == null) {
                String why = refusal(player, p, lead, true);
                RaidDenPlus.LOGGER.debug("Scarlet/Violet raid intro for {}: refused by Raid Dens ({}); trying once more",
                        player.getName().getString(), why);
                battle = challengeOnce(player, p, lead);
                if (battle == null) {
                    RaidDenPlus.LOGGER.debug(
                            "Scarlet/Violet raid intro for {}: refused again ({}); started through Raid Dens' battle builder",
                            player.getName().getString(), refusal(player, p, lead, false));
                    battle = startDirect(player, p, lead);
                }
                if (battle == null) {
                    RaidDenPlus.LOGGER.debug(
                            "Scarlet/Violet raid intro for {}: Raid Dens' builder refused too (its errors are in the player's chat); sent home",
                            player.getName().getString());
                    failed(player);
                }
            }
            RaidDenPlus.LOGGER.debug("Scarlet/Violet raid intro for {}: battle {}, led by {}{}", player.getName().getString(),
                    battle != null ? "started" : "refused by Raid Dens", lead.getSpecies().getName(),
                    lead.getUuid().equals(picked) ? " (their raid lobby pick)" : "");
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start {}'s raid battle; sending them home", player.getName().getString(), e);
            failed(player);
        }
    }

    private static boolean challenging;

    public static boolean challenging() {
        return challenging;
    }

    private static @Nullable PokemonBattle challengeOnce(ServerPlayer player, Pending p, Pokemon lead) {
        RaidChallengePacket packet = new RaidChallengePacket(p.boss, lead.getUuid());
        Entity boss = player.level().getEntity(p.boss);
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        float head = player.getYHeadRot();
        if (boss != null) {
            Vec3 to = boss.getBoundingBox().getCenter().subtract(player.getEyePosition());
            player.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
            player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z))));
        }
        challenging = true;
        try {
            packet.handle(player);
        } finally {
            challenging = false;
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.setYHeadRot(head);
        }
        return BattleRegistry.getBattleByParticipatingPlayer(player);
    }

    private static @Nullable PokemonBattle startDirect(ServerPlayer player, Pending p, Pokemon lead) {
        if (!(player.level().getEntity(p.boss) instanceof PokemonEntity boss)) return null;
        RaidSession session = RaidHelper.ACTIVE_RAIDS.get(((IRaidAccessor) boss).crd_getRaidId());
        if (session == null) session = RaidHelper.ACTIVE_RAIDS.get(p.raid);
        RaidInstance raid = session == null ? null : session.getActive();
        if (raid == null) {
            RaidDenPlus.LOGGER.debug("Scarlet/Violet raid intro for {}: no running raid or raid boss for the builder",
                    player.getName().getString());
            return null;
        }
        RaidSession s = session;
        BattleStartResult result = RaidBuilder.build(player, boss, lead.getUuid(), session.boss(), raid.boss());
        result.ifSuccessful(battle -> {
            try {
                if (!s.isPlayerIn(player)) s.addPlayer(player);
                raid.addBattle(player, battle);
                RaidEvents.RAID_BATTLE_START.emit(new RaidBattleStartEvent(player, raid.boss(), battle));
            } catch (RuntimeException ex) {
                RaidDenPlus.LOGGER.warn("The raid battle started but Raid Dens' follow-up failed", ex);
            }
            return Unit.INSTANCE;
        });
        result.ifErrored(errors -> {
            RaidDenPlus.LOGGER.debug("Scarlet/Violet raid intro for {}: Raid Dens' builder refused: {}", player.getName().getString(),
                    errors);
            return Unit.INSTANCE;
        });
        return BattleRegistry.getBattleByParticipatingPlayer(player);
    }

    private static String refusal(ServerPlayer player, Pending p, Pokemon lead, boolean fix) {
        List<String> found = new ArrayList<>();
        Entity e = player.level().getEntity(p.boss);
        if (!(e instanceof PokemonEntity boss))
            return "the boss entity " + p.boss + " isn't here (" + (e == null ? "none" : e.getType().toShortString()) + ")";
        if (boss.getOwner() != null) return "the boss has an owner";
        IRaidAccessor raidBoss = (IRaidAccessor) boss;
        if (!raidBoss.crd_isRaidBoss()) found.add("not marked a raid boss");
        if (raidBoss.crd_getRaidState() == RaidState.FAILED) found.add("its raid state is FAILED");
        if (!RaidJoinHelper.isParticipating(player, false)) found.add("the player isn't counted as taking part (RaidJoinHelper)");
        UUID raidId = raidBoss.crd_getRaidId();
        RaidSession raid = raidId == null ? null : RaidHelper.ACTIVE_RAIDS.get(raidId);
        if (raid == null) {
            found.add("the boss's raid " + raidId + " isn't running (RaidHelper.ACTIVE_RAIDS has " + RaidHelper.ACTIVE_RAIDS.size() + ")");
            if (fix && RaidHelper.ACTIVE_RAIDS.containsKey(p.raid)) {
                raidBoss.crd_setRaidId(p.raid);
                found.add("given this raid's id " + p.raid);
            }
        } else if (raid.getActive() == null) {
            found.add("the raid's boss fight isn't running (RaidSession.getActive)");
        } else if (raid.hasFailed(player)) {
            found.add("the raid has the player as failed");
        }
        if (lead.isFainted()) found.add("the lead has fainted");
        float reach = Cobblemon.config.getBattleWildMaxDistance() * 4.0F;
        if (!PlayerExtensionsKt.canInteractWith(player, boss, reach)) {
            found.add("the player's look doesn't land on the boss first (" + Math.round(player.distanceTo(boss)) + " blocks off, reach "
                    + Math.round(reach) + "; something else on the look, or looking away)");
        }
        if (boss.getEntityData().get(PokemonEntity.getUNBATTLEABLE())) {
            found.add("the boss is marked unbattleable");
            if (fix) boss.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), false);
        }
        if (boss.isBusy()) {
            found.add("the boss is busy " + boss.getBusyLocks());
            if (fix) boss.getBusyLocks().clear();
        }
        if (boss.getBattleId() != null) {
            boolean live = BattleRegistry.getBattle(boss.getBattleId()) != null;
            found.add("the boss is in battle " + boss.getBattleId() + (live ? "" : " (gone)"));
            if (fix && !live) boss.setBattleId(null);
        }
        if (boss.getHealth() <= 0 || boss.isDeadOrDying()) found.add("the boss is down");
        if (PlayerExtensionsKt.isPartyBusy(player)) {
            for (Pokemon mine : Cobblemon.INSTANCE.getStorage().getParty(player)) {
                PokemonEntity out = mine == null ? null : mine.getEntity();
                if (out != null && out.isBusy()) {
                    found.add("their " + mine.getSpecies().getName() + " is busy " + out.getBusyLocks());
                    if (fix) mine.recall();
                }
            }
            if (found.stream().noneMatch(x -> x.startsWith("their "))) found.add("their party is busy");
        }
        return found.isEmpty() ? "every check passes: Raid Dens' battle builder refused (its errors go to the player's chat)"
                : String.join("; ", found);
    }

    private static final Map<String, int[]> BEATS = new LinkedHashMap<>();

    static {
        BEATS.put("handoff", new int[]{0, 170});
        BEATS.put("eye", new int[]{0, 160});
        BEATS.put("reveal", new int[]{140, 345});
        BEATS.put("pullback", new int[]{325, 410});
        BEATS.put("line", new int[]{395, 615});
        BEATS.put("pops", new int[]{600, 725});
        BEATS.put("final", new int[]{715, SvRaidIntroClient.END_FRAME});
        BEATS.put("opening", new int[]{0, 402});
        BEATS.put("all", new int[]{0, SvRaidIntroClient.END_FRAME});
    }

    private static int stageCommand(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        String beat = StringArgumentType.getString(context, "beat");
        int[] range = BEATS.get(beat);
        if (player == null || range == null) {
            context.getSource().sendFailure(Component.literal("Beats: " + String.join(", ", BEATS.keySet())));
            return 0;
        }
        PokemonEntity boss = null;
        for (PokemonEntity e : player.level().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(48, 16, 48))) {
            if (e.getOwnerUUID() != null || !SvRaidDens.isOurs(player.level(), e.position())) continue;
            if (boss == null || e.getBbHeight() > boss.getBbHeight()) boss = e;
        }
        if (boss == null) {
            context.getSource().sendFailure(Component.literal("No raid boss of our dens within 48 blocks."));
            return 0;
        }
        Place place = PLACES.get(player.getUUID());
        Vec3 spot = place != null ? place.spot() : new Vec3(boss.getX(), player.getY(), boss.getZ() + 14);
        Intro intro = new Intro(boss.getId(), "", spot.x, spot.y, spot.z, boss.getX(), boss.getY(), boss.getZ(), range[0], range[1], true);
        if (beat.equals("handoff")) {
            handoff(List.of(player), MaxRaids.isMaxDen(player.level(), player.position()), false, () -> {
            });
            LATER.add(new Later(tick + 80, () -> ServerPlayNetworking.send(player, intro)));
        } else {
            ServerPlayNetworking.send(player, intro);
        }
        context.getSource()
                .sendSuccess(() -> Component.literal("Playing the raid intro's " + beat + " (frames " + range[0] + " to " + range[1] + ")"),
                        false);
        RaidDenPlus.LOGGER.debug("Scarlet/Violet raid intro: dev preview {} for {}", beat, player.getName().getString());
        return 1;
    }
}
