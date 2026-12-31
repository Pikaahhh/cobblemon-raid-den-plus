package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.common.collect.Streams;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;
import java.util.stream.IntStream;

final class MegaFightCheck {
    private MegaFightCheck() {}

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("check")
                .then(Commands.argument("what", StringArgumentType.word())
                        .executes(context -> check(context, "tackle"))
                        .then(Commands.argument("move", StringArgumentType.word())
                                .executes(context -> check(context, StringArgumentType.getString(context, "move")))));
    }

    private static int check(CommandContext<CommandSourceStack> context, String moveName) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String what = StringArgumentType.getString(context, "what");
        MegaFight fight = MegaFights.BY_PLAYER.get(player.getUUID());
        Fighter fighter = fight == null ? null : fight.fighters.get(player.getUUID());
        Combatant partner = fighter == null ? null : fighter.activePartner();
        ZaMoves.Move move = ZaMoves.getUsable(moveName);
        List<Pokemon> party = Streams.stream(Partners.getParty(player)).filter(Objects::nonNull).toList();
        List<String> lines = new ArrayList<>();
        if (what.equals("party")) {
            for (Pokemon pokemon : party) lines.add(describe(pokemon));
        } else if (what.equals("tired")) {
            for (Pokemon pokemon : party) pokemon.setCurrentHealth(pokemon.getMaxHealth() * 3 / 5);
        } else if (fight == null || move == null) {
            lines.add("no fight or no such move");
        } else if (what.equals("hold")) {
            fight.damage.freeze(fight.boss, 100000);
        } else if (what.equals("fight")) {
            lines.add("boss " + describe(fight, fight.boss));
            lines.add(partner == null ? "nobody's out" : "out " + partner.pokemon.getSpecies().getName() + " " + describe(fight, partner));
            lines.add("used " + fighter.usedTraits.stream().map(id -> id.substring(36)).sorted().toList() + ", gauge "
                    + Math.round(fighter.megaEnergy) + ", waits " + Arrays.toString(fighter.cooldownSeconds) + ", in the world "
                    + player.serverLevel().getEntitiesOfClass(PokemonEntity.class, player.getBoundingBox().inflate(100),
                    entity -> entity.getTags().contains(MegaFight.FIGHT_TAG)).stream()
                    .map(entity -> entity.getPokemon().getSpecies().getName())
                    .sorted().toList());
        } else if (partner == null) {
            lines.add("nobody's out");
        } else if (what.equals("damage")) {
            lines.add(moveName + " does " + averageDamage(fight, partner, fight.boss, move) + ", the boss's "
                    + averageDamage(fight, fight.boss, partner, move));
        } else {
            double hpBefore = partner.hp;
            double bossHpBefore = fight.boss.hp;
            boolean called = what.equals("called");
            if (called && fight.helpers.getBodies().isEmpty()) fight.helpers.addToPack("kakuna", fight.boss.entity.position(), move);
            Combatant attacker = called ? fight.helpers.getBodies().getFirst() : fight.boss;
            boolean noDamageBefore = MegaFight.devNoTrainerDamage;
            MegaFight.devNoTrainerDamage = false;
            fight.damage.landHit(new Shot(createAction(fight, attacker, partner, move), partner.centre(), fight.tick, 1), partner);
            MegaFight.devNoTrainerDamage = noDamageBefore;
            lines.add(what + " by " + moveName + ": HP " + Math.round(hpBefore) + " to " + Math.round(partner.hp) + ", boss "
                    + Math.round(bossHpBefore) + " to " + Math.round(fight.boss.hp));
        }
        for (String line : lines) context.getSource().sendSuccess(() -> Component.literal("[check] " + line), false);
        return 1;
    }

    private static MoveAction createAction(MegaFight fight, Combatant user, Combatant victim, ZaMoves.Move move) {
        return new MoveAction(user, fight.traits.withTypeChanges(user, move), -1, victim, null, fight.tick, MoveAction.Placement.AT_TARGET);
    }

    private static long averageDamage(MegaFight fight, Combatant user, Combatant victim, ZaMoves.Move move) {
        MoveAction action = createAction(fight, user, victim, move);
        return Math.round(IntStream.range(0, 5000).mapToDouble(i -> fight.damage.calculateHit(action, victim).damage()).average()
                .orElse(0));
    }

    private static String describe(MegaFight fight, Combatant combatant) {
        return Math.round(combatant.hp) + "/" + Math.round(combatant.maxHp) + " HP, " + fight.traits.abilityId(combatant) + ", stats "
                + IntStream.rangeClosed(1, 4).mapToObj(stat -> "" + Math.round(combatant.getStat(stat))).toList() + ", status "
                + combatant.status;
    }

    private static String describe(Pokemon pokemon) {
        return pokemon.getSpecies().getName() + " " + new TreeSet<>(pokemon.getAspects()) + " " + pokemon.getCurrentHealth() + "/"
                + pokemon.getMaxHealth() + " HP, " + pokemon.getAbility().getName() + ", " + pokemon.heldItem() + ", "
                + pokemon.getMoveSet().getMoves().stream().map(move -> move.getName() + " " + move.getCurrentPp()).toList() + " and "
                + Streams.stream(pokemon.getBenchedMoves()).map(benched -> benched.getMoveTemplate().getName()).sorted().toList() + ", "
                + (pokemon.getTradeable() ? "" : "not ") + "tradeable, " + pokemon.getPersistentData();
    }
}
