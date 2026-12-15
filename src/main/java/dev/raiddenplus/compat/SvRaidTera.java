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

/**
 * Terastallizes the raid boss in Showdown in every raider's battle, as in Scarlet and Violet, so its Tera type decides its
 * weaknesses and boosts its moves. Our boss files have no raid_feature, so Raid Dens wouldn't do it. It is done quietly, without
 * a "-terastallize" line, whose event would play the full Terastallize animation (Mega Showdown's, ArenaTransform's) at the start.
 * <p>
 * Called from RaidInstanceMixin at the end of RaidInstance.addBattle, which every raid battle passes through right after it starts
 * and before any choice is made. The script sets what Showdown's terastallize in battle-actions.js does, minus the message, the
 * forme changes (Ogerpon and Terapagos, which are never our bosses) and the event. That side can't Terastallize or Mega Evolve
 * again afterwards. The result is read back from Showdown, and clients are only told (BattleTera.mark) if it worked; otherwise
 * the battle carries on unchanged.
 * <p>
 * A Tera Stellar boss (6 star Tera dens, SvRaidStars) keeps its own types, as Stellar does, and its Stellar boost on every move of every
 * type for the whole raid, as Scarlet and Violet's Stellar raid bosses do (a player's Stellar Pokémon spends it once per type): the
 * boosted-types list is emptied before each of its hits (battle-actions modifyDamage, wrapped once per battle).
 */
public final class SvRaidTera {
    private static final String ANSWER = "globalThis.raidDenPlusRaidTera";
    /**
     * Run through Showdown's ">eval" with the battle in scope. Takes the boss's id, then its Tera type as Showdown names it.
     */
    private static final String SCRIPT = ">eval " + ANSWER + " = 'the script failed'; " + ANSWER + " = (() => { "
            + "const p = battle.sides.flatMap(s => s.pokemon).find(q => q.uuid === '%s'), t = '%s'; "
            + "if (!p) return 'the boss is not in it'; "
            + "const own = p.getTypes(false, true).join('/'); "
            + "if (!p.terastallized) { "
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
            battle.writeShowdownAction(String.format(Locale.ROOT, SCRIPT, boss.getUuid(), id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1)));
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

    /** The boss in this battle: the raid boss entity's Pokémon, or failing that the battle's wild Pokémon. */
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

    /** Reads back the script's result. The Graal context is reached by reflection, since GraalVM isn't on the compile classpath. */
    private static String answer() throws ReflectiveOperationException {
        return read(ANSWER.substring("globalThis.".length()));
    }

    /** A global a battle script left in Showdown (MaxRaids' "raidDenPlusGmaxSaid"), as a string, or why it couldn't be read. */
    static String read(String global) {
        try {
            if (!(ShowdownService.Companion.getService() instanceof GraalShowdownService service)) return "it can't be read back from this Showdown";
            Object context = GraalShowdownService.class.getMethod("getContext").invoke(service);
            Object said = context.getClass().getMethod("eval", String.class, CharSequence.class).invoke(context, "js", "String(globalThis." + global + ")");
            return (String) said.getClass().getMethod("asString").invoke(said);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "not read back (" + e + ")";
        }
    }
}
