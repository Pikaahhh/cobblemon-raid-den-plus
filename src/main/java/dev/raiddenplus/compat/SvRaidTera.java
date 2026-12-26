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
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Terastallizes the raid boss in Showdown in every raider's battle, as in Scarlet and Violet, so its Tera type decides its weaknesses and
 * boosts its moves. */
public final class SvRaidTera {
    private static final String ANSWER = "globalThis.raidDenPlusRaidTera";
    private static final String SCRIPT = ">eval " + ANSWER + " = 'the script failed'; " + ANSWER + " = (() => { "
            + "const p = battle.sides.flatMap(s => s.pokemon).find(q => q.uuid === '%s'), t = '%s'; "
            + "if (!p) return 'the boss is not in it'; " + "const own = p.getTypes(false, true).join('/'); " + "if (!p.terastallized) { "
            + "if (!battle.dex.types.isName(t)) return 'Showdown has no type ' + t; "
            + "p.teraType = t; p.terastallized = t; p.addedType = ''; p.knownType = true; p.apparentType = t; p.canMegaEvo = null; "
            + "for (const a of p.side.pokemon) a.canTerastallize = null; } "
            + "if (p.terastallized === 'Stellar') { p.raidDenPlusStellarBoss = true; const acts = battle.actions; if (!acts.raidDenPlusStellar) { acts.raidDenPlusStellar = true; "
            + "const md = acts.modifyDamage; acts.modifyDamage = function (d, source) { if (source && source.raidDenPlusStellarBoss) source.stellarBoostedTypes = []; "
            + "return md.apply(this, arguments); }; } } "
            + "return 'ok|' + p.terastallized + '|' + p.species.name + ' is Tera ' + p.terastallized + ' (its type now ' + p.getTypes().join('/') + ', its own ' + own + ')'; })()";

    private SvRaidTera() {
    }

    public static void battleAdded(RaidInstance raid, PokemonBattle battle) {
        try {
            if (!SvRaidAccess.ours(raid)) return;
            String who = battle.getPlayers().isEmpty() ? "nobody" : battle.getPlayers().getFirst().getName().getString();
            BattlePokemon boss = boss(raid, battle);
            if (boss == null) {
                RaidDenPlus.LOGGER.warn("{}'s raid battle has no boss to Terastallize", who);
                return;
            }
            String id = boss.getEffectedPokemon().getTeraType().showdownId().toLowerCase(Locale.ROOT);
            if (!id.matches("[a-z]+")) {
                RaidDenPlus.LOGGER.warn("{}'s raid boss has a Tera type Showdown doesn't know ({}), so it isn't Terastallized", who, id);
                return;
            }
            battle.writeShowdownAction(
                    String.format(Locale.ROOT, SCRIPT, boss.getUuid(), id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1)));
            String said = answer();
            String[] parts = said.split("\\|", 3);
            if (parts.length < 3 || !parts[0].equals("ok")) {
                RaidDenPlus.LOGGER.warn("Couldn't Terastallize the boss in {}'s raid battle: {}", who, said);
                return;
            }
            RaidDenPlus.LOGGER.debug("{}'s raid battle, as Showdown has it: {}", who, parts[2]);
            BattleTera.mark(battle, boss.getUuid(), parts[1]);
        } catch (ReflectiveOperationException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't Terastallize the boss in a raid battle", e);
        }
    }

    static @Nullable BattlePokemon boss(RaidInstance raid, PokemonBattle battle) {
        PokemonEntity entity = SvRaidAccess.boss(raid);
        BattlePokemon wild = null;
        for (BattleActor actor : battle.getActors()) {
            if (!(actor instanceof PokemonBattleActor one)) continue;
            BattlePokemon pokemon = one.getPokemon();
            if (entity != null && pokemon.getUuid().equals(entity.getPokemon().getUuid())) return pokemon;
            wild = pokemon;
        }
        return wild;
    }

    private static String answer() throws ReflectiveOperationException {
        return read(ANSWER.substring("globalThis.".length()));
    }

    static String read(String global) {
        try {
            if (!(ShowdownService.Companion.getService() instanceof GraalShowdownService service))
                return "it can't be read back from this Showdown";
            Object context = GraalShowdownService.class.getMethod("getContext").invoke(service);
            Object said = context.getClass()
                    .getMethod("eval", String.class, CharSequence.class)
                    .invoke(context, "js", "String(globalThis." + global + ")");
            return (String) said.getClass().getMethod("asString").invoke(said);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "not read back (" + e + ")";
        }
    }
}
