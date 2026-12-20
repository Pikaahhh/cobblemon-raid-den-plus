package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.battles.runner.graal.GraalShowdownService;
import dev.raiddenplus.RaidDenPlus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Patches Showdown for raid battles as it starts. The Graal context is reached by reflection, since GraalVM isn't on the
 * compile classpath.
 * <ul>
 * <li>Adds the ">eval" command our raid scripts use (SvRaidTera, SvRaidShield, MaxRaids). Cobblemon's Showdown files and
 *     the ones Asymmetric Battles replaces them with both leave it out.</li>
 * <li>Logs a command's error instead of sending it to the battle's output, where it would end Cobblemon's reader and
 *     silence the battle.</li>
 * <li>Adds raidDenPlusListen(battle id), which reads a battle's output again if its reader has ended anyway
 *     (RaidShowdown.lost).</li>
 * <li>Fixes the trapping move Raid Dens names in the boss's damage line (Whirlpool), which read "undefined".</li>
 * </ul>
 */
@Mixin(value = GraalShowdownService.class, remap = false)
public abstract class ShowdownEvalMixin {
    /** Returns a function that takes the service. */
    private static final String SCRIPT = """
            (function (service) {
              const P = require('./sim/battle-stream').BattleStream.prototype;
              if (P.raidDenPlusEval) return 'already on';
              const say = function (what, err) {
                const text = '[showdown error] ' + what + (err && err.stack ? err.stack : err);
                try { service.log(text); } catch (e) { console.log(text); }
              };
              const pushError = P.pushError;
              P.pushError = function (err, recoverable) {
                say('', err);
                if (!recoverable) return pushError.call(this, err, recoverable);
                try { if (this.battle) this.battle.sendUpdates(); } catch (e) { say('sending its lines failed: ', e); }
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
                  say('eval failed: ', e);
                }
              };
              const B = require('./sim/battle').Battle.prototype;
              const add = B.add;
              B.add = function (...parts) {
                if (parts[0] === '-raiddamage' && parts[3] === '[from] undefined') {
                  const trap = parts[1] && parts[1].volatiles ? parts[1].volatiles.partiallytrapped : null;
                  const by = trap && trap.sourceEffect;
                  if (by && (by.fullname || by.name)) parts[3] = '[from] ' + (by.fullname || by.name);
                }
                return add.apply(this, parts);
              };
              globalThis.raidDenPlusListen = function (id) {
                const stream = battleMap.get(id);
                if (!stream) return;
                (async () => {
                  try {
                    for await (const output of stream) service.sendFromShowdown(id, output);
                  } catch (e) {
                    say('reading a battle failed: ', e);
                  }
                })();
              };
              P.raidDenPlusEval = true;
              return 'on';
            })""";

    @Inject(method = "boot", at = @At("TAIL"))
    private void raid_den_plus$eval(CallbackInfo info) {
        try {
            Object context = GraalShowdownService.class.getMethod("getContext").invoke(this);
            Object install = context.getClass().getMethod("eval", String.class, CharSequence.class).invoke(context, "js", SCRIPT);
            Object said = install.getClass().getMethod("execute", Object[].class).invoke(install, (Object) new Object[]{this});
            RaidDenPlus.LOGGER.debug("Showdown >eval: {}", said);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Couldn't add >eval to Showdown, which raid battles need", e);
        }
    }
}
