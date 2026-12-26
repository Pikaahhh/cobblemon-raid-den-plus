package dev.raiddenplus.mega;

import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidGlowConsumer;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.compat.SvRaidFxClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** The glowing edge round a Terastallized Pokémon. */
public final class TeraRim extends RaidGlowConsumer {
    public static final float WIDTH = 0.3f;
    public static final float FAR = 0.0018f;
    public static final float[] OUT = {1.7f, 2.5f, 3.4f};
    public static final int[] BRIGHT = {60, 35, 16};
    private static final int[] COLOURS = new int[BRIGHT.length];
    private static volatile boolean broken;

    static {
        for (int i = 0; i < BRIGHT.length; i++) {
            COLOURS[i] = 0xFF000000 | BRIGHT[i] * 0x10101;
        }
    }

    private final VertexConsumer halo;
    private final float pixel, ox, oy, oz;

    private TeraRim(VertexConsumer base, VertexConsumer rim, VertexConsumer halo, float pixel, Vector3f from) {
        super(base, rim, NONE, NONE, 0xFFFFFF);
        this.halo = halo;
        this.pixel = pixel;
        ox = from.x;
        oy = from.y;
        oz = from.z;
    }

    private static @Nullable String on(Entity entity) {
        if (broken || !TeraCrystal.on() || ShaderPacks.shadowPass()) return null;
        String aspect = TeraCrown.aspect(entity);
        return aspect != null && !MegaShowdownConfig.legacyTeraEffect ? aspect : null;
    }

    public static RenderType @Nullable [] types(ResourceLocation texture, String aspect) {
        if (broken || !TeraCrystal.on() || TeraCrystal.renderType(texture, aspect) == null) return null;
        RenderType line = TeraCrystal.rimType(aspect);
        RenderType light = TeraCrystal.haloType(aspect);
        return line == null || light == null ? null : new RenderType[]{line, light};
    }

    public static VertexConsumer wrap(Entity entity, PoseStack pose, VertexConsumer base, MultiBufferSource buffer) {
        return wrap(entity, pose, base, buffer, null);
    }

    public static VertexConsumer wrapLayer(Entity entity, PoseStack pose, VertexConsumer base, MultiBufferSource buffer,
            ResourceLocation texture) {
        return wrap(entity, pose, base, buffer, texture);
    }

    private static VertexConsumer wrap(Entity entity, PoseStack pose, VertexConsumer base, MultiBufferSource buffer,
            @Nullable ResourceLocation layer) {
        try {
            String aspect = on(entity);
            if (aspect == null || SvRaidFxClient.crownWhite(entity) > 0.02f) return base;
            RenderType type = layer != null ? TeraCrystal.layerRimType(layer, aspect) : TeraCrystal.rimType(aspect);
            RenderType light = layer != null ? TeraCrystal.layerHaloType(layer, aspect) : TeraCrystal.haloType(aspect);
            if (type == null || light == null) return base;
            Minecraft mc = Minecraft.getInstance();
            Vec3 feet = entity.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false))
                    .subtract(mc.gameRenderer.getMainCamera().getPosition());
            Vector3f o = pose.last().pose().getTranslation(new Vector3f());
            boolean camera = o.distanceSquared((float) feet.x, (float) feet.y, (float) feet.z) < o.lengthSquared();
            float pixel = pose.last().pose().getScale(new Vector3f()).y / 16f;
            return new TeraRim(base, RaidRender.rimBuffers().getBuffer(type), RaidRender.haloBuffers().getBuffer(light), pixel,
                    camera ? new Vector3f() : feet.toVector3f());
        } catch (RuntimeException e) {
            broken = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Tera crystal's edge, turning it off: {}", e.toString());
            return base;
        }
    }

    @Override
    protected void emit(float[] q) {
        float nx = q[5];
        float ny = q[6];
        float nz = q[7];
        float mx = (q[0] + q[8] + q[16] + q[24]) / 4 + ox;
        float my = (q[1] + q[9] + q[17] + q[25]) / 4 + oy;
        float mz = (q[2] + q[10] + q[18] + q[26]) / 4 + oz;
        if (nx * mx + ny * my + nz * mz <= 0) return;
        float d = Math.max(WIDTH * pixel, FAR * (float) Math.sqrt(mx * mx + my * my + mz * mz));
        edges(q);
        shell(q, d, glow, -1);
        for (int i = 0; i < OUT.length; i++) {
            shell(q, d * OUT[i], halo, COLOURS[i]);
        }
    }

    private void shell(float[] q, float d, VertexConsumer out, int colour) {
        grow(q, d);
        for (int k = 0; k < 4; k++) {
            out.addVertex(at[k * 3], at[k * 3 + 1], at[k * 3 + 2], colour, q[k * 8 + 3], q[k * 8 + 4], OverlayTexture.NO_OVERLAY, 0xF000F0,
                    q[5], q[6], q[7]);
        }
    }
}
