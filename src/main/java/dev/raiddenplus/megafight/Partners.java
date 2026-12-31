package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.storage.party.PlayerPartyStore;
import com.cobblemon.mod.common.net.messages.client.pokemon.update.HealthUpdatePacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.github.yajatkaul.mega_showdown.api.codec.Effect;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import com.github.yajatkaul.mega_showdown.gimmick.PrimalGimmick;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaTransform;
import dev.raiddenplus.battle.mixin.PokemonHealthAccessor;
import dev.raiddenplus.compat.LevelCap;
import kotlin.Unit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

final class Partners {
    private static final int SETTLE_TICKS = 10;
    private static final int FAINT_TICKS = 30;
    private static final int SEND_TIMEOUT_TICKS = 100;
    private static final int RECALL_SETTLE_TICKS = 6;

    private static final int MEGA_DONE_TICKS = MegaFightTags.MEGA_REVEAL_TICKS;
    private static final int MEGA_SAFE_TICKS = 54;
    private static final int MEGA_SOUND_TICKS = 9;
    private static final double RAISE_VISIBLE_RANGE = 64;
    private static final float TURN_RATE = 12f;
    private static final Set<String> KEEP_FORM_ON_BENCH = Set.of("mimikyu", "eiscue", "zygarde", "palafin", "terapagos", "zacian",
            "zamazenta");
    static final String MEGA_MARK = "raid_den_plus_megafight_mega";
    private static boolean warnedAboutMega;

    private final MegaFight fight;

    Partners(MegaFight fight) { this.fight = fight; }

    static PlayerPartyStore getParty(ServerPlayer player) {
        return Cobblemon.INSTANCE.getStorage().getParty(player);
    }

    private static @Nullable Pokemon find(ServerPlayer player, Predicate<Pokemon> condition) {
        PlayerPartyStore party = getParty(player);
        for (int i = 0; i < 6; i++) if (party.get(i) instanceof Pokemon pokemon && condition.test(pokemon)) return pokemon;
        return null;
    }

    static @Nullable Pokemon getPartyMember(ServerPlayer player, UUID id) {
        return find(player, pokemon -> pokemon.getUuid().equals(id));
    }

    static @Nullable Pokemon findHealthy(Fighter fighter, ServerPlayer player) {
        return find(player, pokemon -> canFight(fighter, pokemon));
    }

    private static boolean canFight(Fighter fighter, Pokemon pokemon) {
        return pokemon.getCurrentHealth() > 0 && !fighter.faintedIds.contains(pokemon.getUuid()) && !LevelCap.isAboveCap(pokemon);
    }

    private static int countHealthy(Fighter fighter, ServerPlayer player) {
        PlayerPartyStore party = getParty(player);
        int count = 0;
        for (int i = 0; i < 6; i++) if (party.get(i) instanceof Pokemon pokemon && canFight(fighter, pokemon)) count++;
        return count;
    }

    private static @Nullable Pokemon findRevivable(Fighter fighter, ServerPlayer player) {
        return find(player, pokemon -> (pokemon.getCurrentHealth() <= 0 || fighter.faintedIds.contains(pokemon.getUuid()))
                && (fighter.fainting == null || fighter.fainting.pokemon != pokemon) && !LevelCap.isAboveCap(pokemon));
    }

    void reviveFainted(Fighter fighter) {
        ServerPlayer player = fight.getPlayer(fighter);
        Pokemon revived;
        if (player == null || fighter.usedRevive) revived = null;
        else revived = findRevivable(fighter, player);
        if (revived == null) return;
        fighter.usedRevive = true;
        fighter.faintedIds.remove(revived.getUuid());
        revived.setCurrentHealth(Math.max(1, revived.getMaxHealth() / 2));
    }

    boolean hasTargetFor(Fighter fighter, ZaMoves.Move move) {
        boolean isHealingWish = move.id.equals("healingwish");
        if (!isHealingWish && !move.id.equals("revivalblessing")) return true;
        ServerPlayer player = fight.getPlayer(fighter);
        return player != null && (isHealingWish ? countHealthy(fighter, player) > 1
                : !fighter.usedRevive && findRevivable(fighter, player) != null);
    }

    void sendOut(Fighter fighter, ServerPlayer player, Pokemon pokemon, boolean isReturning) {
        sendOut(fighter, player, pokemon, isReturning,
                fight.partnerSpots.getWideLanding(player, pokemon, Vec3.directionFromRotation(0, player.getYRot())));
    }

    void sendOut(Fighter fighter, ServerPlayer player, Pokemon pokemon, boolean isReturning, @Nullable Vec3 spot) {
        fighter.sending = true;
        fighter.sendingId = pokemon.getUuid();
        fighter.sendingBack = isReturning;
        fighter.queuedSlot = -1;
        fighter.partnerReadyAt = fight.tick + SEND_TIMEOUT_TICKS;
        fighter.recallReadyAt = fight.tick + MegaFight.RECALL_COOLDOWN;
        Vec3 pos = ArenaSpots.findGround(fight.level, spot != null ? spot
                : PartnerSpots.getRestSpot(player, PartnerSpots.getHalfWidth(pokemon)), player.getY());
        fight.packets.playPlayerSound(pos, MegaFightSounds.SEND_OUT);
        try {
            pokemon.sendOutWithAnimation(player, fight.level, pos, null, true, null, entity -> {
                MegaFight.markAsOurs(entity);
                if (fight.isOver || !fight.fighters.containsKey(fighter.id) || fighter.outOfFight) {
                    entity.getPokemon().recall();
                    return Unit.INSTANCE;
                }
                entity.getNavigation().stop();
                entity.setNoAi(true);
                if (fighter.healingWishId != null && !isReturning && fighter.faintedIds.contains(fighter.healingWishId)) {
                    pokemon.setCurrentHealth(pokemon.getMaxHealth());
                    pokemon.setStatus(null);
                }
                fighter.healingWishId = null;
                fighter.partner = new Combatant(entity, fighter, pokemon.getCurrentHealth(), pokemon.getMaxHealth());
                fighter.partner.substituteHp = fighter.shedTailHp;
                fighter.shedTailHp = 0;
                fighter.partner.turnRate = TURN_RATE;
                fighter.following = fighter.holdingPosition = fighter.sending = false;
                fighter.partnerReadyAt = fight.tick + (isReturning ? RECALL_SETTLE_TICKS : SETTLE_TICKS);
                fighter.recallReadyAt = Math.max(fighter.recallReadyAt, fight.tick + MegaFight.RECALL_COOLDOWN);
                if (!isReturning) {
                    Arrays.fill(fighter.cooldownUntil, 0);
                    Arrays.fill(fighter.cooldownSeconds, 0);
                }
                if (pokemon.getUuid().equals(fighter.megaEvolvedId) && !isMega(pokemon)) {
                    fighter.megaEvolvedId = null;
                    fighter.megaDoneAt = fighter.cryAt = -1;
                    fighter.megaEnergy = 0;
                }
                fight.traits.onEnter(fighter.partner, isReturning);
                return Unit.INSTANCE;
            });
        } catch (RuntimeException e) {
            fighter.sending = false;
            RaidDenPlus.LOGGER.warn("Mega fight: {} couldn't send out {}", player.getName().getString(), pokemon.getSpecies().getName(), e);
        }
    }

    void swap(Fighter fighter, ServerPlayer player, int slot) {
        if (fighter.sending || fighter.outOfFight || fighter.fainting != null || fighter.megaDoneAt >= 0
                || fighter.ailments.blocksOrders(fight.tick)) {
            return;
        }

        Pokemon chosen = null;
        if (slot >= 0 && slot <= 5) chosen = getParty(player).get(slot);
        if (chosen != null && (chosen.getCurrentHealth() <= 0 || fighter.faintedIds.contains(chosen.getUuid()))) chosen = null;
        Combatant combatant = fighter.partner;
        if (combatant != null && fight.traits.trappedMessage(combatant) instanceof Component trappedMessage) {
            player.displayClientMessage(trappedMessage, true);
            return;
        }
        boolean isSameOne = chosen != null && chosen.getUuid().equals(combatant != null ? combatant.pokemon.getUuid() : fighter.recalledId);
        if (chosen != null && !isSameOne && LevelCap.isAboveCap(chosen)) {
            LevelCap.sendCapMessage(player, chosen);
            return;
        }
        if (fighter.recalledId != null) {
            if (fight.tick < fighter.recallReturnAt) return;
            Pokemon recalled = getPartyMember(player, fighter.recalledId);
            Pokemon next = chosen == null ? recalled : chosen;
            fighter.recalledId = null;
            if (next == null) return;
            if (next != recalled && fighter.recalledPartner != null) fight.traits.onSwitchOut(fighter.recalledPartner);
            boolean isReturning = recalled != null && next.getUuid().equals(recalled.getUuid());
            if (isReturning && recalled.getEntity() != null) recalled.recall();
            if (!isReturning && recalled != null) bench(fighter, recalled);
            if (!isReturning) fighter.switchReadyAt = fight.tick + MegaFight.SWITCH_COOLDOWN;
            sendOut(fighter, player, next, isReturning);
            return;
        }

        if (combatant != null && (chosen == null || isSameOne || countHealthy(fighter, player) <= 1)) {
            if (fight.tick >= fighter.recallReadyAt) recallToDodge(fighter, combatant);
            return;
        }
        if (chosen == null || fight.tick < fighter.switchReadyAt) return;
        fighter.switchReadyAt = fight.tick + MegaFight.SWITCH_COOLDOWN;
        switchTo(fighter, player, combatant, chosen);
    }

    private void switchTo(Fighter fighter, ServerPlayer player, @Nullable Combatant combatant, Pokemon next) {
        if (combatant != null) {
            fight.moves.dropMove(combatant);
            fight.traits.onSwitchOut(combatant);
            bench(fighter, combatant.pokemon);
            recall(combatant);
            fighter.partner = null;
        }
        sendOut(fighter, player, next, false);
    }

    // A Mega stays Mega on the bench and its gauge waits until it's back out
    private static void bench(Fighter fighter, Pokemon pokemon) {
        if (pokemon.getUuid().equals(fighter.megaEvolvedId)) fighter.cryAt = -1;
        else if (!KEEP_FORM_ON_BENCH.contains(pokemon.getSpecies().getResourceIdentifier().getPath())) Forms.revertPokemon(pokemon);
    }

    void escape(Combatant combatant) {
        Fighter fighter = combatant.owner;
        ServerPlayer player;
        if (fighter == null || fighter.partner != combatant || fighter.fainting != null || fighter.megaDoneAt >= 0) {
            player = null;
        } else {
            player = fight.getPlayer(fighter);
        }
        Pokemon next = null;
        if (player != null) next = find(player, other -> other != combatant.pokemon && canFight(fighter, other));
        if (next != null) switchTo(fighter, player, combatant, next);
    }

    private void recallToDodge(Fighter fighter, Combatant combatant) {
        if (combatant.action != null) fight.moves.cancelMove(combatant, combatant.action.phase != MoveAction.Phase.ATTACK);
        combatant.velocity = Vec3.ZERO;
        fighter.partner = null;
        fighter.queuedSlot = -1;
        fighter.recalledId = combatant.pokemon.getUuid();
        fighter.recalledPartner = combatant;
        fighter.recallReturnAt = fight.tick + MegaFight.RECALL_RETURN_TICKS;
        fighter.holdingPosition = fighter.following = false;
        recall(combatant);
    }

    private void recall(Combatant combatant) {
        if (combatant.entity.isRemoved()) return;
        combatant.entity.recallWithAnimation();
        fight.packets.playPlayerSound(combatant.centre(), MegaFightSounds.RECALL);
    }

    void faint(Fighter fighter, Combatant combatant) {
        combatant.hp = 0;
        fight.moves.dropMove(combatant);
        combatant.velocity = Vec3.ZERO;
        fighter.fainting = combatant;
        fighter.faintEndsAt = fight.tick + FAINT_TICKS;
        fighter.faintedIds.add(combatant.pokemon.getUuid());
        FightPackets.playAnimation(combatant.entity, List.of("faint"));
        fight.log(combatant, "fainted");
        fight.traits.onFaint(combatant);
    }

    void finishFainting(Fighter fighter, ServerPlayer player) {
        putAwayFainted(fighter);
        if (fighter.outOfFight || findHealthy(fighter, player) != null) return;
        fighter.outOfFight = true;
        fight.logLine(Component.translatable("raid_den_plus.megafight.all_fainted"), false, player);
    }

    void putAwayFainted(Fighter fighter) {
        Combatant combatant = fighter.fainting;
        fighter.fainting = null;
        fighter.partner = null;
        if (combatant == null) return;
        revertMega(fighter, combatant.pokemon);
        Pokemon pokemon = combatant.pokemon;
        fight.packets.playPlayerSound(combatant.centre(), MegaFightSounds.RECALL);
        pokemon.recall();
        ((PokemonHealthAccessor) (Object) pokemon).raid_den_plus$setHealthField(0);
        pokemon.setFaintedTimer(Cobblemon.INSTANCE.getConfig().getDefaultFaintTimer());
        pokemon.onChange(new HealthUpdatePacket(() -> pokemon, 0));
    }

    void knockOutTrainer(Fighter fighter, ServerPlayer player) {
        fighter.trainerHp = 0;
        fighter.fallen = true;
        fighter.outOfFight = true;
        fight.packets.sendCue(MegaFightNet.CUE_DOWN, player.getId(), player.position(), 0, 0);
        Combatant combatant = fighter.partner;
        fighter.lastPokemonId = combatant != null ? combatant.pokemon.getUuid() : fighter.recalledId;
        if (combatant != null && fighter.fainting != combatant) {
            fight.moves.dropMove(combatant);
            boolean wasEvolving = revertMega(fighter, combatant.pokemon);
            if (!combatant.entity.isRemoved()) {
                fight.packets.playPlayerSound(combatant.centre(), MegaFightSounds.RECALL);
                if (wasEvolving) combatant.pokemon.recall();
                else combatant.entity.recallWithAnimation();
            }
            fighter.partner = null;
        }
        MegaFightSounds.play(fight.level, player.position(), MegaFightSounds.TRAINER_FALL, SoundSource.PLAYERS, 1.5f, 1f);
        fight.logLine(Component.translatable("raid_den_plus.megafight.log.fell", fighter.name), false, null);
    }

    boolean canReviveTrainer(Fighter fighter, ServerPlayer player) {
        return fight.boss.isAlive() && fighter.fainting == null && findHealthy(fighter, player) != null;
    }

    void reviveTrainer(Fighter fighter, ServerPlayer player) {
        fighter.fallen = fighter.outOfFight = fighter.beingRevived = false;
        fighter.reviveTicks = 0;
        fighter.trainerHp = Math.min(fighter.maxTrainerHp, Fighter.TRAINER_MAX * Revive.HEALTH_SHARE);
        fighter.lastHurtAt = fight.tick;
        fighter.reviveSafeUntil = fight.tick + Revive.SAFE_TICKS;
        fighter.recalledId = null;
        fight.packets.sendCue(MegaFightNet.CUE_UP, player.getId(), player.position(), 0, 0);
        fight.packets.playPlayerSound(player.position(), CobblemonSounds.ITEM_USE);
        fight.logLine(Component.translatable("raid_den_plus.megafight.log.revived", fighter.name), false, null);
        Pokemon next = fighter.lastPokemonId == null ? null : getPartyMember(player, fighter.lastPokemonId);
        if (next == null || next.getCurrentHealth() <= 0 || fighter.faintedIds.contains(next.getUuid())) {
            next = findHealthy(fighter, player);
        }
        if (next != null) sendOut(fighter, player, next, false);
    }

    private static boolean isMega(Pokemon pokemon) {
        try {
            return MegaGimmick.isMega(pokemon) || PrimalGimmick.isPrimal(pokemon);
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    boolean canMegaEvolve(Fighter fighter, Combatant combatant) {
        if (fighter.megaEnergy < 100 || fighter.megaEvolvedId != null) return false;
        try {
            CompoundTag data = combatant.pokemon.getPersistentData();
            if (data != null && data.getBoolean("form_changing")) return false;
            // Mega Showdown makes sure it's in its 100% form but doesn't mind how much HP it has
            if (TraitRules.speciesName(combatant).equals(ZaBosses.ZYGARDE) && combatant.hp > combatant.maxHp / 2) return false;
            return !isMega(combatant.pokemon) && (MegaGimmick.canMega(combatant.pokemon) || PrimalGimmick.canPrimal(combatant.pokemon));
        } catch (RuntimeException | LinkageError e) {
            if (!warnedAboutMega) RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown's canMega failed", e);
            warnedAboutMega = true;
            return false;
        }
    }

    void megaEvolve(Fighter fighter, ServerPlayer player, boolean oldLook) {
        Combatant combatant = fighter.activePartner();
        if (combatant == null || !canMegaEvolve(fighter, combatant)) return;

        if (oldLook) combatant.entity.addTag(MegaFightTags.OLD_REVEAL);
        else combatant.entity.removeTag(MegaFightTags.OLD_REVEAL);
        boolean isPrimal;
        boolean isTradeable = combatant.pokemon.getTradeable();
        try {
            isPrimal = PrimalGimmick.canPrimal(combatant.pokemon);
            if (isPrimal) setPrimal(combatant.pokemon, true);
            else MegaGimmick.megaEvolve(combatant.pokemon);
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown couldn't Mega Evolve {}", combatant.pokemon.getSpecies().getName(), e);
            return;
        }

        fighter.megaEvolvedId = combatant.pokemon.getUuid();
        combatant.pokemon.getPersistentData().putBoolean(MEGA_MARK, isTradeable);
        combatant.pokemon.onChange(null);
        fighter.canMega = false;
        int revealTicks = oldLook ? MegaFightTags.OLD_MEGA_REVEAL_TICKS : MEGA_DONE_TICKS;
        fighter.megaDoneAt = fight.tick + revealTicks;
        fighter.megaSoundAt = fight.tick + (oldLook ? 1 : MEGA_SOUND_TICKS);
        combatant.safeUntil = fight.tick + MEGA_SAFE_TICKS;
        fighter.invulnerableUntil = Math.max(fighter.invulnerableUntil, combatant.safeUntil);
        if (combatant.action != null && combatant.action.phase != MoveAction.Phase.ATTACK) fight.moves.cancelMove(combatant, true);
        fighter.partnerReadyAt = Math.max(fighter.partnerReadyAt, fighter.megaDoneAt);
        fighter.holdingPosition = false;
        fight.packets.sendEffect(MegaFightNet.FX_MEGA, null, combatant.entity.getId(), -1, combatant.entity.position(), Vec3.ZERO, 0,
                revealTicks, 0);
        ArenaTransform.Wrist wrist = ArenaTransform.findMegaWrist(player);
        for (ServerPlayer other : fight.level.players()) {
            if (other.distanceToSqr(player) < RAISE_VISIBLE_RANGE * RAISE_VISIBLE_RANGE) {
                Packets.send(other, new MegaFightNet.Raise(player.getId(), combatant.entity.getId(), wrist.position(),
                        wrist.drawsBracelet(), oldLook));
            }
        }

        combatant.maxHp = combatant.pokemon.getMaxHealth();
        combatant.hp = Math.min(combatant.hp, combatant.maxHp);
        combatant.traitState.replacedAbility = null; // Gardevoir would keep whatever it copied with Trace
        fight.log(combatant, isPrimal ? "primal" : "mega_evolved");
    }

    boolean revertMega(Fighter fighter, Pokemon pokemon) {
        if (fighter.megaEnergy > 0 || fighter.megaEvolvedId == null) Forms.revertPokemon(pokemon);
        if (fighter.megaEvolvedId == null || !fighter.megaEvolvedId.equals(pokemon.getUuid())) return false;
        boolean wasEvolving = fighter.megaDoneAt >= 0;
        fighter.megaEvolvedId = null;
        fighter.megaDoneAt = fighter.cryAt = -1;
        fighter.megaEnergy = 0;
        undoMega(pokemon);
        return wasEvolving;
    }

    // Mega Showdown's Mega code doesn't cover Kyogre and Groudon but its orb effects do
    private static void setPrimal(Pokemon pokemon, boolean primal) {
        Effect orb = Effect.getEffect("mega_showdown:" + (pokemon.getSpecies().getName().equals("Kyogre") ? "blue_orb" : "red_orb"));
        if (primal) orb.applyEffects(pokemon, List.of("reversion_state=primal"), Optional.empty(), null);
        else orb.revertEffects(pokemon, List.of("reversion_state=standard"), Optional.empty(), null);
        if (primal) pokemon.setTradeable(false);
    }

    static void undoMega(Pokemon pokemon) {
        CompoundTag data = pokemon.getPersistentData();
        boolean wasTradeable = data.getBoolean(MEGA_MARK);
        data.remove(MEGA_MARK);
        try {
            if (MegaGimmick.isMega(pokemon)) MegaGimmick.unmegaEvolve(pokemon);
            else if (PrimalGimmick.isPrimal(pokemon)) setPrimal(pokemon, false);
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("Mega fight: Mega Showdown couldn't change {} back", pokemon.getSpecies().getName(), e);
        }
        pokemon.setTradeable(wasTradeable);
        data.remove("form_changing");
        data.remove("aspects");
        pokemon.onChange(null);
    }
}
