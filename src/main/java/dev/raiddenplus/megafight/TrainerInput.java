package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import dev.raiddenplus.Packets;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class TrainerInput {
    private static final int DODGE_INVULNERABLE_TICKS = 14;
    private static final int ITEM_COOLDOWN_TICKS = 200;
    private static final int BIG_MOVE_POWER = 60;
    private static final double ROLL_VISIBLE_RANGE = 64;
    private static final float REACTION_DEGREES = 75;
    // Moves that take the type of whoever uses them
    private static final Set<String> FIRST_TYPE_MOVES = Set.of("judgment", "multiattack", "revelationdance");
    private static final Set<String> LAST_TYPE_MOVES = Set.of("ivycudgel", "ragingbull");

    private static final Map<String, String> CROWNED_MOVES = Map.of("zacian", "behemothblade", "zamazenta", "behemothbash");

    private final MegaFight fight;

    TrainerInput(MegaFight fight) { this.fight = fight; }

    void handleInput(ServerPlayer player, MegaFightNet.Input input) {
        Fighter fighter = fight.fighters.get(player.getUUID());
        if (fighter == null || fight.isOver) return;

        fighter.loadedIn = true;
        boolean isItemAction = input.action() == MegaFightNet.ITEMS || input.action() == MegaFightNet.USE_ITEM;
        if (fight.entrance != null || fight.duel != null || fight.isPaused && !isItemAction) return;
        switch (input.action()) {
            case MegaFightNet.MOVE -> useMove(fighter, input.arg());
            case MegaFightNet.DODGE -> dodge(fighter, player, input.x(), input.z());
            case MegaFightNet.SWITCH -> fight.partners.swap(fighter, player, input.arg());
            case MegaFightNet.MEGA -> {
                if (!fighter.ailments.blocksOrders(fight.tick)) {
                    fight.partners.megaEvolve(fighter, player, input.arg() == MegaFightNet.OLD_MEGA);
                }
            }
            case MegaFightNet.LOCK -> fighter.lockOn = input.arg() != 0;
            case MegaFightNet.ITEMS -> {
                fight.isPaused = input.arg() != 0 && !fighter.outOfFight && fight.startingPlayers == 1 && fight.fighters.size() == 1;
                fight.packets.sendState(player, fighter);
            }
            case MegaFightNet.USE_ITEM -> useItem(fighter, player, input.arg(), (int) input.x());
        }
    }

    private void useItem(Fighter fighter, ServerPlayer player, int slot, int partySlot) {
        if (fighter.outOfFight || fight.tick < fighter.itemReadyAt || slot < 0 || slot >= player.getInventory().getContainerSize()
                || partySlot < 0 || partySlot > 5) {
            return;
        }

        ItemStack stack = player.getInventory().getItem(slot);
        Pokemon pokemon = Partners.getParty(player).get(partySlot);
        if (pokemon == null || !MegaItems.isHealingItem(stack)) return;
        Combatant activePartner = fighter.activePartner();
        if (activePartner != null && (activePartner.pokemon != pokemon || !activePartner.isAlive())) activePartner = null;
        Component name = stack.getHoverName().copy(); // Using it could leave the stack empty
        if (fighter.fainting != null && fighter.fainting.pokemon == pokemon && MegaItems.isRevive(stack)) {
            fight.partners.putAwayFainted(fighter);
        }
        if (!MegaItems.useOn(player, stack, pokemon, pokemon.isFainted() || fighter.faintedIds.contains(pokemon.getUuid()),
                activePartner)) {
            return;
        }
        fighter.faintedIds.remove(pokemon.getUuid());
        fighter.itemReadyAt = fight.tick + ITEM_COOLDOWN_TICKS;
        MegaFightSounds.playTo(player, CobblemonSounds.ITEM_USE, 1f, 1f);
        fight.logLine(Component.translatable("raid_den_plus.megafight.log.item", name, pokemon.getDisplayName(false)), false, player);
        fight.packets.sendState(player, fighter);
    }

    private void useMove(Fighter fighter, int slot) {
        if (slot < 0 || slot > 3 || fighter.outOfFight || !fight.boss.isAlive()) return;
        if (fighter.ailments.isActive(TrainerStatuses.CONFUSED, fight.tick)
                && fight.random.nextDouble() < fighter.ailments.wrongMoveChance) {
            slot = pickOtherMove(fighter, slot);
        }
        int reason = MegaFightNet.DENIED_STOPPED;
        if (!fighter.ailments.blocksOrders(fight.tick)) reason = getDenyReason(fighter, slot);
        if (reason >= 0) deny(fighter, slot, reason);
        else if (mustWait(fighter, slot)) fighter.queuedSlot = slot;
        else startMove(fighter, fighter.partner, slot);
    }

    private int pickOtherMove(Fighter fighter, int slot) {
        List<Integer> others = new ArrayList<>();
        for (int i = 0; i < 4; i++) if (i != slot && getDenyReason(fighter, i) < 0) others.add(i);
        if (others.isEmpty()) return slot;
        return others.get(fight.random.nextInt(others.size()));
    }

    boolean tryQueuedMove(Fighter fighter, Combatant combatant) {
        if (fighter.queuedSlot < 0 || mustWait(fighter, fighter.queuedSlot)) return false;
        int reason = getDenyReason(fighter, fighter.queuedSlot);
        if (reason >= 0) deny(fighter, fighter.queuedSlot, reason);
        else startMove(fighter, combatant, fighter.queuedSlot);
        return reason < 0;
    }

    static String getMoveName(Pokemon pokemon, Move move) {
        boolean isMegaZygarde = pokemon.getSpecies().getName().equals("Zygarde") && pokemon.getAspects().contains("mega");
        if (isMegaZygarde && move.getName().equals("coreenforcer")) return "nihillight";
        if (!move.getName().equals("ironhead") || !pokemon.getAspects().contains("crowned")) return move.getName();
        String crownedMove = CROWNED_MOVES.get(pokemon.getSpecies().getResourceIdentifier().getPath());
        if (ZaMoves.getUsable(crownedMove) == null) return move.getName();
        return crownedMove;
    }

    @Nullable
    ZaMoves.Move getUsableMove(Pokemon pokemon, Move move) {
        String name = getMoveName(pokemon, move);
        ZaMoves.Move zaMove;
        if (SpecialMoves.isCopyMove(name)) zaMove = fight.specialMoves.getCopiedMove();
        else if (name.equals("metronome")) zaMove = fight.specialMoves.getMetronomeMove();
        else if (SpecialMoves.hasNoEffect(name)) zaMove = null;
        else zaMove = ZaMoves.getUsable(name);

        if (zaMove == null) zaMove = CustomMoves.getMove(name, pokemon);
        if (zaMove == null || !FIRST_TYPE_MOVES.contains(zaMove.id) && !LAST_TYPE_MOVES.contains(zaMove.id)) return zaMove;
        int type = -1;
        for (ElementalType elementalType : pokemon.getTypes()) {
            if (type < 0 || LAST_TYPE_MOVES.contains(zaMove.id)) type = ZaDamage.getTypeIndex(elementalType.getName());
        }
        if (type < 0) return zaMove;
        return zaMove.withType(type);
    }

    private int getDenyReason(Fighter fighter, int slot) {
        Combatant combatant = fighter.activePartner();
        Pokemon pokemon = combatant == null ? getPokemonBeingSent(fighter) : combatant.pokemon;
        if (pokemon == null) return MegaFightNet.DENIED_NONE;
        if (combatant != null && combatant.isAsleepOrFrozen()) return MegaFightNet.DENIED_STOPPED;
        Move move = pokemon.getMoveSet().get(slot);
        ZaMoves.Move zaMove = move == null ? null : getUsableMove(pokemon, move);
        if (zaMove != null && zaMove.isStatus() && combatant != null && fight.traits.hasFlag(combatant, "onlyAttacks")) {
            return MegaFightNet.DENIED_CANT;
        }
        if (zaMove == null || !fight.partners.hasTargetFor(fighter, zaMove)) return MegaFightNet.DENIED_CANT;
        long readyAt = combatant == null ? fight.tick : Math.max(fight.tick, fighter.partnerReadyAt);
        if (getCooldownEnd(fighter, slot) - readyAt > MegaFight.EARLY_PRESS_TICKS) return MegaFightNet.DENIED_COOLDOWN;
        if (isInRange(fighter, zaMove)) return -1;
        return fight.damage.isBossUntouchable() ? MegaFightNet.DENIED_SAFE : MegaFightNet.DENIED_FAR;
    }

    private boolean mustWait(Fighter fighter, int slot) {
        Combatant combatant = fighter.activePartner();
        return combatant == null || combatant.action != null || fighter.megaDoneAt >= 0 || fight.tick < fighter.partnerReadyAt
                || combatant.isFrozen(fight.tick) || fight.tick < getCooldownEnd(fighter, slot);
    }

    boolean isInRange(Fighter fighter, ZaMoves.Move zaMove) {
        ServerPlayer player = fight.getPlayer(fighter);
        boolean outOfReach = fight.stageShots.ward == null && player != null
                && (fight.damage.isBossUntouchable() || fight.boss.entity.getY() - player.getY() > FightTrainers.HIGH_ABOVE);
        return fight.tick - fighter.lastNearBossAt <= MegaFight.TARGET_LOSE_TICKS && !outOfReach
                || FightMoves.PROTECT_MOVES.contains(zaMove.id) || zaMove.isStatus() && (zaMove.affectsUser || zaMove.target == 7);
    }

    @Nullable
    Pokemon getPokemonBeingSent(Fighter fighter) {
        ServerPlayer player = null;
        if (fighter.sending && fighter.sendingId != null) player = fight.getPlayer(fighter);
        if (player == null) return null;
        return Partners.getPartyMember(player, fighter.sendingId);
    }

    static long getCooldownEnd(Fighter fighter, int slot) {
        if (fighter.sending && !fighter.sendingBack) return 0;
        return fighter.cooldownUntil[slot];
    }

    void deny(Fighter fighter, int slot, int reason) {
        fighter.queuedSlot = -1;
        ServerPlayer player = fight.getPlayer(fighter);
        if (player != null && slot >= 0) Packets.send(player, new MegaFightNet.Cue(MegaFightNet.CUE_DENIED, slot, 0, 0, 0, reason, 0));
    }

    private void startMove(Fighter fighter, Combatant combatant, int slot) {
        Move chosenMove = combatant.pokemon.getMoveSet().get(slot);
        ZaMoves.Move zaMove = getUsableMove(combatant.pokemon, chosenMove);
        zaMove = fight.traits.withTypeChanges(combatant, zaMove);
        fight.traits.onMoveUsed(combatant, zaMove);
        boolean isBide = zaMove.id.equals("bide");
        boolean isAttack = !zaMove.isStatus() && !isBide;
        boolean isFocused = isAttack && fight.tick < combatant.plusMoveUntil;
        if (combatant.isMegaEvolved() || isFocused) zaMove = ZaMoves.getPlusVersion(zaMove);
        fighter.queuedSlot = -1;
        boolean hitsTrainer = fight.tick < combatant.confusedUntil && !zaMove.isStatus()
                && fight.random.nextDouble() < combatant.confusedTurnChance;
        Combatant target = hitsTrainer ? null : fight.boss;
        Fighter trainer = hitsTrainer ? fighter : null;
        fight.moves.startMove(combatant, zaMove, slot, target, trainer);
        if (chosenMove.getName().equals("metronome")) fight.specialMoves.onMetronomeUsed();
        combatant.action.isPlusMove = isFocused;
        combatant.action.neverMisses = !hitsTrainer && (isBide || isAttack && fight.tick < combatant.sureHitUntil);
        combatant.turnTo(fight.reach.getTargetCentre(combatant.action), REACTION_DEGREES / Math.max(1f, combatant.turnRate));
        if (!zaMove.isStatus() && zaMove.power >= BIG_MOVE_POWER) combatant.entity.cry();
        fighter.holdingPosition = fighter.following = false;
        double cooldownSeconds = zaMove.cooldownSeconds * fight.traits.cooldownMultiplier(combatant, chosenMove.getName(),
                !zaMove.isStatus());
        fighter.cooldownSeconds[slot] = (float) cooldownSeconds;
        fighter.cooldownUntil[slot] = fight.tick + Math.round(cooldownSeconds * 20);
        if (!combatant.isFrozen(fight.tick)) fight.moves.tickAction(combatant);
    }

    private void dodge(Fighter fighter, ServerPlayer player, float x, float z) {
        if (fight.tick < fighter.dodgeReadyAt || fighter.outOfFight || fighter.ailments.isHeld(fight.tick)) return;

        fighter.dodgeReadyAt = fight.tick + MegaFight.DODGE_COOLDOWN + fighter.chilledDodgeDelay;
        fighter.queuedSlot = -1;
        fighter.invulnerableUntil = fight.tick + DODGE_INVULNERABLE_TICKS;
        Vec3 direction = new Vec3(x, 0, z);
        if (!Double.isFinite(direction.x) || !Double.isFinite(direction.z) || direction.lengthSqr() < 1.0E-4) {
            direction = Vec3.directionFromRotation(0, player.getYRot()).scale(-1);
        }
        direction = direction.normalize();
        MegaFightNet.Cue rollCue = new MegaFightNet.Cue(MegaFightNet.CUE_ROLL, player.getId(), (float) direction.x, 0, (float) direction.z,
                0, MegaFight.ROLL_TICKS);
        for (ServerPlayer other : fight.level.players()) {
            if (other != player && other.distanceToSqr(player) < ROLL_VISIBLE_RANGE * ROLL_VISIBLE_RANGE) Packets.send(other, rollCue);
        }
        Combatant combatant = fighter.activePartner();
        if (combatant == null || combatant.isAsleepOrFrozen() || combatant.action != null && combatant.action.isAgainstTrainer()) return;
        if (combatant.action != null && combatant.action.phase != MoveAction.Phase.ATTACK) fight.moves.cancelMove(combatant, true);
        combatant.slide(direction, MegaFight.ROLL_BLOCKS, MegaFight.ROLL_TICKS, fight.tick);
        Vec3 pos = combatant.entity.position();
        fight.packets.sendParticles(ParticleTypes.POOF, pos.x, pos.y + 0.1, pos.z, 4, combatant.halfWidth() * 0.5, 0.05,
                combatant.halfWidth() * 0.5);
    }
}
