package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.client.CobblemonResources;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.RenderHelperKt;
import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Makes sure every recall beam is seen. Cobblemon draws the recall beam inside the recalled Pokémon's own render
 * (PokemonRenderer.renderBeam), so it is culled with the Pokémon: when the camera is on the trainer and the Pokémon is out of view, there
 * is no beam at all, although it starts in the trainer's hand in plain sight.
 * <ul>
 * <li>Each recall is watched from BEAM_MODE 3 to the end of Cobblemon's beam (out over BEAM_EXTEND_TIME, held for BEAM_SHRINK_TIME, back
 * over BEAM_EXTEND_TIME, 0.8 s on the delegate's clock). mixin.RecallBeamDrawnMixin counts the frames Cobblemon's renderBeam ran.</li>
 * <li>For a trainer BattleAnims poses (so the ball in the hand is known), draw renders the beam on any frame Cobblemon's isn't drawn
 * (the Pokémon culled or no phase target on this client) or can't be (the ball past REACH). It uses the same call as Cobblemon
 * (renderBeaconBeam with its PHASE_BEAM texture, recallBeamColour, radius 0.03, glow 0.07 at 0.4) from the ball to the Pokémon's centre,
 * on the same clock. The two are never drawn on the same frame.</li>
 * <li>A missing phase target (the trainer wasn't on this client when the recall came) is set to the trainer, so Cobblemon's own beam and
 * shrink go to them.</li>
 * </ul>
 */
public final class RecallBeams {
    /** Cobblemon's beam times (s): the beam goes out over EXTEND, holds for SHRINK, then comes back over another EXTEND. */
    static final float EXTEND = PokemonClientDelegate.BEAM_EXTEND_TIME, SHRINK = PokemonClientDelegate.BEAM_SHRINK_TIME, WINDOW = EXTEND + SHRINK + EXTEND;
    /** PokemonRenderer.renderBeam draws nothing when the beam's start is further than this from the Pokémon's centre (blocks). */
    static final double REACH = 20;
    /** A watch is dropped after this long regardless (s, wall clock). */
    static final double MOST = 4;

    private static final Map<PokemonEntity, Watch> WATCHES = new IdentityHashMap<>();
    /** Frames rendered so far. */
    private static long frame;
    private static boolean failed;

    private RecallBeams() {
    }

    private static final class Watch {
        final PokemonEntity mon;
        final int trainer;
        final String who, what;
        /** Whether BattleAnims poses the trainer, so the ball in the hand is the beam's start and we may draw it. */
        final boolean ours;
        /** Why BattleAnims doesn't pose the trainer, or null. */
        final String notOurs;
        final double started = BattleAnims.now();
        /** The ball in the hand as BattleAnims last placed it, in world space; null until then. */
        Vec3 ball;
        long firstFrame = -1, cobblemonFrame = -2;
        int cobblemonFrames, ourFrames;
        /** The last reason we drew the beam, or null. */
        String ourWhy;
        double longest;
        boolean targetSet;

        Watch(PokemonEntity mon, int trainer, String who, boolean ours, @Nullable String notOurs) {
            this.mon = mon;
            this.trainer = trainer;
            this.who = who;
            this.ours = ours;
            this.notOurs = notOurs;
            String name;
            try {
                name = mon.getPokemon().getSpecies().getName();
            } catch (RuntimeException e) {
                name = "Pokemon";
            }
            what = name + " (" + mon.getId() + ")";
        }
    }

    static void frameStarted() {
        frame++;
    }

    /** Called by BattleAnims.recallFor when a recall starts (BEAM_MODE 3). trainer is its phase target here, or null when not on this
     *  client; ours says whether BattleAnims poses them and places the ball, and notOurs why not. */
    static void recalled(PokemonEntity mon, @Nullable Entity trainer, String who, boolean ours, @Nullable String notOurs) {
        Watch old = WATCHES.remove(mon);
        if (old != null) finish(old, "a new recall came");
        Watch w = new Watch(mon, trainer == null ? -1 : trainer.getId(), who, ours, notOurs);
        if (trainer != null && mon.getDelegate() instanceof PokemonClientDelegate d && d.getPhaseTarget() == null) {
            // Cobblemon's beam and shrink go to the delegate's phase target, which is missing when the trainer wasn't loaded yet
            d.setPhaseTarget(trainer);
            w.targetSet = true;
        }
        WATCHES.put(mon, w);
    }

    /** Called by BattleAnims.beamFrom with the ball's current position in the hand (the beam's start). */
    static void ball(PokemonEntity mon, Vec3 ball) {
        Watch w = WATCHES.get(mon);
        if (w != null) w.ball = ball;
    }

    /** Called by mixin.RecallBeamDrawnMixin when Cobblemon's renderBeam runs for this Pokémon. */
    public static void cobblemonDrew(PokemonEntity mon) {
        if (WATCHES.isEmpty()) return;
        Watch w = WATCHES.get(mon);
        if (w == null || w.cobblemonFrame == frame) return;
        w.cobblemonFrame = frame;
        w.cobblemonFrames++;
    }

    /** The Pokémon's centre as Cobblemon's renderBeam aims at it (half its height, at the send-out scale). */
    private static Vec3 middle(PokemonEntity mon, PokemonClientDelegate d, float partial) {
        return mon.getPosition(partial).add(0, mon.getBbHeight() / 2.0 * d.getActiveSendoutScale(), 0);
    }

    /** Draws the beams Cobblemon isn't drawing this frame. */
    static void draw(RenderLevelStageEvent context) {
        if (WATCHES.isEmpty() || failed) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        Vec3 camera = context.getCamera().getPosition();
        float partial = context.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Watch w : WATCHES.values()) {
            PokemonEntity mon = w.mon;
            if (mon.isRemoved() || beamMode(mon) != 3 || !(mon.getDelegate() instanceof PokemonClientDelegate d)) continue;
            if (w.firstFrame < 0) w.firstFrame = frame;
            if (!w.ours || w.ball == null) continue;
            float s = d.getSecondsSinceBeamEffectStarted();
            if (s < 0 || s > WINDOW) continue;
            Vec3 to = middle(mon, d, partial);
            double length = w.ball.distanceTo(to);
            w.longest = Math.max(w.longest, length);
            boolean target = d.getPhaseTarget() != null, near = length <= REACH;
            // Cobblemon's beam is showing (it ran last frame or this one) and is in range: leave it to Cobblemon
            if (target && near && w.cobblemonFrame >= frame - 1) continue;
            // give Cobblemon the first frame
            if (target && near && w.firstFrame == frame) continue;
            w.ourWhy = !target ? "no phase target on this client" : !near ? String.format(Locale.ROOT, "%.1f blocks from the ball, past Cobblemon's %.0f", length, REACH)
                    : "the Pokemon out of view: Cobblemon draws its beam with the Pokemon";
            if (beam(buffers, camera, w.ball, to, s, partial, mc.level.getGameTime())) w.ourFrames++;
        }
        ArenaFx.drew();
    }

    /**
     * Draws the beam of a Pokémon being taken into a ball further away than REACH, where Cobblemon draws none. The Tera catch needs
     * it because its ball stays near the camera however big the Pokémon is.
     */
    public static void far(PokemonEntity mon, Vec3 from, MultiBufferSource buffers, Vec3 camera, float partial) {
        if (failed || beamMode(mon) != 3 || !(mon.getDelegate() instanceof PokemonClientDelegate d)) return;
        float s = d.getSecondsSinceBeamEffectStarted();
        Vec3 to = middle(mon, d, partial);
        if (s >= 0 && s <= WINDOW && from.distanceTo(to) > REACH) beam(buffers, camera, from, to, s, partial, mon.level().getGameTime());
    }

    /** How far out the beam reaches s seconds in (0 to 1), on Cobblemon's beam times. */
    private static float reach(float s) {
        if (s < EXTEND) return s / EXTEND;
        if (s < EXTEND + SHRINK) return 1f;
        return Math.max(0f, 1 - (s - EXTEND - SHRINK) / EXTEND);
    }

    /** Draws a recall beam from `from` to `to`, s seconds in, with Cobblemon's beacon beam, texture and colour. */
    private static boolean beam(MultiBufferSource buffer, Vec3 camera, Vec3 from, Vec3 to, float s, float partial, long gameTime) {
        float reach = reach(s);
        double length = from.distanceTo(to);
        if (length < 1e-4 || reach <= 0) return false;
        PoseStack pose = new PoseStack();
        try {
            pose.translate((float) (from.x - camera.x), (float) (from.y - camera.y), (float) (from.z - camera.z));
            Vector3f dir = new Vector3f((float) (to.x - from.x), (float) (to.y - from.y), (float) (to.z - from.z)).normalize();
            // the beam is drawn up +y: turn that onto the direction to the Pokémon (straight down needs an explicit half turn)
            if (dir.y < -0.9999f) pose.mulPose(Axis.XP.rotationDegrees(180f));
            else pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, dir.x, dir.y, dir.z));
            Vector4f colour = PokemonRenderer.Companion.getRecallBeamColour();
            RenderHelperKt.renderBeaconBeam(pose, buffer, CobblemonResources.INSTANCE.getPHASE_BEAM(), partial, gameTime, 0f, (float) (length * reach),
                    colour.x, colour.y, colour.z, colour.w, 0.03f, 0.07f, 0.4f);
            return true;
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a recall beam, so only Cobblemon's own will show", e);
            return false;
        }
    }

    /** Each client tick: drops the watches whose beam is over (time up, Pokémon gone or beam mode changed). */
    static void tick(Minecraft mc) {
        if (WATCHES.isEmpty()) return;
        double now = BattleAnims.now();
        for (Iterator<Map.Entry<PokemonEntity, Watch>> it = WATCHES.entrySet().iterator(); it.hasNext(); ) {
            Watch w = it.next().getValue();
            PokemonEntity mon = w.mon;
            String over = null;
            if (mon.isRemoved()) over = "the Pokemon went";
            else if (beamMode(mon) != 3) over = "its beam mode changed";
            else if (mon.getDelegate() instanceof PokemonClientDelegate d && d.getSecondsSinceBeamEffectStarted() > WINDOW + 0.1f) over = "its beam is over";
            else if (now - w.started > MOST) over = "watched " + MOST + " s";
            if (over == null) continue;
            it.remove();
            finish(w, over);
        }
    }

    /** Logs how a watched recall's beam was drawn, at debug. */
    private static void finish(Watch w, String over) {
        if (!RaidDenPlus.LOGGER.isDebugEnabled()) return;
        String length = w.longest > 0 ? String.format(Locale.ROOT, "%.1f blocks", w.longest) : "length unknown";
        String target = w.targetSet ? "; its phase target was missing here, set to the trainer" : "";
        if (w.cobblemonFrames + w.ourFrames > 0) {
            String from = w.ours ? "from the ball in the hand (" + length + ")" : "Cobblemon's own from the trainer's side (" + w.notOurs + ")";
            String ours = w.ourFrames == 0 ? "" : ", ours on " + w.ourFrames + " (" + w.ourWhy + ")";
            RaidDenPlus.LOGGER.debug("Recall beam drawn: {} -> {} {}: Cobblemon's on {} frames{}{}", w.who, w.what, from,
                    w.cobblemonFrames, ours, target);
            return;
        }
        String why;
        if (w.firstFrame < 0) why = "no frame drawn while it was on (" + over + ")";
        else if (!w.ours) why = "Cobblemon's own wasn't drawn (the Pokemon out of view, or no phase target here) and the trainer isn't posed by us ("
                + w.notOurs + "), so there's no ball to draw ours from";
        else if (w.ball == null) why = "the ball in the hand was never placed";
        else why = "nothing drawn (" + over + ")";
        RaidDenPlus.LOGGER.debug("Recall beam not drawn: {} -> {}: {}{}", w.who, w.what, why, target);
    }

    private static int beamMode(PokemonEntity e) {
        return e.getEntityData().get(PokemonEntity.getBEAM_MODE());
    }

    static void clear() {
        WATCHES.clear();
    }
}
