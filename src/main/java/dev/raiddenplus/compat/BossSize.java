package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.compat.mixin.RaidBossSizeAccessor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

// Raid Dens only sizes the boss once so a form change can leave it tiny or huge
final class BossSize {
    private static final Map<PokemonEntity, Float> FITTING_SCALES = new WeakHashMap<>();

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            for (RaidInstance raid : SvRaidAccess.getRaids()) if (SvRaidAccess.isActive(raid)) resizeAfterFormChange(raid);
        });
    }

    private static void resizeAfterFormChange(RaidInstance raid) {
        PokemonEntity boss = raid.getBossEntity();
        RaidBossSizeAccessor sizes = (RaidBossSizeAccessor) (Object) raid.boss();
        boolean hasFixedScale = sizes.raid_den_plus$getScale() != null;
        if (boss == null || hasFixedScale) return;
        boolean usedTransform = boss.getExposedSpecies() != boss.getPokemon().getSpecies();
        if (usedTransform) return;

        boolean isGiant = MaxRaids.isMaxDen(boss.level(), boss.position());
        float fittingScale = isGiant ? MaxRaids.getGiantScale(boss.getPokemon()) : sizes.raid_den_plus$calculateScale(boss);
        Float lastScale = FITTING_SCALES.put(boss, fittingScale);
        if (lastScale == null || lastScale == fittingScale || lastScale <= 0 || fittingScale <= 0) return;
        boss.getPokemon().setScaleModifier(boss.getPokemon().getScaleModifier() * fittingScale / lastScale);
        boss.refreshDimensions();
    }
}
