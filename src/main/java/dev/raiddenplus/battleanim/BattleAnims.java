package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.player.RecallArmAnimationTracker;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.arena.ArenaClient;
import dev.raiddenplus.arena.ArenaFx;
import dev.raiddenplus.arena.ArenaNet;
import dev.raiddenplus.arena.DynamaxShow;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import dev.raiddenplus.battleanim.gestures.Gesture;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.battleanim.gestures.TeraCatchGesture;
import dev.raiddenplus.battleanim.styles.SendStyle;
import dev.raiddenplus.battleanim.styles.SendStyles;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.compat.TeraCatchClient;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.helper.HelperNpcRenderer;
import dev.raiddenplus.mega.DynamaxPalette;
import it.unimi.dsi.fastutil.ints.Int2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Client side of the trainer battle animations in raid battles. */
public final class BattleAnims {
    static final double RENDER_SCALE = 0.9375;
    static final double GRACE = 3;
    static final double FLIGHT_SPARE = 0.25;
    static final float WALK_FROM = 0.08f;
    static final float WALK_OVER = 0.25f;

    static final class Frame {
        Shown ball;
        float[] wornGlow, dynamaxBall, torso;
        boolean hideHeld;
        double[] cape;
    }

    private static final Int2ObjectOpenHashMap<Frame> FRAMES = new Int2ObjectOpenHashMap<>();

    private static final IntOpenHashSet IN = new IntOpenHashSet();
    private static final Int2ObjectOpenHashMap<Trainer> TRAINERS = new Int2ObjectOpenHashMap<>();
    private static final Map<PlayerModel, float[]> BEFORE = new WeakHashMap<>();
    private static final Map<PokemonEntity, Hold> HOLDS = new IdentityHashMap<>();

    public static int[] heldTrainers() {
        return IN.toIntArray();
    }

    private static final Map<PokemonEntity, Boolean> SEEN = new WeakHashMap<>();
    private static final List<PokemonClientDelegate> PENDING_THROWS = new ArrayList<>();
    private static final List<PokemonClientDelegate> PENDING_RECALLS = new ArrayList<>();
    private static final Map<PokemonClientDelegate, Integer> PENDING_TRAINER = new IdentityHashMap<>();
    private static final Map<PokemonClientDelegate, Double> PENDING_SINCE = new IdentityHashMap<>();
    private static final double TRAINER_WAIT = 1.0;
    private static final Map<PokemonClientDelegate, Set<EntityDataAccessor<?>>> DEFERRED = new IdentityHashMap<>();
    private static final Map<PokemonClientDelegate, Double> DEFERRED_SINCE = new IdentityHashMap<>();
    private static final double DEFER_WAIT = 2.0;
    private static final Int2DoubleOpenHashMap SENDERS = new Int2DoubleOpenHashMap();
    private static final Int2ObjectOpenHashMap<PokemonEntity> SENDER_MONS = new Int2ObjectOpenHashMap<>();
    private static final double SENDER_QUIET = 1.5;
    private static final Map<PokemonEntity, Boolean> LEAK_SHOWN = new WeakHashMap<>();
    private static final Map<PokemonEntity, Boolean> LEAK_STARTED = new WeakHashMap<>();
    private static boolean replaying;
    private static ClientLevel lastLevel;

    record Shown(PokeBall ball, boolean slim, double[] at, float spin, float size, ItemStack item, float glow, float turn) {
        Shown(PokeBall ball, boolean slim) {
            this(ball, slim, 0f, 0f);
        }

        Shown(PokeBall ball, boolean slim, float spin, float turn) {
            this(ball, slim, null, spin, BattleBall.SIZE, null, 0f, turn);
        }
    }

    static final class Trainer {
        final int id;
        DynamaxPalette palette = DynamaxPalette.RED;
        final BattleMotions.Track track;
        SendStyle style = SendStyles.get(SendStyles.OVERHAND);
        boolean slim;
        PokemonEntity beamed;
        PokeBall ball;
        ItemStack item;
        double itemUntil, glowFrom, glowTo;
        int wrist;
        boolean drawnBand;
        int kind = -1;
        boolean overWalk;
        String notDrawn;
        Act act;
        double actSeen, actFrom, actEnd;

        Trainer(int id) {
            this.id = id;
            track = new BattleMotions.Track((id * 0.6180339887) % 1 * 13.1);
        }
    }

    static final class Hold {
        final PokemonClientDelegate delegate;
        final int trainer;
        final double leave, release, flight;
        final PokeBall ball;
        boolean released;
        boolean fx;
        BallPath path;

        Hold(PokemonClientDelegate delegate, int trainer, double leave, double flight, PokeBall ball) {
            this.delegate = delegate;
            this.trainer = trainer;
            this.leave = leave;
            this.flight = flight;
            this.ball = ball;
            release = leave + Math.max(0, flight - BattleMotions.Timing.FLIGHT);
        }
    }

    public static void register(IEventBus modBus) {
        Packets.onClient(BattleTrainers.Trainers.TYPE, BattleAnims::receive);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> update(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tickHolds(Minecraft.getInstance()));
        modBus.addListener(EntityRenderersEvent.AddLayers.class, event -> {
            for (PlayerSkin.Model skin : event.getSkins()) {
                EntityRenderer<? extends Player> renderer = event.getSkin(skin);
                if (renderer instanceof PlayerRenderer player) player.addLayer(new BattleBall<>(player));
            }
            EntityRenderer<HelperNpc> renderer = event.getRenderer(HelperNpc.TYPE.get());
            if (renderer instanceof HelperNpcRenderer person) person.addLayer(new BattleBall<>(person));
        });
        HelperNpcRenderer.pose = BattleAnims::poseNpc;
        RenderStages.start(context -> update(Minecraft.getInstance()));
        RenderStages.afterEntities(BattleAnims::drawBalls);
        RenderStages.start(context -> RecallBeams.frameStarted());
        RenderStages.afterEntities(RecallBeams::draw);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> RecallBeams.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Minecraft.getInstance().execute(BattleAnims::clear));
        ArenaClient.register();
    }

    static double now() {
        return System.nanoTime() / 1e9;
    }

    private static final Map<Integer, double[]> HANDS = new ConcurrentHashMap<>();

    static void handSeen(int id, double x, double y, double z) {
        if (ShaderPacks.shadowPass()) return;
        if (HANDS.size() > 64) HANDS.clear();
        HANDS.put(id, new double[]{x, y, z, now()});
    }

    public static boolean signalling(int id) {
        Trainer t = TRAINERS.get(id);
        return t != null && t.kind == Gestures.SIGNAL;
    }

    public static @Nullable Vec3 handAt(int id, double within) {
        double[] h = HANDS.get(id);
        return h == null || now() - h[3] > within ? null : new Vec3(h[0], h[1], h[2]);
    }

    private static void clear() {
        IN.clear();
        TRAINERS.clear();
        FRAMES.clear();
        for (Hold hold : new ArrayList<>(HOLDS.values())) {
            if (!hold.released) replay(hold.delegate);
        }
        HOLDS.clear();
        PENDING_THROWS.clear();
        PENDING_RECALLS.clear();
        PENDING_TRAINER.clear();
        PENDING_SINCE.clear();
        DEFERRED.clear();
        DEFERRED_SINCE.clear();
        SENDERS.clear();
        SENDER_MONS.clear();
        SendOutFx.clear();
        RecallBeams.clear();
    }

    public static void introStance(List<Integer> ids) {
        Minecraft mc = Minecraft.getInstance();
        double now = now();
        SendStyle style = SendStyles.get(SendStyles.OVERHAND);
        for (int id : ids) {
            Trainer t = trainer(mc, id);
            t.style = style;
            if (IN.add(id)) {
                t.track.battle(true, now);
                RaidDenPlus.LOGGER.debug("{} stands ready in the raid line ({})", name(mc, id), style.id());
            }
        }
    }

    public interface Act {
        BattleMotions.Body body();

        float facing();

        double[] cape();
    }

    private static final double ACT_OUT = 0.5;
    private static final double ACT_LEFT = 0.4;

    public static void act(int id, Act act) {
        Trainer t = trainer(Minecraft.getInstance(), id);
        double now = now();
        if (t.act == null || t.actEnd > 0) t.actFrom = t.act == null ? now : t.actFrom;
        t.act = act;
        t.actSeen = now;
        t.actEnd = 0;
    }

    public static void endAct(int id) {
        Trainer t = TRAINERS.get(id);
        if (t != null && t.act != null && t.actEnd == 0) t.actEnd = now();
    }

    private static double acting(Trainer t, LivingEntity entity, double now, float partial) {
        if (t.act == null) return 0;
        if (t.actEnd == 0 && now - t.actSeen > ACT_LEFT) t.actEnd = now;
        if (t.actEnd == 0) return Motion.smooth((now - t.actFrom) / 0.2);
        double left = 1 - Motion.smooth((now - t.actEnd) / ACT_OUT);
        if (left <= 0) {
            t.act = null;
            return 0;
        }
        return left * (1 - Motion.smooth((entity.walkAnimation.speed(partial) - WALK_FROM) / WALK_OVER));
    }

    public static double @Nullable [] cape(Entity entity) {
        Frame f = frame(entity.getId());
        return f == null ? null : f.cape;
    }

    private static void receive(BattleTrainers.Trainers payload) {
        Minecraft mc = Minecraft.getInstance();
        double now = now();
        IntOpenHashSet was = new IntOpenHashSet(IN);
        IN.clear();
        for (int id : payload.ids()) {
            IN.add(id);
        }
        for (int id : IN) {
            if (was.contains(id)) continue;
            trainer(mc, id).track.battle(true, now);
            RaidDenPlus.LOGGER.debug("{} takes the battle stance", name(mc, id));
            if (entity(mc, id) == null) {
                RaidDenPlus.LOGGER.debug(
                        "Trainer entity {} from the server isn't on this client (entity {}; this client's player is {} {}), so no stance shows for it",
                        id, id, mc.player == null ? "none" : mc.player.getName().getString(),
                        mc.player == null ? "" : "as " + mc.player.getId());
            }
        }
        for (int id : was) {
            Trainer t = IN.contains(id) ? null : TRAINERS.get(id);
            if (t == null) continue;
            t.track.battle(false, now);
            RaidDenPlus.LOGGER.debug("{} leaves the battle stance", name(mc, id));
        }
    }

    private static Trainer trainer(Minecraft mc, int id) {
        Trainer t = TRAINERS.get(id);
        if (t != null) return t;
        t = new Trainer(id);
        Entity e = entity(mc, id);
        if (e != null) t.slim = slim(e);
        TRAINERS.put(id, t);
        return t;
    }

    private static String name(Minecraft mc, int id) {
        Entity e = entity(mc, id);
        if (e instanceof HelperNpc person) return person.shownName().getString() + " (" + id + ")";
        return e == null ? "entity " + id + " (not on this client)" : e.getName().getString();
    }

    static boolean person(@Nullable Entity e) {
        return e instanceof Player || e instanceof HelperNpc;
    }

    static boolean slim(Entity e) {
        if (e instanceof AbstractClientPlayer player) return player.getSkin().model() == PlayerSkin.Model.SLIM;
        return e instanceof HelperNpc person && person.look().slim() && !person.look().tall();
    }

    private static @Nullable Entity entity(Minecraft mc, int id) {
        if (mc.player != null && mc.player.getId() == id) return mc.player;
        return mc.level == null ? null : mc.level.getEntity(id);
    }

    public static boolean posePlayer(PlayerModel<?> m, AbstractClientPlayer player, float partial) {
        return pose(m, player, partial);
    }

    public static boolean poseNpc(PlayerModel<HelperNpc> m, HelperNpc person, float partial) {
        return pose(m, person, partial);
    }

    private static boolean pose(PlayerModel<?> m, LivingEntity entity, float partial) {
        if (TRAINERS.isEmpty()) {
            if (!FRAMES.isEmpty()) FRAMES.clear();
            return false;
        }
        Trainer t = TRAINERS.get(entity.getId());
        if (t == null || entity.level() != Minecraft.getInstance().level) {
            if (!FRAMES.isEmpty()) FRAMES.remove(entity.getId());
            return false;
        }
        Frame f = FRAMES.computeIfAbsent(entity.getId(), k -> new Frame());
        f.ball = null;
        f.wornGlow = null;
        f.dynamaxBall = null;
        f.torso = null;
        f.hideHeld = false;
        f.cape = null;
        double now = now();
        boolean upright = upright(entity, partial);
        boolean firstPerson = ownFirstPerson(entity.getId());
        double acts = acting(t, entity, now, partial);
        if (acts > 0 && upright && !firstPerson) {
            BattleMotions.Body b = t.act.body();
            b.yaw += Mth.wrapDegrees(t.act.facing() - Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot));
            f.torso = new float[]{m.body.x, m.body.y, m.body.z, m.body.xRot, m.body.yRot, m.body.zRot};
            double[] cape = t.act.cape();
            f.cape = new double[]{cape[0], cape[1], acts};
            posed(m, rig -> BattleMotions.act(rig, b, acts));
            return true;
        }
        double battle = t.track.weight(now);
        double walk = 1 - Motion.smooth((entity.walkAnimation.speed(partial) - WALK_FROM) / WALK_OVER);
        boolean overWalk = t.overWalk && t.track.acting(now) == BattleMotions.TRANSFORM;
        notDrawn(t,
                battle <= 0 ? null
                        : !upright ? "not upright (riding, sleeping, swimming or gliding)"
                                : firstPerson ? "own body in first person" : walk <= 0 && !overWalk ? "walking" : null);
        if (!upright || firstPerson) return false;
        boolean slim = slim(entity);
        t.slim = slim;
        double w = battle * walk;
        double upper = overWalk ? battle : w;
        if (upper <= 0) return false;
        f.hideHeld = true;
        BattleMotions.Body body = t.track.body(now);
        f.torso = new float[]{m.body.x, m.body.y, m.body.z, m.body.xRot, m.body.yRot, m.body.zRot};
        if (upper > w) {
            posed(m, rig -> BattleMotions.blend(rig, body, new double[]{upper, upper, upper, upper, w, w}));
        } else {
            posed(m, rig -> BattleMotions.blend(rig, body, w));
        }
        if (w > 0.5 && t.ball != null && holdsBall(t, now)) f.ball = new Shown(t.ball, slim);
        if (w > 0.3 && t.kind == Gestures.CATCH && t.ball != null && t.track.acting(now) == BattleMotions.TRANSFORM
                && t.track.actTime(now) < TeraCatchGesture.RELEASE)
            f.ball = new Shown(t.ball, slim, TeraCatchGesture.ballTilt(t.track.actTime(now)), TeraCatchGesture.ballTurn(t.track.actTime(now)));
        if (w > 0.5 && t.kind == Gestures.DYNAMAX && t.track.acting(now) == BattleMotions.TRANSFORM) dynamaxBall(m, f, t, body, slim, now);
        if (upper > 0.3 && (t.item != null || t.wrist == 1 || t.wrist == 2) && t.track.acting(now) == BattleMotions.TRANSFORM) {
            double into = t.track.actTime(now);
            if (into < t.itemUntil) {
                float glow = (float) (Motion.smooth((into - t.glowFrom + 0.3) / 0.6) * (1 - Motion.smooth((into - t.glowTo) / 0.35)));
                if (t.wrist == 1 || t.wrist == 2) {
                    f.wornGlow = new float[]{t.wrist == 2 ? 1f : 0f, glow, t.drawnBand ? 1f : 0f,
                            t.kind == Gestures.MEGA || t.kind == Gestures.RING ? 1f : 0f};
                } else {
                    f.ball = new Shown(null, slim, null, 0f, BattleBall.SIZE, t.item, glow, 0f);
                }
            }
        }
        return true;
    }

    private static void posed(PlayerModel<?> m, Consumer<Motion.Rig> how) {
        ModelPart[] parts = {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg};
        Motion.Rig rig = new Motion.Rig();
        for (int i = 0; i < parts.length; i++) {
            float[] p = rig.part[i];
            ModelPart part = parts[i];
            p[Motion.X] = part.x;
            p[Motion.Y] = part.y;
            p[Motion.Z] = part.z;
            p[Motion.XR] = part.xRot;
            p[Motion.YR] = part.yRot;
            p[Motion.ZR] = part.zRot;
        }
        how.accept(rig);
        for (int i = 0; i < parts.length; i++) {
            float[] p = rig.part[i];
            ModelPart part = parts[i];
            part.x = p[Motion.X];
            part.y = p[Motion.Y];
            part.z = p[Motion.Z];
            part.setRotation(p[Motion.XR], p[Motion.YR], p[Motion.ZR]);
        }
    }

    private static void notDrawn(Trainer t, @Nullable String reason) {
        if (Objects.equals(t.notDrawn, reason)) return;
        String was = t.notDrawn;
        t.notDrawn = reason;
        Minecraft mc = Minecraft.getInstance();
        if (reason != null) {
            RaidDenPlus.LOGGER.debug("{}'s battle stance not drawn: {}", name(mc, t.id), reason);
        } else if (was != null) {
            RaidDenPlus.LOGGER.debug("{}'s battle stance drawn again (was: {})", name(mc, t.id), was);
        }
    }

    private static void dynamaxBall(PlayerModel<?> m, Frame f, Trainer t, BattleMotions.Body body, boolean slim, double now) {
        double u = t.track.actTime(now);
        if (u < 0 || u >= DynamaxGesture.RELEASE || body.bigR <= 0) return;
        float[] torso = {m.body.x, m.body.y, m.body.z, m.body.xRot, m.body.yRot, m.body.zRot};
        float[] arm = {m.rightArm.x, m.rightArm.y, m.rightArm.z, m.rightArm.xRot, m.rightArm.yRot, m.rightArm.zRot};
        double[] at = BattleMotions.bigAt(torso, arm, slim, body);
        double grown = DynamaxGesture.grown(u);
        boolean dynamax = grown >= 0.04 || t.ball == null;
        PokeBall ball = dynamax ? PokeBalls.INSTANCE.getPREMIER_BALL() : t.ball;
        f.ball = new Shown(ball, slim, at, 0f, (float) (body.bigR / 4.0), null, 0f, 0f);
        if (dynamax) {
            f.dynamaxBall = new float[]{(float) at[0], (float) at[1], (float) at[2], (float) body.bigR, (float) grown, (float) u, t.id};
        }
    }

    private static boolean holdsBall(Trainer t, double now) {
        int acting = t.track.acting(now);
        double into = t.track.actTime(now);
        if (acting == BattleMotions.THROW) return into < release(t.track.style());
        return acting == BattleMotions.RECALL && into < BattleMotions.Timing.BALL_AWAY;
    }

    private static boolean upright(LivingEntity p, float partial) {
        return !(p.isPassenger() || p.isFallFlying() || p.getSwimAmount(partial) > 0f || p.isSleeping() || p.isAutoSpinAttack());
    }

    private static boolean ownFirstPerson(int id) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == id && !mc.gameRenderer.getMainCamera().isDetached();
    }

    static @Nullable Frame frame(int id) {
        return FRAMES.isEmpty() ? null : FRAMES.get(id);
    }

    public static void followTorso(PoseStack poseStack, EntityModel<?> model, Entity entity) {
        if (!(model instanceof HumanoidModel<?> m)) return;
        Frame f = frame(entity.getId());
        if (f == null || f.torso == null) return;
        float[] from = f.torso;
        ModelPart to = m.body;
        poseStack.translate(to.x / 16f, to.y / 16f, to.z / 16f);
        poseStack.mulPose(new Quaternionf().rotationZYX(to.zRot, to.yRot, to.xRot));
        poseStack.mulPose(new Quaternionf().rotationZYX(from[5], from[4], from[3]).conjugate());
        poseStack.translate(-from[0] / 16f, -from[1] / 16f, -from[2] / 16f);
    }

    public static boolean hidesHeld(int id) {
        Frame f = frame(id);
        return f != null && f.hideHeld;
    }

    public static boolean synced(PokemonClientDelegate delegate, EntityDataAccessor<?> data) {
        if (replaying) return false;
        if (data == PokemonEntity.getASPECTS()) {
            try {
                return DynamaxShow.holdsAspects(delegate.getCurrentEntity());
            } catch (RuntimeException notYet) {
                return false;
            }
        }
        boolean beam = data == PokemonEntity.getBEAM_MODE();
        boolean target = data == PokemonEntity.getPHASING_TARGET_ID();
        if (!beam && !target) return false;
        PokemonEntity entity;
        try {
            entity = delegate.getCurrentEntity();
        } catch (RuntimeException notYet) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || !BattleTrainers.inRaidDen(mc.level)) return false;
            boolean first = !DEFERRED.containsKey(delegate);
            DEFERRED.computeIfAbsent(delegate, k -> new HashSet<>()).add(data);
            DEFERRED_SINCE.putIfAbsent(delegate, now());
            if (first) {
                RaidDenPlus.LOGGER.debug("A beam update arrived before its Pokemon was attached; holding it");
            }
            return true;
        }
        if (DEFERRED.containsKey(delegate)) {
            DEFERRED.get(delegate).add(data);
            return true;
        }
        if (TeraCatchClient.owns(entity)) return false;
        Hold hold = HOLDS.get(entity);
        if (target) return hold != null && entity.getEntityData().get(PokemonEntity.getPHASING_TARGET_ID()) == -1;
        int mode = entity.getEntityData().get(PokemonEntity.getBEAM_MODE());
        if (mode == 3) {
            if (hold != null) {
                HOLDS.remove(entity);
                if (!hold.released) RaidDenPlus.LOGGER.debug("A held send-out was recalled before its throw's release");
            }
            PENDING_THROWS.remove(delegate);
            if (!PENDING_RECALLS.contains(delegate)) PENDING_RECALLS.add(delegate);
            return false;
        }
        if (hold != null || PENDING_THROWS.contains(delegate)) return true;
        if (!BattleTrainers.inRaidDen(entity)) return false;
        if (mode == 1 && (!delegate.getBallDone() || SEEN.containsKey(entity))) {
            RaidDenPlus.LOGGER.debug("Send-out of {} not held (ball done {}, seen {}), so Cobblemon's own plays",
                    entity.getPokemon().getSpecies().getName(), delegate.getBallDone(), SEEN.containsKey(entity));
        }
        if (mode != 1 || !delegate.getBallDone() || SEEN.containsKey(entity)) return false;
        hold(delegate, entity);
        return true;
    }

    private static void hold(PokemonClientDelegate delegate, PokemonEntity entity) {
        SEEN.put(entity, Boolean.TRUE);
        delegate.setActiveSendoutScale(0f);
        entity.setInvisible(true);
        entity.setSilent(true);
        PENDING_THROWS.add(delegate);
        double now = now();
        int target = rawTarget(entity);
        if (target >= 0) {
            SENDERS.put(target, now);
            SENDER_MONS.put(target, entity);
        }
        Minecraft mc = Minecraft.getInstance();
        if (entity.getOwnerUUID() != null && mc.level != null) {
            Player owner = mc.level.getPlayerByUUID(entity.getOwnerUUID());
            if (owner != null) {
                SENDERS.put(owner.getId(), now);
                SENDER_MONS.put(owner.getId(), entity);
            }
        }
    }

    private static int rawBeam(PokemonEntity e) {
        return e.getEntityData().get(PokemonEntity.getBEAM_MODE());
    }

    private static int rawTarget(PokemonEntity e) {
        return e.getEntityData().get(PokemonEntity.getPHASING_TARGET_ID());
    }

    static boolean holding(PokemonEntity e) {
        if (!HOLDS.isEmpty() && HOLDS.containsKey(e)) return true;
        for (PokemonClientDelegate d : PENDING_THROWS) {
            if (d.getCurrentEntity() == e) return true;
        }
        return false;
    }

    private static Vec3 openAt(Hold hold, PokemonEntity mon) {
        double[] end = hold.path != null ? hold.path.at(hold.path.length) : null;
        return end != null ? new Vec3(end[0], end[1], end[2]) : mon.position().add(0, BallPath.RADIUS, 0);
    }

    private static String effectHow(Minecraft mc, Hold hold, double now, boolean late) {
        double end = hold.leave + (hold.path != null ? hold.path.length : hold.flight);
        return String.format(Locale.ROOT, "ball of %s opened %.2f s %s its way's end%s", name(mc, hold.trainer), Math.abs(now - end),
                now >= end ? "after" : "before", late ? ", Cobblemon's ball never opened here (played anyway)" : "");
    }

    private static void tickHolds(Minecraft mc) {
        if (mc.level == null) return;
        double now = now();
        if (!DEFERRED.isEmpty()) {
            for (PokemonClientDelegate d : new ArrayList<>(DEFERRED.keySet())) {
                PokemonEntity e;
                try {
                    e = d.getCurrentEntity();
                } catch (RuntimeException notYet) {
                    if (now - DEFERRED_SINCE.getOrDefault(d, now) > DEFER_WAIT) {
                        RaidDenPlus.LOGGER.warn("Dropped a held beam update because its Pokemon wasn't attached within {} s", DEFER_WAIT);
                        DEFERRED.remove(d);
                        DEFERRED_SINCE.remove(d);
                    }
                    continue;
                }
                Set<EntityDataAccessor<?>> data = DEFERRED.remove(d);
                DEFERRED_SINCE.remove(d);
                if (e.isRemoved()) continue;
                if (rawBeam(e) == 1 && d.getBallDone() && !SEEN.containsKey(e) && BattleTrainers.inRaidDen(e)) {
                    hold(d, e);
                    RaidDenPlus.LOGGER.debug("Send-out of {} held once its Pokemon was attached", e.getPokemon().getSpecies().getName());
                    continue;
                }
                replaying = true;
                try {
                    for (EntityDataAccessor<?> a : data) {
                        d.onSyncedDataUpdated(a);
                    }
                } finally {
                    replaying = false;
                }
            }
        }
        if (!SENDERS.isEmpty()) {
            SENDERS.int2DoubleEntrySet().removeIf(en -> now - en.getDoubleValue() > SENDER_QUIET);
            SENDER_MONS.keySet().removeIf(id -> !SENDERS.containsKey((int) id));
        }
        for (PokemonClientDelegate d : PENDING_THROWS) {
            guard(d, d.getCurrentEntity());
        }
        for (Map.Entry<PokemonEntity, Hold> en : HOLDS.entrySet()) {
            if (!en.getValue().released) guard(en.getValue().delegate, en.getKey());
        }
    }

    private static void guard(PokemonClientDelegate d, PokemonEntity e) {
        if (e.isRemoved()) return;
        String name = e.getPokemon().getSpecies().getName();
        if (!d.getBallDone() && LEAK_STARTED.put(e, Boolean.TRUE) == null) {
            RaidDenPlus.LOGGER.warn("Cobblemon's send-out of {} started while the battle throw was still holding it", name);
        }
        if (!e.isInvisible() || d.getActiveSendoutScale() > 0f) {
            if (LEAK_SHOWN.put(e, Boolean.TRUE) == null) {
                RaidDenPlus.LOGGER.warn("Something showed {} before the battle throw released it (invisible {}, scale {}); hiding it again",
                        name, e.isInvisible(), String.format(Locale.ROOT, "%.2f", d.getActiveSendoutScale()));
            }
            e.setInvisible(true);
            d.setActiveSendoutScale(0f);
        }
        e.setSilent(true);
    }

    public static boolean beamHeld(PokemonEntity entity) {
        if (HOLDS.isEmpty() && PENDING_THROWS.isEmpty() || !entity.level().isClientSide()) return false;
        if (HOLDS.containsKey(entity)) return true;
        for (PokemonClientDelegate d : PENDING_THROWS) {
            if (d.getCurrentEntity() == entity) return true;
        }
        return false;
    }

    public static boolean ownsFlight(PokemonEntity entity) {
        if (HOLDS.isEmpty()) return false;
        Hold hold = HOLDS.get(entity);
        return hold != null;
    }

    public static boolean quietSwing(LivingEntity entity) {
        if (!person(entity) || !entity.level().isClientSide() || !BattleTrainers.inRaidDen(entity)) return false;
        return quietByBattle(entity);
    }

    private static boolean quietByBattle(LivingEntity entity) {
        if (IN.isEmpty() && TRAINERS.isEmpty() && HOLDS.isEmpty() && PENDING_THROWS.isEmpty() && SENDERS.isEmpty()) return false;
        if (entity.isPassenger() || entity.isSleeping() || entity.isSwimming() || entity.isFallFlying() || entity.isVisuallySwimming())
            return false;
        int id = entity.getId();
        if (ownFirstPerson(id)) return false;
        if (IN.contains(id)) return true;
        if (SENDERS.containsKey(id) && now() - SENDERS.get(id) < SENDER_QUIET) {
            PokemonEntity mon = SENDER_MONS.get(id);
            if (mon != null && !mon.isRemoved() && (mon.getBattleId() != null || mon.isBattling())) return true;
        }
        Trainer t = TRAINERS.get(id);
        if (t != null && (t.track.weight(now()) > 0 || t.track.acting(now()) != BattleMotions.NONE)) return true;
        for (Hold hold : HOLDS.values()) {
            if (hold.trainer == id) return true;
        }
        for (PokemonClientDelegate d : PENDING_THROWS) {
            Integer known = PENDING_TRAINER.get(d);
            if (known != null && known == id) return true;
            try {
                PokemonEntity mon = d.getCurrentEntity();
                if (mon.getEntityData().get(PokemonEntity.getPHASING_TARGET_ID()) == id) return true;
                if (entity instanceof Player player && player.getUUID().equals(mon.getOwnerUUID())) return true;
            } catch (RuntimeException notYet) {
            }
        }
        return false;
    }

    public static boolean ownsBall(int id) {
        Trainer t = TRAINERS.isEmpty() ? null : TRAINERS.get(id);
        return t != null && t.ball != null && t.track.acting(now()) == BattleMotions.RECALL;
    }

    private static void replay(PokemonClientDelegate delegate) {
        replaying = true;
        try {
            delegate.onSyncedDataUpdated(PokemonEntity.getBEAM_MODE());
        } finally {
            replaying = false;
        }
    }

    public static void replayAspects(PokemonEntity mon) {
        if (!(mon.getDelegate() instanceof PokemonClientDelegate d)) return;
        replaying = true;
        try {
            d.onSyncedDataUpdated(PokemonEntity.getASPECTS());
        } finally {
            replaying = false;
        }
    }

    private static void update(Minecraft mc) {
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            clear();
        }
        if (mc.level == null) return;
        double now = now();
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        if (!PENDING_THROWS.isEmpty()) {
            List<PokemonClientDelegate> pending = new ArrayList<>(PENDING_THROWS);
            PENDING_THROWS.clear();
            pending.sort(Comparator.comparingInt(d -> mc.player != null && mc.player.getId() == trainerOf(d) ? 1 : 0));
            for (PokemonClientDelegate d : pending) {
                if (!throwFor(mc, d, now, partial)) PENDING_THROWS.add(d);
            }
        }
        if (!PENDING_RECALLS.isEmpty()) {
            List<PokemonClientDelegate> pending = new ArrayList<>(PENDING_RECALLS);
            PENDING_RECALLS.clear();
            for (PokemonClientDelegate d : pending) {
                recallFor(mc, d, now, partial);
            }
        }
        for (Iterator<Map.Entry<PokemonEntity, Hold>> it = HOLDS.entrySet().iterator(); it.hasNext();) {
            Map.Entry<PokemonEntity, Hold> e = it.next();
            Hold hold = e.getValue();
            PokemonEntity held = e.getKey();
            if (held.isRemoved()) {
                it.remove();
                continue;
            }
            if (hold.path == null && now >= hold.leave) leave(mc, hold, held, now, partial);
            if (!hold.released && now >= hold.release) {
                hold.released = true;
                release(mc, hold, now, partial);
            }
            if (hold.released && !hold.fx && hold.delegate.getBallDone() && now >= hold.release + SendOutFx.OPEN_EARLIEST) {
                hold.fx = true;
                SendOutFx.play(held, openAt(hold, held), effectHow(mc, hold, now, false));
            }
            if (hold.released && (hold.delegate.getBallDone() && now >= hold.release + FLIGHT_SPARE
                    || now >= hold.release + BattleMotions.Timing.FLIGHT + 1.0)) {
                if (!hold.fx) {
                    hold.fx = true;
                    SendOutFx.play(held, openAt(hold, held), effectHow(mc, hold, now, true));
                }
                it.remove();
            }
        }
        SendOutFx.tick(now);
        for (Iterator<Trainer> it = TRAINERS.values().iterator(); it.hasNext();) {
            Trainer t = it.next();
            if (t.beamed != null) {
                PokemonEntity mon = t.beamed;
                if (mon.isRemoved() || mon.getEntityData().get(PokemonEntity.getBEAM_MODE()) != 3
                        || t.track.acting(now) != BattleMotions.RECALL) {
                    t.beamed = null;
                } else {
                    beamFrom(mc, t, mon, now, partial);
                }
            }
            if (t.track.acting(now) == BattleMotions.NONE) {
                t.ball = null;
                t.overWalk = false;
            }
            if (t.act != null && now - t.actSeen > ACT_LEFT + ACT_OUT) t.act = null;
            if (!IN.contains(t.id) && t.track.done(now) && t.act == null) {
                it.remove();
                FRAMES.remove(t.id);
            }
        }
    }

    private static int trainerOf(PokemonClientDelegate d) {
        Integer known = PENDING_TRAINER.get(d);
        if (known != null) return known;
        try {
            return d.getCurrentEntity().getEntityData().get(PokemonEntity.getPHASING_TARGET_ID());
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static @Nullable Entity trainerFor(Minecraft mc, PokemonClientDelegate d, PokemonEntity mon) {
        Integer known = PENDING_TRAINER.get(d);
        Entity e = known == null ? null : entity(mc, known);
        if (e == null) {
            int id = mon.getEntityData().get(PokemonEntity.getPHASING_TARGET_ID());
            e = id < 0 ? null : entity(mc, id);
        }
        if (e == null && mon.getOwnerUUID() != null) e = mc.level.getPlayerByUUID(mon.getOwnerUUID());
        if (e != null) PENDING_TRAINER.put(d, e.getId());
        return e;
    }

    private static boolean throwFor(Minecraft mc, PokemonClientDelegate d, double now, float partial) {
        PokemonEntity mon = d.getCurrentEntity();
        if (mon.isRemoved()) {
            PENDING_TRAINER.remove(d);
            PENDING_SINCE.remove(d);
            return true;
        }
        Entity target = trainerFor(mc, d, mon);
        double since = PENDING_SINCE.computeIfAbsent(d, k -> now);
        if (target == null && now - since < TRAINER_WAIT) return false;
        PENDING_TRAINER.remove(d);
        PENDING_SINCE.remove(d);
        if (!animatable(target, mon)) {
            RaidDenPlus.LOGGER.debug("Send-out of {} goes ahead without a throw (trainer {}{})", mon.getPokemon().getSpecies().getName(),
                    target == null ? "unknown" : name(mc, target.getId()),
                    target != null && ownFirstPerson(target.getId()) ? ", own body in first person" : "");
            replay(d);
            if (target != null && IN.contains(target.getId())) SendOutFx.watch(mon);
            return true;
        }
        Trainer t = trainer(mc, target.getId());
        for (Hold other : HOLDS.values()) {
            if (other.trainer != t.id || other.released) continue;
            HOLDS.put(mon, new Hold(d, t.id, other.leave, flight(target, mon), mon.getExposedBall()));
            RaidDenPlus.LOGGER.debug("{} throws {} with the throw already winding up", name(mc, t.id),
                    mon.getPokemon().getSpecies().getName());
            return true;
        }
        double aim = aim((LivingEntity) target, mon, partial);
        SendStyle style = t.style;
        t.track.start(BattleMotions.THROW, now, aim, style);
        t.ball = mon.getExposedBall();
        t.beamed = null;
        double flight = flight(target, mon);
        HOLDS.put(mon, new Hold(d, t.id, now + release(style), flight, mon.getExposedBall()));
        RaidDenPlus.LOGGER.debug("{} throws {} {} (turned {} degrees; the ball leaves the hand {} s in, flies {} s)", name(mc, t.id),
                mon.getPokemon().getSpecies().getName(), style.id(), Math.round(aim), String.format(Locale.ROOT, "%.2f", release(style)),
                String.format(Locale.ROOT, "%.2f", flight));
        return true;
    }

    private static void recallFor(Minecraft mc, PokemonClientDelegate d, double now, float partial) {
        PokemonEntity mon = d.getCurrentEntity();
        if (mon.isRemoved()) return;
        int targetId = mon.getEntityData().get(PokemonEntity.getPHASING_TARGET_ID());
        Entity target = entity(mc, targetId);
        if (!animatable(target, mon)) {
            RecallBeams.recalled(mon, target, target == null ? "entity " + targetId : name(mc, target.getId()), false,
                    notAnimatable(target, targetId));
            return;
        }
        RecallBeams.recalled(mon, target, name(mc, target.getId()), true, null);
        Trainer t = trainer(mc, target.getId());
        double aim = aim((LivingEntity) target, mon, partial);
        t.track.start(BattleMotions.RECALL, now, aim);
        t.ball = mon.getExposedBall();
        t.beamed = mon;
        RaidDenPlus.LOGGER.debug("{} recalls {} (turned {} degrees)", name(mc, t.id), mon.getPokemon().getSpecies().getName(),
                Math.round(aim));
    }

    static double flight(Entity trainer, PokemonEntity mon) {
        if (trainer == null) return BattleMotions.Timing.FLIGHT;
        double dx = mon.getX() - trainer.getX();
        double dz = mon.getZ() - trainer.getZ();
        return BallPath.length(Math.sqrt(dx * dx + dz * dz));
    }

    public static void transform(int trainerId, int pokemonId, int kind) {
        transform(trainerId, pokemonId, kind, 0, null, ArenaNet.HELD, false, false);
    }

    public static void transform(int trainerId, int pokemonId, int kind, double hold, @Nullable String itemId, int wrist) {
        transform(trainerId, pokemonId, kind, hold, itemId, wrist, false, false);
    }

    public static void transform(int trainerId, int pokemonId, int kind, double hold, @Nullable String itemId, int wrist, boolean drawn,
            boolean behind) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || trainerId < 0) return;
        Entity e = entity(mc, trainerId);
        if (!(e instanceof LivingEntity living) || !person(e)) return;
        if (living.isPassenger() || living.isSleeping() || living.isSwimming() || living.isFallFlying() || living.isVisuallySwimming())
            return;
        Gesture g = behind ? Gestures.DYNAMAX_BEHIND : Gestures.held(Gestures.of(kind), Math.max(0, hold));
        if (wrist == 2) g = Gestures.mirrored(g);
        Trainer t = trainer(mc, trainerId);
        t.palette = DynamaxPalette.of(entity(mc, pokemonId));
        t.item = null;
        t.overWalk = false;
        t.wrist = wrist;
        t.drawnBand = drawn && (wrist == 1 || wrist == 2);
        t.kind = g.kind();
        HANDS.remove(trainerId);
        if (wrist == 0 && itemId != null && !itemId.isEmpty()) {
            ResourceLocation id = ResourceLocation.tryParse(itemId);
            Optional<Item> item = id == null ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(id);
            if (item.isPresent() && item.get() != Items.AIR) {
                t.item = new ItemStack(item.get());
            } else {
                RaidDenPlus.LOGGER.warn("Unknown item {} for a trainer gesture, so the hand stays empty", itemId);
            }
        }
        t.itemUntil = g.itemUntil();
        t.glowFrom = g.holdAt();
        t.glowTo = g.release();
        Entity mon = pokemonId < 0 ? null : mc.level.getEntity(pokemonId);
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double aim = mon instanceof PokemonEntity p ? aim(living, p, partial) : 0;
        t.track.gesture(now(), aim, g);
        t.ball = g.kind() == Gestures.DYNAMAX && mon instanceof PokemonEntity p ? p.getExposedBall() : null;
        t.beamed = null;
        RaidDenPlus.LOGGER.debug("{} {} gesture ({} {} degrees; held {} s, release in {} s; {} in the hand){}", name(mc, t.id), g.id(),
                mon instanceof PokemonEntity ? "its Pokemon found, turned" : "its Pokemon NOT found, turned", Math.round(aim),
                String.format(Locale.ROOT, "%.2f", Math.max(0, hold)), String.format(Locale.ROOT, "%.2f", g.release()),
                t.item != null ? itemId
                        : wrist == 1 || wrist == 2 ? "nothing (" + itemId + " worn on the " + (wrist == 2 ? "left" : "right") + " wrist)"
                                : wrist == 3 ? "nothing (" + itemId + " worn)" : "nothing",
                ownFirstPerson(t.id) ? " (own body in first person: not seen)" : "");
    }

    public static boolean megaRing(int trainerId, int pokemonId, int wrist, boolean drawn) {
        return overWalk(Gestures.RING, trainerId, pokemonId, wrist, drawn);
    }

    public static boolean oldMegaRaise(int trainerId, int pokemonId, int wrist, boolean drawn) {
        return overWalk(Gestures.MEGA, trainerId, pokemonId, wrist, drawn);
    }

    private static boolean overWalk(int kind, int trainerId, int pokemonId, int wrist, boolean drawn) {
        transform(trainerId, pokemonId, kind, 0, null, wrist, drawn, false);
        Trainer t = TRAINERS.get(trainerId);
        if (t == null || t.kind != kind || t.track.acting(now()) != BattleMotions.TRANSFORM) return false;
        t.overWalk = true;
        return true;
    }

    public static DynamaxPalette palette(int trainerId) {
        Trainer t = TRAINERS.get(trainerId);
        return t == null ? DynamaxPalette.RED : t.palette;
    }

    public static double maxCatch(int trainerId, int pokemonId, double from, PokeBall ball) {
        transform(trainerId, pokemonId, Gestures.DYNAMAX);
        Trainer t = TRAINERS.get(trainerId);
        if (t == null || t.kind != Gestures.DYNAMAX || t.track.acting(now()) != BattleMotions.TRANSFORM || t.track.actTime(now()) > 0.5)
            return Double.NaN;
        t.track.skip(from);
        t.ball = ball;
        double now = now();
        return now - t.track.actTime(now);
    }

    public static double teraCatch(int trainerId, PokeBall ball) {
        transform(trainerId, -1, Gestures.CATCH);
        Trainer t = TRAINERS.get(trainerId);
        if (t == null || t.kind != Gestures.CATCH || t.track.acting(now()) != BattleMotions.TRANSFORM || t.track.actTime(now()) > 0.5)
            return Double.NaN;
        t.ball = ball;
        return now() - t.track.actTime(now());
    }

    public static @Nullable Vec3 ballInHandAt(int trainerId, double at, float partial) {
        Trainer t = TRAINERS.get(trainerId);
        Minecraft mc = Minecraft.getInstance();
        Entity e = t == null || mc.level == null ? null : entity(mc, trainerId);
        return e instanceof LivingEntity living ? ballInWorld(t, living, at, partial) : null;
    }

    public static double handBallRadius(int trainerId) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : entity(mc, trainerId);
        return 4 * BattleBall.SIZE / 16 * RENDER_SCALE * (e instanceof LivingEntity living ? living.getScale() : 1);
    }

    public static boolean retime(int trainerId, double hold) {
        Trainer t = TRAINERS.get(trainerId);
        if (t == null || t.track.act == null || t.track.act.kind() != BattleMotions.TRANSFORM) return false;
        BattleMotions.Track.Act a = t.track.act;
        boolean done = Gestures.retime(a.gesture(), hold, now() - a.start());
        if (done) {
            t.itemUntil = a.gesture().itemUntil();
            t.glowTo = a.gesture().release();
        }
        return done;
    }

    static double release(SendStyle style) {
        return Math.max(0.05, Math.min(SendStyles.MOST_RELEASE, style.release()));
    }

    private static double aim(LivingEntity trainer, PokemonEntity mon, float partial) {
        Vec3 d = mon.getPosition(partial).subtract(trainer.getPosition(partial));
        if (d.x * d.x + d.z * d.z < 1e-4) return 0;
        double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
        return Mth.wrapDegrees(yaw - Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot));
    }

    private static boolean animatable(Entity target, PokemonEntity mon) {
        if (!person(target) || !(target instanceof LivingEntity living)) return false;
        if (living.isPassenger() || living.isSleeping() || living.isSwimming() || living.isFallFlying() || living.isVisuallySwimming())
            return false;
        if (ownFirstPerson(target.getId())) return false;
        if (!BattleTrainers.inRaidDen(target)) return false;
        if (IN.contains(target.getId()) || mon.isBattling()) return true;
        Trainer t = TRAINERS.get(target.getId());
        double since = t == null ? Double.NaN : t.track.sinceOff(now());
        return since < GRACE;
    }

    private static String notAnimatable(@Nullable Entity target, int id) {
        if (target == null) return id < 0 ? "no phase target" : "its trainer, entity " + id + ", isn't on this client";
        if (!person(target) || !(target instanceof LivingEntity living))
            return "the trainer is a " + target.getClass().getSimpleName() + ", not a person we pose";
        if (living.isPassenger()) return "riding";
        if (living.isSleeping() || living.isSwimming() || living.isFallFlying() || living.isVisuallySwimming())
            return "sleeping, swimming or gliding";
        if (ownFirstPerson(target.getId())) return "this client's own body in first person";
        if (!BattleTrainers.inRaidDen(target)) return "not in a raid den";
        return "not in a battle";
    }

    private static void noNullOffset(PokemonClientDelegate d) {
        if (d.getSendOutOffset() == null && d.getSendOutPosition() != null)
            d.setSendOutOffset(d.getCurrentEntity().position().subtract(d.getSendOutPosition()));
    }

    private static void leave(Minecraft mc, Hold hold, PokemonEntity mon, double now, float partial) {
        Trainer t = TRAINERS.get(hold.trainer);
        Entity trainer = entity(mc, hold.trainer);
        Vec3 from = t != null && trainer instanceof LivingEntity living ? ballInWorld(t, living, hold.leave, partial)
                : mon.position().add(0, 0.5, 0);
        Vec3 to = mon.position();
        hold.path = BallPath.plan(new double[]{from.x, from.y, from.z}, new double[]{to.x, to.y, to.z}, hold.flight - (now - hold.leave));
    }

    private static void drawBalls(RenderLevelStageEvent context) {
        if (HOLDS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double now = now();
        Vec3 camera = context.getCamera().getPosition();
        float partial = context.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Map.Entry<PokemonEntity, Hold> e : HOLDS.entrySet()) {
            Hold hold = e.getValue();
            if (hold.path == null || hold.ball == null || e.getKey().isRemoved()) continue;
            double t = now - hold.leave;
            boolean open = hold.released && hold.delegate.getBallDone();
            if (t < 0 || open || t > hold.path.length + 0.3) continue;
            BattleBall.world(buffers, camera, hold.ball, hold.path.at(t), BallPath.SIZE, partial);
        }
        ArenaFx.drew();
    }

    private static void release(Minecraft mc, Hold hold, double now, float partial) {
        PokemonClientDelegate d = hold.delegate;
        if (d.getPhaseTarget() == null) d.setPhaseTarget(hold.trainer);
        replay(d);
        PokemonEntity mon = d.getCurrentEntity();
        double[] end = hold.path != null ? hold.path.at(hold.path.length) : null;
        d.setSendOutPosition(end != null ? new Vec3(end[0], end[1], end[2]) : mon.position().add(0, BallPath.RADIUS, 0));
        d.setSendOutOffset(Vec3.ZERO);
    }

    private static void beamFrom(Minecraft mc, Trainer t, PokemonEntity mon, double now, float partial) {
        Entity trainer = entity(mc, t.id);
        if (!(trainer instanceof LivingEntity living) || !(mon.getDelegate() instanceof PokemonClientDelegate d)) return;
        Vec3 ball = ballInWorld(t, living, now, partial);
        d.setSendOutPosition(ball);
        noNullOffset(d);
        RecallBeams.ball(mon, ball);
        if (trainer instanceof Player player) {
            RecallArmAnimationTracker.RecallAnim anim = RecallArmAnimationTracker.INSTANCE.get(player.getUUID());
            if (anim != null) anim.setBeamOrigin(ball);
        }
    }

    static Vec3 ballInWorld(Trainer t, LivingEntity trainer, double now, float partial) {
        Motion.Rig rig = rigAt(t, trainer, t.track.body(now), partial);
        double[] px = BattleMotions.ball(rig.part[BattleMotions.RIGHT_ARM], t.slim);
        double[] off = BattleMotions.world(px, Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot),
                RENDER_SCALE * trainer.getScale());
        return trainer.getPosition(partial).add(off[0], off[1], off[2]);
    }

    public static @Nullable Vec3 ballInHand(int trainerId, float partial) {
        Trainer t = TRAINERS.get(trainerId);
        Minecraft mc = Minecraft.getInstance();
        Entity e = t == null || mc.level == null ? null : entity(mc, trainerId);
        return e instanceof LivingEntity living ? ballInWorld(t, living, now(), partial) : null;
    }

    public static @Nullable Vec3 bigBallInWorld(int trainerId, double at, float partial) {
        Trainer t = TRAINERS.get(trainerId);
        Minecraft mc = Minecraft.getInstance();
        Entity e = t == null || mc.level == null ? null : entity(mc, trainerId);
        if (!(e instanceof LivingEntity trainer)) return null;
        BattleMotions.Body body = t.track.body(at);
        if (body.bigR <= 0) return null;
        Motion.Rig rig = rigAt(t, trainer, body, partial);
        double[] px = BattleMotions.bigAt(rig.part[BattleMotions.BODY], rig.part[BattleMotions.RIGHT_ARM], t.slim, body);
        double[] off = BattleMotions.world(px, Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot),
                RENDER_SCALE * trainer.getScale());
        return trainer.getPosition(partial).add(off[0], off[1], off[2]);
    }

    public static double bigBallRadius(int trainerId) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : entity(mc, trainerId);
        double scale = e instanceof LivingEntity living ? living.getScale() : 1;
        return DynamaxGesture.BIG_R / 16 * RENDER_SCALE * scale;
    }

    public static @Nullable Vec3 itemOrigin(int trainerId, float partial) {
        Trainer t = TRAINERS.get(trainerId);
        Minecraft mc = Minecraft.getInstance();
        Entity e = t == null || mc.level == null ? null : entity(mc, trainerId);
        if (!(e instanceof LivingEntity trainer) || t.track.acting(now()) != BattleMotions.TRANSFORM) return null;
        boolean worn = t.wrist == 1 || t.wrist == 2;
        boolean tera = t.kind == Gestures.TERA;
        if (!worn && !tera) return null;
        Motion.Rig rig = rigAt(t, trainer, t.track.body(now()), partial);
        boolean left = t.wrist == 2;
        double[] px = worn ? BattleMotions.stone(rig.part[left ? BattleMotions.LEFT_ARM : BattleMotions.RIGHT_ARM], left, t.slim)
                : BattleMotions.orbEmblem(rig.part[BattleMotions.RIGHT_ARM], t.slim);
        double[] off = BattleMotions.world(px, Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot),
                RENDER_SCALE * trainer.getScale());
        return trainer.getPosition(partial).add(off[0], off[1], off[2]);
    }

    private static Motion.Rig rigAt(Trainer t, LivingEntity trainer, BattleMotions.Body body, float partial) {
        Motion.Rig rig = Motion.Rig.rest(t.slim);
        float bodyYaw = Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot);
        float headYaw = Mth.rotLerp(partial, trainer.yHeadRotO, trainer.yHeadRot);
        rig.part[BattleMotions.HEAD][3] = (float) Math.toRadians(trainer.getViewXRot(partial));
        rig.part[BattleMotions.HEAD][4] = (float) Math.toRadians(Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -85f, 85f));
        BattleMotions.build(rig, body);
        return rig;
    }
}
