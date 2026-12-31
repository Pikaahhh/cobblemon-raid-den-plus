package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.actor.PokemonBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.battles.runner.ShowdownService;
import com.cobblemon.mod.common.battles.runner.graal.GraalShowdownService;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public final class SvRaidTera {
    public static void terastallizeBoss(RaidInstance raid, PokemonBattle battle) {
        try {
            if (!SvRaidAccess.isInOurDen(raid)) return;
            String playerName = "nobody";
            if (!battle.getPlayers().isEmpty()) playerName = battle.getPlayers().getFirst().getName().getString();
            BattlePokemon boss = findBoss(raid, battle);
            if (boss == null) {
                RaidDenPlus.LOGGER.warn("{}'s raid battle has no boss to Terastallize", playerName);
                return;
            }
            String type = boss.getEffectedPokemon().getTeraType().showdownId().toLowerCase(Locale.ROOT);
            if (!type.matches("[a-z]+")) {
                RaidDenPlus.LOGGER.warn("{}'s raid boss has a Tera type Showdown doesn't know ({}), so it isn't Terastallized",
                        playerName, type);
                return;
            }
            ShowdownScripts.runInBattle(battle, "tera_boss", boss.getUuid().toString(), StringUtils.capitalize(type));
            String answer = readAnswer();
            String[] parts = answer.split("\\|", 3);
            if (parts.length == 3 && parts[0].equals("ok")) BattleTera.setTeraType(battle, boss.getUuid(), parts[1]);
            else RaidDenPlus.LOGGER.warn("Couldn't Terastallize the boss in {}'s raid battle: {}", playerName, answer);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't Terastallize the boss in a raid battle", e);
        }
    }

    static @Nullable BattlePokemon findBoss(RaidInstance raid, PokemonBattle battle) {
        PokemonEntity entity = SvRaidAccess.getBoss(raid);
        BattlePokemon lastWild = null;
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof PokemonBattleActor wildActor)) continue;
            BattlePokemon pokemon = wildActor.getPokemon();
            if (entity != null && pokemon.getUuid().equals(entity.getPokemon().getUuid())) return pokemon;
            lastWild = pokemon;
        }
        return lastWild;
    }

    // We can't compile against Graal
    private static String readAnswer() {
        try {
            if (!(ShowdownService.Companion.getService() instanceof GraalShowdownService service)) {
                return "it can't be read back from this Showdown";
            }
            Object context = GraalShowdownService.class.getMethod("getContext").invoke(service);
            Object result = context.getClass().getMethod("eval", String.class, CharSequence.class)
                    .invoke(context, "js", "String(globalThis.raidDenPlusRaidTera)");
            return (String) result.getClass().getMethod("asString").invoke(result);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "not read back (" + e + ")";
        }
    }
}
