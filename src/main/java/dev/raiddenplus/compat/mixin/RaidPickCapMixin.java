package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.gui.ProfileTransformType;
import com.cobblemon.mod.common.client.gui.pc.StorageSlot;
import com.cobblemon.mod.common.client.gui.pc.StorageWidget;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.compat.SvRaidLobbyClient;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Darkens Pokémon above the level cap in the raid lobby's PC. */
@Mixin(value = StorageSlot.class, remap = false)
public abstract class RaidPickCapMixin {
    @Unique
    private static final float raid_den_plus$DARK = 0.25f;
    @Unique
    private static final int raid_den_plus$RGB = 7 << 9;
    @Shadow
    @Final
    private static ResourceLocation slotOverlayResource;
    @Shadow
    @Final
    private StorageWidget parent;

    @Unique
    private boolean raid_den_plus$tooStrong() {
        return SvRaidLobbyClient.tooStrong(parent.getPcGui(), ((StorageSlot) (Object) this).getPokemon());
    }

    @WrapOperation(method = "renderSlot", at = @At(value = "INVOKE", target = "Lcom/cobblemon/mod/common/client/gui/PokemonGuiUtilsKt;drawProfilePokemon$default"))
    private void raid_den_plus$dark(RenderablePokemon pokemon, PoseStack pose, Quaternionf rotation, PoseType poseType, PosableState state,
            float partialTicks, float scale, ProfileTransformType transform, boolean baseScale, float r, float g, float b, float a,
            float headYaw, float headPitch, int blockLight, int defaults, Object marker, Operation<Void> original) {
        if (raid_den_plus$tooStrong()) {
            r = g = b = raid_den_plus$DARK;
            defaults &= ~raid_den_plus$RGB;
        }
        original.call(pokemon, pose, rotation, poseType, state, partialTicks, scale, transform, baseScale, r, g, b, a, headYaw, headPitch,
                blockLight, defaults, marker);
    }

    @Inject(method = "renderSlot", at = @At("TAIL"))
    private void raid_den_plus$overlay(GuiGraphics graphics, int x, int y, float delta, CallbackInfo info) {
        if (!raid_den_plus$tooStrong()) return;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 500);
        RenderSystem.enableBlend();
        graphics.blit(slotOverlayResource, x, y, 0, 0, StorageSlot.SIZE, StorageSlot.SIZE, StorageSlot.SIZE, StorageSlot.SIZE);
        graphics.pose().popPose();
    }
}
