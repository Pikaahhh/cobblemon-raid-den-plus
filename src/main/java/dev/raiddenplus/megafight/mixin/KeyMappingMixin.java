package dev.raiddenplus.megafight.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.raiddenplus.megafight.MegaFightKeys;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

// Minecraft only has room for one control on each key so ours gives way if something else uses it
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Shadow @Final private static Map<String, KeyMapping> ALL;
    @Shadow @Final private static Map<InputConstants.Key, KeyMapping> MAP;

    @Inject(method = "resetMapping", at = @At("TAIL"))
    private static void raid_den_plus$shareMegaFightKeys(CallbackInfo info) {
        for (KeyMapping ourKey : MegaFightKeys.keys) {
            if (ourKey.isUnbound()) continue;
            InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(ourKey);
            if (MAP.get(key) != ourKey) continue;
            ALL.values().stream().filter(other -> other != ourKey && !MegaFightKeys.isMegaFightKey(other) && other.same(ourKey))
                    .reduce((first, last) -> last).ifPresent(other -> MAP.put(key, other));
        }
    }
}
