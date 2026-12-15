package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.showdown.events.AbstractEvent;
import com.necro.raid.dens.common.showdown.events.BroadcastingShowdownEvent;
import com.necro.raid.dens.common.showdown.events.ShowdownEvent;
import com.necro.raid.dens.common.showdown.events.ShowdownEvents;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

/**
 * A boss's own Raid Dens "script" (its file's triggers, such as hp:0.5 or after:45, and actions, such as SHIELD_UP or BOSS_ATK_1) in
 * our dens. Raid Dens runs the triggers as normal; the actions that would clash with our raid rules are handed to them instead
 * (RaidScriptMixin on RaidInstance.sendEvent):
 * <ul>
 * <li>SHIELD_UP and SHIELD_DOWN raise and break our Tera shield (SvRaidShield.scriptShield) in place of Raid Dens' shield status.
 *     A Max raid has no shield, so they do nothing there.</li>
 * <li>RESET_PLAYER and RESET_BOSS are our boss actions "players" and "boss", and USE_MOVE our extra move (SvRaidShield.scriptAct),
 *     queued and spaced out with the boss's other actions, with the same messages and effects. An attacking move is left out, as for
 *     our own scripts.</li>
 * <li>Any other battle action (BOSS_ stat boosts, weather, terrain) from a trigger with no battle of its own (a timer) goes to one
 *     running battle of the raid, and Raid Dens copies the result to the rest as it does for any boost or weather.</li>
 * </ul>
 * Raid events (REDUCE_TIMER, HEAL, CATCH_RATE_) are left to Raid Dens: our timer is Raid Dens' own (SvRaidTimer). A boss with a
 * script of its own doesn't also get our script for its species (SvRaidShield).
 */
public final class RaidScripts {
    private RaidScripts() {
    }

    /** True when the action was handled here (or dropped), so Raid Dens shouldn't run it. */
    public static boolean route(RaidInstance raid, AbstractEvent event, @Nullable PokemonBattle battle) {
        if (!SvRaidAccess.ours(raid)) return false;
        try {
            if (event instanceof ShowdownEvents.ShieldAddShowdownEvent) {
                SvRaidShield.scriptShield(raid, true);
                return true;
            }
            if (event instanceof ShowdownEvents.ShieldRemoveShowdownEvent) {
                SvRaidShield.scriptShield(raid, false);
                return true;
            }
            if (event instanceof ShowdownEvents.ResetPlayerShowdownEvent) {
                SvRaidShield.scriptAct(raid, "players", 0);
                return true;
            }
            if (event instanceof ShowdownEvents.ResetBossShowdownEvent) {
                SvRaidShield.scriptAct(raid, "boss", 0);
                return true;
            }
            if (event instanceof ShowdownEvents.UseMoveShowdownEvent use) {
                MoveTemplate move = Moves.getByName(use.move());
                if (move == null) RaidDenPlus.LOGGER.debug("the boss's script uses {}, which isn't a move", use.move());
                else SvRaidShield.scriptAct(raid, "move", move.getNum());
                return true;
            }
            if (event instanceof ShowdownEvent showdown && !(event instanceof BroadcastingShowdownEvent) && (battle == null || battle.getEnded())) {
                PokemonBattle live = null;
                for (PokemonBattle each : SvRaidAccess.battles(raid)) {
                    if (!each.getEnded()) {
                        live = each;
                        break;
                    }
                }
                if (live != null) showdown.send(live);
                else RaidDenPlus.LOGGER.debug("the boss's script action {} came with no battle running, so it's dropped", event);
                return true;
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't run a boss script action ({}) in our den", event, e);
            return true;
        }
        return false;
    }
}
