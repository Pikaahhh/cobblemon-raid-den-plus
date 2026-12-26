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

/** Makes sure every recall beam is seen. */
public final class RecallBeams {
    static final float EXTEND = PokemonClientDelegate.BEAM_EXTEND_TIME;
    static final float SHRINK = PokemonClientDelegate.BEAM_SHRINK_TIME;
    static final float WINDOW = EXTEND + SHRINK + EXTEND;
    static final double REACH = 20;
    static final double MOST = 4;

    private static final Map<PokemonEntity, Watch> WATCHES = new IdentityHashMap<>();
    private static long frame;
    private static boolean failed;

    private RecallBeams() {
    }

    private static final class Watch {
        final PokemonEntity mon;
        final int trainer;
        final String who, what;
        final boolean ours;
        final String notOurs;
        final double started = BattleAnims.now();
        Vec3 ball;
        long firstFrame = -1;
        long cobblemonFrame = -2;
        int cobblemonFrames, ourFrames;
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

    static void recalled(PokemonEntity mon, @Nullable Entity trainer, String who, boolean ours, @Nullable String notOurs) {
        Watch old = WATCHES.remove(mon);
        if (old != null) finish(old, "a new recall came");
        Watch w = new Watch(mon, trainer == null ? -1 : trainer.getId(), who, ours, notOurs);
        if (trainer != null && mon.getDelegate() instanceof PokemonClientDelegate d && d.getPhaseTarget() == null) {
            d.setPhaseTarget(trainer);
            w.targetSet = true;
        }
        WATCHES.put(mon, w);
    }

    static void ball(PokemonEntity mon, Vec3 ball) {
        Watch w = WATCHES.get(mon);
        if (w != null) w.ball = ball;
    }

    public static void cobblemonDrew(PokemonEntity mon) {
        if (WATCHES.isEmpty()) return;
        Watch w = WATCHES.get(mon);
        if (w == null || w.cobblemonFrame == frame) return;
        w.cobblemonFrame = frame;
        w.cobblemonFrames++;
    }

    private static Vec3 middle(PokemonEntity mon, PokemonClientDelegate d, float partial) {
        return mon.getPosition(partial).add(0, mon.getBbHeight() / 2.0 * d.getActiveSendoutScale(), 0);
    }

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
            boolean target = d.getPhaseTarget() != null;
            boolean near = length <= REACH;
            if (target && near && w.cobblemonFrame >= frame - 1) continue;
            if (target && near && w.firstFrame == frame) continue;
            w.ourWhy = !target ? "no phase target on this client"
                    : !near ? String.format(Locale.ROOT, "%.1f blocks from the ball, past Cobblemon's %.0f", length, REACH)
                            : "the Pokemon out of view: Cobblemon draws its beam with the Pokemon";
            if (beam(buffers, camera, w.ball, to, s, partial, mc.level.getGameTime())) w.ourFrames++;
        }
        ArenaFx.drew();
    }

    public static void far(PokemonEntity mon, Vec3 from, MultiBufferSource buffers, Vec3 camera, float partial) {
        if (failed || beamMode(mon) != 3 || !(mon.getDelegate() instanceof PokemonClientDelegate d)) return;
        float s = d.getSecondsSinceBeamEffectStarted();
        Vec3 to = middle(mon, d, partial);
        if (s >= 0 && s <= WINDOW && from.distanceTo(to) > REACH) beam(buffers, camera, from, to, s, partial, mon.level().getGameTime());
    }

    private static float reach(float s) {
        if (s < EXTEND) return s / EXTEND;
        if (s < EXTEND + SHRINK) return 1f;
        return Math.max(0f, 1 - (s - EXTEND - SHRINK) / EXTEND);
    }

    private static boolean beam(MultiBufferSource buffer, Vec3 camera, Vec3 from, Vec3 to, float s, float partial, long gameTime) {
        float reach = reach(s);
        double length = from.distanceTo(to);
        if (length < 1e-4 || reach <= 0) return false;
        PoseStack pose = new PoseStack();
        try {
            pose.translate((float) (from.x - camera.x), (float) (from.y - camera.y), (float) (from.z - camera.z));
            Vector3f dir = new Vector3f((float) (to.x - from.x), (float) (to.y - from.y), (float) (to.z - from.z)).normalize();
            if (dir.y < -0.9999f) {
                pose.mulPose(Axis.XP.rotationDegrees(180f));
            } else {
                pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, dir.x, dir.y, dir.z));
            }
            Vector4f colour = PokemonRenderer.Companion.getRecallBeamColour();
            RenderHelperKt.renderBeaconBeam(pose, buffer, CobblemonResources.INSTANCE.getPHASE_BEAM(), partial, gameTime, 0f,
                    (float) (length * reach), colour.x, colour.y, colour.z, colour.w, 0.03f, 0.07f, 0.4f);
            return true;
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a recall beam, so only Cobblemon's own will show", e);
            return false;
        }
    }

    static void tick(Minecraft mc) {
        if (WATCHES.isEmpty()) return;
        double now = BattleAnims.now();
        for (Iterator<Map.Entry<PokemonEntity, Watch>> it = WATCHES.entrySet().iterator(); it.hasNext();) {
            Watch w = it.next().getValue();
            PokemonEntity mon = w.mon;
            String over = null;
            if (mon.isRemoved()) {
                over = "the Pokemon went";
            } else if (beamMode(mon) != 3) {
                over = "its beam mode changed";
            } else if (mon.getDelegate() instanceof PokemonClientDelegate d && d.getSecondsSinceBeamEffectStarted() > WINDOW + 0.1f) {
                over = "its beam is over";
            } else if (now - w.started > MOST) {
                over = "watched " + MOST + " s";
            }
            if (over == null) continue;
            it.remove();
            finish(w, over);
        }
    }

    private static void finish(Watch w, String over) {
        if (!RaidDenPlus.LOGGER.isDebugEnabled()) return;
        String length = w.longest > 0 ? String.format(Locale.ROOT, "%.1f blocks", w.longest) : "length unknown";
        String target = w.targetSet ? "; its phase target was missing here, set to the trainer" : "";
        if (w.cobblemonFrames + w.ourFrames > 0) {
            String from = w.ours ? "from the ball in the hand (" + length + ")"
                    : "Cobblemon's own from the trainer's side (" + w.notOurs + ")";
            String ours = w.ourFrames == 0 ? "" : ", ours on " + w.ourFrames + " (" + w.ourWhy + ")";
            RaidDenPlus.LOGGER.debug("Recall beam drawn: {} -> {} {}: Cobblemon's on {} frames{}{}", w.who, w.what, from, w.cobblemonFrames,
                    ours, target);
            return;
        }
        String why;
        if (w.firstFrame < 0) {
            why = "no frame drawn while it was on (" + over + ")";
        } else if (!w.ours) {
            why = "Cobblemon's own wasn't drawn (the Pokemon out of view, or no phase target here) and the trainer isn't posed by us ("
                    + w.notOurs + "), so there's no ball to draw ours from";
        } else if (w.ball == null) {
            why = "the ball in the hand was never placed";
        } else {
            why = "nothing drawn (" + over + ")";
        }
        RaidDenPlus.LOGGER.debug("Recall beam not drawn: {} -> {}: {}{}", w.who, w.what, why, target);
    }

    private static int beamMode(PokemonEntity e) {
        return e.getEntityData().get(PokemonEntity.getBEAM_MODE());
    }

    static void clear() {
        WATCHES.clear();
    }
}
