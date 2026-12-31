package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.battles.runner.graal.GraalShowdownService;
import dev.raiddenplus.compat.ShowdownScripts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Raids run code in Showdown with >eval and it doesn't have that normally
@Mixin(value = GraalShowdownService.class, remap = false)
public abstract class ShowdownEvalMixin {
    @Inject(method = "boot", at = @At("TAIL"))
    private void raid_den_plus$addEval(CallbackInfo info) {
        try {
            Object context = GraalShowdownService.class.getMethod("getContext").invoke(this);
            Object installFunction = context.getClass().getMethod("eval", String.class, CharSequence.class)
                    .invoke(context, "js", ShowdownScripts.get("install_eval"));
            installFunction.getClass().getMethod("execute", Object[].class).invoke(installFunction, (Object) new Object[]{this});
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Couldn't add >eval to Showdown, which raid battles need", e);
        }
    }
}
