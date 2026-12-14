package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * A Dynamaxed Pokémon's glow and clouds in a Max den. Mega Showdown's outline is a thin line drawn through anything in front of it;
 * this replaces it with a hot pink halo in four steps round every part of the body, drawn in the world: each model box is grown a
 * little and only its far sides are drawn, so the halo only shows past the body's edges. Mega Showdown's red clouds are kept but
 * brought down from high over the head to just above it (clouds()).
 * Drawn by mixin.RaidGlowDrawMixin; mixin.MaxGlowMixin turns the outline off and mixin.MaxCloudsMixin moves the clouds.
 */
public final class MaxGlow extends RaidGlowConsumer {
    private static final int RGB = 0xFF2A78;
    private static final float[] OUT = {1, 2.3f, 4.2f, 7f}, BRIGHT = {0.6f, 0.32f, 0.18f, 0.09f};
    private static final Map<Integer, ResourceLocation> TEXTURES = new HashMap<>();

    private final float unit, ox, oy, oz, pulse, fx, fy, fz, away;
    /** The halo's colour and brightness; MaxCatchClient.halo changes them during the capture scene. */
    private final int rgb;
    private final float boost;
    private final @Nullable Top top;

    /** A Dynamaxed Pokémon's real top, measured from the model as it is drawn, in blocks from its feet. The hitbox can be well short
     *  of the model (Gengar's ears stand two blocks over it). Only the column under the cloud ring counts, so a raised wing beside the
     *  head doesn't. */
    private static final class Top {
        float x, z, reach, seen = -1, high = -1, most = -1;
        long frame;
    }

    private static final Map<Integer, Top> TOPS = new HashMap<>();

    /** The highest a Dynamaxed Pokémon's head has been drawn above its feet (used by the battle camera), or {@code or} if not
     *  measured yet. */
    static double highest(@Nullable Entity entity, double or) {
        Top t = entity == null ? null : TOPS.get(entity.getId());
        return t == null || t.most <= 0 ? or : t.most;
    }

    /** unit is the halo's first step in blocks; from is the offset that makes a vertex camera-relative. */
    private MaxGlow(VertexConsumer base, VertexConsumer glow, float unit, Vector3f from, @Nullable Top top, Vec3 feet, int rgb, float boost) {
        super(base, glow, OUT, BRIGHT, rgb);
        this.rgb = rgb;
        this.boost = boost;
        this.unit = unit;
        this.top = top;
        fx = (float) feet.x;
        fy = (float) feet.y;
        fz = (float) feet.z;
        away = 1 + (float) (unit * 70 / Math.max(2, feet.length()));   // pushed back behind the whole Pokémon, about half its height further from the eye
        ox = from.x;
        oy = from.y;
        oz = from.z;
        pulse = 0.9f + 0.1f * (float) Math.sin(Util.getMillis() / 1000.0 * 2.4);
    }

    /** Whether a Pokémon gets the glow: Dynamaxed (msd:dmax) or Gigantamaxed (gmax, which never has msd:dmax), in a den or not. Mega
     *  Showdown's own cloud check accepts either aspect. */
    public static boolean on(Entity entity) {
        if (!(entity instanceof PokemonEntity mon) || !mon.level().isClientSide()) return false;
        Set<String> aspects = mon.getPokemon().getAspects();
        return aspects.contains("msd:dmax") || aspects.contains("gmax");
    }

    static void saw(Entity entity, ResourceLocation texture) {
        if (!on(entity)) return;
        if (TEXTURES.size() > 256) {   // entity ids come and go, so the map is kept small
            TEXTURES.clear();
            TOPS.clear();
        }
        TEXTURES.put(entity.getId(), texture);
    }

    /** The texture its glow is cut from, or null when it isn't glowing. */
    public static @Nullable ResourceLocation texture(Entity entity) {
        ResourceLocation texture = on(entity) && SvRaidFxClient.glow(entity) == null ? TEXTURES.get(entity.getId()) : null;
        return texture == null ? null : SvRaidIntroClient.lightTexture(texture);
    }

    public static VertexConsumer of(Entity entity, PoseStack pose, VertexConsumer base, VertexConsumer glow) {
        Vec3 feet = feet(entity);
        boolean camera = cameraRoot(pose, feet);
        Top t = TOPS.computeIfAbsent(entity.getId(), k -> new Top());
        long now = System.nanoTime();
        if (t.seen > 0) {
            // ease towards the height the last frame's model reached, so a squash or leap moves the clouds gently
            float u = t.high < 0 ? 1 : (float) (1 - Math.exp(-5 * Math.min(0.25, (now - t.frame) / 1e9)));
            t.high += (t.seen - t.high) * u;
            t.most = Math.max(t.most, t.high);
        }
        t.frame = now;
        t.seen = -1;
        if (t.reach <= 0) t.reach = (float) (SvRaidIntroClient.drawnHeight(entity) * 0.3);
        float[] halo = MaxCatchClient.halo(entity);
        return new MaxGlow(base, glow, (float) Math.max(0.02, SvRaidIntroClient.drawnHeight(entity) * 0.007),
                camera ? new Vector3f() : feet.toVector3f(), t, feet, halo == null ? RGB : (int) halo[0], halo == null ? 1f : halo[1]);
    }

    private static Vec3 feet(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        return entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)).subtract(mc.gameRenderer.getMainCamera().getPosition());
    }

    /** Whether a pose is camera-relative (the usual for entity rendering) rather than relative to the entity's feet (RaidGlowDrawMixin). */
    private static boolean cameraRoot(PoseStack pose, Vec3 feet) {
        Vector3f o = pose.last().pose().getTranslation(new Vector3f());
        return o.distanceSquared((float) feet.x, (float) feet.y, (float) feet.z) < o.lengthSquared();
    }

    private final float[] at = new float[12];

    @Override
    protected void emit(float[] q) {
        if (top != null) {
            for (int k = 0; k < 32; k += 8) {
                float x = q[k] + ox - fx - top.x, z = q[k + 2] + oz - fz - top.z;
                if (x * x + z * z < top.reach * top.reach) top.seen = Math.max(top.seen, q[k + 1] + oy - fy);
            }
        }
        float nx = q[5], ny = q[6], nz = q[7];
        float mx = (q[0] + q[8] + q[16] + q[24]) / 4 + ox, my = (q[1] + q[9] + q[17] + q[25]) / 4 + oy, mz = (q[2] + q[10] + q[18] + q[26]) / 4 + oz;
        if (nx * mx + ny * my + nz * mz <= 0) return;   // skip faces turned towards the camera: a glow on those lies over the model's layered faces in stripes
        for (int i = 0; i < OUT.length; i++) {
            float d = OUT[i] * unit;
            for (int k = 0; k < 4; k++) {   // the box's far side, grown by d in every direction
                int a = k * 8, b = (k + 1) % 4 * 8, c = (k + 3) % 4 * 8;
                for (int j = 0; j < 3; j++) at[k * 3 + j] = q[a + j] + q[a + 5 + j] * d;
                grow(q, a, b, k, d);
                grow(q, a, c, k, d);
            }
            for (int k = 0; k < 4; k++) put(at[k * 3], at[k * 3 + 1], at[k * 3 + 2], q[k * 8 + 3], q[k * 8 + 4], BRIGHT[i] * pulse * boost);
        }
    }

    private void grow(float[] q, int a, int b, int k, float d) {
        float x = q[a] - q[b], y = q[a + 1] - q[b + 1], z = q[a + 2] - q[b + 2], l = (float) Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-4f) return;
        at[k * 3] += x / l * d;
        at[k * 3 + 1] += y / l * d;
        at[k * 3 + 2] += z / l * d;
    }

    private void put(float x, float y, float z, float u, float v, float s) {
        int c = 0xFF000000 | Math.round(Math.min(255, (rgb >> 16 & 255) * s)) << 16 | Math.round(Math.min(255, (rgb >> 8 & 255) * s)) << 8 | Math.round(Math.min(255, (rgb & 255) * s));
        // pushed further from the eye, where it looks the same but the body hides it; level with the body's own faces it shows in stripes
        glow.addVertex((x + ox) * away - ox, (y + oy) * away - oy, (z + oz) * away - oz, c, u, v, OverlayTexture.NO_OVERLAY, 0xF000F0, 0, 1, 0);
    }

    /** Mega Showdown's clouds model: the ring's height, width and thickness in its own units (dmax_clouds.geo.json). */
    private static final float RING_HIGH = 1.72f, RING_WIDE = 1.6f, RING_THICK = 0.5f;

    /** Sets the pose the clouds are about to be drawn in: the ring as wide as the Pokémon and just over the top of it. */
    public static void clouds(PokemonEntity mon, PoseStack pose) {
        if (!on(mon)) return;
        var m = pose.last().pose();
        double h = SvRaidIntroClient.drawnHeight(mon), w = SvRaidIntroClient.drawnWidth(mon);
        float unit = m.getScale(new Vector3f()).y;
        if (h < 0.5 || unit < 1e-3f) return;
        Vec3 feet = feet(mon);
        boolean camera = cameraRoot(pose, feet);
        Vector3f head = m.getTranslation(new Vector3f());
        float x = head.x - (camera ? (float) feet.x : 0), z = head.z - (camera ? (float) feet.z : 0);
        // over the head, kept level and upright whatever the head does
        float wide = (float) Math.max(h * 0.24, Math.min(h * 0.36, w * 0.42)), k = wide / RING_WIDE;
        Top top = TOPS.computeIfAbsent(mon.getId(), id -> new Top());
        top.x = x;
        top.z = z;
        top.reach = wide * 1.15f;
        // held at the highest point the model has reached, so the clouds don't bob with every flap and leap
        float high = top.most > 0 ? Math.min(top.most, (float) (h * 1.4)) : (float) (h * 1.2);
        float want = (camera ? (float) feet.y : 0) + high + RING_THICK / 2 * k + (float) (h * 0.1);
        boolean down = m.transformDirection(new Vector3f(0, -1, 0)).y > 0, mirrored = m.determinant3x3() < 0;   // whether the model is upside down, and whether it is mirrored
        m.identity().translate(head.x, want - RING_HIGH * k, head.z);
        if (down) {
            if (mirrored) m.scale(1, -1, 1);
            else m.rotateX((float) Math.PI);
        } else if (mirrored) {
            m.scale(-1, 1, 1);
        }
        pose.last().normal().set(m);
        m.scale(k);
    }
}
