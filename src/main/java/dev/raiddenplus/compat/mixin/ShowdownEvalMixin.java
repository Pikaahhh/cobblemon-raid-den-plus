package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.battles.runner.graal.GraalShowdownService;
import dev.raiddenplus.RaidDenPlus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds Showdown's ">eval" command, which the Showdown files Cobblemon ships leave out, as do the ones Asymmetric Battles puts in
 * their place for Raid Dens (which mark the boss with their own ">raidstart"). Our raid scripts need it (SvRaidTera, SvRaidShield,
 * MaxRaids). Battle script errors, which Showdown's BattleStream otherwise swallows, are printed to the server log. The Graal
 * context is reached by reflection, since GraalVM isn't on the compile classpath.
 */
@Mixin(value = GraalShowdownService.class, remap = false)
public abstract class ShowdownEvalMixin {
    private static final String SCRIPT = """
            (function () {
              const P = require('./sim/battle-stream').BattleStream.prototype;
              if (P.raidDenPlusEval) return 'already on';
              const pushError = P.pushError;
              P.pushError = function (err, recoverable) {
                try { console.log('[showdown error] ' + (err && err.stack ? err.stack : err)); } catch (e) {}
                return pushError.call(this, err, recoverable);
              };
              const writeLine = P._writeLine;
              P._writeLine = function (type, message) {
                if (type !== 'eval') return writeLine.call(this, type, message);
                const battle = this.battle;
                if (!battle) return;
                const p1 = battle.sides[0], p2 = battle.sides[1], p3 = battle.sides[2], p4 = battle.sides[3];
                try {
                  eval(String(message || '').replace(/\\f/g, '\\n'));
                } catch (e) {
                  console.log('[showdown error] eval failed: ' + (e && e.stack ? e.stack : e));
                }
              };
              P.raidDenPlusEval = true;
              return 'on';
            })()""";

    @Inject(method = "boot", at = @At("TAIL"))
    private void raid_den_plus$eval(CallbackInfo info) {
        try {
            Object context = GraalShowdownService.class.getMethod("getContext").invoke(this);
            Object said = context.getClass().getMethod("eval", String.class, CharSequence.class).invoke(context, "js", SCRIPT);
            RaidDenPlus.LOGGER.debug("Showdown >eval: {}", said);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Couldn't add >eval to Showdown, which raid battles need", e);
        }
    }
}
