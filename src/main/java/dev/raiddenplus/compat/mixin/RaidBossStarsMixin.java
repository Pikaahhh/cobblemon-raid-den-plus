package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import com.necro.raid.dens.common.data.raid.RaidTier;
import dev.raiddenplus.compat.SvRaidTiers;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives a boss whose file sets its level the stars that level goes with, before Raid Dens fills in the health, players and music of its
 * star level. */
@Mixin(value = RaidBoss.class, remap = false)
public abstract class RaidBossStarsMixin {
    @Shadow
    private PokemonProperties reward;
    @Shadow
    private PokemonProperties boss;
    @Shadow
    private RaidTier raidTier;
    @Shadow
    private transient ResourceLocation id;

    @Inject(method = "applyDefaults", at = @At("HEAD"))
    private void raid_den_plus$starsByLevel(CallbackInfo info) {
        if (id == null || raidTier == null) return;
        Integer level = boss == null ? null : boss.getLevel();
        if (level == null && reward != null) level = reward.getLevel();
        if (level != null) raidTier = SvRaidTiers.starsFor(id, raidTier, level);
    }
}
