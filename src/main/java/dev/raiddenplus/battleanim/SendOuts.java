package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaFx;
import dev.raiddenplus.arena.DynamaxShow;
import dev.raiddenplus.compat.TeraCatchClient;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class SendOuts {
    private static final double TRAINER_WAIT_SECONDS = 1.0;
    private static final double DEFER_SECONDS = 2.0;
    private static final double SENDER_QUIET_SECONDS = 1.5;

    private static final class BallThrow {
        final PokemonClientDelegate delegate;
        final PokemonEntity pokemon;
        int trainerId = -1;
        double triedAt;
        double leavesHandAt;
        double flightSeconds;
        double releasesAt;
        PokeBall ball;
        BallPath path;
        boolean started;
        boolean released;
        boolean warnedStart;
        boolean warnedShown;

        BallThrow(PokemonClientDelegate delegate, PokemonEntity pokemon) {
            this.delegate = delegate;
            this.pokemon = pokemon;
        }
    }

    private record Deferred(Set<EntityDataAccessor<?>> updates, double since) {}

    private record Sender(PokemonEntity pokemon, double sentAt) {}

    private static final List<BallThrow> THROWS = new ArrayList<>();
    private static final Set<PokemonClientDelegate> RECALLS = new LinkedHashSet<>();
    private static final Map<PokemonClientDelegate, Deferred> DEFERRED = new IdentityHashMap<>();
    private static final Map<Integer, Sender> SENDERS = new HashMap<>();
    private static final Set<PokemonEntity> SEEN = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean replaying;

    public static boolean shouldHoldUpdate(PokemonClientDelegate delegate, EntityDataAccessor<?> data) {
        if (replaying) return false;

        // currentEntity is null until the Pokemon is in the world and getting it any other way crashes
        PokemonEntity pokemon = delegate.currentEntity;
        if (data == PokemonEntity.getASPECTS()) return pokemon != null && DynamaxShow.holdAspects(pokemon);
        boolean isTarget = data == PokemonEntity.getPHASING_TARGET_ID();
        if (!isTarget && data != PokemonEntity.getBEAM_MODE()) return false;
        if (pokemon == null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || !BattleTrainers.isInRaidDen(mc.level)) return false;
            DEFERRED.computeIfAbsent(delegate, k -> new Deferred(new HashSet<>(), BattleAnims.now())).updates.add(data);
            return true;
        }

        Deferred waiting = DEFERRED.get(delegate);
        if (waiting != null) {
            waiting.updates.add(data);
            return true;
        }
        if (TeraCatchClient.isTarget(pokemon)) return false;
        BallThrow throwing = findThrow(pokemon);
        if (isTarget) return throwing != null && throwing.started && getTargetId(pokemon) == -1;
        if (getBeamMode(pokemon) == 3) {
            THROWS.remove(throwing);
            RECALLS.add(delegate);
            return false;
        }

        if (throwing != null) return true;
        if (!canThrow(delegate, pokemon)) return false;
        holdSendOut(delegate, pokemon);
        return true;
    }

    static int getBeamMode(PokemonEntity pokemon) {
        return pokemon.getEntityData().get(PokemonEntity.getBEAM_MODE());
    }

    private static int getTargetId(PokemonEntity pokemon) {
        return pokemon.getEntityData().get(PokemonEntity.getPHASING_TARGET_ID());
    }

    private static @Nullable BallThrow findThrow(PokemonEntity pokemon) {
        for (BallThrow throwing : THROWS) if (throwing.pokemon == pokemon) return throwing;
        return null;
    }

    private static boolean canThrow(PokemonClientDelegate delegate, PokemonEntity pokemon) {
        return getBeamMode(pokemon) == 1 && delegate.getBallDone() && !SEEN.contains(pokemon) && BattleTrainers.isInRaidDen(pokemon);
    }

    private static void holdSendOut(PokemonClientDelegate delegate, PokemonEntity pokemon) {
        SEEN.add(pokemon);
        delegate.setActiveSendoutScale(0f);
        pokemon.setInvisible(true);
        pokemon.setSilent(true);
        THROWS.add(new BallThrow(delegate, pokemon));
        Sender sender = new Sender(pokemon, BattleAnims.now());
        if (getTargetId(pokemon) >= 0) SENDERS.put(getTargetId(pokemon), sender);
        Minecraft mc = Minecraft.getInstance();
        Player owner;
        if (pokemon.getOwnerUUID() == null || mc.level == null) owner = null;
        else owner = mc.level.getPlayerByUUID(pokemon.getOwnerUUID());
        if (owner != null) SENDERS.put(owner.getId(), sender);
    }

    static boolean isHeld(PokemonEntity pokemon) { return findThrow(pokemon) != null; }

    // In singleplayer this also gets called for server entities on another thread
    public static boolean isBeamHeld(PokemonEntity pokemon) {
        return !THROWS.isEmpty() && pokemon.level().isClientSide() && isHeld(pokemon);
    }

    public static boolean drawsFlight(PokemonEntity pokemon) {
        BallThrow throwing = findThrow(pokemon);
        return throwing != null && throwing.started;
    }

    static boolean expectsThrow(LivingEntity trainer) {
        int id = trainer.getId();
        Sender sender = SENDERS.get(id);
        if (sender != null && BattleAnims.now() - sender.sentAt < SENDER_QUIET_SECONDS && !sender.pokemon.isRemoved()
                && (sender.pokemon.getBattleId() != null || sender.pokemon.isBattling())) {
            return true;
        }
        for (BallThrow throwing : THROWS) {
            if (throwing.trainerId == id) return true;
            if (!throwing.started && (getTargetId(throwing.pokemon) == id
                    || trainer instanceof Player && trainer.getUUID().equals(throwing.pokemon.getOwnerUUID()))) {
                return true;
            }
        }
        return false;
    }

    static void replayUpdates(PokemonClientDelegate delegate, EntityDataAccessor<?>... updates) {
        replaying = true;
        try {
            for (EntityDataAccessor<?> update : updates) delegate.onSyncedDataUpdated(update);
        } finally {
            replaying = false;
        }
    }

    static void clear() {
        THROWS.clear();
        RECALLS.clear();
        DEFERRED.clear();
        SENDERS.clear();
        // Entity ids start over in a new world
        SEEN.removeIf(pokemon -> pokemon.level() != Minecraft.getInstance().level);
    }

    static void tick(Minecraft mc) {
        if (mc.level == null) return;

        double now = BattleAnims.now();
        for (PokemonClientDelegate delegate : new ArrayList<>(DEFERRED.keySet())) {
            PokemonEntity pokemon = delegate.currentEntity;
            boolean timedOut = now - DEFERRED.get(delegate).since > DEFER_SECONDS;
            if (pokemon == null && !timedOut) continue;
            Set<EntityDataAccessor<?>> updates = DEFERRED.remove(delegate).updates;
            if (pokemon == null) {
                RaidDenPlus.LOGGER.warn("Dropped a held beam update because its Pokemon wasn't attached within {} s", DEFER_SECONDS);
            } else if (!pokemon.isRemoved()) {
                if (canThrow(delegate, pokemon)) holdSendOut(delegate, pokemon);
                else replayUpdates(delegate, updates.toArray(new EntityDataAccessor<?>[0]));
            }
        }
        SENDERS.values().removeIf(sender -> now - sender.sentAt > SENDER_QUIET_SECONDS);
        for (BallThrow throwing : THROWS) if (!throwing.released && !throwing.pokemon.isRemoved()) keepHidden(throwing);
    }

    private static void keepHidden(BallThrow throwing) {
        String name = throwing.pokemon.getPokemon().getSpecies().getName();
        if (!throwing.delegate.getBallDone() && !throwing.warnedStart) {
            throwing.warnedStart = true;
            RaidDenPlus.LOGGER.warn("Cobblemon's send-out of {} started while the battle throw was still holding it", name);
        }

        float scale = throwing.delegate.getActiveSendoutScale();
        if (!throwing.pokemon.isInvisible() || scale > 0f) {
            if (!throwing.warnedShown) {
                RaidDenPlus.LOGGER.warn("Something showed {} before the battle throw released it (invisible {}, scale {}); hiding it again",
                        name, throwing.pokemon.isInvisible(), String.format(Locale.ROOT, "%.2f", scale));
            }
            throwing.warnedShown = true;
            throwing.pokemon.setInvisible(true);
            throwing.delegate.setActiveSendoutScale(0f);
        }
        throwing.pokemon.setSilent(true);
    }

    static void update(double now, float partialTick) {
        Player player = Minecraft.getInstance().player;
        Comparator<BallThrow> ownLast = Comparator.comparing(throwing -> player != null
                && player.getId() == (throwing.trainerId >= 0 ? throwing.trainerId : getTargetId(throwing.pokemon)));
        for (BallThrow throwing : THROWS.stream().filter(throwing -> !throwing.started).sorted(ownLast).toList()) {
            startThrow(throwing, now, partialTick);
        }
        THROWS.removeIf(throwing -> throwing.pokemon.isRemoved());
        List<PokemonClientDelegate> recalls = List.copyOf(RECALLS);
        RECALLS.clear();
        for (PokemonClientDelegate delegate : recalls) startRecall(delegate.currentEntity, now, partialTick);
        for (BallThrow throwing : List.copyOf(THROWS)) {
            if (throwing.started && updateThrow(throwing, now, partialTick)) THROWS.remove(throwing);
        }
    }

    private static @Nullable Entity findTrainer(BallThrow throwing) {
        Entity entity = BattleAnims.getEntity(throwing.trainerId);
        if (entity == null) entity = BattleAnims.getEntity(getTargetId(throwing.pokemon));
        if (entity == null && throwing.pokemon.getOwnerUUID() != null) {
            entity = Minecraft.getInstance().level.getPlayerByUUID(throwing.pokemon.getOwnerUUID());
        }
        if (entity != null) throwing.trainerId = entity.getId();
        return entity;
    }

    private static void startThrow(BallThrow thrown, double now, float partialTick) {
        if (thrown.pokemon.isRemoved()) return;

        Entity trainer = findTrainer(thrown);
        if (thrown.triedAt == 0) thrown.triedAt = now;
        if (trainer == null && now - thrown.triedAt < TRAINER_WAIT_SECONDS) return;
        if (!BattleAnims.canAnimate(trainer, thrown.pokemon)) {
            THROWS.remove(thrown);
            replayUpdates(thrown.delegate, PokemonEntity.getBEAM_MODE());
            if (trainer != null && BattleAnims.isInBattle(trainer.getId())) SendOutFx.watch(thrown.pokemon);
            return;
        }

        thrown.leavesHandAt = now + BattleMotions.THROW_RELEASE;
        boolean sharesThrow = false;
        for (BallThrow other : THROWS) {
            if (other.trainerId != thrown.trainerId || !other.started || other.released) continue;
            thrown.leavesHandAt = other.leavesHandAt;
            sharesThrow = true;
        }

        if (!sharesThrow) BattleAnims.startBallAct(BattleMotions.THROW, (LivingEntity) trainer, thrown.pokemon, now, partialTick);
        thrown.ball = thrown.pokemon.getExposedBall();
        thrown.flightSeconds = BallPath.getFlightSeconds(Math.hypot(thrown.pokemon.getX() - trainer.getX(),
                thrown.pokemon.getZ() - trainer.getZ()));
        thrown.releasesAt = thrown.leavesHandAt + Math.max(0, thrown.flightSeconds - BattleMotions.FLIGHT_SECONDS);
        thrown.started = true;
    }

    private static void startRecall(PokemonEntity pokemon, double now, float partialTick) {
        if (pokemon.isRemoved()) return;
        Entity trainer = BattleAnims.getEntity(getTargetId(pokemon));
        boolean ours = BattleAnims.canAnimate(trainer, pokemon);
        RecallBeams.startWatching(pokemon, trainer, ours);
        if (ours) BattleAnims.startBallAct(BattleMotions.RECALL, (LivingEntity) trainer, pokemon, now, partialTick);
    }

    private static boolean updateThrow(BallThrow throwing, double now, float partialTick) {
        if (throwing.path == null && now >= throwing.leavesHandAt) {
            Vec3 hand = BattleAnims.getBallInHandAt(throwing.trainerId, throwing.leavesHandAt, partialTick);
            throwing.path = new BallPath(hand != null ? hand : throwing.pokemon.position().add(0, 0.5, 0), throwing.pokemon.position(),
                    throwing.flightSeconds - (now - throwing.leavesHandAt));
        }

        if (!throwing.released && now >= throwing.releasesAt) {
            throwing.released = true;
            if (throwing.delegate.getPhaseTarget() == null) throwing.delegate.setPhaseTarget(throwing.trainerId);
            replayUpdates(throwing.delegate, PokemonEntity.getBEAM_MODE());
            throwing.delegate.setSendOutPosition(throwing.path.getEnd());
            throwing.delegate.setSendOutOffset(Vec3.ZERO);
        }

        if (!throwing.released) return false;

        // Cobblemon's ball doesn't always open, so give up after a while
        double openSeconds = SendOutFx.MIN_OPEN_SECONDS;
        if (!throwing.delegate.getBallDone()) openSeconds = BattleMotions.FLIGHT_SECONDS + 1.0;
        if (now < throwing.releasesAt + openSeconds) return false;
        SendOutFx.play(throwing.pokemon, throwing.path.getEnd());
        return true;
    }

    static void draw(WorldRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || THROWS.stream().noneMatch(throwing -> throwing.started)) return;
        double now = BattleAnims.now();
        float partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
        for (BallThrow throwing : THROWS) {
            double time = now - throwing.leavesHandAt;
            if (throwing.path == null || throwing.ball == null || throwing.pokemon.isRemoved()
                    || throwing.released && throwing.delegate.getBallDone()) {
                continue;
            }
            if (time < 0 || time > throwing.path.flightSeconds + 0.3) continue;
            BattleBall.drawInWorld(mc.renderBuffers().bufferSource(), context.camera().getPosition(), throwing.ball,
                    throwing.path.getPosition(time), BallPath.SIZE, partialTick, false);
        }
        ArenaFx.markDrawn();
    }
}
