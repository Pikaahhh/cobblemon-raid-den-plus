package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.pokemon.helditem.CobblemonHeldItemManager;
import com.google.gson.JsonObject;
import dev.raiddenplus.megafight.Trait.Context;
import dev.raiddenplus.megafight.Trait.Rule;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Stream;

final class Traits {
    static final int TICKS_PER_TURN = 100;
    private static final int FORM_CHECK_TICKS = 10;

    static final class TraitState {
        @Nullable String replacedAbility;
        @Nullable String lastMove;
        boolean primed;
        int timesRepeated;
        int boostedStat;
        double statBoost;
        long enteredAt;
        long nextTurnAt;
        long intimidatedUntil;
        final Set<String> shownTraits = new HashSet<>();
    }

    private final MegaFight fight;

    Traits(MegaFight fight) { this.fight = fight; }

    private Stream<Combatant> activeCombatants() {
        return Stream.concat(Stream.of(fight.boss), fight.fighters.values().stream().map(Fighter::activePartner))
                .filter(combatant -> combatant != null && combatant.isAlive());
    }

    String abilityId(Combatant combatant) {
        if (combatant.traitState.replacedAbility != null) return combatant.traitState.replacedAbility;
        String megaAbility = null;
        if (combatant.isBoss() || combatant.isMegaEvolved()) {
            megaAbility = Trait.getMegaAbility(TraitRules.speciesName(combatant));
        }
        if (megaAbility != null) return megaAbility;
        return combatant.pokemon.getAbility().getName();
    }

    private @Nullable Trait activeAbility(Combatant combatant) {
        Trait ability = Trait.getAbility(abilityId(combatant));
        if (ability == null || ability.hasFlag("gas")) return ability;
        if (activeCombatants().anyMatch(other -> Trait.getAbility(abilityId(other)) instanceof Trait trait && trait.hasFlag("gas"))) {
            return null;
        }
        return ability;
    }

    private List<Trait> activeTraits(Combatant combatant) {
        Trait ability = activeAbility(combatant);
        boolean ignoresItem = combatant.isBoss() || ability != null && ability.hasFlag("klutz");
        Trait heldItem = null;
        if (!ignoresItem) {
            heldItem = Trait.getItem(CobblemonHeldItemManager.INSTANCE.showdownId(combatant.pokemon.heldItem()));
        }
        return Stream.of(ability, heldItem).filter(trait -> trait != null
                && (combatant.isBoss() || !combatant.owner.usedTraits.contains(traitKey(combatant, trait)))).toList();
    }

    private static String traitKey(Combatant combatant, Trait trait) {
        return combatant.pokemon.getUuid() + trait.id();
    }

    private List<Rule> rulesFor(Combatant combatant, String moment) {
        return activeTraits(combatant).stream().flatMap(trait -> trait.rules().getOrDefault(moment, List.of()).stream()).toList();
    }

    double getNumber(Combatant combatant, String key, double fallback) {
        return activeTraits(combatant).stream().filter(trait -> trait.json().has(key))
                .mapToDouble(trait -> trait.json().get(key).getAsDouble()).findFirst().orElse(fallback);
    }

    boolean hasFlag(Combatant combatant, String key) {
        return activeTraits(combatant).stream().anyMatch(trait -> trait.hasFlag(key));
    }

    boolean blocksEffect(Combatant combatant, String effect, @Nullable Combatant foe) {
        boolean ignoresAbilities = foe != null && hasFlag(foe, "breaks");
        boolean aboveHalf = combatant.hp > combatant.maxHp / 2;
        boolean blocksItself = activeTraits(combatant).stream().filter(trait -> !(ignoresAbilities && trait.hasFlag("breakable")))
                .anyMatch(trait -> trait.listContains("blocks", effect) || aboveHalf && trait.listContains("blocks_above_half", effect));
        return blocksItself || activeCombatants().filter(other -> other != combatant && other.isBoss() == combatant.isBoss())
                .anyMatch(ally -> activeTraits(ally).stream().anyMatch(trait -> trait.listContains("veils", effect)));
    }

    boolean makesContact(Combatant user, ZaMoves.@Nullable Move move) {
        return Trait.moveHasFlag(move, "contact") && !blocksEffect(user, "contact", null)
                && !(Trait.moveHasFlag(move, "punch") && blocksEffect(user, "punch contact", null));
    }

    private Context caseFor(Combatant own, @Nullable Combatant foe) {
        return new Context(fight, own, foe, null, 0, 0, false, false, false);
    }

    private Context attackCase(Combatant user, @Nullable Combatant victim, ZaMoves.Move move, double damage, int effectiveness,
            boolean critical) {
        return new Context(fight, user, victim, move, damage, effectiveness, critical, false, false);
    }

    private Context defendCase(Combatant victim, Combatant user, ZaMoves.Move move, double damage, int effectiveness, boolean critical) {
        return new Context(fight, victim, user, move, damage, effectiveness, critical, true, false);
    }

    ZaMoves.Move withTypeChanges(Combatant combatant, ZaMoves.Move move) {
        if (move.isStatus()) return move;
        Context context = attackCase(combatant, null, move, 0, 0, false);
        for (Rule rule : rulesFor(combatant, "typed")) {
            if (rule.matches(context)) {
                return move.withType(ZaDamage.getTypeIndex(rule.getText("to"))).withPowerScale(rule.getNumber("times", 1));
            }
        }
        return move;
    }

    void onMoveUsed(Combatant combatant, ZaMoves.Move move) {
        combatant.traitState.timesRepeated = move.id.equals(combatant.traitState.lastMove) ? combatant.traitState.timesRepeated + 1 : 0;
        combatant.traitState.lastMove = move.id;
        trigger("uses", attackCase(combatant, fight.boss, move, 0, 0, false));
    }

    double cooldownMultiplier(Combatant combatant, String move, boolean isAttack) {
        double otherMoves = getNumber(combatant, "others_recharge", 1);
        if (otherMoves != 1 && isAttack) combatant.owner.choiceMoves.putIfAbsent(combatant.pokemon.getUuid(), move);
        boolean isChosenMove = combatant.owner.choiceMoves.getOrDefault(combatant.pokemon.getUuid(), move).equals(move);
        return getNumber(combatant, "recharge", 1) * (isChosenMove ? 1 : otherMoves);
    }

    int effectiveness(Combatant user, Combatant victim, ZaMoves.Move move) {
        List<ElementalType> types = victim.getTypes();
        if (move.type <= 1 && blocksEffect(user, "ghosts", null)) types.remove(ElementalTypes.GHOST);
        if (move.id.equals("nihillight")) types.remove(ElementalTypes.FAIRY);
        int effectiveness = ZaDamage.getEffectiveness(move.type, types);
        Context context = defendCase(victim, user, move, 0, effectiveness, false);
        for (Rule rule : defenceRules(victim, user)) {
            if (rule.json().has("step") && rule.matches(context)) effectiveness = Math.min(effectiveness, (int) rule.getNumber("step", 0));
        }
        return effectiveness;
    }

    private List<Rule> defenceRules(Combatant victim, Combatant user) {
        boolean ignoresAbilities = hasFlag(user, "breaks");
        return rulesFor(victim, "defend").stream().filter(rule -> rule.getText("who").isEmpty()
                && !(ignoresAbilities && rule.trait().hasFlag("breakable"))).toList();
    }

    int extraCritStages(Combatant user, Combatant victim, ZaMoves.Move move) {
        Context context = attackCase(user, victim, move, 0, 0, false);
        return rulesFor(user, "attack").stream().filter(rule -> rule.json().has("keen") && rule.matches(context))
                .mapToInt(rule -> (int) rule.getNumber("keen", 0)).sum();
    }

    double damageMultiplier(Combatant user, Combatant victim, ZaMoves.Move move, int effectiveness, boolean critical) {
        Context attacking = attackCase(user, victim, move, 0, effectiveness, critical);
        Context defending = defendCase(victim, user, move, 0, effectiveness, critical);
        double multiplier = 1;
        Set<String> appliedTraits = new HashSet<>(); // Having two of the same one doesn't add up
        for (Rule rule : rulesFor(user, "attack")) {
            if (rule.getText("who").matches("allies|others") || !rule.matches(attacking)) continue;
            multiplier *= ruleMultiplier(rule, user);
            appliedTraits.add(rule.trait().id());
        }

        for (Rule rule : defenceRules(victim, user)) if (rule.matches(defending)) multiplier *= ruleMultiplier(rule, victim);
        for (Combatant combatant : activeCombatants().toList()) {
            if (combatant != user) {
                multiplier *= supportMultiplier(rulesFor(combatant, "attack"), combatant, user, attacking, appliedTraits);
            }
            if (combatant != victim) {
                multiplier *= supportMultiplier(rulesFor(combatant, "defend"), combatant, victim, defending, appliedTraits);
            }
        }
        return multiplier;
    }

    private double ruleMultiplier(Rule rule, Combatant combatant) {
        int faintedAllies = combatant.isBoss() ? 0 : combatant.owner.faintedIds.size();
        double extra = rule.getNumber("again", 0) * Math.min(5, combatant.traitState.timesRepeated)
                + rule.getNumber("fallen", 0) * Math.min(5, faintedAllies);
        return Math.pow(rule.getNumber("times", 1) + extra, useCount(combatant, rule.trait()));
    }

    private static double supportMultiplier(List<Rule> rules, Combatant helper, Combatant receiver, Context context,
            Set<String> appliedTraits) {
        String affected = helper.isBoss() == receiver.isBoss() ? "allies|side|others|all" : "others|all";
        return rules.stream().filter(rule -> rule.getText("who").matches(affected) && rule.matches(context)
                && appliedTraits.add(rule.trait().id())).mapToDouble(rule -> rule.getNumber("times", 1)).reduce(1, (a, b) -> a * b);
    }

    double effectChanceMultiplier(Combatant user, Combatant victim) {
        if (blocksEffect(victim, "extra", user)) return 0;
        return getNumber(user, "luck", 1);
    }

    boolean blocksMove(Combatant combatant, Combatant attacker, ZaMoves.Move move) {
        return !hasFlag(attacker, "breaks") && trigger("shield", defendCase(combatant, attacker, move, 0, 0, false));
    }

    boolean survivesHit(Combatant combatant, double amount) {
        return amount >= combatant.hp && trigger("survives", caseFor(combatant, null));
    }

    private void useUpOnMove(MoveAction action, Combatant victim, Rule rule, Combatant combatant) {
        action.usedUpBoosts.merge(victim, ruleMultiplier(rule, combatant), (x, y) -> x * y);
        useUp(combatant, rule.trait());
    }

    void onHit(MoveAction action, Combatant victim, ZaDamage.Hit hit, double damage, boolean firstHit) {
        Combatant user = action.user;
        Context attacking = attackCase(user, victim, action.move, damage, hit.effectiveness(), hit.critical());
        Context defending = defendCase(victim, user, action.move, damage, hit.effectiveness(), hit.critical());
        if (!victim.isAlive()) trigger("faints", defending);
        if (!firstHit) return;
        int plainEffectiveness = ZaDamage.getEffectiveness(action.move.type, victim.getTypes());
        Context withoutAbility = defendCase(victim, user, action.move, damage, plainEffectiveness, false);
        for (Rule rule : rulesFor(user, "attack")) {
            if (!rule.matches(attacking)) continue;
            if (rule.json().has("spends")) user.traitState.primed = false;
            if (rule.trait().hasFlag("once")) useUpOnMove(action, victim, rule, user);
        }

        for (Rule rule : defenceRules(victim, user)) {
            if (!rule.matches(withoutAbility)) continue;
            if (rule.json().has("step")) showTrait(victim, rule.trait());
            else if (rule.trait().hasFlag("once")) useUpOnMove(action, victim, rule, victim);
            rule.effects().forEach(effect -> effect.accept(defending));
        }
        trigger("hit", defending);
        if (user.isAlive()) trigger("lands", attacking);
    }

    boolean trigger(String moment, Context context) {
        boolean triggered = false;
        Combatant holder = context.self();
        for (Rule rule : rulesFor(holder, moment)) {
            if (holder.hp <= 0 && (rule.getText("to").isEmpty() || rule.trait().hasFlag("once")) || !rule.matches(context)) continue;
            List<Context> targets = switch (rule.getText("to")) {
                case "foe" -> List.of(context.swapped());
                case "allies" -> activeCombatants().filter(other -> other != holder && other.isBoss() == holder.isBoss())
                        .map(context::withSelf).toList();
                default -> List.of(context);
            };
            if (targets.isEmpty()) continue;
            triggered = true;
            int uses = useCount(holder, rule.trait());
            useUp(holder, rule.trait());
            for (int i = 0; i < uses; i++) for (Context target : targets) rule.effects().forEach(effect -> effect.accept(target));
        }
        return triggered;
    }

    private int useCount(Combatant combatant, Trait trait) {
        if (trait.hasFlag("berry")) return (int) getNumber(combatant, "berry_times", 1);
        return 1;
    }

    // Items stay on the Pokemon and will work again in the next fight
    private void useUp(Combatant combatant, Trait trait) {
        showTrait(combatant, trait);
        if (!trait.hasFlag("once") || combatant.isBoss()) return;
        if (trait.hasFlag("berry")) heal(combatant, getNumber(combatant, "berry_hp", 0) * combatant.pokemon.getMaxHealth());
        if (!trait.hasFlag("berry") || !hasFlag(combatant, "berry_twice")
                || !combatant.owner.usedTraits.add(traitKey(combatant, trait) + " twice")) {
            combatant.owner.usedTraits.add(traitKey(combatant, trait));
        }
    }

    // Only shows once each time it's sent out or Leftovers alone would fill the log
    private void showTrait(Combatant combatant, Trait trait) {
        if (!combatant.traitState.shownTraits.add(trait.id())) return;
        Component name;
        if (trait.isItem()) name = combatant.pokemon.heldItem().getHoverName();
        else name = Component.translatable("cobblemon.ability." + trait.id());
        String what = "ability.generic";
        if (trait.hasFlag("berry")) what = "enditem.eat";
        else if (trait.isItem()) what = "enditem.generic";
        showMessage(combatant, what, name);
    }

    void showMessage(Combatant combatant, String what, Component name) {
        fight.log(combatant, Component.translatable("cobblemon.battle." + what, combatant.pokemon.getDisplayName(false), name), null);
    }

    void heal(Combatant combatant, double amount) {
        if (amount < 0 && !blocksEffect(combatant, "indirect", null)) fight.damage.hurt(combatant, -amount);
        if (amount <= 0 || combatant.isBoss() || combatant.hp <= 0) return;
        combatant.hp = Math.min(combatant.maxHp, combatant.hp + amount);
        combatant.pokemon.setCurrentHealth((int) Math.ceil(combatant.hp));
    }

    boolean inflictStatus(Combatant combatant, int status, double seconds, @Nullable Combatant source) {
        if (status == ZaDamage.SLEEP) seconds *= getNumber(combatant, "sleeps", 1);
        if (status <= 0 || blocksEffect(combatant, ZaDamage.STATUS_NAMES[status], source)
                || !combatant.setStatus(status, fight.tick, seconds)) {
            return false;
        }
        cureStatus(combatant, ZaDamage.STATUS_NAMES[status]);
        if (source != null && source != combatant && combatant.status != 0) trigger("sick", caseFor(combatant, source));
        return true;
    }

    void cureStatus(Combatant combatant, String status) {
        for (Trait trait : activeTraits(combatant)) {
            if (!trait.listContains("heals", status)) continue;
            combatant.status = 0;
            combatant.confusedUntil = 0;
            useUp(combatant, trait);
        }
    }

    void changeStage(Combatant combatant, int stat, int value, double seconds, @Nullable Combatant source) {
        value = (int) (value * getNumber(combatant, "stages", 1));
        boolean fromFoe = value < 0 && source != null && source != combatant;
        String dropName = "";
        if (stat == 1) dropName = "attack drop";
        else if (stat == 2) dropName = "defence drop";
        if (fromFoe && (blocksEffect(combatant, "drops", source) || blocksEffect(combatant, dropName, source))) {
            if (blocksEffect(combatant, "sends drops back", source)) changeStage(source, stat, value, seconds, null);
            return;
        }
        combatant.addStage(stat, value, fight.tick, seconds);
        if (value < 0) trigger("lowered", caseFor(combatant, fromFoe ? source : null));
    }

    // Only one Intimidate at a time or swapping would wear the boss down to nothing
    boolean intimidates(Combatant foe, Combatant user) {
        if (fight.tick < foe.traitState.intimidatedUntil) return false;
        boolean immune = blocksEffect(foe, "intimidate", user);
        if (immune) trigger("scared", caseFor(foe, user));
        else foe.traitState.intimidatedUntil = fight.tick + (long) (FightMoves.DEFAULT_EFFECT_SECONDS * 20);
        return !immune;
    }

    void replaceAbility(Combatant combatant, String abilityId) {
        // Barely anything could hurt it if it had this one
        if (abilityId.equals("wonderguard") || abilityId.equals(abilityId(combatant))) return;
        combatant.traitState.replacedAbility = abilityId;
        showMessage(combatant, "ability.replace", Component.translatable("cobblemon.ability." + abilityId));
    }

    void onEnter(Combatant combatant, boolean returning) {
        if (returning && combatant.owner.recalledPartner != null) combatant.traitState = combatant.owner.recalledPartner.traitState;
        else combatant.traitState.enteredAt = fight.tick;
        updateForm(combatant);
        if (!returning) triggerEntrance(combatant);
        if (!combatant.owner.metBoss) trigger("in", caseFor(fight.boss, combatant));
        combatant.owner.metBoss = true;
    }

    void triggerEntrance(Combatant combatant) { trigger("in", caseFor(combatant, fight.boss)); }

    void onFaint(Combatant combatant) {
        activeCombatants().toList().forEach(other -> trigger("falls", caseFor(other, combatant)));
    }

    void onSwitchOut(Combatant combatant) {
        combatant.hp = combatant.pokemon.getCurrentHealth(); // It could have had a potion while it was recalled
        trigger("out", caseFor(combatant, fight.boss));
        combatant.owner.usedTraits.add(combatant.pokemon.getUuid() + "swapped");
    }

    void tick() {
        for (Combatant combatant : activeCombatants().toList()) {
            if (fight.tick % FORM_CHECK_TICKS == 0) updateForm(combatant);
            if (combatant.traitState.nextTurnAt == 0) combatant.traitState.nextTurnAt = fight.tick + TICKS_PER_TURN;
            if (fight.tick < combatant.traitState.nextTurnAt) continue;
            // It could have been away for a while and that time shouldn't count
            combatant.traitState.nextTurnAt = fight.tick + TICKS_PER_TURN;
            trigger("turn", caseFor(combatant, combatant.isBoss() ? null : fight.boss));
            if (fight.isOver) return;
        }
    }

    void onHpLost(Combatant combatant, double amount) {
        trigger("low", new Context(fight, combatant, fight.boss, null, amount, 0, false, true, false));
        updateForm(combatant);
    }

    private void updateForm(Combatant combatant) {
        if (combatant.isBoss()) return;
        for (Trait trait : activeTraits(combatant)) {
            if (!(trait.json().get("form") instanceof JsonObject form) || combatant.pokemon.getLevel() < trait.getFormNumber("level", 0)) {
                continue;
            }
            double hpShare = combatant.hp / combatant.maxHp;
            boolean shouldChange = hpShare <= trait.getFormNumber("below", 2) && hpShare > trait.getFormNumber("above", 0)
                    && (!form.has("swapped") || combatant.owner.usedTraits.contains(combatant.pokemon.getUuid() + "swapped"))
                    && (!form.has("species") || form.get("species").getAsString().equals(TraitRules.speciesName(combatant)));
            if (shouldChange && Forms.changeForm(combatant, form.get("to").getAsString())) showTrait(combatant, trait);
            else if (!shouldChange && !form.has("stays")) Forms.revert(combatant);
        }
    }

    @Nullable
    Component trappedMessage(Combatant combatant) {
        if (!fight.boss.isAlive() || !(activeAbility(fight.boss) instanceof Trait trait) || !trait.json().has("traps")) return null;
        List<ElementalType> types = combatant.getTypes();
        boolean trapped = switch (trait.json().get("traps").getAsString()) {
            case "grounded" -> !types.contains(ElementalTypes.FLYING) && !blocksEffect(combatant, "ground", null);
            case "steel" -> types.contains(ElementalTypes.STEEL);
            default -> !abilityId(combatant).equals(trait.id());
        };
        if (!trapped || types.contains(ElementalTypes.GHOST) || blocksEffect(combatant, "trap", null)) return null;
        return Component.translatable("raid_den_plus.megafight.trapped", fight.bossName,
                Component.translatable("cobblemon.ability." + trait.id()));
    }
}
