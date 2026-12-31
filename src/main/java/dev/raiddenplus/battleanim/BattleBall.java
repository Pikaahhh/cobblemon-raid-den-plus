package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.pokeball.PokeBallModel;
import com.cobblemon.mod.common.client.render.player.RecallArmAnimationTracker;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.mega.DynamaxPalette;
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

import java.util.*;

public final class BattleBall<T extends LivingEntity> extends RenderLayer<T, PlayerModel<T>> {
    static final float SIZE = (float) BallPath.SIZE;
    public static final float CENTRE_HEIGHT = 4f / 16f;
    private static final ResourceLocation TERA_ORB = ResourceLocation.fromNamespaceAndPath("mega_showdown", "tera_orb");
    private static final Map<PokeBall, RecallArmAnimationTracker.RecallAnim> BALL_ANIMATIONS = new HashMap<>();
    private static final Random RANDOM = new Random();
    private static boolean ballFailed;
    private static boolean wornFailed;
    private static boolean itemFailed;
    private static boolean giantFailed;

    // BallOpenMixin reads these, they're only set while Cobblemon draws a ball for us
    private static double @Nullable [] currentOpenAngles;
    private static @Nullable PoseStack giantPose;
    private static GiantBall.@Nullable Layers giantLayers;
    private static final ModelPart[] OPENED_PARTS = new ModelPart[3];
    private static final float[] CLOSED_ROTATIONS = new float[3];

    public BattleBall(RenderLayerParent<T, PlayerModel<T>> parent) { super(parent); }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffers, int light, T entity, float limbSwing, float limbSwingAmount,
            float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        BattleAnims.Frame frame = BattleAnims.getFrame(entity.getId());
        if (frame == null || entity.isInvisible()) return;

        if (frame.worn != null && !wornFailed) renderWorn(poseStack, buffers, light, entity, frame.worn, frame.glow, ageInTicks);
        ModelPart arm = getParentModel().rightArm;
        if (!arm.visible) return;
        if (frame.item != null) {
            if (!itemFailed) renderItem(poseStack, buffers, light, entity, frame);
            return;
        }
        BattleAnims.Ball ball = frame.ball;
        if (ballFailed || ball == null || ball.ball() == null) return;
        double[] pos;
        if (ball.position() != null) pos = ball.position();
        else pos = BattleMotions.getPalmPosition(BattleAnims.getPartPose(arm), BattleAnims.hasSlimArms(entity));
        DynamaxPalette previousPalette = DynamaxPalette.getCurrent();
        poseStack.pushPose();
        try {
            poseStack.translate((float) pos[0] / 16f, (float) pos[1] / 16f, (float) pos[2] / 16f);
            poseStack.mulPose(Axis.YP.rotationDegrees(ball.turn()));
            poseStack.mulPose(Axis.XP.rotationDegrees(ball.tilt()));
            poseStack.translate(0f, CENTRE_HEIGHT * ball.size(), 0f);
            poseStack.scale(ball.size(), ball.size(), ball.size());
            if (ball.giant()) DynamaxPalette.use(BattleAnims.getPalette(entity.getId()));
            drawBall(ball.ball(), poseStack, buffers, light, ageInTicks - (float) Math.floor(ageInTicks), null, ball.giant());
        } catch (RuntimeException e) {
            ballFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw Cobblemon's ball in a trainer's hand, so battle balls are turned off", e);
        } finally {
            DynamaxPalette.use(previousPalette);
            poseStack.popPose();
        }
    }

    private void renderWorn(PoseStack poseStack, MultiBufferSource buffers, int light, T entity, BattleAnims.WornBand worn, float glow,
            float ageInTicks) {
        PlayerModel<T> model = getParentModel();
        boolean left = worn.left();
        ModelPart arm = left ? model.leftArm : model.rightArm;
        if (!arm.visible) return;
        boolean slim = BattleAnims.hasSlimArms(entity);
        boolean mega = worn.kind() == Gestures.MEGA || worn.kind() == Gestures.MEGA_RING;
        float sparkle = mega ? glow : 0f;
        if (worn.drawnByUs()) MegaBand.drawBand(poseStack, buffers, light, arm, slim, left, ageInTicks, sparkle);
        else MegaBand.drawSparkle(poseStack, buffers, arm, slim, left, ageInTicks, sparkle);
        // The Dynamax Band glows from the middle of the arm instead of the outside
        boolean dynamaxBand = worn.kind() == Gestures.SIGNAL;
        poseStack.pushPose();
        try {
            model.translateToHand(left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, poseStack);
            float side = left ? 1f : -1f;
            float sideways = 4f;
            float height = MegaBand.STONE_Y;
            if (dynamaxBand) {
                sideways = 1f;
                height = 6.15f;
            }
            poseStack.translate(side * sideways / 16f, height / 16f, 0f);
            Vec3 pos = getWorldPosition(poseStack, 0f);
            BattleAnims.rememberHand(entity.getId(), pos);
            if (!mega) spawnSpark(pos, glow, 0.12f + 0.4f * glow, 0.07);
        } catch (RuntimeException e) {
            wornFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't place the sparks on a worn Mega Bracelet or Dynamax Band, so they are turned off", e);
        } finally {
            poseStack.popPose();
        }
    }

    private void renderItem(PoseStack poseStack, MultiBufferSource buffers, int light, T entity, BattleAnims.Frame frame) {
        Minecraft mc = Minecraft.getInstance();
        PlayerModel<T> model = getParentModel();
        float glow = frame.glow;
        poseStack.pushPose();
        try {
            boolean orb = TERA_ORB.equals(BuiltInRegistries.ITEM.getKey(frame.item.getItem()));
            if (orb) {
                float scale = (float) BattleMotions.ORB_SCALE;
                double[] pos = BattleMotions.getOrbPosition(BattleAnims.getPartPose(model.rightArm), BattleAnims.hasSlimArms(entity));
                poseStack.translate((float) pos[0] / 16f, (float) pos[1] / 16f, (float) pos[2] / 16f);
                poseStack.mulPose(Axis.ZP.rotationDegrees(180f));
                poseStack.scale(scale, scale, scale);
                BattleAnims.rememberHand(entity.getId(),
                        getWorldPosition(poseStack, (float) -(BattleMotions.ORB_RADIUS / BattleMotions.ORB_SCALE / 16)));
                poseStack.translate(0f, 0.125f, 0f);
            } else {
                model.translateToHand(HumanoidArm.RIGHT, poseStack);
                poseStack.mulPose(Axis.XP.rotationDegrees(-90f));
                poseStack.mulPose(Axis.YP.rotationDegrees(180f));
                poseStack.translate(1f / 16f, 2f / 16f, -10f / 16f);
                poseStack.scale(1.35f, 1.35f, 1.35f);
            }
            mc.getItemRenderer().renderStatic(entity, frame.item, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, poseStack, buffers,
                    mc.level, glow > 0.05f ? LightTexture.FULL_BRIGHT : light, OverlayTexture.NO_OVERLAY, entity.getId());
            Vec3 middle = getWorldPosition(poseStack, 0f);
            if (!orb) BattleAnims.rememberHand(entity.getId(), middle);
            spawnSpark(middle, glow, 0.08f + 0.3f * glow, 0.06);
        } catch (RuntimeException e) {
            itemFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a gesture's item in a trainer's hand, so gesture items are turned off", e);
        } finally {
            poseStack.popPose();
        }
    }

    private static Vec3 getWorldPosition(PoseStack poseStack, float z) {
        Vector3f pos = poseStack.last().pose().transformPosition(new Vector3f(0f, 0f, z));
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(pos.x, pos.y, pos.z);
    }

    private static void spawnSpark(Vec3 pos, float glow, float chance, double speed) {
        Minecraft mc = Minecraft.getInstance();
        if (glow <= 0.05f || ShaderPacks.isShadowPass() || mc.level == null || mc.isPaused() || RANDOM.nextFloat() >= chance) return;
        mc.level.addParticle(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, (RANDOM.nextDouble() - 0.5) * speed, RANDOM.nextDouble() * speed,
                (RANDOM.nextDouble() - 0.5) * speed);
    }

    public static void drawInWorld(MultiBufferSource buffers, Vec3 camera, PokeBall ball, double x, double y, double z, double yaw,
            double pitch, double roll, double size, float partialTick, double @Nullable [] openAngles, boolean giant) {
        drawInWorld(buffers, camera, ball, new Vec3(x, y, z), yaw, pitch, roll, size, partialTick, openAngles, giant, 10);
    }

    public static void drawInWorld(MultiBufferSource buffers, Vec3 camera, PokeBall ball, double[] pathPosition, double size,
            float partialTick, boolean giant) {
        drawInWorld(buffers, camera, ball, new Vec3(pathPosition[0], pathPosition[1], pathPosition[2]), pathPosition[4], pathPosition[3], 0,
                size, partialTick, null, giant, 0);
    }

    private static void drawInWorld(MultiBufferSource buffers, Vec3 camera, PokeBall ball, Vec3 pos, double yaw, double pitch, double roll,
            double size, float partialTick, double @Nullable [] openAngles, boolean giant, int minBlockLight) {
        Minecraft mc = Minecraft.getInstance();
        if (ballFailed || mc.level == null) return;

        BlockPos blockPos = BlockPos.containing(pos);
        int light = LightTexture.pack(Math.max(minBlockLight, mc.level.getBrightness(LightLayer.BLOCK, blockPos)),
                mc.level.getBrightness(LightLayer.SKY, blockPos));
        PoseStack poseStack = new PoseStack();
        try {
            poseStack.translate((float) (pos.x - camera.x), (float) (pos.y - camera.y), (float) (pos.z - camera.z));
            poseStack.mulPose(Axis.YP.rotationDegrees((float) yaw));
            poseStack.mulPose(Axis.XP.rotationDegrees((float) pitch));
            poseStack.mulPose(Axis.ZP.rotationDegrees((float) roll));
            poseStack.translate(0f, (float) (-CENTRE_HEIGHT * size), 0f);
            poseStack.scale((float) -size, (float) -size, (float) size);
            drawBall(ball, poseStack, buffers, light, partialTick, openAngles, giant);
        } catch (RuntimeException e) {
            ballFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw a thrown ball, so battle balls are turned off", e);
        }
    }

    private static void drawBall(PokeBall ball, PoseStack poseStack, MultiBufferSource buffers, int light, float partialTick,
            double @Nullable [] openAngles, boolean giant) {
        currentOpenAngles = openAngles;
        giantPose = giant ? poseStack : null;
        try {
            RecallArmAnimationTracker.INSTANCE.renderBall(BALL_ANIMATIONS.computeIfAbsent(ball,
                    newBall -> new RecallArmAnimationTracker.RecallAnim(newBall, System.currentTimeMillis())), poseStack, buffers, light,
                    partialTick);
            if (giantLayers != null) giantLayers.submit();
        } finally {
            currentOpenAngles = null;
            giantPose = null;
            giantLayers = null;
            closeBall();
        }
    }

    public static ResourceLocation getBallTexture(ResourceLocation texture) {
        if (giantPose != null) return DynamaxPalette.getCurrent().getTexture(GiantBall.TEXTURE);
        return texture;
    }

    public static void onPosed(PosableModel model) {
        if (currentOpenAngles != null) openBall(model, currentOpenAngles);
        if (giantPose == null || giantFailed) return;
        try {
            giantLayers = GiantBall.capture(model, giantPose, BattleAnims.now());
        } catch (RuntimeException e) {
            giantFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't place the Dynamax ball's energy layers, so the ball is drawn without them", e);
        }
    }

    private static void openBall(PosableModel model, double[] angles) {
        Map<String, ModelPart> parts = model.getRelevantPartsByName();
        OPENED_PARTS[0] = parts.get("ball");
        OPENED_PARTS[1] = parts.get("bottom");
        OPENED_PARTS[2] = parts.get("lid");
        if (model instanceof PokeBallModel ball) {
            if (OPENED_PARTS[1] == null) OPENED_PARTS[1] = ball.getBase();
            if (OPENED_PARTS[2] == null) OPENED_PARTS[2] = ball.getLid();
        }
        for (int i = 0; i < 3; i++) {
            if (OPENED_PARTS[i] == null) continue;
            CLOSED_ROTATIONS[i] = OPENED_PARTS[i].xRot;
            OPENED_PARTS[i].xRot += (float) Math.toRadians(angles[i]);
        }
    }

    private static void closeBall() {
        for (int i = 0; i < 3; i++) {
            if (OPENED_PARTS[i] == null) continue;
            OPENED_PARTS[i].xRot = CLOSED_ROTATIONS[i];
            OPENED_PARTS[i] = null;
        }
    }
}
