package dev.raiddenplus.arena;

import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.MegaFightSounds;
import dev.raiddenplus.megafight.MegaFightTags;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Plays the Mega fight's Mega Evolution animation in regular battles too, unless the player has the old one turned on. */
public final class BattleMega {
    static final float REVEAL = MegaFightTags.MEGA_REVEAL_TICKS / 20f;
    static final float PAUSE = 3.4f;
    private static final int SOUND = 9;
    private static final double SEEN = 64;
    private static final double SOON = 1.0;

    private static final class Going {
        final PokemonEntity mon;
        final long began = System.nanoTime();
        final int soundAt;
        int ticks;
        boolean paused;

        Going(PokemonEntity mon, int soundAt) {
            this.mon = mon;
            this.soundAt = soundAt;
        }

        boolean soon() {
            return System.nanoTime() - began < SOON * 1e9;
        }
    }

    private static final List<Going> GOING = new ArrayList<>();
    private static final Set<UUID> OLD = ConcurrentHashMap.newKeySet();

    private BattleMega() {
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(ArenaNet.MegaStyle.TYPE, (style, context) -> {
            UUID id = context.player().getUUID();
            if (style.old()) {
                OLD.add(id);
            } else {
                OLD.remove(id);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> OLD.remove(handler.player.getUUID()));
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
    }

    static void clear() {
        GOING.clear();
        OLD.clear();
    }

    static boolean old(PokemonBattle battle, BattlePokemon pokemon) {
        if (trainer(pokemon) instanceof ServerPlayer p) return OLD.contains(p.getUUID());
        for (UUID id : battle.getPlayerUUIDs()) {
            if (OLD.contains(id)) return true;
        }
        return false;
    }

    private static @Nullable LivingEntity trainer(BattlePokemon pokemon) {
        return pokemon.getActor() instanceof EntityBackedBattleActor<?> backed ? backed.getEntity() : null;
    }

    static void uncovered(PokemonBattle battle, BattleMessage message) {
        BattlePokemon pokemon;
        try {
            pokemon = message.battlePokemon(0, battle);
        } catch (RuntimeException e) {
            return;
        }
        if (pokemon == null || old(battle, pokemon)) return;
        battle.dispatchGo(() -> {
            start(pokemon, List.of(), false);
            return kotlin.Unit.INSTANCE;
        });
    }

    static void start(BattlePokemon pokemon, Collection<ServerPlayer> watching, boolean raised) {
        PokemonEntity mon = pokemon.getEntity();
        if (mon == null || !(mon.level() instanceof ServerLevel level)) return;
        GOING.removeIf(g -> g.mon == mon);
        GOING.add(new Going(mon, raised ? 1 : SOUND));
        LivingEntity who = trainer(pokemon);
        ArenaTransform.Wrist wrist = ArenaTransform.megaWrist(who);
        ArenaNet.MegaSeen seen = new ArenaNet.MegaSeen(who == null ? -1 : who.getId(), mon.getId(), wrist.wrist(), wrist.drawn());
        for (ServerPlayer p : level.players()) {
            if (!watching.contains(p) && p.distanceToSqr(mon) < SEEN * SEEN && ServerPlayNetworking.canSend(p, ArenaNet.MegaSeen.TYPE))
                ServerPlayNetworking.send(p, seen);
        }
        RaidDenPlus.LOGGER.debug("Mega Evolution of {}: the new form in {} s", pokemon.getName().getString(), REVEAL);
    }

    public static boolean quick(PokemonEntity mon) {
        for (Going g : GOING) {
            if (g.mon == mon && g.soon()) return true;
        }
        return false;
    }

    static boolean paused() {
        for (Going g : GOING) {
            if (!g.paused && g.soon()) return g.paused = true;
        }
        return false;
    }

    private static void tick() {
        GOING.removeIf(g -> {
            if (g.mon.isRemoved()) return true;
            g.ticks++;
            if (g.ticks == g.soundAt) MegaFightSounds.megaStart(g.mon);
            if (g.ticks < MegaFightTags.MEGA_REVEAL_TICKS + 1) return false;
            MegaFightSounds.megaDone(g.mon);
            g.mon.cry();
            return true;
        });
    }
}
