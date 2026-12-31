package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.*;
import com.google.gson.Gson;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import dev.raiddenplus.bodyacts.KeyframeCurve;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.Reader;
import java.util.*;

@Mixin(value = BedrockAnimationRepository.class, remap = false)
public abstract class AddonAnimationsMixin {
    @Shadow @Final private static Map<String, BedrockAnimationGroup> animationGroups;

    @WrapOperation(method = "loadAnimations", at = @At(value = "INVOKE",
            target = "Lcom/google/gson/Gson;fromJson(Ljava/io/Reader;Ljava/lang/Class;)Ljava/lang/Object;"))
    private Object raid_den_plus$readWithCurves(Gson gson, Reader reader, Class<?> type, Operation<Object> original,
            @Local ResourceLocation file) {
        return original.call(file.getPath().contains("/raid_den_plus") ? KeyframeCurve.createGson(file.getPath()) : gson, reader, type);
    }

    @Inject(method = "loadAnimations", at = @At("TAIL"))
    private void raid_den_plus$addOurAnimations(CallbackInfo info) {
        for (String ourFile : List.of("raid_den_plus_acts", "raid_den_plus_cries_1", "raid_den_plus_poses", "raid_den_plus_knocked")) {
            BedrockAnimationGroup group = animationGroups.get(ourFile);
            if (group == null) continue;
            Map<String, BedrockAnimation> merged = new HashMap<>(group.getAnimations());
            animationGroups.forEach((name, addonGroup) -> {
                if (name.startsWith(ourFile + "_")) addonGroup.getAnimations().forEach(merged::putIfAbsent);
            });
            animationGroups.put(ourFile, new BedrockAnimationGroup(group.getFormatVersion(), merged));
        }
    }
}
