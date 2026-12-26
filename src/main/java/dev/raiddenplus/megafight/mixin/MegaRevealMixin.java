package dev.raiddenplus.megafight.mixin;

import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.github.yajatkaul.mega_showdown.api.codec.particles.AnimationData;
import com.github.yajatkaul.mega_showdown.api.codec.particles.SnowStormParticle;
import com.github.yajatkaul.mega_showdown.utils.PokemonBehaviourHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.raiddenplus.arena.BattleMega;
import dev.raiddenplus.megafight.MegaFightTags;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.Optional;

/** Has our own Mega Evolution play in place of Mega Showdown's. */
@Mixin(value = SnowStormParticle.class, remap = false)
public abstract class MegaRevealMixin {
    private static final float REVEAL = MegaFightTags.MEGA_REVEAL_TICKS / 20f;
    private static final float OLD_REVEAL = MegaFightTags.OLD_MEGA_REVEAL_TICKS / 20f;

    private static boolean raid_den_plus$inFight(PokemonEntity entity) {
        return entity != null && (entity.getTags().contains(MegaFightTags.FIGHT) || BattleMega.quick(entity));
    }

    @WrapOperation(method = "lambda$processTransformation$5", at = @At(value = "INVOKE", target = "Lcom/github/yajatkaul/mega_showdown/utils/PokemonBehaviourHelper$Companion;snowStormPartileSpawner"), require = 0, remap = false)
    private static void raid_den_plus$noSnowstorm(PokemonBehaviourHelper.Companion helper, PokemonEntity source, ResourceLocation particle,
            List<String> sourceLocators, PokemonEntity target, List<String> targetLocators, Operation<Void> original) {
        if (!raid_den_plus$inFight(source)) original.call(helper, source, particle, sourceLocators, target, targetLocators);
    }

    @WrapOperation(method = "processTransformation", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lcom/github/yajatkaul/mega_showdown/api/codec/particles/SnowStormParticle;apply_after:Ljava/util/Optional;"), require = 0, remap = false)
    private Optional<Float> raid_den_plus$soonerReveal(SnowStormParticle self, Operation<Optional<Float>> original, PokemonEntity entity,
            List<String> aspects, Optional<String> properties, PokemonEntity other, BattlePokemon battlePokemon, boolean apply) {
        return raid_den_plus$inFight(entity) ? Optional.of(entity.getTags().contains(MegaFightTags.OLD_MEGA) ? OLD_REVEAL : REVEAL)
                : original.call(self);
    }

    @WrapOperation(method = "processTransformation", at = @At(value = "INVOKE", target = "Lcom/github/yajatkaul/mega_showdown/api/codec/particles/SnowStormParticle;playSound"), require = 0, remap = false)
    private void raid_den_plus$noSound(SnowStormParticle self, PokemonEntity entity, boolean apply, Operation<Void> original) {
        if (!apply || !raid_den_plus$inFight(entity)) original.call(self, entity, apply);
    }

    @WrapOperation(method = "processTransformation", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, target = "Lcom/github/yajatkaul/mega_showdown/api/codec/particles/SnowStormParticle;animations:Ljava/util/Optional;"), require = 0, remap = false)
    private Optional<AnimationData> raid_den_plus$noLateCry(SnowStormParticle self, Operation<Optional<AnimationData>> original,
            PokemonEntity entity, List<String> aspects, Optional<String> properties, PokemonEntity other, BattlePokemon battlePokemon,
            boolean apply) {
        return apply && raid_den_plus$inFight(entity) ? Optional.empty() : original.call(self);
    }
}
