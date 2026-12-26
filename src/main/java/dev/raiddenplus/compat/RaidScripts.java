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

import java.util.Locale;

/** A boss's own Raid Dens "script" in our dens. */
public final class RaidScripts {
    private RaidScripts() {
    }

    public static @Nullable AbstractEvent move(@Nullable String action) {
        if (action == null) return null;
        String name = action.toLowerCase(Locale.ROOT);
        if (name.endsWith("_boss")) name = name.substring(0, name.length() - 5);
        return name.contains("_") || Moves.getByName(name) == null ? null : new ShowdownEvents.UseMoveShowdownEvent(name, 1);
    }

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
                if (move == null) {
                    RaidDenPlus.LOGGER.debug("the boss's script uses {}, which isn't a move", use.move());
                } else {
                    SvRaidShield.scriptAct(raid, "move", move.getNum());
                }
                return true;
            }
            if (event instanceof ShowdownEvent showdown && !(event instanceof BroadcastingShowdownEvent)
                    && (battle == null || battle.getEnded())) {
                PokemonBattle live = null;
                for (PokemonBattle each : SvRaidAccess.battles(raid)) {
                    if (!each.getEnded()) {
                        live = each;
                        break;
                    }
                }
                if (live != null) {
                    showdown.send(live);
                } else {
                    RaidDenPlus.LOGGER.debug("the boss's script action {} came with no battle running, so it's dropped", event);
                }
                return true;
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't run a boss script action ({}) in our den", event, e);
            return true;
        }
        return false;
    }
}
