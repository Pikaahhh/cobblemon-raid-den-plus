package dev.raiddenplus.mega;

import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidGlowConsumer;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A flat line in the Tera type's colour round a Terastallized Pokémon and its crown, like Scarlet/Violet's glowing crystal edge, with
 * three fainter steps of light beyond it. The body's vertices are copied as they are drawn (mixin.TeraRimMixin, mixin.TeraCrownMixin);
 * each box is grown by WIDTH model pixels and only its back faces are kept, so the copy shows only past the silhouette, the same way
 * as compat.MaxGlow's halo. Drawn with TeraCrystal.rimType, cut out by the body's own texture.
 */
public final class TeraRim extends RaidGlowConsumer {
    /** The line's width in model pixels, and its minimum as a share of the distance (about 1.7 screen pixels at 1080p). */
    private static final float WIDTH = 0.3f, FAR = 0.0018f;
    /** The light beyond it: how far out each step is (in line widths) and how bright, 0 to 255. */
    private static final float[] OUT = {1.7f, 2.5f, 3.4f};
    private static final int[] BRIGHT = {60, 35, 16};
    private static volatile boolean broken;

    private final VertexConsumer halo;
    private final float pixel, ox, oy, oz;
    private final float[] at = new float[12];

    private TeraRim(VertexConsumer base, VertexConsumer rim, VertexConsumer halo, float pixel, Vector3f from) {
        super(base, rim, new float[0], new float[0], 0xFFFFFF);
        this.halo = halo;
        this.pixel = pixel;
        ox = from.x;
        oy = from.y;
        oz = from.z;
    }

    /** Whether a Pokémon is drawn with TeraCrystal's look. */
    private static boolean on(Entity entity) {
        return !broken && TeraCrystal.on() && TeraCrown.aspect(entity) != null
                && !MegaShowdownConfig.legacyTeraEffect;
    }

    /** Wraps base so the line is drawn along with it, or returns base when the Pokémon isn't Tera crystal. Must be called right after
     *  its crystal render type was asked for, since TeraCrystal.rimType uses that texture. */
    public static VertexConsumer wrap(Entity entity, PoseStack pose, VertexConsumer base, MultiBufferSource buffer) {
        try {
            if (!on(entity) || SvRaidFxClient.crownWhite(entity) > 0.02f) return base;   // no line round a raid boss drawn white
            RenderType type = TeraCrystal.rimType(TeraCrown.aspect(entity));
            RenderType light = TeraCrystal.haloType(TeraCrown.aspect(entity));
            if (type == null || light == null) return base;
            Minecraft mc = Minecraft.getInstance();
            Vec3 feet = entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)).subtract(mc.gameRenderer.getMainCamera().getPosition());
            Vector3f o = pose.last().pose().getTranslation(new Vector3f());
            boolean camera = o.distanceSquared((float) feet.x, (float) feet.y, (float) feet.z) < o.lengthSquared();
            float pixel = pose.last().pose().getScale(new Vector3f()).y / 16f;
            // separate buffers, drawn after the entities: asking the shared source for them would end the body's batch mid-draw
            return new TeraRim(base, RaidRender.rimBuffers().getBuffer(type), RaidRender.haloBuffers().getBuffer(light), pixel, camera ? new Vector3f() : feet.toVector3f());
        } catch (RuntimeException e) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Tera crystal's edge, turning it off: {}", e.toString());
            return base;
        }
    }

    @Override
    protected void emit(float[] q) {
        float nx = q[5], ny = q[6], nz = q[7];
        float mx = (q[0] + q[8] + q[16] + q[24]) / 4 + ox, my = (q[1] + q[9] + q[17] + q[25]) / 4 + oy, mz = (q[2] + q[10] + q[18] + q[26]) / 4 + oz;
        if (nx * mx + ny * my + nz * mz <= 0) return;   // faces the camera: only back faces are kept
        float d = Math.max(WIDTH * pixel, FAR * (float) Math.sqrt(mx * mx + my * my + mz * mz));
        shell(q, d, glow, -1);
        for (int i = 0; i < OUT.length; i++) shell(q, d * OUT[i], halo, 0xFF000000 | BRIGHT[i] * 0x10101);
    }

    /** A back face grown by d in every direction. */
    private void shell(float[] q, float d, VertexConsumer out, int colour) {
        for (int k = 0; k < 4; k++) {
            int a = k * 8;
            for (int j = 0; j < 3; j++) at[k * 3 + j] = q[a + j] + q[a + 5 + j] * d;
            grow(q, a, (k + 1) % 4 * 8, k, d);
            grow(q, a, (k + 3) % 4 * 8, k, d);
        }
        for (int k = 0; k < 4; k++) {
            out.addVertex(at[k * 3], at[k * 3 + 1], at[k * 3 + 2], colour, q[k * 8 + 3], q[k * 8 + 4], OverlayTexture.NO_OVERLAY, 0xF000F0, q[5], q[6], q[7]);
        }
    }

    private void grow(float[] q, int a, int b, int k, float d) {
        float x = q[a] - q[b], y = q[a + 1] - q[b + 1], z = q[a + 2] - q[b + 2], l = (float) Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-4f) return;
        at[k * 3] += x / l * d;
        at[k * 3 + 1] += y / l * d;
        at[k * 3 + 2] += z / l * d;
    }
}
