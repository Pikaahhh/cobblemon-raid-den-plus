package dev.raiddenplus.maxmove;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.BoolArgumentType;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.*;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevClientCommands;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveFx.Cue;
import dev.raiddenplus.maxmove.MaxMoveFx.Move;
import dev.raiddenplus.maxmove.MaxMoveFx.Scene;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class MaxMovesClient {
    public record View(Vec3 position, float yaw, float pitch, double fov) {}

    static final class RunningMove {
        final MaxMoves.PlayPacket play;
        final Move move;
        final boolean isOld;
        final double length;
        private final long startedAt = System.nanoTime();
        private int nextCue;
        private int nextHurt;
        private boolean hasAttacked;
        private @Nullable Body userBody;
        private final Body[] targetBodies;
        private float userYaw;

        RunningMove(MaxMoves.PlayPacket play, Move move, boolean isOld, double length) {
            this.play = play;
            this.move = move;
            this.isOld = isOld;
            this.length = length;
            targetBodies = new Body[play.targetIds().length];
        }

        double getTime() { return (System.nanoTime() - startedAt) / 1e9; }
        boolean isFilming() { return play.withCamera() && getTime() <= length; }
    }

    // Cobblemon sends its own attack and hurt animations as well and the hurt one can come after the move
    private record SkippedAnimation(boolean isTarget, String moveId, long skipUntil, long moveEndsAt) {}

    static final List<RunningMove> RUNS = new ArrayList<>();
    private static final Map<Integer, SkippedAnimation> SKIPPED_ANIMATIONS = new HashMap<>();
    private static final Set<String> ATTACK_ANIMATIONS = Set.of("physical", "special", "status");
    private static final Set<String> HURT_ANIMATIONS = Set.of("recoil", "air_recoil", "hurt");
    private static final Set<String> UNKNOWN_SOUNDS = new HashSet<>();
    private static final double HEARING_RANGE = 64;
    private static final double NEARBY_RANGE = 48;

    private static boolean warnedAnimation;
    private static @Nullable CameraType cameraBefore;
    private static @Nullable View currentView;
    private static @Nullable Boolean lastToldOld;
    private static @Nullable MaxMoveStyle.WaitPacket longerWait;
    private static int ticksSinceRead;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MaxMoves.PlayPacket.TYPE,
                (payload, context) -> context.client().execute(() -> start(payload)));
        ClientPlayNetworking.registerGlobalReceiver(MaxMoveStyle.WaitPacket.TYPE,
                (payload, context) -> context.client().execute(() -> longerWait = payload));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.getConnection() != null) tellStyle();
            for (RunningMove run : List.copyOf(RUNS)) tick(run);
        });

        RaidRender.init();
        RaidRender.addCollector(false, MaxMoveRenderer::submit);
        if (DevBuild.isDevBuild()) DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("oldmaxmoves")
                .then(ClientCommandManager.argument("on", BoolArgumentType.bool()).executes(command -> {
                    RaidsConfig.useOldMaxMoveAnimations(BoolArgumentType.getBool(command, "on"));
                    command.getSource().sendFeedback(Component.literal("[oldmaxmoves] "
                            + (RaidsConfig.useOldMaxMoveAnimations() ? "old" : "current")
                            + " animations from the next Max Move"));
                    return 1;
                }))));

        LeftWorld.onLeave(() -> {
            RUNS.clear();
            SKIPPED_ANIMATIONS.clear();
            MaxMoveReach.clear();
            MaxDenSpot.clear();
            MegaDenSpot.clear();
            lastToldOld = null;
            longerWait = null;
            restoreCamera();
        });
        CutsceneFov.register("max move", CutsceneFov.BASE_ORDER - 6, game -> currentView == null ? CutsceneFov.OFF : currentView.fov);
    }

    // The setting's off by default so the server only needs to know when it's on or changes
    private static void tellStyle() {
        if (++ticksSinceRead >= 40) {
            ticksSinceRead = 0;
            RaidsConfig.reloadIfChanged();
        }
        boolean usesOld = RaidsConfig.useOldMaxMoveAnimations();
        if (lastToldOld != null && lastToldOld == usesOld || !ClientPlayNetworking.canSend(MaxMoveStyle.StylePacket.TYPE)) return;
        if (lastToldOld != null || usesOld) ClientPlayNetworking.send(new MaxMoveStyle.StylePacket(usesOld));
        lastToldOld = usesOld;
    }

    private static @Nullable Entity getEntity(int id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        return mc.level.getEntity(id);
    }

    private static void start(MaxMoves.PlayPacket play) {
        boolean usesOld = RaidsConfig.useOldMaxMoveAnimations();
        Move move = MaxMoveList.findMove(play.move(), usesOld);
        Entity user = getEntity(play.userId());
        if (move == null || user == null) return;

        for (RunningMove run : List.copyOf(RUNS)) if (run.play.userId() == play.userId()) stop(run);
        boolean hasLongerWait = longerWait != null && longerWait.token() == play.token();
        double length;
        if (hasLongerWait) length = Math.max(move.length, Math.min(move.length + 3, longerWait.seconds()));
        else length = move.length;
        RunningMove run = new RunningMove(play, move, usesOld, length);
        RUNS.add(run);
        if (play.inBattle()) {
            SKIPPED_ANIMATIONS.values().removeIf(held -> held.skipUntil < System.nanoTime());
            SKIPPED_ANIMATIONS.put(play.userId(), new SkippedAnimation(false, move.id, getNanoTimeIn(length + 0.5), 0));
            if (play.landed()) {
                for (int id : play.targetIds()) {
                    SKIPPED_ANIMATIONS.put(id, new SkippedAnimation(true, move.id, getNanoTimeIn(length + 3), getNanoTimeIn(length + 0.1)));
                }
            }
        }

        Scene scene = createScene(run, 1, false);
        MaxMoveReach.startMeasuring(user, scene.forward[0], scene.forward[2], scene.user.height());
        for (int id : play.targetIds()) {
            Entity entity = getEntity(id);
            if (entity == null || id == play.userId()) continue;
            Body body = createBody(entity, 1, false);
            double dx = scene.user.x() - body.x(), dz = scene.user.z() - body.z();
            boolean isTooClose = dx * dx + dz * dz < 0.25;
            double awayX = dx;
            double awayZ = dz;
            if (isTooClose) {
                awayX = -scene.forward[0];
                awayZ = -scene.forward[2];
            }
            MaxMoveReach.startMeasuring(entity, awayX, awayZ, body.height());
        }
    }

    private static long getNanoTimeIn(double seconds) {
        return System.nanoTime() + Math.round(seconds * 1e9);
    }

    private static void stop(RunningMove run) {
        RUNS.remove(run);
        MaxMoveReach.forget(run.play.userId());
        for (int id : run.play.targetIds()) MaxMoveReach.forget(id);
    }

    private static void tick(RunningMove run) {
        double t = run.getTime();
        double[] hurts = run.move.flinchTimes;
        Cue[] cues = run.move.cues;
        if (!run.hasAttacked && t >= run.move.attackStart) {
            run.hasAttacked = true;
            String anim = run.play.animation();
            if (anim.equals("status")) playAnimation(run.play.userId(), anim);
            else playAnimation(run.play.userId(), anim, anim.equals("special") ? "physical" : "special");
        }

        for (; run.nextHurt < hurts.length && hurts[run.nextHurt] <= t; run.nextHurt++) {
            if (run.play.landed()) for (int id : run.play.targetIds()) playAnimation(id, "recoil", "hurt");
        }
        for (; run.nextCue < cues.length && cues[run.nextCue].seconds() <= t; run.nextCue++) {
            Cue cue = cues[run.nextCue];
            if (cue.condition() == Cue.ALWAYS || cue.condition() == (run.play.landed() ? Cue.HIT : Cue.MISS)) playSound(run, cue.sound());
        }
        if (t > run.length + 0.05) stop(run);
    }

    public static boolean skipAnimation(int entityId, Set<String> animations) {
        SkippedAnimation held = SKIPPED_ANIMATIONS.get(entityId);
        long now = System.nanoTime();
        if (held == null || animations == null || now > held.skipUntil) return false;
        if (!held.isTarget) {
            return animations.stream().anyMatch(animation -> ATTACK_ANIMATIONS.contains(animation) || animation.equals(held.moveId));
        }
        if (animations.stream().noneMatch(HURT_ANIMATIONS::contains)) return false;
        if (now > held.moveEndsAt) SKIPPED_ANIMATIONS.remove(entityId);
        return true;
    }

    private static void playAnimation(int entityId, String... names) {
        if (!(getEntity(entityId) instanceof PosableEntity posable) || !(posable.getDelegate() instanceof PosableState state)
                || state.getCurrentModel() == null) return;
        for (String name : names) {
            try {
                if (state.getCurrentModel().getAnimation(state, name, state.getRuntime()) != null) {
                    state.addFirstAnimation(Set.of(name));
                    return;
                }
            } catch (RuntimeException e) {
                if (!warnedAnimation) RaidDenPlus.LOGGER.warn("Couldn't play animation {} for a Max Move", name, e);
                warnedAnimation = true;
            }
        }
    }

    private static void playSound(RunningMove run, String name) {
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation key = RaidDenPlus.id("max_move." + name);
        if (mc.getSoundManager().getSoundEvent(key) == null) {
            if (UNKNOWN_SOUNDS.add(name)) RaidDenPlus.LOGGER.warn("Max Move sound max_move.{} isn't registered", name);
            return;
        }
        float volume = 1;
        if (!run.play.withCamera()) {
            if (run.userBody == null || mc.player == null) return;
            double distance = mc.player.position().distanceTo(toVec3(run.userBody.atHeight(0.5)));
            volume = (float) Math.max(0, 1 - distance / HEARING_RANGE);
            if (volume <= 0.02f) return;
        }
        mc.getSoundManager().play(new SimpleSoundInstance(key, SoundSource.PLAYERS, volume, 1, RandomSource.create(), false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }

    static Scene createScene(RunningMove run, float partial, boolean withOthers) {
        MaxMoves.PlayPacket play = run.play;
        Entity userEntity = getEntity(play.userId());
        if (userEntity != null && !userEntity.isRemoved()) {
            run.userBody = createBody(userEntity, partial, true);
            run.userYaw = userEntity instanceof LivingEntity living ? living.yBodyRot : userEntity.getYRot();
        }

        for (int i = 0; i < run.targetBodies.length; i++) {
            Entity entity = getEntity(play.targetIds()[i]);
            if (entity != null && !entity.isRemoved()) run.targetBodies[i] = createBody(entity, partial, false);
        }
        Body aimSpot = new Body(play.x(), play.y(), play.z(), 1.5, 1.0);
        Body user = run.userBody == null ? aimSpot : run.userBody;
        Body[] targets;
        if (run.targetBodies.length == 0 && !run.move.id.equals("maxguard")) targets = new Body[]{aimSpot};
        else targets = Arrays.stream(run.targetBodies).filter(Objects::nonNull).toArray(Body[]::new);
        return new Scene(run.move.id, user, targets, withOthers ? getNearbyBodies(run, user, targets, partial) : new Body[0], play.landed(),
                play.token() * 7919L + play.userId(), run.userYaw);
    }

    private static Body[] getNearbyBodies(RunningMove run, Body user, Body[] targets, float partial) {
        Set<Integer> involvedIds = new HashSet<>(Set.of(run.play.userId()));
        for (int id : run.play.targetIds()) involvedIds.add(id);
        AABB box = getBoxAround(user);
        if (targets.length > 0) box = box.minmax(getBoxAround(targets[0]));
        return Minecraft.getInstance().level.getEntitiesOfClass(PokemonEntity.class, box).stream()
                .filter(entity -> !involvedIds.contains(entity.getId()) && !entity.isRemoved() && !entity.isInvisible())
                .map(entity -> createBody(entity, partial, false)).toArray(Body[]::new);
    }

    private static AABB getBoxAround(Body body) {
        return new AABB(toVec3(body.feet()), toVec3(body.atHeight(1))).inflate(NEARBY_RANGE);
    }

    private static Body createBody(Entity entity, float partial, boolean useModelSize) {
        Vec3 pos = entity.getPosition(partial);
        double height = Math.max(0.3, entity.getBbHeight()), width = Math.max(0.3, entity.getBbWidth());
        if (entity instanceof PokemonEntity pokemonEntity) {
            Pokemon pokemon = pokemonEntity.getPokemon();
            double scale = pokemon.getForm().getBaseScale() * pokemon.getScaleModifier();
            height = Math.max(height, pokemon.getForm().getHitbox().height() * scale);
            width = Math.max(width, pokemon.getForm().getHitbox().width() * scale);
        }
        double[] middle = {pos.x, pos.z};
        if (useModelSize) {
            double modelHeight = MaxMoveReach.getTop(entity.getId());
            if (modelHeight > 0.3) height = modelHeight;
            middle = MaxMoveReach.getMiddle(entity.getId(), pos.x, pos.z);
        }
        return new Body(middle[0], pos.y, middle[1], height, width, MaxMoveReach.getReach(entity.getId(), height));
    }

    public static boolean isFilming(int userId) {
        return RUNS.stream().anyMatch(run -> run.play.userId() == userId && run.isFilming());
    }

    public static boolean isCameraOn() { return currentView != null; }
    private static Vec3 toVec3(double[] xyz) { return new Vec3(xyz[0], xyz[1], xyz[2]); }

    public static @Nullable View updateView(float partial) {
        Minecraft mc = Minecraft.getInstance();
        RunningMove run = null;
        for (RunningMove other : RUNS) if (other.isFilming()) run = other;
        if (run == null || mc.level == null || mc.player == null) {
            restoreCamera();
            return null;
        }

        try {
            MaxMoveCam.aspectRatio = Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
            Scene scene = createScene(run, partial, true);
            MaxMoveCam.View view = MaxMoveCam.getView(run.move.shots, scene, run.getTime());
            Vec3 target = toVec3(view.lookAt());
            Vec3 eye = getClearEye(mc, scene, target, toVec3(view.eye()));
            Vec3 direction = target.subtract(eye);
            float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(direction.y,
                    Math.max(1e-6, Math.sqrt(direction.x * direction.x + direction.z * direction.z))));
            currentView = new View(eye, yaw, pitch, view.fov());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Max Move camera failed and was stopped", e);
            RUNS.remove(run);
            restoreCamera();
            return null;
        }

        if (cameraBefore == null) {
            cameraBefore = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        return currentView;
    }

    private static Vec3 getClearEye(Minecraft mc, Scene scene, Vec3 target, Vec3 eye) {
        Vec3 blockPos = findBlockBetween(mc, target, eye);
        if (blockPos == null) return eye;
        double[] targetXyz = {target.x, target.y, target.z};
        // Going over the top looks better than going closer
        for (double extraHeight : new double[]{0.5, 1.0, 2.0}) {
            Vec3 pos = toVec3(MaxMoveCam.moveOutOfBodies(new double[]{eye.x, eye.y + extraHeight, eye.z}, targetXyz, scene, true));
            if (findBlockBetween(mc, target, pos) == null) return pos;
        }
        Vec3 closerPos = blockPos.add(target.subtract(eye).normalize().scale(0.35));
        return toVec3(MaxMoveCam.moveOutOfBodies(new double[]{closerPos.x, closerPos.y, closerPos.z}, targetXyz, scene, false));
    }

    private static @Nullable Vec3 findBlockBetween(Minecraft mc, Vec3 target, Vec3 eye) {
        Vec3 direction = eye.subtract(target);
        double distance = direction.length();
        if (distance < 0.6) return null;
        Vec3 start = target.add(direction.scale(0.5 / distance));
        BlockHitResult hit = mc.level.clip(new ClipContext(start, eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(start) < 0.0025) return null;
        return hit.getLocation();
    }

    private static void restoreCamera() {
        if (cameraBefore != null) Minecraft.getInstance().options.setCameraType(cameraBefore);
        cameraBefore = null;
        currentView = null;
    }
}
