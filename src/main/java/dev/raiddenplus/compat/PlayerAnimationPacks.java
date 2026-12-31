package dev.raiddenplus.compat;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.megafight.MegaFightRoll;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;

import java.util.function.Function;

public final class PlayerAnimationPacks {
    // Packs like Fresh Moves animate the player through Entity Model Features and they'd go right over our own poses.
    // It uses the normal player model for as long as this says yes, so ours are the only ones you see
    public static void register() {
        if (!FabricLoader.getInstance().isModLoaded("entity_model_features")) return;
        Function<Object, Boolean> isPosed = entity -> entity instanceof Entity player
                && (BattleAnims.isPosed(player) || MegaFightRoll.isPosed(player));
        try {
            Class.forName("traben.entity_model_features.EMFAnimationApi").getMethod("registerVanillaModelCondition", Function.class)
                    .invoke(null, isPosed);
        } catch (ReflectiveOperationException e) {
            RaidDenPlus.LOGGER.warn("Couldn't stop Entity Model Features from animating players in raids", e);
        }
    }
}
