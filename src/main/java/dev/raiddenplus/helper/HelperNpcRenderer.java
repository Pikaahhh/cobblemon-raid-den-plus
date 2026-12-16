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
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Draws a HelperNpc in a plain Cobblemon trainer look (HelperNpc.Look): the player model with wide or slim arms at a player's
 * 0.9375 scale, with the look's skin. Cobblemon's standard trainer skin is a 64x128 sheet, so it gets its own wide model baked for that
 * height (same UVs). No name tag.
 *
 * <p>pose: the hook battleanim sets to give a helper in a raid battle its battle stance, throw and recall, run on the model after its
 * own animation each frame. While it's unset the model stays as animated.
 */
public class HelperNpcRenderer extends HumanoidMobRenderer<HelperNpc, PlayerModel<HelperNpc>> {
    public static final ModelLayerLocation WIDE = new ModelLayerLocation(RaidDenPlus.id("raid_helper"), "wide");
    public static final ModelLayerLocation SLIM = new ModelLayerLocation(RaidDenPlus.id("raid_helper"), "slim");
    public static final ModelLayerLocation TALL = new ModelLayerLocation(RaidDenPlus.id("raid_helper"), "trainer");

    /** Poses a HelperNpc's model after its own animation (partial: the frame's partial tick). Returns whether it moved any part. */
    @FunctionalInterface
    public interface Pose {
        boolean pose(PlayerModel<HelperNpc> model, HelperNpc person, float partial);
    }

    public static volatile @Nullable Pose pose;

    private final PlayerModel<HelperNpc> wide, slim, tall;

    public HelperNpcRenderer(EntityRendererProvider.Context context) {
        this(context, new Model(context.bakeLayer(WIDE), false));
    }

    private HelperNpcRenderer(EntityRendererProvider.Context context, Model wide) {
        super(context, wide, 0.5f);
        this.wide = wide;
        this.slim = new Model(context.bakeLayer(SLIM), true);
        this.tall = new Model(context.bakeLayer(TALL), false);
    }

    /** The client's init: the model layers and the renderer. */
    public static void register(IEventBus modBus) {
        modBus.addListener(EntityRenderersEvent.RegisterLayerDefinitions.class, event -> {
            event.registerLayerDefinition(WIDE, () -> LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64));
            event.registerLayerDefinition(SLIM, () -> LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, true), 64, 64));
            event.registerLayerDefinition(TALL, () -> LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 128));
        });
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> event.registerEntityRenderer(HelperNpc.TYPE.get(), HelperNpcRenderer::new));
    }

    @Override
    public void render(HelperNpc person, float yaw, float partialTick, PoseStack poses, MultiBufferSource buffers, int light) {
        HelperNpc.Look look = person.look();
        model = look.tall() ? tall : look.slim() ? slim : wide;
        super.render(person, yaw, partialTick, poses, buffers, light);
    }

    @Override
    protected void scale(HelperNpc person, PoseStack poses, float partialTick) {
        poses.scale(0.9375f, 0.9375f, 0.9375f);
    }

    @Override
    public ResourceLocation getTextureLocation(HelperNpc person) {
        return person.look().texture();
    }

    @Override
    protected boolean shouldShowName(HelperNpc person) {
        return false;
    }

    /** The player model with the pose hook after its own animation. The sleeves, jacket, trousers and hat are separate parts that
     *  setupAnim copies from the arms, body, legs and head, so after a pose they are copied again. */
    private static final class Model extends PlayerModel<HelperNpc> {
        Model(ModelPart root, boolean slim) {
            super(root, slim);
        }

        @Override
        public void setupAnim(HelperNpc person, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
            super.setupAnim(person, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
            Pose hook = pose;
            if (hook == null) return;
            try {
                if (!hook.pose(this, person, ageInTicks - person.tickCount)) return;
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Helper pose hook failed and was turned off", e);
                pose = null;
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
