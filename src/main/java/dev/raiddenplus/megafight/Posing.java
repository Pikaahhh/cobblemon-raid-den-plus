package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One of MegaPoses' clips on a Pokémon. */
final class Posing extends BedrockActiveAnimation {
    private static final float IN = 0.12f;
    private static final float OUT = 0.3f;
    private static final float STOPS = 0.15f;
    private static final float CATCHES = 0.6f;
    private static final float BEHIND = 0.03f;

    private @Nullable Posing before;
    private @Nullable BedrockActiveAnimation earlier;
    private float weight;
    private final float length;
    private float at;
    private float last = -1;
    private long began;
    private float stopped = -1;
    private float shown;
    private float since;
    private @Nullable PoseType stands;
    private final List<String> shows;

    private Posing(BedrockAnimation clip, @Nullable Posing before, List<String> shows) {
        super(clip);
        this.before = before;
        this.shows = shows;
        length = (float) clip.getAnimationLength();
    }

    static void begin(PosableState state, BedrockAnimation clip, List<String> shows) {
        Posing before = on(state);
        if (before != null) before.before = null;
        Posing next = new Posing(clip, before, shows);
        if (before == null && state.getPrimaryAnimation() instanceof PrimaryAnimation p
                && p.getAnimation() instanceof BedrockActiveAnimation b && !MegaFightAnims.cries(p)) {
            next.earlier = b;
            next.weight = Mth.clamp(p.getCurve().invoke(Mth.clamp((state.getAnimationSeconds() - p.getStarted()) / p.getDuration(), 0, 1)),
                    0, 1);
        }
        state.addPrimaryAnimation(new PrimaryAnimation(next, part -> next.shows(state), Set.of(), false));
    }

    static @Nullable Posing on(PosableState state) {
        return state.getPrimaryAnimation() instanceof PrimaryAnimation p && p.getAnimation() instanceof Posing own ? own : null;
    }

    static void stop(PosableState state) {
        Posing own = on(state);
        if (own == null || own.stopped >= 0) return;
        own.shown = own.share();
        own.earlier = null;
        own.stopped = 0;
    }

    boolean over() {
        return stopped >= 0;
    }

    @Override
    public float getDuration() {
        return length + OUT;
    }

    @Override
    public void start(PosableState state) {
        super.start(state);
        began = MegaFightClock.millis();
    }

    private float shows(PosableState state) {
        moveOn(state);
        float share = share();
        if (share >= 1 && MegaFightAnims.entity(state) instanceof PokemonEntity e && e.getCurrentPoseType() != stands) {
            stands = e.getCurrentPoseType();
            state.setPoseToFirstSuitable(stands);
        }
        return share;
    }

    private float share() {
        if (stopped >= 0) return shown * (1 - smooth(stopped / STOPS));
        float in = before != null ? 1 : smooth(since / IN);
        if (earlier != null) in += (1 - in) * weight;
        return at < length ? in : in * (1 - smooth((at - length) / OUT));
    }

    private void moveOn(PosableState state) {
        float now = state.getAnimationSeconds();
        float by = last < 0 ? 0 : Math.max(0, now - last);
        last = now;
        since += by;
        if (stopped >= 0) stopped += by;
        float late = (MegaFightClock.millis() - began) / 1000f - at - by;
        at += by + (late > BEHIND ? Math.min(late, by * CATCHES) : 0);
    }

    @Override
    public boolean run(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age,
            float headYaw, float headPitch, float intensity) {
        float in = smooth(since / IN);
        if (before != null && in >= 1) before = null;
        if (earlier != null && in >= 1) earlier = null;
        if (earlier != null) {
            float into = Mth.clamp(state.getAnimationSeconds() - earlier.getStartedSeconds(), 0,
                    (float) earlier.getAnimation().getAnimationLength() - 0.001f);
            earlier.getAnimation().run(model, state, into, limbSwing, limbSwingAmount, age, (1 - in) * weight);
            draw(model, state, limbSwing, limbSwingAmount, age, in);
            return true;
        }
        boolean goes = stopped >= 0 || at >= length;
        Map<String, float[]> turns = before == null && !goes ? null : new HashMap<>();
        if (turns != null) turns(model, turns, -1);
        draw(model, state, limbSwing, limbSwingAmount, age, before != null ? intensity * in : intensity);
        if (turns != null) {
            float share = before != null ? intensity * in : intensity;
            turns(model, turns, share);
            if (goes) shorten(model, turns, null, share);
        }
        if (before != null) {
            before.moveOn(state);
            Map<String, float[]> last = new HashMap<>();
            float share = intensity * (1 - in);
            before.turns(model, last, -1);
            before.draw(model, state, limbSwing, limbSwingAmount, age, share);
            before.turns(model, last, share);
            before.shorten(model, last, turns, share);
        }
        return stopped < STOPS && at < length + OUT;
    }

    private void turns(PosableModel model, Map<String, float[]> out, float share) {
        for (var bone : getAnimation().getBoneTimelines().entrySet()) {
            if (bone.getValue().getRotation().isEmpty() || !(model.getRelevantPartsByName().get(bone.getKey()) instanceof ModelPart part))
                continue;
            float[] was = out.get(bone.getKey());
            if (share < 0) {
                out.put(bone.getKey(), new float[]{part.xRot, part.yRot, part.zRot});
            } else if (was != null && share > 0.001f) {
                out.put(bone.getKey(),
                        new float[]{(part.xRot - was[0]) / share, (part.yRot - was[1]) / share, (part.zRot - was[2]) / share});
            } else {
                out.remove(bone.getKey());
            }
        }
    }

    private void shorten(PosableModel model, Map<String, float[]> turns, @Nullable Map<String, float[]> next, float share) {
        turns.forEach((name, v) -> {
            if (!(model.getRelevantPartsByName().get(name) instanceof ModelPart part)) return;
            float[] to = next == null ? null : next.get(name);
            float[] way = ways.computeIfAbsent(name, n -> way(part, v, to == null ? new float[3] : to));
            if (way[0] == 0 && way[1] == 0 && way[2] == 0 && way[3] == 0) return;
            float y = way[3] == 0 ? v[1] : Mth.PI - v[1] - 2 * part.getInitialPose().yRot;
            part.xRot += way[0] * share;
            part.yRot += (y + way[1] - v[1]) * share;
            part.zRot += way[2] * share;
        });
    }

    private static float[] way(ModelPart part, float[] v, float[] to) {
        float[] best = new float[4];
        float least = Float.MAX_VALUE;
        for (int k = 0; k < 2; k++) {
            float half = k * Mth.PI;
            float off = 0;
            float[] from = {v[0] + half, k == 0 ? v[1] : Mth.PI - v[1] - 2 * part.getInitialPose().yRot, v[2] + half};
            float[] add = {half, 0, half, k};
            for (int i = 0; i < 3; i++) {
                float round = -Mth.TWO_PI * Math.round((from[i] - to[i]) / Mth.TWO_PI);
                add[i] += round;
                off += Math.abs(from[i] + round - to[i]);
            }
            if (off < least - 0.02f) {
                least = off;
                best = add;
            }
        }
        return best;
    }

    private final Map<String, float[]> ways = new HashMap<>();

    private void draw(PosableModel model, PosableState state, float limbSwing, float limbSwingAmount, float age, float intensity) {
        if (intensity <= 0) return;
        for (String name : shows) {
            if (model.getRelevantPartsByName().get(name) instanceof ModelPart part) part.visible = true;
        }
        getAnimation().run(model, state, Mth.clamp(at, 0, length - 0.001f), limbSwing, limbSwingAmount, age, intensity);
    }

    private static float smooth(float k) {
        k = Mth.clamp(k, 0, 1);
        return k * k * (3 - 2 * k);
    }
}
