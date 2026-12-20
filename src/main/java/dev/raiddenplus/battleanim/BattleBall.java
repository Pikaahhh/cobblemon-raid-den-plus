package dev.raiddenplus.battleanim;

import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.mega.DynamaxPalette;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.pokeball.PokeBallModel;
import com.cobblemon.mod.common.client.render.player.RecallArmAnimationTracker;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Render layer for players and raid helpers that draws the Pokémon's ball in the trainer's right hand during a battle throw's wind-up and a recall's hold
 * (BattleAnims.frame). The ball is Cobblemon's own model, drawn through RecallArmAnimationTracker.renderBall with one RecallAnim kept
 * per ball, at Cobblemon's in-hand size (SIZE). It sits in the palm of the arm as posed this frame (BattleMotions.ball), or wherever
 * Shown.at puts it, spun about its centre (Shown.spin).
 * Everything is in the model's own space (y down, x mirrored).
 * <p>A gesture's item (Shown.item: Tera Orb, Dynamax Band or form item) is drawn with its real item model in the right hand the way
 * vanilla holds items, ITEM_SCALE larger so it reads in the close shot, and lit full bright with end rod sparks while the gesture
 * gathers (Shown.glow). The static world methods draw the same ball model for thrown balls and the Max raid capture.
 * <p>The arena Dynamax's ball (Frame.dynamaxBall in the hands, and the flight and Max raid capture through world) is drawn in
 * GiantBall's look: the Premier Ball model with GiantBall.TEXTURE and its energy layers.
 */
public final class BattleBall<T extends LivingEntity> extends RenderLayer<T, PlayerModel<T>> {
    public static final float SIZE = (float) BallPath.SIZE, MIDDLE = 4f / 16f;
    private static final Map<PokeBall, RecallArmAnimationTracker.RecallAnim> STATES = new HashMap<>();
    private static boolean failed;

    public BattleBall(RenderLayerParent<T, PlayerModel<T>> parent) {
        super(parent);
    }

    static final float ITEM_SCALE = 1.35f;
    static final String TERA_ORB = "mega_showdown:tera_orb";
    private static final Random SPARKS = new Random();
    private static boolean itemFailed;

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffers, int light, T player, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        BattleAnims.Frame frame = BattleAnims.frame(player.getId());
        if (frame == null || player.isInvisible()) return;
        boolean slim = BattleAnims.slim(player);
        float[] worn = frame.wornGlow;
        if (worn != null && !itemFailed) {
            boolean left = worn[0] > 0.5f;
            PlayerModel<T> model = getParentModel();
            ModelPart arm = left ? model.leftArm : model.rightArm;
            // Mega Evolution: the bracelet's Key Stone sparkles while the arm is up
            float sparkle = worn.length > 3 && worn[3] > 0.5f ? worn[1] : 0f;
            if (worn.length > 2 && worn[2] > 0.5f) {
                // no bracelet worn: draw one on that wrist for the gesture
                if (arm.visible) MegaBand.band(poseStack, buffers, light, arm, slim, left, ageInTicks, sparkle);
            } else if (sparkle > 0.02f && arm.visible) {
                MegaBand.sparkle(poseStack, buffers, arm, slim, left, ageInTicks, sparkle);
            }
            wornSparks(poseStack, player, left, sparkle > 0 ? 0f : worn[1]);
        }
        // the ball in the hands is the Dynamax ball from when it stops being the Pokémon's own, at every size
        boolean giant = frame.dynamaxBall != null;
        BattleAnims.Shown shown = frame.ball;
        if (shown != null && shown.item() != null && !itemFailed) {
            item(poseStack, buffers, light, player, shown, slim);
            return;
        }
        if (failed || shown == null || shown.ball() == null) return;
        PlayerModel<T> model = getParentModel();
        if (!model.rightArm.visible) return;
        float[] arm = {model.rightArm.x, model.rightArm.y, model.rightArm.z, model.rightArm.xRot, model.rightArm.yRot, model.rightArm.zRot};
        double[] at = shown.at() != null ? shown.at() : BattleMotions.ball(arm, shown.slim());
        RecallArmAnimationTracker.RecallAnim anim = STATES.computeIfAbsent(shown.ball(), ball -> new RecallArmAnimationTracker.RecallAnim(ball, System.currentTimeMillis()));
        poseStack.pushPose();
        try {
            poseStack.translate((float) at[0] / 16f, (float) at[1] / 16f, (float) at[2] / 16f);
            if (shown.spin() != 0) poseStack.mulPose(Axis.XP.rotationDegrees(shown.spin()));
            float size = shown.size() > 0 ? shown.size() : SIZE;
            poseStack.translate(0f, MIDDLE * size, 0f);
            poseStack.scale(size, size, size);
            DynamaxPalette before = DynamaxPalette.use(giant ? BattleAnims.palette(player.getId()) : DynamaxPalette.current());
            try {
                draw(anim, poseStack, buffers, light, ageInTicks - (float) Math.floor(ageInTicks), null, giant);
            } finally {
                DynamaxPalette.use(before);
            }
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw Cobblemon's ball in a trainer's hand, so battle balls are turned off", e);
        } finally {
            poseStack.popPose();
        }
    }

    /** The Dynamax Band's middle as Mega Showdown's accessory renderer draws it on the main wrist (translateToHand, turned -90 about x,
     *  1 px in, 2 px and 3 px along, then the band model's third-person display round its ring's middle): BAND_X px from the hand's
     *  line towards the arm's middle and BAND_Y px down the arm. */
    static final float BAND_X = 1f, BAND_Y = 6.15f;

    /** Sparks off a worn Mega Bracelet or Dynamax Band while the gesture gathers, from where Mega Showdown draws the Key Stone on that
     *  wrist (MegaBand's WORN_ values). A Dynamax Band's gather in the band's middle instead (BAND_X, BAND_Y). Also reports that
     *  point to BattleAnims.handSeen. */
    private void wornSparks(PoseStack poseStack, T player, boolean left, float glow) {
        Minecraft mc = Minecraft.getInstance();
        PlayerModel<T> model = getParentModel();
        if (mc.level == null || !(left ? model.leftArm : model.rightArm).visible) return;
        poseStack.pushPose();
        try {
            model.translateToHand(left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, poseStack);
            // a Mega Bracelet's from the Key Stone, on the outer side of the wrist; a Dynamax Band has no stone, so its energy
            // gathers in the band's middle
            float stoneY = (MegaBand.WORN_Y0 + MegaBand.WORN_Y1) / 2;
            boolean band = BattleAnims.signalling(player.getId());
            float out = band ? BAND_X : MegaBand.WORN_STONE;
            poseStack.translate((left ? 1f : -1f) * out / 16f, (band ? BAND_Y : stoneY) / 16f, 0f);
            Vector3f at = poseStack.last().pose().transformPosition(new Vector3f(0f, 0f, 0f));
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            // arena.ArenaFx's Key Stone flare and streaks start here
            BattleAnims.handSeen(player.getId(), cam.x + at.x(), cam.y + at.y(), cam.z + at.z());
            if (glow <= 0.05f || ShaderPacks.shadowPass() || mc.isPaused() || SPARKS.nextFloat() >= 0.12f + 0.4f * glow) return;
            double s = 0.07;
            mc.level.addParticle(ParticleTypes.END_ROD, cam.x + at.x(), cam.y + at.y(), cam.z + at.z(),
                    (SPARKS.nextDouble() - 0.5) * s, SPARKS.nextDouble() * s, (SPARKS.nextDouble() - 0.5) * s);
        } catch (RuntimeException e) {
            itemFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't place the sparks on a worn Mega Bracelet or Dynamax Band, so they are turned off", e);
        } finally {
            poseStack.popPose();
        }
    }

    private void item(PoseStack poseStack, MultiBufferSource buffers, int light, T player, BattleAnims.Shown shown, boolean slim) {
        PlayerModel<T> model = getParentModel();
        if (!model.rightArm.visible) return;
        Minecraft mc = Minecraft.getInstance();
        poseStack.pushPose();
        try {
            boolean orb = TERA_ORB.equals(BuiltInRegistries.ITEM.getKey(shown.item().getItem()).toString());
            if (orb) {
                // the Tera Orb centred on the fist (BattleMotions.orb), upright with its emblem facing ahead; the effects start at the
                // emblem. tera_orb_3d's centre is at (8, 4, 8) of 16, drawn at the item's third-person scale of 0.5
                float[] arm = {model.rightArm.x, model.rightArm.y, model.rightArm.z, model.rightArm.xRot, model.rightArm.yRot, model.rightArm.zRot};
                double[] c = BattleMotions.orb(arm, slim);
                poseStack.translate((float) c[0] / 16f, (float) c[1] / 16f, (float) c[2] / 16f);
                poseStack.mulPose(Axis.ZP.rotationDegrees(180f));
                poseStack.scale((float) BattleMotions.ORB_SCALE, (float) BattleMotions.ORB_SCALE, (float) BattleMotions.ORB_SCALE);
                Vector3f emblem = poseStack.last().pose().transformPosition(new Vector3f(0f, 0f, (float) (-BattleMotions.ORB_EMBLEM / BattleMotions.ORB_SCALE / 16)));
                Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
                BattleAnims.handSeen(player.getId(), cam.x + emblem.x(), cam.y + emblem.y(), cam.z + emblem.z());
                poseStack.translate(0f, 0.125f, 0f);
            } else {
                model.translateToHand(HumanoidArm.RIGHT, poseStack);
                poseStack.mulPose(Axis.XP.rotationDegrees(-90f));
                poseStack.mulPose(Axis.YP.rotationDegrees(180f));
                poseStack.translate(1f / 16f, 2f / 16f, -10f / 16f);
                poseStack.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
            }
            float glow = shown.glow();
            mc.getItemRenderer().renderStatic(player, shown.item(), ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, poseStack, buffers, mc.level,
                    glow > 0.05f ? 0xF000F0 : light, OverlayTexture.NO_OVERLAY, player.getId());
            if (!orb) {
                // arena.ArenaFx's effects start here for a form item
                Vector3f mid = poseStack.last().pose().transformPosition(new Vector3f(0f, 0f, 0f));
                Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
                BattleAnims.handSeen(player.getId(), cam.x + mid.x(), cam.y + mid.y(), cam.z + mid.z());
            }
            // sparks while it gathers; the pose stack is camera-relative, so add the camera position for world coordinates
            if (glow > 0.05f && !ShaderPacks.shadowPass() && mc.level != null && !mc.isPaused() && SPARKS.nextFloat() < 0.08f + 0.3f * glow) {
                Vector3f at = poseStack.last().pose().transformPosition(new Vector3f(0f, 0f, 0f));
                Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
                double s = 0.06;
                mc.level.addParticle(ParticleTypes.END_ROD, cam.x + at.x(), cam.y + at.y(), cam.z + at.z(),
                        (SPARKS.nextDouble() - 0.5) * s, SPARKS.nextDouble() * s, (SPARKS.nextDouble() - 0.5) * s);
            }
        } catch (RuntimeException e) {
            itemFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a gesture's item in a trainer's hand, so gesture items are turned off", e);
        } finally {
            poseStack.popPose();
        }
    }

    /** The Max raid capture's ball (compat.MaxCatchClient, through arena.ArenaFx), centred at x y z, turned yaw degrees about up, then
     *  pitch about its own x and roll about its own z. Its button faces its own -z. */
    public static void world(MultiBufferSource buffers, Vec3 camera, PokeBall ball, double x, double y, double z, double yaw, double pitch, double roll,
                             double size, float partial) {
        world(buffers, camera, ball, x, y, z, yaw, pitch, roll, size, partial, null, false);
    }

    /** The same, optionally open: open holds {ball, bottom, lid} degrees added to those bones' xRot, the way Cobblemon's open, open_idle
     *  and shut animations turn them (open_idle holds 22.5, 35, -70, the lid swung up on its back hinge). null draws it shut. Used while
     *  the Max raid ball draws the Pokémon in. giant draws it in GiantBall's look, its energy layers opening with the halves. */
    public static void world(MultiBufferSource buffers, Vec3 camera, PokeBall ball, double x, double y, double z, double yaw, double pitch, double roll,
                             double size, float partial, double @Nullable [] open, boolean giant) {
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RecallArmAnimationTracker.RecallAnim anim = STATES.computeIfAbsent(ball, b -> new RecallArmAnimationTracker.RecallAnim(b, System.currentTimeMillis()));
        BlockPos lit = BlockPos.containing(x, y, z);
        int light = LightTexture.pack(Math.max(10, mc.level.getBrightness(LightLayer.BLOCK, lit)), mc.level.getBrightness(LightLayer.SKY, lit));
        PoseStack poseStack = new PoseStack();
        try {
            poseStack.translate((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z));
            poseStack.mulPose(Axis.YP.rotationDegrees((float) yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees((float) pitch));
            poseStack.mulPose(Axis.ZP.rotationDegrees((float) roll));
            poseStack.translate(0f, (float) (-MIDDLE * size), 0f);
            poseStack.scale((float) size, (float) size, (float) size);
            poseStack.scale(-1f, -1f, 1f);
            draw(anim, poseStack, buffers, light, partial, open, giant);
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Max raid capture ball, so battle balls are turned off", e);
        }
    }

    /** The ball being drawn open: {ball, bottom, lid} degrees, or null. */
    private static double @Nullable [] opening;
    /** The pose the ball being drawn in GiantBall's look is drawn through, or null when it isn't one. */
    private static @Nullable PoseStack giantPose;
    /** That ball's energy layers, placed once Cobblemon has posed it. */
    private static GiantBall.@Nullable Layers giantLayers;
    private static boolean giantFailed;
    /** The bones openBones turned, and their xRot before, until shutBones puts them back. */
    private static final ModelPart[] OPENED = new ModelPart[3];
    private static final float[] OPENED_FROM = new float[3];

    /**
     * Cobblemon's ball model through RecallArmAnimationTracker.renderBall, open by open (null shut) and, when giant, in GiantBall's look:
     * mixin.BallOpenMixin swaps in GiantBall.TEXTURE (ballTexture) and places the energy layers from the posed model (posed), which are
     * queued after the ball.
     */
    private static void draw(RecallArmAnimationTracker.RecallAnim anim, PoseStack poseStack, MultiBufferSource buffers, int light, float partial,
                             double @Nullable [] open, boolean giant) {
        opening = open;
        giantPose = giant ? poseStack : null;
        try {
            RecallArmAnimationTracker.INSTANCE.renderBall(anim, poseStack, buffers, light, partial);
            if (giantLayers != null) giantLayers.submit();
        } finally {
            opening = null;
            giantPose = null;
            giantLayers = null;
            shutBones();
        }
    }

    /** mixin.BallOpenMixin: the texture renderBall draws the ball with, GiantBall.TEXTURE for a ball drawn in its look. */
    public static ResourceLocation ballTexture(ResourceLocation texture) {
        return giantPose != null ? DynamaxPalette.current().texture(GiantBall.TEXTURE) : texture;
    }

    /** Called by mixin.BallOpenMixin inside renderBall once Cobblemon has posed the ball and before it is drawn: opens it (openBones),
     *  then places a giant ball's energy layers from the posed model, its bones still turned. */
    public static void posed(PosableModel poser) {
        openBones(poser);
        PoseStack pose = giantPose;
        if (pose == null || giantFailed) return;
        try {
            giantLayers = GiantBall.capture(poser, pose, BattleAnims.now());
        } catch (RuntimeException e) {
            giantFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't place the Dynamax ball's energy layers, so the ball is drawn without them", e);
        }
    }

    /** Adds the open angles to the ball, bottom and lid bones of the ball being drawn open. */
    private static void openBones(PosableModel poser) {
        double[] open = opening;
        if (open == null) return;
        Map<String, ModelPart> parts = poser.getRelevantPartsByName();
        OPENED[0] = parts.get("ball");
        OPENED[1] = parts.get("bottom");
        OPENED[2] = parts.get("lid");
        if (poser instanceof PokeBallModel model) {
            if (OPENED[1] == null) OPENED[1] = model.getBase();
            if (OPENED[2] == null) OPENED[2] = model.getLid();
        }
        for (int i = 0; i < 3; i++) {
            if (OPENED[i] == null) continue;
            OPENED_FROM[i] = OPENED[i].xRot;
            OPENED[i].xRot += (float) Math.toRadians(open[i]);
        }
    }

    /** Puts back the bones openBones turned. */
    private static void shutBones() {
        for (int i = 0; i < 3; i++) {
            if (OPENED[i] == null) continue;
            OPENED[i].xRot = OPENED_FROM[i];
            OPENED[i] = null;
        }
    }

    /** A thrown send-out ball in the world (BattleAnims.drawBalls), centred at at {x, y, z}, turned to its heading (at[4]) and rolled
     *  over (at[3]) about its centre, at the given scale and lit by the block it is in. */
    public static void world(MultiBufferSource buffers, Vec3 camera, PokeBall ball, double[] at, double size, float partial) {
        world(buffers, camera, ball, at, size, partial, false);
    }

    /** The same; giant draws it in GiantBall's look (the arena Dynamax's ball in flight, arena.DynamaxShow). */
    public static void world(MultiBufferSource buffers, Vec3 camera, PokeBall ball, double[] at, double size, float partial, boolean giant) {
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        RecallArmAnimationTracker.RecallAnim anim = STATES.computeIfAbsent(ball, b -> new RecallArmAnimationTracker.RecallAnim(b, System.currentTimeMillis()));
        BlockPos lit = BlockPos.containing(at[0], at[1], at[2]);
        int light = LightTexture.pack(mc.level.getBrightness(LightLayer.BLOCK, lit), mc.level.getBrightness(LightLayer.SKY, lit));
        PoseStack poseStack = new PoseStack();
        try {
            poseStack.translate((float) (at[0] - camera.x), (float) (at[1] - camera.y), (float) (at[2] - camera.z));
            poseStack.mulPose(Axis.YP.rotationDegrees((float) at[4]));
            poseStack.mulPose(Axis.XP.rotationDegrees((float) at[3]));
            poseStack.translate(0f, (float) (-MIDDLE * size), 0f);
            poseStack.scale((float) size, (float) size, (float) size);
            poseStack.scale(-1f, -1f, 1f);
            draw(anim, poseStack, buffers, light, partial, null, giant);
        } catch (RuntimeException e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a thrown send-out ball, so battle balls are turned off", e);
        }
    }
}
