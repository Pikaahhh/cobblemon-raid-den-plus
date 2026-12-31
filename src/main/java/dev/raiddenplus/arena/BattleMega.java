package dev.raiddenplus.arena;

import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.Packets;
import dev.raiddenplus.megafight.MegaFightSounds;
import dev.raiddenplus.megafight.MegaFightTags;
import kotlin.Unit;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class BattleMega {
    static final float REVEAL_DELAY = MegaFightTags.MEGA_REVEAL_TICKS / 20f;
    static final float PAUSE_SECONDS = 3.4f;
    private static final int SOUND_TICK = 9;
    private static final double VIEW_RANGE = 64;
    private static final double RECENT_SECONDS = 1.0;
    private static final List<ActiveMega> ACTIVE_MEGAS = new ArrayList<>();
    private static final Set<UUID> OLD_STYLE_PLAYERS = ConcurrentHashMap.newKeySet();

    private static final class ActiveMega {
        final PokemonEntity entity;
        final long startedAt = System.nanoTime();
        final int soundTick;
        int ticks;
        int shownTick = -1;
        boolean hasPaused;

        ActiveMega(PokemonEntity entity, int soundTick) {
            this.entity = entity;
            this.soundTick = soundTick;
        }

        boolean isRecent() { return System.nanoTime() - startedAt < RECENT_SECONDS * 1e9; }
    }

    static void register() {
        Packets.registerToServer(TransformPackets.MegaStyle.TYPE, TransformPackets.MegaStyle.CODEC, (style, player) -> {
            UUID id = player.getUUID();
            if (style.usesOld()) OLD_STYLE_PLAYERS.add(id);
            else OLD_STYLE_PLAYERS.remove(id);
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
                event -> OLD_STYLE_PLAYERS.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
    }

    static void clear() {
        ACTIVE_MEGAS.clear();
        OLD_STYLE_PLAYERS.clear();
    }

    static boolean usesOld(PokemonBattle battle, BattlePokemon pokemon) {
        if (ArenaTransform.getTrainer(pokemon) instanceof ServerPlayer player) return OLD_STYLE_PLAYERS.contains(player.getUUID());
        for (UUID id : battle.getPlayerUUIDs()) if (OLD_STYLE_PLAYERS.contains(id)) return true;
        return false;
    }

    static void playWithoutCamera(PokemonBattle battle, BattleMessage message) {
        BattlePokemon pokemon = ArenaTransform.getPokemon(battle, message);
        if (pokemon == null || usesOld(battle, pokemon)) return;
        battle.dispatchGo(() -> {
            start(pokemon, List.of(), false);
            return Unit.INSTANCE;
        });
    }

    static void start(BattlePokemon pokemon, Collection<ServerPlayer> watching, boolean isRaised) {
        PokemonEntity entity = pokemon.getEntity();
        if (entity == null || !(entity.level() instanceof ServerLevel level)) return;
        ACTIVE_MEGAS.removeIf(going -> going.entity == entity);
        ACTIVE_MEGAS.add(new ActiveMega(entity, isRaised ? 1 : SOUND_TICK));
        LivingEntity trainer = ArenaTransform.getTrainer(pokemon);
        ArenaTransform.Wrist wrist = ArenaTransform.findMegaWrist(trainer);
        TransformPackets.MegaSeen packet = new TransformPackets.MegaSeen(trainer == null ? -1 : trainer.getId(), entity.getId(),
                wrist.position(), wrist.drawsBracelet());
        for (ServerPlayer player : level.players()) {
            if (!watching.contains(player) && player.distanceToSqr(entity) < VIEW_RANGE * VIEW_RANGE) Packets.send(player, packet);
        }
    }

    public static boolean isMegaEvolving(PokemonEntity entity) {
        return ACTIVE_MEGAS.stream().anyMatch(going -> going.entity == entity && going.isRecent());
    }

    public static boolean isMega(PokemonEntity entity) {
        return entity.getPokemon().getAspects().stream().anyMatch(aspect -> aspect.startsWith("mega") || aspect.equals("primal"));
    }

    static boolean takePause() {
        for (ActiveMega going : ACTIVE_MEGAS) if (!going.hasPaused && going.isRecent()) return going.hasPaused = true;
        return false;
    }

    private static void tick() {
        ACTIVE_MEGAS.removeIf(going -> {
            if (going.entity.isRemoved()) return true;
            going.ticks++;
            if (going.ticks == going.soundTick) MegaFightSounds.playMegaStart(going.entity);
            if (going.ticks == MegaFightTags.MEGA_REVEAL_TICKS + 1) MegaFightSounds.playMegaDone(going.entity);
            if (going.shownTick < 0 && (isMega(going.entity) || going.ticks >= 80)) going.shownTick = going.ticks;
            // Players still see the old model for a bit and the cry would play that model's animation
            if (going.shownTick < 0 || going.ticks <= MegaFightTags.MEGA_REVEAL_TICKS || going.ticks < going.shownTick + 3) return false;
            going.entity.cry();
            return true;
        });
    }
}
