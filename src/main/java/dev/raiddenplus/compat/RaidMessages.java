package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.*;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.megafight.MegaRaids;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Passes battle messages around, so everyone sees what the others did
public final class RaidMessages {
    private static final int ECHO_TICKS = 30;
    private static boolean skipForwarding;

    private RaidMessages() {}

    public static Component fixWording(PokemonBattle battle, Component line) {
        if (!(line.getContents() instanceof TranslatableContents contents) || !contents.getKey().startsWith(RaidTurns.BATTLE_LINE)) {
            return line;
        }

        String key = contents.getKey();
        Component replacement = null;
        if (key.equals(RaidTurns.BATTLE_LINE + "win")) replacement = getLoseLine(battle);
        else if (key.equals(RaidTurns.TURN_LINE)) replacement = getTurnLine(battle, line, contents.getArgs());
        if (replacement != null) return replacement;
        if (key.startsWith(RaidTurns.BATTLE_LINE + "weather.") && key.endsWith(".run")) {
            key = key.substring(0, key.length() - "run".length()) + "start";
        } else if (key.startsWith(RaidTurns.BATTLE_LINE + "run.")) {
            key = RaidTurns.BATTLE_LINE + "start." + key.substring((RaidTurns.BATTLE_LINE + "run.").length());
        }

        key = findKnownKey(key);
        if (key.equals(contents.getKey())) return line;
        MutableComponent reworded = Component.translatable(key, contents.getArgs()).setStyle(line.getStyle());
        line.getSiblings().forEach(reworded::append);
        return reworded;
    }

    // Battles that join later start from turn 1 so show the raid's turn instead
    private static @Nullable Component getTurnLine(PokemonBattle battle, Component line, Object[] args) {
        if (args.length == 0 || !(args[0] instanceof Integer battleTurn)) return null;
        RaidInstance raid = RaidTurns.getRaid(battle);
        if (raid == null || !RaidTurns.takesTurns(raid)) return null;
        int turn = MaxStorm.getRaidTurn(raid, battle, battleTurn);
        if (turn == battleTurn) return null;
        return Component.translatable(RaidTurns.TURN_LINE, turn).setStyle(line.getStyle());
    }

    // The log says the boss won even when it's only one raider who's out
    private static @Nullable Component getLoseLine(PokemonBattle battle) {
        RaidInstance raid = battle.getPlayers().isEmpty() ? null : RaidTurns.getRaid(battle);
        if (raid == null || !SvRaidAccess.isInOurDen(raid) && !MegaRaids.hasNormalBattles(raid) || SvRaidAccess.getHealthShare(raid) <= 0) {
            return null;
        }
        for (BattleActor raider : battle.getSide1().getActors()) {
            if (raider instanceof PlayerBattleActor && raider.getPokemonList().stream().noneMatch(pokemon -> pokemon.getHealth() > 0)) {
                return Component.translatable(RaidTurns.BATTLE_LINE + "lose", raider.getName()).withStyle(ChatFormatting.RED);
            }
        }
        return null;
    }

    private static String findKnownKey(String key) {
        Language language = Language.getInstance();
        if (language.has(key) || !language.has(RaidTurns.BATTLE_LINE + "damage.generic")) return key;
        String fallback;
        if (key.startsWith(RaidTurns.BATTLE_LINE + "damage.")) fallback = RaidTurns.BATTLE_LINE + "damage.generic";
        else if (key.startsWith(RaidTurns.BATTLE_LINE + "heal.")) fallback = RaidTurns.BATTLE_LINE + "heal.generic";
        else fallback = "raid_den_plus.battle." + key.substring(RaidTurns.BATTLE_LINE.length());
        return language.has(fallback) ? fallback : key;
    }

    public static void forwardLine(PokemonBattle battle, Component message) {
        if (skipForwarding || battle.getTurn() < 1) return;
        if (message.getContents() instanceof TranslatableContents contents && contents.getKey().startsWith(RaidTurns.TURN_LINE)) return;
        RaidTurns.SharedRaid shared = RaidTurns.BATTLES.get(battle);
        Component loseLine = SvRaidHelperBattle.createLoseMessage(battle, message);
        Component line = loseLine == null ? message : loseLine;
        if (shared == null) RaidKnockouts.relayLine(battle, line);
        else shared.lines.add(new RaidTurns.Line(battle, line, shared));
    }

    private static void runQuietly(Runnable sender) {
        boolean wasSkipping = skipForwarding;
        skipForwarding = true;
        try {
            sender.run();
        } finally {
            skipForwarding = wasSkipping;
        }
    }

    static void tellRaid(RaidInstance raid, Component line, @Nullable ServerPlayer player, @Nullable Component playerLine) {
        runQuietly(() -> DuelBattles.getLiveBattles(raid).forEach(battle -> battle.broadcastChatMessage(line)));
        for (RaidKnockouts.KnockedOutRaider down : RaidKnockouts.getKnockedOut(raid)) {
            RaidKnockouts.sendLine(down, player != null && playerLine != null && down.playerId.equals(player.getUUID())
                    ? playerLine : line);
        }
    }

    static void echoLines(RaidTurns.SharedRaid shared, List<RaidTurns.Seat> seats) {
        List<RaidKnockouts.KnockedOutRaider> downRaiders = RaidKnockouts.getKnockedOut(shared.raid);
        runQuietly(() -> {
            for (RaidTurns.Line line : shared.lines) {
                if (line.sent || shared.ticks - line.heardAt < ECHO_TICKS
                        || line.endOfRound && shared.endOfRound && shared.idleTicks == 0) {
                    continue;
                }
                line.sent = true;
                for (RaidTurns.Seat seat : seats) {
                    if (seat.battle() == line.source || seat.helper() != null
                            || alreadyGotLine(shared, seat.battle(), seat.raider().getUuid(), line)) {
                        continue;
                    }
                    seat.raider().sendMessage(line.message);
                    line.sentTo.add(seat.raider().getUuid());
                }
                for (RaidKnockouts.KnockedOutRaider knockout : downRaiders) {
                    if (knockout.battle == line.source || line.sentTo.contains(knockout.playerId)
                            || alreadyGotLine(shared, knockout.battle, knockout.playerId, line)
                            || BattleRegistry.getBattleByParticipatingPlayerId(knockout.playerId) == line.source) {
                        continue;
                    }
                    RaidKnockouts.sendLine(knockout, line.message);
                    line.sentTo.add(knockout.playerId);
                }
            }
        });
        shared.lines.removeIf(line -> line.sent && shared.ticks - line.heardAt > 2 * ECHO_TICKS && !(line.endOfRound && shared.endOfRound));
    }

    // Every battle says what happened to the boss but it should only show once
    private static boolean alreadyGotLine(RaidTurns.SharedRaid shared, PokemonBattle battle, UUID raiderId, RaidTurns.Line line) {
        return shared.lines.stream().anyMatch(other -> other != line && other.text.equals(line.text)
                && (Math.abs(other.heardAt - line.heardAt) <= ECHO_TICKS || line.endOfRound && other.endOfRound)
                && (other.source == battle || other.sentTo.contains(raiderId)));
    }

    static void announceAllyMove(PokemonBattle battle, BattlePokemon user, MoveInstruction move) {
        RaidInstance raid;
        if (RaidTurns.isShared(battle) || move.getMove() == null) raid = null;
        else raid = MaxRaids.getMaxRaid(battle);
        if (raid == null) return;
        Component line = Component.translatable("cobblemon.battle.used_move", user.getName(), move.getMove().getDisplayName());
        runQuietly(() -> {
            for (PokemonBattle other : DuelBattles.getLiveBattles(raid)) if (other != battle) other.broadcastChatMessage(line);
        });
    }
}
