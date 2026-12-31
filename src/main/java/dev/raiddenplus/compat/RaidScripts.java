package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.showdown.events.*;
import com.necro.raid.dens.common.showdown.events.ShowdownEvents.*;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;

public final class RaidScripts {
    private static final Set<String> CHANGE_FORM_WITH_HP = Set.of("wishiwashi", "minior", "cramorant", "darmanitan");

    public static @Nullable AbstractEvent toMoveEvent(@Nullable String action) {
        if (action == null) return null;
        String name = action.toLowerCase(Locale.ROOT);
        if (name.endsWith("_boss")) name = name.substring(0, name.length() - 5);
        if (name.contains("_") || Moves.getByName(name) == null) return null;
        return new UseMoveShowdownEvent(name, 1);
    }

    public static boolean handleEvent(RaidInstance raid, AbstractEvent event, @Nullable PokemonBattle battle) {
        if (!SvRaidAccess.isInOurDen(raid)) return false;

        try {
            switch (event) {
                case ShieldAddShowdownEvent add -> SvRaidShield.setScriptShield(raid, true);
                case ShieldRemoveShowdownEvent remove -> SvRaidShield.setScriptShield(raid, false);
                case ResetPlayerShowdownEvent reset -> SvRaidShield.runScriptAct(raid, "players", 0);
                case ResetBossShowdownEvent reset -> SvRaidShield.runScriptAct(raid, "boss", 0);
                case UseMoveShowdownEvent use -> {
                    MoveTemplate move = Moves.getByName(use.move());
                    if (move != null) SvRaidShield.runScriptAct(raid, "move", move.getNum());
                }
                case ShowdownEvent other when !(other instanceof BroadcastingShowdownEvent) && (battle == null || battle.getEnded()) ->
                    DuelBattles.getLiveBattles(raid).stream().findFirst().ifPresent(other::send);
                case null, default -> {
                    return false;
                }
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't run a boss script action ({}) in our den", event, e);
        }
        return true;
    }

    // Raid Dens keeps the boss's HP to itself so Showdown thinks it's always full
    public static void shareBossHp(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (boss == null || !CHANGE_FORM_WITH_HP.contains(boss.getPokemon().getSpecies().getResourceIdentifier().getPath())) return;
        for (PokemonBattle battle : SvRaidAccess.getBattles(raid)) {
            ShowdownScripts.runInBattle(battle, "set_boss_hp", SvRaidAccess.getHealthShare(raid));
        }
    }
}
