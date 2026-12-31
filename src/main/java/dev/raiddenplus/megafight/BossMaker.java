package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.CobblemonEntities;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.github.yajatkaul.mega_showdown.datapack.MegaShowdownDatapackRegister;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;

final class BossMaker {
    static final double MIN_BOSS_METRES = 3.5;
    static final double BLOCKS_PER_METRE = 1.16;
    static final double DRAWN_HEIGHT_PER_HITBOX = 1.5;
    private static final double GROWTH = 1.3;
    private static final double MIN_GROWTH = 1.05;
    private static final double MAX_GROWN_HEIGHT = 7;
    private static final float SCALE_MIN = 0.4f;
    private static final float SCALE_MAX = 4f;
    private static final int MOVE_COUNT = 4;
    private static final double[] HP_TIMES_BY_PLAYERS = {1, 2, 2.9, 3.7};
    // Moves that only make sense in a turn based battle or would have the boss knock itself out
    private static final Set<String> BANNED_MOVES = Set.of("futuresight", "doomdesire", "focuspunch", "counter", "mirrorcoat", "metalburst",
            "bide", "shelltrap", "comeuppance", "dreameater", "nightmare", "snore", "sleeptalk", "explosion", "selfdestruct",
            "mistyexplosion", "mindblown", "steelbeam", "chloroblast", "memento", "healingwish", "lunardance", "finalgambit", "destinybond",
            "perishsong", "lastresort", "belch", "spitup", "swallow", "stockpile", "fling", "naturalgift", "struggle", "transform", "mimic",
            "sketch", "metronome", "assist", "copycat", "mirrormove", "mefirst", "focusenergy", "teleport", "splash", "celebrate");

    record Body(PokemonEntity entity, float normalScale, float scale, @Nullable String aspect) {}

    static Body createBody(ServerLevel world, Pokemon pokemon, @Nullable String aspect) {
        float normalScale = pokemon.getScaleModifier();
        float scale = getScale(pokemon);
        pokemon.setScaleModifier(normalScale * scale);
        PokemonEntity entity = new PokemonEntity(world, pokemon, CobblemonEntities.POKEMON);
        entity.refreshDimensions();
        entity.setNoAi(true);
        entity.setPersistenceRequired();
        MegaFight.markAsOurs(entity);
        return new Body(entity, normalScale, scale, aspect);
    }

    static float getScale(Pokemon pokemon) {
        double[] size = ZaBosses.getSize(ZaBosses.getSizeKey(pokemon));
        double drawnHeight = (size != null ? size[0] : getDrawnHeight(pokemon)) * pokemon.getScaleModifier();
        if (drawnHeight <= 0.05) return 1;
        double wantedHeight;
        if (size != null && size.length > 2) {
            wantedHeight = size[1] * BLOCKS_PER_METRE;
        } else {
            wantedHeight = Math.max(MIN_BOSS_METRES, size == null ? 0 : size[1]) * BLOCKS_PER_METRE;
            wantedHeight = Math.max(wantedHeight, Math.max(Math.min(drawnHeight * GROWTH, MAX_GROWN_HEIGHT), drawnHeight * MIN_GROWTH));
        }
        return (float) Mth.clamp(wantedHeight / drawnHeight, SCALE_MIN, SCALE_MAX);
    }

    private static double getDrawnHeight(Pokemon pokemon) {
        try {
            return pokemon.getForm().getHitbox().height() * pokemon.getForm().getBaseScale() * DRAWN_HEIGHT_PER_HITBOX;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    static List<ZaMoves.Move> pickMoves(Pokemon pokemon, String key) {
        List<ZaMoves.Move> ownMoves = ZaMoves.getBossMoves(key);
        if (ownMoves.isEmpty()) ownMoves = ZaMoves.getChosenBossMoves(key);
        if (!ownMoves.isEmpty()) return ownMoves;

        Set<Integer> types = new HashSet<>();
        for (ElementalType type : pokemon.getTypes()) types.add(ZaDamage.getTypeIndex(type.getName()));
        List<ZaMoves.Move> damaging = new ArrayList<>();
        List<ZaMoves.Move> status = new ArrayList<>();
        Consumer<Iterable<MoveTemplate>> sortMoves = templates -> {
            for (MoveTemplate template : templates) {
                ZaMoves.Move move = ZaMoves.getForBoss(template.getName());
                if (move == null || BANNED_MOVES.contains(move.id) || damaging.contains(move) || status.contains(move)) continue;
                (move.isStatus() ? status : damaging).add(move);
            }
        };
        var learnset = pokemon.getForm().getMoves();
        sortMoves.accept(learnset.getLevelUpMovesUpTo(pokemon.getLevel()));
        if (damaging.size() < MOVE_COUNT) {
            sortMoves.accept(learnset.getTmMoves());
            sortMoves.accept(learnset.getEggMoves());
        }

        if (damaging.isEmpty()) {
            for (String id : ZaMoves.getAll().keySet()) {
                ZaMoves.Move move = ZaMoves.getForBoss(id);
                if (damaging.size() >= MOVE_COUNT) break;
                if (!move.isStatus() && types.contains(move.type) && !BANNED_MOVES.contains(move.id)) damaging.add(move);
            }
        }

        damaging.sort(Comparator.comparingDouble((ZaMoves.Move move) -> -move.power * (types.contains(move.type) ? 1.5 : 1)));
        List<ZaMoves.Move> picked = new ArrayList<>(damaging.subList(0, Math.min(MOVE_COUNT, damaging.size())));
        if (!status.isEmpty() && picked.size() < MOVE_COUNT) picked.add(status.getFirst());
        return picked;
    }

    static double getMaxHp(Pokemon pokemon, String key, int players) {
        ZaBosses.Health health = ZaBosses.getHealth(key, getDexNumber(pokemon.getSpecies()));
        return Math.max(1, pokemon.getMaxHealth() * ZaBosses.getFormHpShare(pokemon, key) * health.getHpScale(pokemon.getLevel())
                * getGroupHpTimes(players));
    }

    static double getGroupHpTimes(int players) {
        return HP_TIMES_BY_PLAYERS[Mth.clamp(players, 1, MegaFight.MAX_PLAYERS) - 1];
    }

    static String getDexNumber(Species species) {
        int number = species.getNationalPokedexNumber();
        return String.format(Locale.ROOT, "%04d", number == 978 ? 952 : number);
    }

    static @Nullable String getMegaAspect(Species species) {
        return MegaForms.getMegaAspect(species, MegaShowdownDatapackRegister.MEGA_REGISTRY);
    }

    // Some Megas only work from one of the Pokemon's forms
    static String getBaseForm(Species species, String aspect) {
        return MegaForms.getBaseForm(species, aspect, MegaShowdownDatapackRegister.MEGA_REGISTRY);
    }
}
