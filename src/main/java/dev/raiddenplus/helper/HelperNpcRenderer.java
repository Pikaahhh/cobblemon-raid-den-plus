package dev.raiddenplus.helper;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jetbrains.annotations.Nullable;

public class HelperNpcRenderer extends HumanoidMobRenderer<HelperNpc, PlayerModel<HelperNpc>> {
    private static final ModelLayerLocation WIDE_LAYER = createLayer("wide");
    private static final ModelLayerLocation SLIM_LAYER = createLayer("slim");
    private static final ModelLayerLocation TALL_LAYER = createLayer("trainer");

    @FunctionalInterface
    public interface Pose {
        boolean apply(PlayerModel<HelperNpc> model, HelperNpc npc, float partialTick);
    }

    public static volatile @Nullable Pose customPose;

    private final PlayerModel<HelperNpc> wideModel;
    private final PlayerModel<HelperNpc> slimModel;
    private final PlayerModel<HelperNpc> tallModel;

    public HelperNpcRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(context.bakeLayer(WIDE_LAYER), false), 0.5f);
        wideModel = model;
        slimModel = new Model(context.bakeLayer(SLIM_LAYER), true);
        tallModel = new Model(context.bakeLayer(TALL_LAYER), false);
    }

    private static ModelLayerLocation createLayer(String name) {
        return new ModelLayerLocation(RaidDenPlus.id("raid_helper"), name);
    }

    public static void register() {
        RaidDenPlus.modBus.addListener(EntityRenderersEvent.RegisterLayerDefinitions.class, event -> {
            event.registerLayerDefinition(WIDE_LAYER, () -> createSkinLayer(false, 64));
            event.registerLayerDefinition(SLIM_LAYER, () -> createSkinLayer(true, 64));
            event.registerLayerDefinition(TALL_LAYER, () -> createSkinLayer(false, 128));
        });
        RaidDenPlus.modBus.addListener(EntityRenderersEvent.RegisterRenderers.class,
                event -> event.registerEntityRenderer(HelperNpc.TYPE.get(), HelperNpcRenderer::new));
    }

    private static LayerDefinition createSkinLayer(boolean isSlim, int textureHeight) {
        return LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, isSlim), 64, textureHeight);
    }

    @Override
    public void render(HelperNpc npc, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
        HelperNpc.Look look = TrainerSkins.getLook(npc);
        if (look.isTall()) model = tallModel;
        else if (look.isSlim()) model = slimModel;
        else model = wideModel;
        super.render(npc, yaw, partialTick, poseStack, buffers, light);
    }

    @Override protected void scale(HelperNpc npc, PoseStack poseStack, float partialTick) {
        poseStack.scale(0.9375f, 0.9375f, 0.9375f);
    }

    @Override public ResourceLocation getTextureLocation(HelperNpc npc) { return TrainerSkins.getLook(npc).texture(); }
    @Override protected boolean shouldShowName(HelperNpc npc) { return false; }

    private static final class Model extends PlayerModel<HelperNpc> {
        Model(ModelPart root, boolean isSlim) { super(root, isSlim); }

        @Override
        public void setupAnim(HelperNpc npc, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch) {
            super.setupAnim(npc, limbSwing, limbSwingAmount, age, headYaw, headPitch);
            Pose currentPose = customPose;
            try {
                if (currentPose == null || !currentPose.apply(this, npc, age - npc.tickCount)) return;
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Helper pose hook failed and was turned off", e);
                customPose = null;
                return;
            }
            hat.copyFrom(head);
            jacket.copyFrom(body);
            leftSleeve.copyFrom(leftArm);
            rightSleeve.copyFrom(rightArm);
            leftPants.copyFrom(leftLeg);
            rightPants.copyFrom(rightLeg);
        }
    }
}
