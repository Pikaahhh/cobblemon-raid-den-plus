package dev.raiddenplus.battleanim;

import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.mega.DynamaxPalette;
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
import dev.raiddenplus.compat.TeraCatchClient;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.helper.HelperNpcRenderer;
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

/**
 * Client side of the trainer battle animations in raid battles. The motions themselves are in BattleMotions.
 * <ul>
 * <li>Stance: while a player is a trainer in an ongoing held battle (BattleTrainers' list for this level, or introStance for the raid
 * line) their body takes the battle stance, fading in and out over Timing.STANCE_FADE, with their own head look laid on top.</li>
 * <li>Throw: Cobblemon's send-out sets the Pokémon's BEAM_MODE to 1 with PHASING_TARGET_ID the trainer, and every client then flies the
 * ball from the trainer for POKEBALL_AIR_TIME. mixin.SendOutHoldMixin holds that update back (the Pokémon stays invisible and scaled to
 * 0, as during Cobblemon's own flight) while the trainer winds up (Hold). The throw turns towards where the Pokémon will stand, and at
 * its release our ball leaves the hand on its own path (BallPath, drawn by drawBalls). The held update goes back to Cobblemon FLIGHT
 * seconds before that path ends, with sendOutPosition at the path's end, so Cobblemon's undrawn flight (mixin.SendOutBallMixin) ends
 * with the flash and the Pokémon where our ball lands. mixin.BeamModeHoldMixin keeps the client's beam mode at 1 meanwhile. A second
 * send-out during the wind-up joins the same throw. Trainers whose bodies we don't pose (riding, sleeping, swimming, flying, not a
 * player) and this client's own player in first person are not held.</li>
 * <li>Safety: a beam update that arrives before its delegate has its Pokémon is held and retried each tick (synced, tickHolds), and
 * every held Pokémon is kept hidden until its release (guard). Only send-outs in a raid den are held. mixin.SendOutSwingMixin drops
 * the server's arm swing for battle send-outs in a raid den and quietSwing hides it on posed trainers (mixin.TrainerSwingMixin).</li>
 * <li>Recall: Cobblemon's recall beam (BEAM_MODE 3) plays the recall with the ball held out at the Pokémon. The beam starts at the ball
 * in the hand (the delegate's sendOutPosition, and for a player Cobblemon's RecallArmAnimationTracker beam origin). Cobblemon only
 * draws it while the Pokémon is in view, so RecallBeams covers the rest.</li>
 * <li>During the wind-up and the recall the Pokémon's own ball is drawn in the right hand (BattleBall), and Cobblemon's player recall
 * ball is hidden (mixin.RecallBallMixin).</li>
 * <li>Item gestures: arena.ArenaTransform tells every client in the battle a transformation is coming, and the trainer whose Pokémon
 * it is plays that kind's gesture over their stance, turned towards the Pokémon (transform). The raid gestures (cheer, ready, Max
 * signal) work the same way.</li>
 * </ul>
 * mixin.PlayerPoseMixin poses a player at the end of PlayerModel.setupAnim (posePlayer), and HelperNpcRenderer's pose hook a raid
 * helper (poseNpc). What the BattleBall layer draws this frame is
 * kept per entity (Frame), and held items are hidden meanwhile (mixin.HeldItemHideMixin). The vanilla first-person hand is never
 * touched.
 */
public final class BattleAnims {
    /** The scale LivingEntityRenderer draws player models at. */
    static final double RENDER_SCALE = 0.9375;
    /** Seconds after a battle's end a recall still plays (the Pokémon called back as it ends). */
    static final double GRACE = 3;
    /** The least time the beam mode stays held after the hand-back. Cobblemon's ball is under way by then (ballDone stays false until
     *  it lands). */
    static final double FLIGHT_SPARE = 0.25;
    /** Walk animation speeds over which walking fades the battle pose out. */
    static final float WALK_FROM = 0.08f, WALK_OVER = 0.25f;

    /**
     * What a posed body shows this frame, kept per entity id. It is written as the body is posed in PlayerModel.setupAnim and read by
     * the BattleBall layer drawn right after.
     * <ul>
     * <li>ball: the ball or gesture item in the hands, or null.</li>
     * <li>wornGlow: a worn gesture item gathering power, {1 left wrist or 0 right, glow, 1 if we draw the band, 1 for Mega Evolution
     * (the Key Stone sparkle)}.</li>
     * <li>dynamaxBall: the arena Dynamax ball in the hands, set from when it stops being the Pokémon's own ball, {x, y, z in model
     *     px, radius px, grown 0 to 1, seconds in, trainer id}.</li>
     * <li>hideHeld: hide the items held in both hands.</li>
     * <li>torso: the torso as vanilla posed it before the battle pose, {x, y, z, xRot, yRot, zRot}, or null when not posed
     *     (followTorso).</li>
     * </ul>
     */
    static final class Frame {
        Shown ball;
        float[] wornGlow, dynamaxBall, torso;
        boolean hideHeld;
    }

    private static final Int2ObjectOpenHashMap<Frame> FRAMES = new Int2ObjectOpenHashMap<>();

    private static final IntOpenHashSet IN = new IntOpenHashSet();
    private static final Int2ObjectOpenHashMap<Trainer> TRAINERS = new Int2ObjectOpenHashMap<>();
    private static final Map<PlayerModel, float[]> BEFORE = new WeakHashMap<>();
    private static final Map<PokemonEntity, Hold> HOLDS = new IdentityHashMap<>();

    /** A copy of the entity ids of the held battles' trainers in this level, as this client last heard. */
    public static int[] heldTrainers() {
        return IN.toIntArray();
    }

    private static final Map<PokemonEntity, Boolean> SEEN = new WeakHashMap<>();
    private static final List<PokemonClientDelegate> PENDING_THROWS = new ArrayList<>(), PENDING_RECALLS = new ArrayList<>();
    /** A held send-out's trainer as first seen, and when it was first checked (throwFor). */
    private static final Map<PokemonClientDelegate, Integer> PENDING_TRAINER = new IdentityHashMap<>();
    private static final Map<PokemonClientDelegate, Double> PENDING_SINCE = new IdentityHashMap<>();
    /** How long a held send-out waits for its trainer's id before it goes on unthrown. */
    private static final double TRAINER_WAIT = 1.0;
    /** Beam updates that arrived before their Pokémon was attached to its delegate (synced). They are held and retried each tick, and
     *  dropped after DEFER_WAIT seconds. */
    private static final Map<PokemonClientDelegate, Set<EntityDataAccessor<?>>> DEFERRED = new IdentityHashMap<>();
    private static final Map<PokemonClientDelegate, Double> DEFERRED_SINCE = new IdentityHashMap<>();
    private static final double DEFER_WAIT = 2.0;
    /** Trainers (entity ids) whose battle send-out was just held, and when. Their arm swing stays hidden for SENDER_QUIET seconds, even
     *  before BattleTrainers says they're battling (quietSwing). */
    private static final Int2DoubleOpenHashMap SENDERS = new Int2DoubleOpenHashMap();
    /** The Pokémon of each SENDERS entry; only a Pokémon in battle counts (its battle id arrives just after its beam mode). */
    private static final Int2ObjectOpenHashMap<PokemonEntity> SENDER_MONS = new Int2ObjectOpenHashMap<>();
    private static final double SENDER_QUIET = 1.5;
    /** Held Pokémon already logged as shown or started by something else, so each is logged once. */
    private static final Map<PokemonEntity, Boolean> LEAK_SHOWN = new WeakHashMap<>(), LEAK_STARTED = new WeakHashMap<>();
    private static boolean replaying;
    private static ClientLevel lastLevel;

    /** What BattleBall draws in a posed body's hands: the ball (or item instead, with its glow), the arm build, where (at, its centre in
     *  model px, or null for the right palm), its size, and its spin in degrees about the model's x. */
    record Shown(PokeBall ball, boolean slim, double[] at, float spin, float size, ItemStack item, float glow) {
        Shown(PokeBall ball, boolean slim) {
            this(ball, slim, null, 0f, BattleBall.SIZE, null, 0f);
        }
    }

    /** One trainer on this client: their timeline, style, arm build, the Pokémon their recall beam is on, and the ball. */
    static final class Trainer {
        final int id;
        /** The Dynamax colours of the Pokémon its gesture is for. */
        DynamaxPalette palette = DynamaxPalette.RED;
        final BattleMotions.Track track;
        SendStyle style = SendStyles.get(SendStyles.OVERHAND);
        boolean slim;
        PokemonEntity beamed;
        PokeBall ball;
        /** A gesture's item (BattleBall draws it in the right hand until itemUntil, in act seconds) and the glow window while it
         *  gathers (glowFrom to glowTo, the hold to the release). */
        ItemStack item;
        double itemUntil, glowFrom, glowTo;
        /** Where the gesture's item is worn (arena.ArenaNet: 1 right wrist, 2 left wrist, 3 elsewhere, 0 held in the hand). */
        int wrist;
        /** Whether we draw a Mega Bracelet on that wrist because the trainer doesn't wear one. */
        boolean drawnBand;
        /** The gesture's kind (gestures.Gestures.MEGA, TERA, ...), or -1. */
        int kind = -1;
        /** Why this trainer's battle pose wasn't drawn last time, or null if it was; logged when it changes. */
        String notDrawn;

        Trainer(int id) {
            this.id = id;
            track = new BattleMotions.Track((id * 0.6180339887) % 1 * 13.1);
        }
    }

    /** A send-out held back while its trainer winds up. The ball leaves the hand at leave and follows its BallPath for flight seconds
     *  (drawn by drawBalls on every client). Cobblemon's send-out is handed back at release, FLIGHT before the path ends, so its undrawn
     *  flight ends with the flash and the Pokémon where our ball lands. */
    static final class Hold {
        final PokemonClientDelegate delegate;
        final int trainer;
        final double leave, release, flight;
        final PokeBall ball;
        boolean released;
        /** Whether its send-out effect has played (SendOutFx, as the ball opens). */
        boolean fx;
        /** The ball's path from the moment it leaves the hand; null before. */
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
        // the ball, a gesture's item and the Dynamax ball's grid in a posed player's or helper's hands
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
        // recall beams while the Pokémon is out of view
        RenderStages.start(context -> RecallBeams.frameStarted());
        RenderStages.afterEntities(RecallBeams::draw);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> RecallBeams.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> Minecraft.getInstance().execute(BattleAnims::clear));
        // the transformation sequences and effects
        ArenaClient.register();
    }

    static double now() {
        return System.nanoTime() / 1e9;
    }

    /** Where each trainer's gesture item was last drawn (the held item's centre or the wrist wearing it), in world coordinates, with the
     *  time (now()). arena.ArenaFx puts the Tera Orb's swirl and the Key Stone's flare there, and the camera looks at it. */
    private static final Map<Integer, double[]> HANDS = new ConcurrentHashMap<>();

    static void handSeen(int id, double x, double y, double z) {
        if (ShaderPacks.shadowPass()) return;   // the shadow pass is posed from the sun, not the camera
        if (HANDS.size() > 64) HANDS.clear();
        HANDS.put(id, new double[] {x, y, z, now()});
    }

    /** For BattleBall's band sparks: whether this trainer's gesture is the Max raid signal (a Dynamax Band, gathered in the band's
     *  middle). */
    public static boolean signalling(int id) {
        Trainer t = TRAINERS.get(id);
        return t != null && t.kind == Gestures.SIGNAL;
    }

    /** Where the trainer's gesture item was last drawn, if that was within the last within seconds; null otherwise. */
    public static @Nullable Vec3 handAt(int id, double within) {
        double[] h = HANDS.get(id);
        return h == null || now() - h[3] > within ? null : new Vec3(h[0], h[1], h[2]);
    }

    private static void clear() {
        IN.clear();
        TRAINERS.clear();
        FRAMES.clear();
        for (Hold hold : new ArrayList<>(HOLDS.values())) if (!hold.released) replay(hold.delegate);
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

    /** Puts these trainers in the battle stance now, before their battle starts, for the Tera raid intro's line shot
     *  (compat.SvRaidIntroClient). BattleTrainers' list takes over once their battles start. */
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

    // ------------------------------------------------------------------ who is battling
    private static void receive(BattleTrainers.Trainers payload) {
        Minecraft mc = Minecraft.getInstance();
        double now = now();
        IntOpenHashSet was = new IntOpenHashSet(IN);
        IN.clear();
        for (int id : payload.ids()) IN.add(id);
        for (int id : IN) {
            if (was.contains(id)) continue;
            trainer(mc, id).track.battle(true, now);
            RaidDenPlus.LOGGER.debug("{} takes the battle stance", name(mc, id));
            // the server named an entity this client doesn't have
            if (entity(mc, id) == null)
                RaidDenPlus.LOGGER.debug("Trainer entity {} from the server isn't on this client (entity {}; this client's player is {} {}), so no stance shows for it",
                        id, id, mc.player == null ? "none" : mc.player.getName().getString(), mc.player == null ? "" : "as " + mc.player.getId());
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

    /** Whether this is a body we pose: a player or a raid helper (HelperNpc, which is drawn with the player model). */
    static boolean person(@Nullable Entity e) {
        return e instanceof Player || e instanceof HelperNpc;
    }

    /** Whether this body is drawn with slim arms: a player's skin model, or the model HelperNpcRenderer picks for a helper's look. */
    static boolean slim(Entity e) {
        if (e instanceof AbstractClientPlayer player) return player.getSkin().model() == PlayerSkin.Model.SLIM;
        return e instanceof HelperNpc person && person.look().slim() && !person.look().tall();
    }

    /** The entity with this id on this client. The local player is matched by its own id first, since after a respawn the level's
     *  lookup can have it under another. */
    private static @Nullable Entity entity(Minecraft mc, int id) {
        if (mc.player != null && mc.player.getId() == id) return mc.player;
        return mc.level == null ? null : mc.level.getEntity(id);
    }

    // ------------------------------------------------------------------ posing
    /** Called by mixin.PlayerPoseMixin at the end of PlayerModel.setupAnim to apply a player trainer's battle stance, throw, recall or
     *  gesture. Returns false for a body we leave alone (riding, sleeping, swimming, gliding, or this client's own body in first person). */
    public static boolean posePlayer(PlayerModel<?> m, AbstractClientPlayer player, float partial) {
        return pose(m, player, partial);
    }

    /** HelperNpcRenderer's pose hook, after the helper's own animation: a raid helper trainer's battle stance, throw, recall or
     *  gesture, as for a player. Returns whether it posed the body. */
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
        double now = now();
        boolean upright = upright(entity, partial), firstPerson = ownFirstPerson(entity.getId());
        double battle = t.track.weight(now), walk = 1 - Motion.smooth((entity.walkAnimation.speed(partial) - WALK_FROM) / WALK_OVER);
        notDrawn(t, battle <= 0 ? null : !upright ? "not upright (riding, sleeping, swimming or gliding)"
                : firstPerson ? "own body in first person" : walk <= 0 ? "walking" : null);
        if (!upright || firstPerson) return false;
        boolean slim = slim(entity);
        t.slim = slim;
        double w = battle * walk;
        if (w <= 0) return false;
        // hide held items while a battle pose is drawn; our ball and gesture items are drawn by BattleBall instead
        f.hideHeld = true;
        BattleMotions.Body body = t.track.body(now);
        f.torso = new float[]{m.body.x, m.body.y, m.body.z, m.body.xRot, m.body.yRot, m.body.zRot};
        posed(m, rig -> BattleMotions.blend(rig, body, w));
        if (w > 0.5 && t.ball != null && holdsBall(t, now)) f.ball = new Shown(t.ball, slim);
        if (w > 0.3 && t.kind == Gestures.CATCH && t.ball != null && t.track.acting(now) == BattleMotions.TRANSFORM
                && t.track.actTime(now) < TeraCatchGesture.RELEASE) f.ball = new Shown(t.ball, slim);
        if (w > 0.5 && t.kind == Gestures.DYNAMAX && t.track.acting(now) == BattleMotions.TRANSFORM) dynamaxBall(m, f, t, body, slim, now);
        if (w > 0.3 && (t.item != null || t.wrist == 1 || t.wrist == 2) && t.track.acting(now) == BattleMotions.TRANSFORM) {
            double into = t.track.actTime(now);
            if (into < t.itemUntil) {
                float glow = (float) (Motion.smooth((into - t.glowFrom + 0.3) / 0.6) * (1 - Motion.smooth((into - t.glowTo) / 0.35)));
                if (t.wrist == 1 || t.wrist == 2) {
                    // worn: Mega Showdown draws it on the wrist, and we add the sparks
                    f.wornGlow = new float[] {t.wrist == 2 ? 1f : 0f, glow, t.drawnBand ? 1f : 0f,
                            t.kind == Gestures.MEGA ? 1f : 0f};
                } else {
                    // the gesture's item in place of whatever is held
                    f.ball = new Shown(null, slim, null, 0f, BattleBall.SIZE, t.item, glow);
                }
            }
        }
        return true;
    }

    /** Copies the six parts into a rig, poses it with how, and copies the result back. */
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

    /** Logs when a battling trainer's body stops or starts being drawn with its battle stance, and why; reason null means drawn. */
    private static void notDrawn(Trainer t, @Nullable String reason) {
        if (Objects.equals(t.notDrawn, reason)) return;
        String was = t.notDrawn;
        t.notDrawn = reason;
        Minecraft mc = Minecraft.getInstance();
        if (reason != null) RaidDenPlus.LOGGER.debug("{}'s battle stance not drawn: {}", name(mc, t.id), reason);
        else if (was != null) RaidDenPlus.LOGGER.debug("{}'s battle stance drawn again (was: {})", name(mc, t.id), was);
    }

    /** The arena Dynamax ball in this body's hands (gestures.DynamaxGesture) until the throw's release: the Pokémon's own ball for the
     *  recall, then, from when it starts to grow, the Dynamax ball at every size (Frame.dynamaxBall: BattleBall draws it in GiantBall's
     *  look), where the gesture holds it on the posed torso (BattleMotions.bigAt). */
    private static void dynamaxBall(PlayerModel<?> m, Frame f, Trainer t, BattleMotions.Body body, boolean slim, double now) {
        double u = t.track.actTime(now);
        if (u < 0 || u >= DynamaxGesture.RELEASE || body.bigR <= 0) return;
        float[] torso = {m.body.x, m.body.y, m.body.z, m.body.xRot, m.body.yRot, m.body.zRot};
        float[] arm = {m.rightArm.x, m.rightArm.y, m.rightArm.z, m.rightArm.xRot, m.rightArm.yRot, m.rightArm.zRot};
        double[] at = BattleMotions.bigAt(torso, arm, slim, body);
        double grown = DynamaxGesture.grown(u);
        // the Pokémon's own ball until it starts to grow, then the Dynamax ball (Cobblemon's Premier Ball model in GiantBall's look)
        boolean dynamax = grown >= 0.04 || t.ball == null;
        PokeBall ball = dynamax ? PokeBalls.INSTANCE.getPREMIER_BALL() : t.ball;
        f.ball = new Shown(ball, slim, at, 0f, (float) (body.bigR / 4.0), null, 0f);
        if (dynamax) f.dynamaxBall = new float[]{(float) at[0], (float) at[1], (float) at[2], (float) body.bigR, (float) grown, (float) u, t.id};
    }

    /** Whether the ball is in the hand: a throw before its release, or a recall until the ball is put away. */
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

    /** What this body shows this frame, or null. */
    static @Nullable Frame frame(int id) {
        return FRAMES.isEmpty() ? null : FRAMES.get(id);
    }

    /**
     * For a worn item drawn in the body's own frame instead of on a model part (Mega Showdown's belt and chest accessories, which
     * assume the torso only moves for a crouch): moves the pose stack by how the battle pose moved the torso from where vanilla put it,
     * so the item stays on the torso (mixin.TorsoAccessoryMixin). Does nothing for a body not posed this frame.
     */
    public static void followTorso(PoseStack poseStack, EntityModel<?> model, Entity entity) {
        if (!(model instanceof HumanoidModel<?> m)) return;
        Frame f = frame(entity.getId());
        if (f == null || f.torso == null) return;
        float[] from = f.torso;
        ModelPart to = m.body;
        // the posed torso's transform, then the inverse of vanilla's
        poseStack.translate(to.x / 16f, to.y / 16f, to.z / 16f);
        poseStack.mulPose(new Quaternionf().rotationZYX(to.zRot, to.yRot, to.xRot));
        poseStack.mulPose(new Quaternionf().rotationZYX(from[5], from[4], from[3]).conjugate());
        poseStack.translate(-from[0] / 16f, -from[1] / 16f, -from[2] / 16f);
    }

    /** Whether this player's held items are hidden this frame (mixin.HeldItemHideMixin). */
    public static boolean hidesHeld(int id) {
        Frame f = frame(id);
        return f != null && f.hideHeld;
    }

    // ------------------------------------------------------------------ Cobblemon's send-out and recall
    /**
     * Called by mixin.SendOutHoldMixin before PokemonClientDelegate.onSyncedDataUpdated; returns true to swallow the update. A fresh
     * send-out (BEAM_MODE 1, ball not flying) is held until the next frame finds its trainer. Repeats and server-side resets (beam mode
     * 0, phasing target -1) for a held send-out are swallowed. A recall (BEAM_MODE 3) releases any hold and is handled next frame.
     */
    public static boolean synced(PokemonClientDelegate delegate, EntityDataAccessor<?> data) {
        if (replaying) return false;
        if (data == PokemonEntity.getASPECTS()) {
            // arena Dynamax: the Gigantamax form and Mega Showdown's msd:dmax wait until the Pokémon comes out of the ball
            try {
                return DynamaxShow.holdsAspects(delegate.getCurrentEntity());
            } catch (RuntimeException notYet) {
                return false;
            }
        }
        boolean beam = data == PokemonEntity.getBEAM_MODE(), target = data == PokemonEntity.getPHASING_TARGET_ID();
        if (!beam && !target) return false;
        PokemonEntity entity;
        try {
            entity = delegate.getCurrentEntity();
        } catch (RuntimeException notYet) {
            // not attached to its Pokémon yet: in a raid den, hold the update and retry each tick rather than let a send-out through
            // unheld
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || !BattleTrainers.inRaidDen(mc.level)) return false;
            boolean first = !DEFERRED.containsKey(delegate);
            DEFERRED.computeIfAbsent(delegate, k -> new HashSet<>()).add(data);
            DEFERRED_SINCE.putIfAbsent(delegate, now());
            if (first) RaidDenPlus.LOGGER.debug("A beam update arrived before its Pokemon was attached; holding it");
            return true;
        }
        if (DEFERRED.containsKey(delegate)) {
            // an earlier update is still waiting, so this one waits with it
            DEFERRED.get(delegate).add(data);
            return true;
        }
        if (TeraCatchClient.owns(entity)) return false;   // the Tera catch draws its own ball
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
        // raid battles only; wild, trainer and PvP send-outs are left to Cobblemon
        if (!BattleTrainers.inRaidDen(entity)) return false;
        if (mode == 1 && (!delegate.getBallDone() || SEEN.containsKey(entity)))
            RaidDenPlus.LOGGER.debug("Send-out of {} not held (ball done {}, seen {}), so Cobblemon's own plays", entity.getPokemon().getSpecies().getName(),
                    delegate.getBallDone(), SEEN.containsKey(entity));
        if (mode != 1 || !delegate.getBallDone() || SEEN.containsKey(entity)) return false;
        hold(delegate, entity);
        return true;
    }

    /** Holds a fresh send-out: hides the Pokémon (as Cobblemon's own flight does) and looks for its throw each frame from now on. */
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

    /** Whether this Pokémon's send-out is ours (held, winding up, or handed back with its ball not yet open), so its effect is too. */
    static boolean holding(PokemonEntity e) {
        if (!HOLDS.isEmpty() && HOLDS.containsKey(e)) return true;
        for (PokemonClientDelegate d : PENDING_THROWS) if (d.getCurrentEntity() == e) return true;
        return false;
    }

    /** Where a held send-out's ball opens: the ball's centre at the end of its path (release sets Cobblemon's sendOutPosition there). */
    private static Vec3 openAt(Hold hold, PokemonEntity mon) {
        double[] end = hold.path != null ? hold.path.at(hold.path.length) : null;
        return end != null ? new Vec3(end[0], end[1], end[2]) : mon.position().add(0, BallPath.RADIUS, 0);
    }

    /** Describes the opening for the send-out effect's log line. */
    private static String effectHow(Minecraft mc, Hold hold, double now, boolean late) {
        double end = hold.leave + (hold.path != null ? hold.path.length : hold.flight);
        return String.format(Locale.ROOT, "ball of %s opened %.2f s %s its way's end%s", name(mc, hold.trainer),
                Math.abs(now - end), now >= end ? "after" : "before", late ? ", Cobblemon's ball never opened here (played anyway)" : "");
    }

    /** Each client tick: retries the deferred beam updates and keeps every held Pokémon hidden until our throw releases it. */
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
                    for (EntityDataAccessor<?> a : data) d.onSyncedDataUpdated(a);
                } finally {
                    replaying = false;
                }
            }
        }
        if (!SENDERS.isEmpty()) {
            SENDERS.int2DoubleEntrySet().removeIf(en -> now - en.getDoubleValue() > SENDER_QUIET);
            SENDER_MONS.keySet().removeIf(id -> !SENDERS.containsKey((int) id));
        }
        for (PokemonClientDelegate d : PENDING_THROWS) guard(d, d.getCurrentEntity());
        for (Map.Entry<PokemonEntity, Hold> en : HOLDS.entrySet()) if (!en.getValue().released) guard(en.getValue().delegate, en.getKey());
    }

    /** Keeps a held send-out hidden before its release, and logs if something else shows it or starts Cobblemon's send-out on it. */
    private static void guard(PokemonClientDelegate d, PokemonEntity e) {
        if (e.isRemoved()) return;
        String name = e.getPokemon().getSpecies().getName();
        if (!d.getBallDone() && LEAK_STARTED.put(e, Boolean.TRUE) == null)
            RaidDenPlus.LOGGER.warn("Cobblemon's send-out of {} started while the battle throw was still holding it", name);
        if (!e.isInvisible() || d.getActiveSendoutScale() > 0f) {
            if (LEAK_SHOWN.put(e, Boolean.TRUE) == null)
                RaidDenPlus.LOGGER.warn("Something showed {} before the battle throw released it (invisible {}, scale {}); hiding it again", name,
                        e.isInvisible(), String.format(Locale.ROOT, "%.2f", d.getActiveSendoutScale()));
            e.setInvisible(true);
            d.setActiveSendoutScale(0f);
        }
        e.setSilent(true);
    }

    /** Whether the client keeps this Pokémon's beam mode at 1 for a held send-out (mixin.BeamModeHoldMixin). Never true for the
     *  integrated server's entities, which share the class. */
    public static boolean beamHeld(PokemonEntity entity) {
        if (HOLDS.isEmpty() && PENDING_THROWS.isEmpty() || !entity.level().isClientSide()) return false;
        if (HOLDS.containsKey(entity)) return true;
        for (PokemonClientDelegate d : PENDING_THROWS) if (d.getCurrentEntity() == entity) return true;
        return false;
    }

    /** Whether we draw this Pokémon's send-out ball ourselves (drawBalls), so Cobblemon's renderer skips its own (mixin.SendOutBallMixin). */
    public static boolean ownsFlight(PokemonEntity entity) {
        if (HOLDS.isEmpty()) return false;
        Hold hold = HOLDS.get(entity);
        return hold != null;
    }

    /**
     * Whether to hide this trainer's vanilla arm swing (mixin.TrainerSwingMixin). Cobblemon's send-out swings the trainer's main arm
     * (sent by the server, and again on a player's own client when the send-out is handed back), which would flash up at a battle's
     * start under our throw. True for a player we pose or are about to: in a battle on BattleTrainers' list, with one of our timelines
     * running, throwing for a held send-out, or the trainer of a held send-out still being identified (its phasing target or owner), or
     * a player whose battle send-out was held in the last SENDER_QUIET seconds. Only in a raid den, and never for a body we leave alone.
     */
    public static boolean quietSwing(LivingEntity entity) {
        if (!person(entity) || !entity.level().isClientSide() || !BattleTrainers.inRaidDen(entity)) return false;
        return quietByBattle(entity);
    }

    private static boolean quietByBattle(LivingEntity entity) {
        if (IN.isEmpty() && TRAINERS.isEmpty() && HOLDS.isEmpty() && PENDING_THROWS.isEmpty() && SENDERS.isEmpty()) return false;
        if (entity.isPassenger() || entity.isSleeping() || entity.isSwimming() || entity.isFallFlying() || entity.isVisuallySwimming()) return false;
        int id = entity.getId();
        if (ownFirstPerson(id)) return false;
        if (IN.contains(id)) return true;
        // a battle send-out of theirs was held a moment ago, possibly before BattleTrainers listed them; never one outside a battle
        if (SENDERS.containsKey(id) && now() - SENDERS.get(id) < SENDER_QUIET) {
            PokemonEntity mon = SENDER_MONS.get(id);
            if (mon != null && !mon.isRemoved() && (mon.getBattleId() != null || mon.isBattling())) return true;
        }
        Trainer t = TRAINERS.get(id);
        if (t != null && (t.track.weight(now()) > 0 || t.track.acting(now()) != BattleMotions.NONE)) return true;
        for (Hold hold : HOLDS.values()) if (hold.trainer == id) return true;
        for (PokemonClientDelegate d : PENDING_THROWS) {
            Integer known = PENDING_TRAINER.get(d);
            if (known != null && known == id) return true;
            try {
                PokemonEntity mon = d.getCurrentEntity();
                if (mon.getEntityData().get(PokemonEntity.getPHASING_TARGET_ID()) == id) return true;
                if (entity instanceof Player player && player.getUUID().equals(mon.getOwnerUUID())) return true;
            } catch (RuntimeException notYet) {
                // its entity isn't attached yet
            }
        }
        return false;
    }

    /** Whether our ball is in this player's hand for a recall, so Cobblemon's recall ball is skipped (mixin.RecallBallMixin). */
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

    /** Hands Cobblemon the aspects update held back while the Pokémon was in the Dynamax ball (arena.DynamaxShow). The entity data
     *  already has the latest aspects. */
    public static void replayAspects(PokemonEntity mon) {
        if (!(mon.getDelegate() instanceof PokemonClientDelegate d)) return;
        replaying = true;
        try {
            d.onSyncedDataUpdated(PokemonEntity.getASPECTS());
        } finally {
            replaying = false;
        }
    }

    // ------------------------------------------------------------------ each tick and frame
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
            // other trainers first, this client's own player last
            pending.sort(Comparator.comparingInt(d -> mc.player != null && mc.player.getId() == trainerOf(d) ? 1 : 0));
            for (PokemonClientDelegate d : pending) if (!throwFor(mc, d, now, partial)) PENDING_THROWS.add(d);
        }
        if (!PENDING_RECALLS.isEmpty()) {
            List<PokemonClientDelegate> pending = new ArrayList<>(PENDING_RECALLS);
            PENDING_RECALLS.clear();
            for (PokemonClientDelegate d : pending) recallFor(mc, d, now, partial);
        }
        for (Iterator<Map.Entry<PokemonEntity, Hold>> it = HOLDS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<PokemonEntity, Hold> e = it.next();
            Hold hold = e.getValue();
            // read the key before any it.remove(): an IdentityHashMap entry can't be read after removal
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
            // the ball opens when Cobblemon's ballDone is set on the entity's tick: our ball stops being drawn and the effect plays
            if (hold.released && !hold.fx && hold.delegate.getBallDone() && now >= hold.release + SendOutFx.OPEN_EARLIEST) {
                hold.fx = true;
                SendOutFx.play(held, openAt(hold, held), effectHow(mc, hold, now, false));
            }
            // keep holding beam mode 1 until Cobblemon's ball has landed and opened (its timers run on entity ticks, not the wall
            // clock), at most a second past its due landing
            if (hold.released && (hold.delegate.getBallDone() && now >= hold.release + FLIGHT_SPARE || now >= hold.release + BattleMotions.Timing.FLIGHT + 1.0)) {
                if (!hold.fx) {
                    hold.fx = true;
                    SendOutFx.play(held, openAt(hold, held), effectHow(mc, hold, now, true));
                }
                it.remove();
            }
        }
        SendOutFx.tick(now);
        for (Iterator<Trainer> it = TRAINERS.values().iterator(); it.hasNext(); ) {
            Trainer t = it.next();
            if (t.beamed != null) {
                PokemonEntity mon = t.beamed;
                if (mon.isRemoved() || mon.getEntityData().get(PokemonEntity.getBEAM_MODE()) != 3 || t.track.acting(now) != BattleMotions.RECALL) t.beamed = null;
                else beamFrom(mc, t, mon, now, partial);
            }
            if (t.track.acting(now) == BattleMotions.NONE) t.ball = null;
            if (!IN.contains(t.id) && t.track.done(now)) {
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

    /**
     * A held send-out's trainer: its PHASING_TARGET_ID as first seen (the server resets it to -1 half a second after the send-out, so a
     * longer hold would lose it), else the Pokémon's owner if they're a player here (the id can arrive a moment after the beam mode).
     * Null when not known yet.
     */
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

    /** Starts the throw for a held send-out once its trainer is found, or lets the send-out go ahead if we don't pose that trainer.
     *  Returns false to be asked again next frame. */
    private static boolean throwFor(Minecraft mc, PokemonClientDelegate d, double now, float partial) {
        PokemonEntity mon = d.getCurrentEntity();
        if (mon.isRemoved()) {
            PENDING_TRAINER.remove(d);
            PENDING_SINCE.remove(d);
            return true;
        }
        Entity target = trainerFor(mc, d, mon);
        double since = PENDING_SINCE.computeIfAbsent(d, k -> now);
        if (target == null && now - since < TRAINER_WAIT) return false;   // the trainer's id may arrive a moment later
        PENDING_TRAINER.remove(d);
        PENDING_SINCE.remove(d);
        if (!animatable(target, mon)) {
            RaidDenPlus.LOGGER.debug("Send-out of {} goes ahead without a throw (trainer {}{})", mon.getPokemon().getSpecies().getName(),
                    target == null ? "unknown" : name(mc, target.getId()), target != null && ownFirstPerson(target.getId()) ? ", own body in first person" : "");
            replay(d);
            // an NPC trainer's in a held battle: Cobblemon plays no effect for an ownerless Pokémon, so add ours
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

    /** Starts the recall pose for a recall's trainer: the ball held out at the Pokémon while the beam runs (watched by RecallBeams). */
    private static void recallFor(Minecraft mc, PokemonClientDelegate d, double now, float partial) {
        PokemonEntity mon = d.getCurrentEntity();
        if (mon.isRemoved()) return;
        int targetId = mon.getEntityData().get(PokemonEntity.getPHASING_TARGET_ID());
        Entity target = entity(mc, targetId);
        if (!animatable(target, mon)) {
            RecallBeams.recalled(mon, target, target == null ? "entity " + targetId : name(mc, target.getId()), false, notAnimatable(target, targetId));
            return;
        }
        RecallBeams.recalled(mon, target, name(mc, target.getId()), true, null);
        Trainer t = trainer(mc, target.getId());
        double aim = aim((LivingEntity) target, mon, partial);
        t.track.start(BattleMotions.RECALL, now, aim);
        t.ball = mon.getExposedBall();
        t.beamed = mon;
        RaidDenPlus.LOGGER.debug("{} recalls {} (turned {} degrees)", name(mc, t.id), mon.getPokemon().getSpecies().getName(), Math.round(aim));
    }

    /** How long the ball takes from the hand to where the Pokémon comes out (BallPath.length, from the trainer's distance to the
     *  Pokémon). */
    static double flight(Entity trainer, PokemonEntity mon) {
        if (trainer == null) return BattleMotions.Timing.FLIGHT;
        double dx = mon.getX() - trainer.getX(), dz = mon.getZ() - trainer.getZ();
        return BallPath.length(Math.sqrt(dx * dx + dz * dz));
    }

    /** Starts the gesture for a transformation of this trainer's Pokémon (entity ids, -1 if unknown), turned towards the Pokémon. Does
     *  nothing for a trainer we don't pose. */
    public static void transform(int trainerId, int pokemonId, int kind) {
        transform(trainerId, pokemonId, kind, 0, null, ArenaNet.HELD, false, false);
    }

    /** The same with a hold and an item (see the full form below). */
    public static void transform(int trainerId, int pokemonId, int kind, double hold, @Nullable String itemId, int wrist) {
        transform(trainerId, pokemonId, kind, hold, itemId, wrist, false, false);
    }

    /**
     * The same in full: hold (gestures.Gestures.held) delays the release by that many seconds; itemId is the item to show in the hand
     * (null or unknown for none); wrist is where the item is (arena.ArenaNet): worn on a wrist, which then leads the gesture (mirrored
     * for the left), worn elsewhere, or held, and nothing is drawn in the hand for a worn item; drawn means the trainer doesn't really
     * wear it, so BattleBall draws a Mega Bracelet on that wrist; behind turns the trainer round to throw the Dynamax ball behind them
     * (arena.DynamaxBehind).
     */
    public static void transform(int trainerId, int pokemonId, int kind, double hold, @Nullable String itemId, int wrist, boolean drawn, boolean behind) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || trainerId < 0) return;
        Entity e = entity(mc, trainerId);
        if (!(e instanceof LivingEntity living) || !person(e)) return;
        if (living.isPassenger() || living.isSleeping() || living.isSwimming() || living.isFallFlying() || living.isVisuallySwimming()) return;
        Gesture g = behind ? Gestures.DYNAMAX_BEHIND
                : Gestures.held(Gestures.of(kind), Math.max(0, hold));
        // gestures lead with the right arm, so a band on the left wrist mirrors them (Gestures.mirrored never mirrors the Dynamax)
        if (wrist == 2) g = Gestures.mirrored(g);
        Trainer t = trainer(mc, trainerId);
        t.palette = DynamaxPalette.of(entity(mc, pokemonId));
        t.item = null;
        t.wrist = wrist;
        t.drawnBand = drawn && (wrist == 1 || wrist == 2);
        t.kind = g.kind();
        HANDS.remove(trainerId);
        if (wrist == 0 && itemId != null && !itemId.isEmpty()) {
            ResourceLocation id = ResourceLocation.tryParse(itemId);
            Optional<Item> item = id == null ? Optional.empty()
                    : BuiltInRegistries.ITEM.getOptional(id);
            if (item.isPresent() && item.get() != Items.AIR) t.item = new ItemStack(item.get());
            else RaidDenPlus.LOGGER.warn("Unknown item {} for a trainer gesture, so the hand stays empty", itemId);
        }
        t.itemUntil = g.itemUntil();
        t.glowFrom = g.holdAt();
        t.glowTo = g.release();
        Entity mon = pokemonId < 0 ? null : mc.level.getEntity(pokemonId);
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double aim = mon instanceof PokemonEntity p ? aim(living, p, partial) : 0;
        t.track.gesture(now(), aim, g);
        // Dynamax: the Pokémon's own ball is held out for its recall, then becomes the Premier Ball as it grows
        t.ball = g.kind() == Gestures.DYNAMAX && mon instanceof PokemonEntity p ? p.getExposedBall() : null;
        t.beamed = null;
        RaidDenPlus.LOGGER.debug("{} {} gesture ({} {} degrees; held {} s, release in {} s; {} in the hand){}", name(mc, t.id), g.id(),
                mon instanceof PokemonEntity ? "its Pokemon found, turned" : "its Pokemon NOT found, turned", Math.round(aim),
                String.format(Locale.ROOT, "%.2f", Math.max(0, hold)), String.format(Locale.ROOT, "%.2f", g.release()),
                t.item != null ? itemId : wrist == 1 || wrist == 2 ? "nothing (" + itemId + " worn on the " + (wrist == 2 ? "left" : "right") + " wrist)"
                        : wrist == 3 ? "nothing (" + itemId + " worn)" : "nothing", ownFirstPerson(t.id) ? " (own body in first person: not seen)" : "");
    }

    /** The Dynamax colours of the Pokémon this trainer's gesture is for, red when there is none. */
    public static DynamaxPalette palette(int trainerId) {
        Trainer t = TRAINERS.get(trainerId);
        return t == null ? DynamaxPalette.RED : t.palette;
    }

    /** The Max raid catch throw (compat.MaxCatchClient). It plays the Dynamax gesture on this player, turned towards the giant
     *  (pokemonId) and started from seconds in, which skips the recall so it begins with the ball in both hands. ball is shown in place
     *  of the Pokémon's own and turns into the Premier Ball in its grid as it grows, as in a Dynamax. Returns the gesture's start on
     *  now()'s clock (its release is DynamaxGesture.RELEASE after that), or NaN when it couldn't start. */
    public static double maxCatch(int trainerId, int pokemonId, double from, PokeBall ball) {
        transform(trainerId, pokemonId, Gestures.DYNAMAX);
        Trainer t = TRAINERS.get(trainerId);
        if (t == null || t.kind != Gestures.DYNAMAX || t.track.acting(now()) != BattleMotions.TRANSFORM
                || t.track.actTime(now()) > 0.5) return Double.NaN;
        t.track.skip(from);
        t.ball = ball;
        double now = now();
        return now - t.track.actTime(now);
    }

    /**
     * Plays the Tera raid catch's throw on this player (compat.TeraCatchClient), with the ball in the right hand until the release.
     * Returns the gesture's start on now()'s clock, or NaN when the body isn't one we pose.
     */
    public static double teraCatch(int trainerId, PokeBall ball) {
        transform(trainerId, -1, Gestures.CATCH);
        Trainer t = TRAINERS.get(trainerId);
        if (t == null || t.kind != Gestures.CATCH || t.track.acting(now()) != BattleMotions.TRANSFORM || t.track.actTime(now()) > 0.5) return Double.NaN;
        t.ball = ball;
        return now() - t.track.actTime(now());
    }

    /** Where the ball in this trainer's right hand is in the world at a time on now()'s clock, or null. */
    public static @Nullable Vec3 ballInHandAt(int trainerId, double at, float partial) {
        Trainer t = TRAINERS.get(trainerId);
        Minecraft mc = Minecraft.getInstance();
        Entity e = t == null || mc.level == null ? null : entity(mc, trainerId);
        return e instanceof LivingEntity living ? ballInWorld(t, living, at, partial) : null;
    }

    /** The radius in blocks of a Poké Ball in this trainer's hand. */
    public static double handBallRadius(int trainerId) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : entity(mc, trainerId);
        return 4 * BattleBall.SIZE / 16 * RENDER_SCALE * (e instanceof LivingEntity living ? living.getScale() : 1);
    }

    /** Gives the trainer's running item gesture a new hold (arena.ArenaShow). Returns false if there is none or its hold is over. */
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

    /** A style's release time, capped at SendStyles.MOST_RELEASE since the Pokémon is hidden until then. */
    static double release(SendStyle style) {
        return Math.max(0.05, Math.min(SendStyles.MOST_RELEASE, style.release()));
    }

    /** Degrees from the trainer's body facing to the Pokémon, positive to the right. */
    private static double aim(LivingEntity trainer, PokemonEntity mon, float partial) {
        Vec3 d = mon.getPosition(partial).subtract(trainer.getPosition(partial));
        if (d.x * d.x + d.z * d.z < 1e-4) return 0;
        double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
        return Mth.wrapDegrees(yaw - Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot));
    }

    /** Whether the trainer of a send-out or recall is a player we pose: in a raid den, in or just out of a battle, upright, and not this
     *  client's own body in first person. */
    private static boolean animatable(Entity target, PokemonEntity mon) {
        if (!person(target) || !(target instanceof LivingEntity living)) return false;
        if (living.isPassenger() || living.isSleeping() || living.isSwimming() || living.isFallFlying() || living.isVisuallySwimming()) return false;
        if (ownFirstPerson(target.getId())) return false;
        // raid battles only; wild, trainer and PvP battles keep Cobblemon's own send-outs
        if (!BattleTrainers.inRaidDen(target)) return false;
        if (IN.contains(target.getId()) || mon.isBattling()) return true;
        Trainer t = TRAINERS.get(target.getId());
        double since = t == null ? Double.NaN : t.track.sinceOff(now());
        return since < GRACE;
    }

    /** Why a recall's trainer isn't posed by us (animatable false), for RecallBeams' log line. */
    private static String notAnimatable(@Nullable Entity target, int id) {
        if (target == null) return id < 0 ? "no phase target" : "its trainer, entity " + id + ", isn't on this client";
        if (!person(target) || !(target instanceof LivingEntity living))
            return "the trainer is a " + target.getClass().getSimpleName() + ", not a person we pose";
        if (living.isPassenger()) return "riding";
        if (living.isSleeping() || living.isSwimming() || living.isFallFlying() || living.isVisuallySwimming()) return "sleeping, swimming or gliding";
        if (ownFirstPerson(target.getId())) return "this client's own body in first person";
        if (!BattleTrainers.inRaidDen(target)) return "not in a raid den";
        return "not in a battle";
    }

    /** Cobblemon's renderer only sets the delegate's sendOutOffset while it draws the Pokémon, but the send-out's landing adds it to
     *  sendOutPosition with !!. With sendOutPosition set here for a Pokémon this client isn't drawing, that would crash, so set the
     *  offset the renderer would end with until it sets its own. */
    private static void noNullOffset(PokemonClientDelegate d) {
        // the renderer's offset at ballOffset 1 is the vector from the ball to the Pokémon, so the flash still bursts on the Pokémon; a
        // zero offset would put it at the trainer's hand
        if (d.getSendOutOffset() == null && d.getSendOutPosition() != null)
            d.setSendOutOffset(d.getCurrentEntity().position().subtract(d.getSendOutPosition()));
    }

    /** The ball leaves the hand: plans its path from the hand to the Pokémon's spot (where the hidden Pokémon already stands), taking
     *  what is left of the hold's flight time. */
    private static void leave(Minecraft mc, Hold hold, PokemonEntity mon, double now, float partial) {
        Trainer t = TRAINERS.get(hold.trainer);
        Entity trainer = entity(mc, hold.trainer);
        // start from where the ball was last drawn: in the hand as posed at the release
        Vec3 from = t != null && trainer instanceof LivingEntity living ? ballInWorld(t, living, hold.leave, partial) : mon.position().add(0, 0.5, 0);
        Vec3 to = mon.position();
        hold.path = BallPath.plan(new double[]{from.x, from.y, from.z}, new double[]{to.x, to.y, to.z}, hold.flight - (now - hold.leave));
    }

    /** Draws this frame's thrown balls, each on its path from the hand at in-hand size, until Cobblemon opens it at the path's end. */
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
            // drawn here rather than with the Pokémon, so it isn't culled when the Pokémon's spot is out of view
            BattleBall.world(buffers, camera, hold.ball, hold.path.at(t), BallPath.SIZE, partial);
        }
        ArenaFx.drew();
    }

    /** Hands the send-out back to Cobblemon FLIGHT before our ball's path ends. Its undrawn flight (mixin.SendOutBallMixin) starts and
     *  ends where our path ends, so the Pokémon comes out as our ball arrives; SendOutFx plays the flash and sparkles. */
    private static void release(Minecraft mc, Hold hold, double now, float partial) {
        PokemonClientDelegate d = hold.delegate;
        if (d.getPhaseTarget() == null) d.setPhaseTarget(hold.trainer);
        replay(d);
        PokemonEntity mon = d.getCurrentEntity();
        // the flash bursts at sendOutPosition + sendOutOffset: the ball's centre at the path's end
        double[] end = hold.path != null ? hold.path.at(hold.path.length) : null;
        d.setSendOutPosition(end != null ? new Vec3(end[0], end[1], end[2]) : mon.position().add(0, BallPath.RADIUS, 0));
        d.setSendOutOffset(Vec3.ZERO);
    }

    /** Starts the recall beam at the ball in the hand. Cobblemon's beam starts at the delegate's sendOutPosition, or for a player at
     *  their RecallArmAnimationTracker beam origin, so both are set. */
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

    /** The ball in the trainer's hand now, in world space: the battle pose built on a rest rig, the ball placed off its arm
     *  (BattleMotions.ball), then transformed the way the renderer places the model. */
    static Vec3 ballInWorld(Trainer t, LivingEntity trainer, double now, float partial) {
        Motion.Rig rig = rigAt(t, trainer, t.track.body(now), partial);
        double[] px = BattleMotions.ball(rig.part[BattleMotions.RIGHT_ARM], t.slim);
        double[] off = BattleMotions.world(px, Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot), RENDER_SCALE * trainer.getScale());
        return trainer.getPosition(partial).add(off[0], off[1], off[2]);
    }

    /** The ball in this trainer's hand now, where the recall beam starts (arena.DynamaxShow), or null if we don't pose them. */
    public static @Nullable Vec3 ballInHand(int trainerId, float partial) {
        Trainer t = TRAINERS.get(trainerId);
        Minecraft mc = Minecraft.getInstance();
        Entity e = t == null || mc.level == null ? null : entity(mc, trainerId);
        return e instanceof LivingEntity living ? ballInWorld(t, living, now(), partial) : null;
    }

    /** The Dynamax ball's centre in world space at time at (now()'s clock), where the trainer's gesture holds it, or null
     *  (arena.DynamaxShow). */
    public static @Nullable Vec3 bigBallInWorld(int trainerId, double at, float partial) {
        Trainer t = TRAINERS.get(trainerId);
        Minecraft mc = Minecraft.getInstance();
        Entity e = t == null || mc.level == null ? null : entity(mc, trainerId);
        if (!(e instanceof LivingEntity trainer)) return null;
        BattleMotions.Body body = t.track.body(at);
        if (body.bigR <= 0) return null;
        Motion.Rig rig = rigAt(t, trainer, body, partial);
        double[] px = BattleMotions.bigAt(rig.part[BattleMotions.BODY], rig.part[BattleMotions.RIGHT_ARM], t.slim, body);
        double[] off = BattleMotions.world(px, Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot), RENDER_SCALE * trainer.getScale());
        return trainer.getPosition(partial).add(off[0], off[1], off[2]);
    }

    /** The Dynamax ball's radius in the world (blocks) for this trainer. */
    public static double bigBallRadius(int trainerId) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : entity(mc, trainerId);
        double scale = e instanceof LivingEntity living ? living.getScale() : 1;
        return DynamaxGesture.BIG_R / 16 * RENDER_SCALE * scale;
    }

    /**
     * Where a transformation's effects start now, in world space (arena.ArenaFx): the worn Key Stone on the raised wrist
     * (BattleMotions.stone) or the Tera Orb's emblem in the raised hand (BattleMotions.orbEmblem), worked out from this frame's pose so
     * it doesn't lag a frame behind the arm. Null for anything else, in which case handAt is used, or for a trainer we don't pose.
     */
    public static @Nullable Vec3 itemOrigin(int trainerId, float partial) {
        Trainer t = TRAINERS.get(trainerId);
        Minecraft mc = Minecraft.getInstance();
        Entity e = t == null || mc.level == null ? null : entity(mc, trainerId);
        if (!(e instanceof LivingEntity trainer) || t.track.acting(now()) != BattleMotions.TRANSFORM) return null;
        boolean worn = t.wrist == 1 || t.wrist == 2, tera = t.kind == Gestures.TERA;
        if (!worn && !tera) return null;
        Motion.Rig rig = rigAt(t, trainer, t.track.body(now()), partial);
        boolean left = t.wrist == 2;
        double[] px = worn ? BattleMotions.stone(rig.part[left ? BattleMotions.LEFT_ARM : BattleMotions.RIGHT_ARM], left, t.slim)
                : BattleMotions.orbEmblem(rig.part[BattleMotions.RIGHT_ARM], t.slim);
        double[] off = BattleMotions.world(px, Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot), RENDER_SCALE * trainer.getScale());
        return trainer.getPosition(partial).add(off[0], off[1], off[2]);
    }

    /** The trainer's battle pose on a rest rig, with vanilla's head look applied as on the drawn body (BattleMotions.build keeps the
     *  arms clear of the head as it is). */
    private static Motion.Rig rigAt(Trainer t, LivingEntity trainer, BattleMotions.Body body, float partial) {
        Motion.Rig rig = Motion.Rig.rest(t.slim);
        float bodyYaw = Mth.rotLerp(partial, trainer.yBodyRotO, trainer.yBodyRot), headYaw = Mth.rotLerp(partial, trainer.yHeadRotO, trainer.yHeadRot);
        rig.part[BattleMotions.HEAD][3] = (float) Math.toRadians(trainer.getViewXRot(partial));
        rig.part[BattleMotions.HEAD][4] = (float) Math.toRadians(Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -85f, 85f));
        BattleMotions.build(rig, body);
        return rig;
    }

}
