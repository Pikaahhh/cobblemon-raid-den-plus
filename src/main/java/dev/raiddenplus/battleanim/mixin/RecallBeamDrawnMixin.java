package dev.raiddenplus.battleanim.mixin;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.battleanim.RecallBeams;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Notes that Cobblemon drew this Pokémon's recall beam this frame, so RecallBeams only draws the beams Cobblemon skipped (Pokémon out
 *  of view). Targeted by name only, since the descriptor's Minecraft types are intermediary at runtime; there is one renderBeam. */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class RecallBeamDrawnMixin {
    @Inject(method = "renderBeam", at = @At("HEAD"), remap = false)
    private void raid_den_plus$beamDrawn(PoseStack poseStack, float partial, PokemonEntity entity, Entity target, MultiBufferSource buffer, Vec3 offset, CallbackInfo ci) {
        RecallBeams.cobblemonDrew(entity);
    }
}
