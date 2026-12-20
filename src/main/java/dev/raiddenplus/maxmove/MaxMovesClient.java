package dev.raiddenplus.maxmove;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.PosableEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.brigadier.arguments.BoolArgumentType;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxDenSpot;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.config.RaidsConfig;
import dev.raiddenplus.dev.DevClientCommands;
import dev.raiddenplus.look.CutsceneFov;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Client side of the Max Move effects (MaxMoves sends Play). Each move playing is a Run, drawn in the world every frame
 * (MaxMoveRenderer) on the user and targets wherever they are. Its sounds play on their frames: unpositioned for the battle's own
 * players, from the user for onlookers. Which animation a move has is this player's own choice, read as it starts (MaxMoveStyle).
 * <p>For the battle's players the camera follows the move's shots (MaxMoveCam, through look.mixin.RaidCameraMixin). The game stays
 * in first person meanwhile, so the player isn't drawn, and the hand is hidden (mixin.MaxMoveHandMixin).
 * <p>The user plays its attack animation on the launch beat, and each struck target "recoil" or "hurt" on the hit and shock beats.
 * In a battle Cobblemon's own copies are dropped (mixin.MaxMoveAnimMixin), because they would land off the beat.
 * <p>Sizes are the drawn ones, scale and Dynamax included, and MaxMoveReach measures how far a model reaches forward, so a charge
 * sits in front of it rather than inside it.
 */
public final class MaxMovesClient {
    public record View(Vec3 position, float yaw, float pitch, double fov) {
    }

    static final class Run {
        final MaxMoves.Play play;
        final MaxMoveFx.Move move;
        /**
         * Whether it is one of the old animations, and how long it is held: the move's length, or longer with the battle
         * (MaxMoveStyle).
         */
        final boolean old;
        final double length;
        final long start = System.nanoTime();
        final long seed;
        final String who;
        int beat, cue, hurt;
        boolean attacked;
        /** The last shot whose camera had to be moved out of a Pokémon, so it is logged once per shot. */
        int keptOut = -1;
        /** The last shot pulled back to keep its giant whole, so it is logged once per shot. */
        int fitted = -1;
        MaxMoveFx.Body lastUser;
        MaxMoveFx.Body[] lastTargets;
        float lastYaw;

        Run(MaxMoves.Play play, MaxMoveFx.Move move, boolean old, double length, String who) {
            this.play = play;
            this.move = move;
            this.old = old;
            this.length = length;
            this.who = who;
            this.seed = play.token() * 7919L + play.user();
        }

        double t() {
            return (System.nanoTime() - start) / 1e9;
        }
    }

    /** How far away an onlooker can still hear a Max Move, in blocks. */
    static final double HEARD = 64;
    /** How far round the user and its first target other Pokémon are kept clear of by the camera, in blocks. */
    static final double NEAR = 48;
    static final List<Run> RUNS = new ArrayList<>();
    private static final Set<String> UNKNOWN = new HashSet<>();
    private static boolean warnedAnimation;
    private static @Nullable CameraType before;
    private static @Nullable View last;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MaxMoves.Play.TYPE, (payload, context) -> context.client().execute(() -> start(payload)));
        ClientPlayNetworking.registerGlobalReceiver(MaxMoveStyle.Wait.TYPE, (payload, context) -> context.client().execute(() -> wait = payload));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            style();
            tick();
        });
        RaidRender.init();
        RaidRender.collect(false, MaxMoveRenderer::submit);
        DevClientCommands.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("oldmaxmoves")
                .then(ClientCommandManager.argument("on", BoolArgumentType.bool()).executes(c -> {
                    RaidsConfig.useOldMaxMoveAnimations(BoolArgumentType.getBool(c, "on"));
                    c.getSource().sendFeedback(Component.literal("[oldmaxmoves] " + (RaidsConfig.useOldMaxMoveAnimations() ? "old" : "current") + " animations from the next Max Move"));
                    return 1;
                }))));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            RUNS.clear();
            HELD.clear();
            MaxMoveReach.clear();
            MaxDenSpot.clear();
            told = null;
            wait = null;
            release("disconnected");
        });
        CutsceneFov.register("max move", CutsceneFov.ORDER_OTHER - 6, game -> last == null ? CutsceneFov.OFF : last.fov);
    }

    /** The choice the server was last told, or null when it hasn't been. */
    private static @Nullable Boolean told;
    /** The last move the battle waits longer for than this player's own animation. */
    private static @Nullable MaxMoveStyle.Wait wait;
    private static int sinceRead;

    /** Checks the config for a change every so often, and tells the server this player's choice when it doesn't know it. */
    private static void style() {
        if (Minecraft.getInstance().getConnection() == null) return;
        if (++sinceRead >= 40) {
            sinceRead = 0;
            RaidsConfig.reread();
        }
        boolean old = RaidsConfig.useOldMaxMoveAnimations();
        if (told != null && told == old || !ClientPlayNetworking.canSend(MaxMoveStyle.Told.TYPE)) return;
        // the server assumes the current ones until told
        if (told != null || old) ClientPlayNetworking.send(new MaxMoveStyle.Told(old));
        told = old;
    }

    private static void start(MaxMoves.Play play) {
        Minecraft mc = Minecraft.getInstance();
        boolean old = RaidsConfig.useOldMaxMoveAnimations();
        MaxMoveFx.Move m = MaxMoveStyle.of(play.move(), old);
        if (mc.level == null || m == null) return;
        Entity user = mc.level.getEntity(play.user());
        if (user == null) {
            RaidDenPlus.LOGGER.debug("{}: user not loaded on this client, not shown", m.name);
            return;
        }
        RUNS.removeIf(r -> {
            boolean same = r.play.user() == play.user();
            if (same) {
                RaidDenPlus.LOGGER.debug("{}: stopped at {} s for the next one", r.move.name, f(r.t()));
                unwatch(r);
            }
            return same;
        });
        double length = wait != null && wait.token() == play.token() ? Math.max(m.length, Math.min(m.length + 3, wait.seconds())) : m.length;
        Run r = new Run(play, m, old, length, user.getName().getString());
        RUNS.add(r);
        if (play.battle()) {
            HELD.removeIf(h -> h.entity == play.user() || h.until < System.nanoTime());
            HELD.add(new Held(play.user(), false, m, System.nanoTime() + Math.round((length + USER_HELD) * 1e9), 0));
            if (play.hit())
                for (int id : play.targets()) {
                    HELD.removeIf(h -> h.entity == id);
                    HELD.add(new Held(id, true, m, System.nanoTime() + Math.round((length + TARGET_HELD) * 1e9), System.nanoTime() + Math.round((length + 0.1) * 1e9)));
                }
        }
        MaxMoveFx.Scene s = scene(r, 1f);
        // measure the user's front towards its target and each target's front towards the user (MaxMoveReach)
        MaxMoveReach.watch(user, s.fwd[0], s.fwd[2], s.user.h(), s.user.w() * 0.5);
        for (int id : play.targets()) {
            Entity e = mc.level.getEntity(id);
            if (e == null || id == play.user()) continue;
            MaxMoveFx.Body b = body(e, 1f);
            double dx = s.user.x() - b.x(), dz = s.user.z() - b.z();
            if (dx * dx + dz * dz < 0.25) {
                dx = -s.fwd[0];
                dz = -s.fwd[2];
            }
            MaxMoveReach.watch(e, dx, dz, b.h(), b.w() * 0.5);
        }
        RaidDenPlus.LOGGER.debug("{} by {} on {} target(s) started ({}{}{}; user {} tall, target {} tall and {} away; ku {}, kt {}; {} s)", m.name, r.who,
                play.targets().length, play.hit() ? "landed" : "missed or failed", play.camera() ? ", with camera" : "", old ? ", old animation" : "", f(s.user.h()), f(s.target().h()), f(s.dist),
                f(s.ku()), f(s.kt()), f(length));
    }

    private static void tick() {
        if (RUNS.isEmpty()) return;
        for (Run r : new ArrayList<>(RUNS)) {
            double t = r.t();
            MaxMoveFx.Beat[] beats = r.move.beats();
            while (r.beat < beats.length && beats[r.beat].at() <= t) {
                MaxMoveFx.Beat b = beats[r.beat++];
                RaidDenPlus.LOGGER.debug("{}: {} at {} s (due {} s)", r.move.name, b.name(), f(t), f(b.at()));
            }
            if (!r.attacked && t >= r.move.launch()) {
                r.attacked = true;
                attack(r, t);
            }
            double[] hurts = r.move.hurts();
            while (r.hurt < hurts.length && hurts[r.hurt] <= t) {
                r.hurt++;
                if (r.play.hit()) hurt(r, t);
            }
            MaxMoveFx.Cue[] cues = r.move.cues();
            while (r.cue < cues.length && cues[r.cue].at() <= t) {
                MaxMoveFx.Cue c = cues[r.cue++];
                if (c.when() == MaxMoveFx.Cue.HIT && !r.play.hit() || c.when() == MaxMoveFx.Cue.MISS && r.play.hit()) continue;
                sound(r, c, t);
            }
            if (t > r.length + 0.05) {
                RUNS.remove(r);
                unwatch(r);
                RaidDenPlus.LOGGER.debug("{} by {} done at {} s", r.move.name, r.who, f(t));
            }
        }
    }

    /** The attack animations Cobblemon's battle plays on a user and the hurt animations on a target, dropped during a Max Move. */
    private static final Set<String> ATTACKS = Set.of("physical", "special", "status"), HURTS = Set.of("recoil", "air_recoil", "hurt");
    /** The target's hurt animations, in order of preference. */
    private static final String[] HURT = {"recoil", "hurt"};
    /** How long past the move's length Cobblemon's animations keep being dropped, in seconds: for the user (its action effect falls
     *  inside the move) and for a target (the damage's "recoil" comes after the battle's hold, MaxMoves.SLACK and the packet's trip). */
    static final double USER_HELD = 0.5, TARGET_HELD = 3.0;

    /** A Pokémon whose Cobblemon attack (user) or hurt (target) animations are dropped until the nanoTime until. A target's hurt
     *  animations are all dropped while the move plays (until during), plus one more after it for the damage. */
    private static final class Held {
        final int entity;
        final boolean target;
        final MaxMoveFx.Move move;
        final long until, during;
        boolean after;

        Held(int entity, boolean target, MaxMoveFx.Move move, long until, long during) {
            this.entity = entity;
            this.target = target;
            this.move = move;
            this.until = until;
            this.during = during;
        }
    }

    private static final List<Held> HELD = new ArrayList<>();

    /** Called by mixin.MaxMoveAnimMixin when Cobblemon's PlayPosableAnimationPacket arrives; true drops it because the Max Move plays
     *  its own on the beat. */
    public static boolean swallow(int entity, Set<String> names) {
        if (HELD.isEmpty() || names == null) return false;
        long now = System.nanoTime();
        for (Held h : HELD) {
            if (h.entity != entity || now > h.until) continue;
            if (!h.target) {
                for (String n : names)
                    if (ATTACKS.contains(n) || n.equals(h.move.id)) {
                        RaidDenPlus.LOGGER.debug("{}: dropped Cobblemon's attack animation {}", h.move.name, names);
                        return true;
                    }
                continue;
            }
            boolean hurt = false;
            for (String n : names) hurt |= HURTS.contains(n);
            if (!hurt) continue;
            if (now > h.during) {
                if (h.after) continue;
                h.after = true;
            }
            RaidDenPlus.LOGGER.debug("{}: dropped Cobblemon's hurt animation {}", h.move.name, names);
            return true;
        }
        return false;
    }

    /** The user's attack animation, on the launch beat. */
    private static void attack(Run r, double t) {
        String anim = r.play.anim();
        String[] names = anim.equals("status") ? new String[]{"status"}
                : new String[]{anim, anim.equals("special") ? "physical" : "special"};
        Entity e = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(r.play.user());
        String played = animate(e, names);
        if (played != null) {
            RaidDenPlus.LOGGER.debug("{}: {} attack animation {} at {} s", r.move.name, r.who, played, f(t));
        } else {
            RaidDenPlus.LOGGER.debug("{}: {} has no attack animation ({}); none played", r.move.name, r.who, String.join(", ", names));
        }
    }

    /** Each struck target's hurt animation, on a hit beat. */
    private static void hurt(Run r, double t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (int id : r.play.targets()) {
            Entity e = mc.level.getEntity(id);
            if (e == null) continue;
            String played = animate(e, HURT);
            if (played != null) {
                RaidDenPlus.LOGGER.debug("{}: {} hurt animation {} at {} s", r.move.name, e.getName().getString(), played, f(t));
            } else if (r.hurt == 1) {
                RaidDenPlus.LOGGER.debug("{}: {} has no hurt animation (recoil, hurt); none played", r.move.name, e.getName().getString());
            }
        }
    }

    /** Plays the first of names that the entity's model has, as a one-off over its pose that ends by itself. Returns the one played,
     *  or null if there is no model or none of them exist. */
    static @Nullable String animate(@Nullable Entity e, String... names) {
        if (!(e instanceof PosableEntity posable) || !(posable.getDelegate() instanceof PosableState state) || state.getCurrentModel() == null) return null;
        for (String name : names) {
            try {
                if (state.getCurrentModel().getAnimation(state, name, state.getRuntime()) != null) {
                    state.addFirstAnimation(Set.of(name));
                    return name;
                }
            } catch (RuntimeException ex) {
                if (!warnedAnimation) RaidDenPlus.LOGGER.warn("Couldn't play animation {} for a Max Move", name, ex);
                warnedAnimation = true;
            }
        }
        return null;
    }

    private static void sound(Run r, MaxMoveFx.Cue c, double t) {
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation key = RaidDenPlus.id("max_move." + c.sound());
        if (mc.getSoundManager().getSoundEvent(key) == null) {
            if (UNKNOWN.add(c.sound())) RaidDenPlus.LOGGER.warn("Max Move sound max_move.{} isn't registered", c.sound());
            return;
        }
        if (r.play.camera()) {
            mc.getSoundManager().play(new SimpleSoundInstance(key, SoundSource.PLAYERS, 1f, 1f, RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        } else {
            // the sounds are stereo, which Minecraft never attenuates, so fade them here and drop them past HEARD blocks
            MaxMoveFx.Body u = r.lastUser;
            if (u == null || mc.player == null) return;
            double d = mc.player.position().distanceTo(new Vec3(u.x(), u.y() + u.h() / 2, u.z()));
            float volume = (float) Math.max(0, 1 - d / HEARD);
            if (volume <= 0.02f) return;
            mc.getSoundManager().play(new SimpleSoundInstance(key, SoundSource.PLAYERS, volume, 1f, RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE,
                    0, 0, 0, true));
        }
        RaidDenPlus.LOGGER.debug("{}: sound max_move.{} at {} s (due {} s)", r.move.name, c.sound(), f(t), f(c.at()));
    }

    /** The scene this frame: the user and targets where they are now, or where they were last seen if they are gone. With withOthers
     *  it also lists the other nearby Pokémon, for the camera to keep clear of. */
    static MaxMoveFx.Scene scene(Run r, float partial) {
        return scene(r, partial, false);
    }

    static MaxMoveFx.Scene scene(Run r, float partial, boolean withOthers) {
        Minecraft mc = Minecraft.getInstance();
        Entity u = mc.level == null ? null : mc.level.getEntity(r.play.user());
        if (u != null && !u.isRemoved()) {
            r.lastUser = body(u, partial, true);
            r.lastYaw = u instanceof LivingEntity l ? l.yBodyRot : u.getYRot();
        }
        List<MaxMoveFx.Body> ts = new ArrayList<>();
        for (int i = 0; i < r.play.targets().length; i++) {
            Entity e = mc.level == null ? null : mc.level.getEntity(r.play.targets()[i]);
            if (e != null && !e.isRemoved()) ts.add(body(e, partial));
            else if (r.lastTargets != null && i < r.lastTargets.length && r.lastTargets[i] != null) ts.add(r.lastTargets[i]);
        }
        if (ts.isEmpty() && !r.move.id.equals("maxguard") && r.play.targets().length == 0)
            ts.add(new MaxMoveFx.Body(r.play.x(), r.play.y(), r.play.z(), 1.5, 1.0));
        MaxMoveFx.Body[] targets = ts.toArray(new MaxMoveFx.Body[0]);
        if (targets.length > 0) r.lastTargets = targets;
        MaxMoveFx.Body user = r.lastUser != null ? r.lastUser : new MaxMoveFx.Body(r.play.x(), r.play.y(), r.play.z(), 1.5, 1.0);
        return new MaxMoveFx.Scene(r.move.id, user, targets, withOthers ? others(r, user, partial) : new MaxMoveFx.Body[0], r.play.hit(), r.seed, r.lastYaw);
    }

    /** Every other Pokémon within NEAR of the user or its first target. */
    private static MaxMoveFx.Body[] others(Run r, MaxMoveFx.Body user, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return new MaxMoveFx.Body[0];
        Set<Integer> skip = new HashSet<>();
        skip.add(r.play.user());
        for (int id : r.play.targets()) skip.add(id);
        AABB box = new AABB(user.x(), user.y(), user.z(), user.x(), user.y() + user.h(), user.z()).inflate(NEAR);
        if (r.lastTargets != null && r.lastTargets.length > 0) {
            MaxMoveFx.Body t = r.lastTargets[0];
            box = box.minmax(new AABB(t.x(), t.y(), t.z(), t.x(), t.y() + t.h(), t.z()).inflate(NEAR));
        }
        List<MaxMoveFx.Body> out = new ArrayList<>();
        for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, box)) {
            if (skip.contains(e.getId()) || e.isRemoved() || e.isInvisible()) continue;
            out.add(body(e, partial));
        }
        return out.toArray(new MaxMoveFx.Body[0]);
    }

    /** A Pokémon as drawn: its box, or its hitbox times its scale (including Dynamax) if that is bigger, plus its measured reach from
     *  MaxMoveReach (null until it has been drawn). With drawn (the user), once its model has been measured its height is its drawn
     *  height and it stands at its drawn middle across rather than its box's, so a move starts half that height up in front of that
     *  middle (Scene.atStart). Targets keep their box, which is where their hits land. */
    private static MaxMoveFx.Body body(Entity e, float partial) {
        return body(e, partial, false);
    }

    private static MaxMoveFx.Body body(Entity e, float partial, boolean drawn) {
        Vec3 p = e.getPosition(partial);
        double h = Math.max(0.3, e.getBbHeight()), w = Math.max(0.3, e.getBbWidth());
        if (e instanceof PokemonEntity mon) {
            Pokemon pokemon = mon.getPokemon();
            double k = pokemon.getForm().getBaseScale() * pokemon.getScaleModifier();
            h = Math.max(h, pokemon.getForm().getHitbox().height() * k);
            w = Math.max(w, pokemon.getForm().getHitbox().width() * k);
        }
        double[] at = {p.x, p.z};
        if (drawn) {
            double top = MaxMoveReach.top(e.getId());
            if (top > 0.3) h = top;
            at = MaxMoveReach.middle(e.getId(), p.x, p.z);
        }
        return new MaxMoveFx.Body(at[0], p.y, at[1], h, w, MaxMoveReach.of(e.getId(), h));
    }

    /** Stops measuring a finished run's Pokémon. */
    private static void unwatch(Run r) {
        MaxMoveReach.forget(r.play.user());
        for (int id : r.play.targets()) MaxMoveReach.forget(id);
    }

    /** The newest move whose camera this client follows, or null. */
    private static @Nullable Run cameraRun() {
        for (int i = RUNS.size() - 1; i >= 0; i--) {
            Run r = RUNS.get(i);
            if (r.play.camera() && r.t() <= r.length) return r;
        }
        return null;
    }

    /** Whether this user's Max Move is playing here with its own camera; compat.RaidCamClient then leaves the move to that camera
     *  and takes no shot of its own after it. */
    public static boolean filming(int user) {
        for (Run r : RUNS) if (r.play.camera() && r.play.user() == user && r.t() <= r.length) return true;
        return false;
    }

    /** Whether a move's camera is on; mixin.MaxMoveHandMixin hides the hand then. */
    public static boolean cameraOn() {
        return last != null;
    }

    /** The camera this frame for look.mixin.RaidCameraMixin, or null to leave it to the player's own or the battle camera. */
    public static @Nullable View view(float partial) {
        Run r = cameraRun();
        Minecraft mc = Minecraft.getInstance();
        if (r == null || mc.level == null || mc.player == null) {
            release(r == null ? "the move is over" : "no level");
            return null;
        }
        View v;
        try {
            MaxMoveFx.Scene s = scene(r, partial, true);
            double t = r.t();
            MaxMoveCam.View raw = MaxMoveCam.raw(r.move.shots(), s, t);
            if (raw == null) {
                release("no shot");
                return null;
            }
            MaxMoveCam.aspect = Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
            MaxMoveCam.View fit = MaxMoveCam.fitGiant(r.move.shots(), s, t, raw);
            MaxMoveCam.View c = MaxMoveCam.clear(fit, s);
            Vec3 look = new Vec3(c.look()[0], c.look()[1], c.look()[2]), eye = new Vec3(c.eye()[0], c.eye()[1], c.eye()[2]);
            Vec3 free = clearOfBlocks(mc, s, look, eye);
            int shot = Arrays.asList(r.move.shots()).indexOf(MaxMoveCam.at(r.move.shots(), t));
            if (fit != raw && r.fitted != shot) {
                r.fitted = shot;
                RaidDenPlus.LOGGER.debug("{}: shot {} pulled back {} blocks to keep its giant whole", r.move.name, shot + 1,
                        f(MaxMoveFx.len(MaxMoveFx.sub(fit.eye(), raw.eye()))));
            }
            if (c != fit && r.keptOut != shot) {
                r.keptOut = shot;
                MaxMoveFx.Body in = MaxMoveCam.inside(fit.eye(), s);
                RaidDenPlus.LOGGER.debug("{}: shot {} moved out of a Pokémon {} tall ({} blocks of room) by {} blocks", r.move.name, shot + 1,
                        in == null ? "?" : f(in.h()), in == null ? "?" : f(MaxMoveCam.room(in)), f(MaxMoveFx.len(MaxMoveFx.sub(c.eye(), fit.eye()))));
            }
            eye = free;
            Vec3 d = look.subtract(eye);
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.max(1e-6, flat)));
            v = new View(eye, yaw, pitch, c.fov());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Max Move camera failed and was stopped", e);
            RUNS.remove(r);
            release("failed");
            return null;
        }
        if (before == null) {
            before = mc.options.getCameraType();
            if (before != CameraType.FIRST_PERSON) mc.options.setCameraType(CameraType.FIRST_PERSON);
            RaidDenPlus.LOGGER.debug("{}: camera on", r.move.name);
        }
        last = v;
        return v;
    }

    /** How far up, in blocks, a blocked camera is tried before it is pulled in short of the block. */
    private static final double[] LIFTS = {0.5, 1.0, 2.0};

    /**
     * Keeps the camera out of blocks. If nothing is between it and the look-at point it stays put. Otherwise it is lifted a little, for
     * a low shot grazing an uneven floor or a step, while still kept out of every Pokémon (MaxMoveCam.clearEye). Failing that it is
     * pulled in towards the look-at point, short of the block, and then moved past any Pokémon it would land in if there is room. The
     * check starts half a block out from the look-at point, since a shot aimed at the feet starts in the floor.
     */
    private static Vec3 clearOfBlocks(Minecraft mc, MaxMoveFx.Scene s, Vec3 look, Vec3 eye) {
        Vec3 stop = blocked(mc, look, eye);
        if (stop == null) return eye;
        for (double lift : LIFTS) {
            double[] up = MaxMoveCam.clearEye(new double[]{eye.x, eye.y + lift, eye.z}, new double[]{look.x, look.y, look.z}, s, true);
            Vec3 at = new Vec3(up[0], up[1], up[2]);
            if (blocked(mc, look, at) == null) return at;
        }
        Vec3 in = stop.add(look.subtract(eye).normalize().scale(0.35));
        double[] kept = MaxMoveCam.clearEye(new double[]{in.x, in.y, in.z}, new double[]{look.x, look.y, look.z}, s, false);
        return new Vec3(kept[0], kept[1], kept[2]);
    }

    /** Where a block interrupts the line from the look-at point out to the camera, or null if nothing does. */
    private static @Nullable Vec3 blocked(Minecraft mc, Vec3 look, Vec3 eye) {
        Vec3 way = eye.subtract(look);
        double len = way.length();
        if (len < 0.6) return null;
        Vec3 from = look.add(way.scale(0.5 / len));
        BlockHitResult hit = mc.level.clip(new ClipContext(from, eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return null;
        // the start itself is inside a block (under a slab or in the floor), so there is nothing to go by
        if (hit.getLocation().distanceToSqr(from) < 0.0025) return null;
        return hit.getLocation();
    }

    private static void release(String why) {
        if (before == null) {
            last = null;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.getCameraType() != before) mc.options.setCameraType(before);
        before = null;
        last = null;
        RaidDenPlus.LOGGER.debug("Max Move camera off ({})", why);
    }

    static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
