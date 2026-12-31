package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.events.battles.instruction.*;
import com.cobblemon.mod.common.battles.BattleRegistry;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.github.yajatkaul.mega_showdown.api.event.DynamaxStartCallback;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.RaidDenPlus;
import kotlin.Unit;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// Without this you'd get your Mega or Tera back every time you were knocked out
public final class RaidGimmicks {
    private enum Gimmick {
        MEGA("Mega Evolution", "key_stone"), TERA("Terastallization", "tera_orb"), DYNAMAX("Dynamax", "dynamax_band"),
        Z_MOVE("Z-Move", "z_ring");

        final String label;
        final ResourceLocation key;

        Gimmick(String label, String key) {
            this.label = label;
            this.key = ResourceLocation.fromNamespaceAndPath("cobblemon", key);
        }
    }

    private static final int PRUNE_TICKS = 20;
    private static final Map<RaidInstance, Map<UUID, Map<Gimmick, UUID>>> USED_GIMMICKS = new WeakHashMap<>();
    private static long currentTick;

    public static void register() {
        CobblemonEvents.MEGA_EVOLUTION.subscribe(Priority.NORMAL, (MegaEvolutionEvent event) -> onUsed(event.getPokemon(), Gimmick.MEGA));
        CobblemonEvents.TERASTALLIZATION.subscribe(Priority.NORMAL,
                (TerastallizationEvent event) -> onUsed(event.getPokemon(), Gimmick.TERA));
        CobblemonEvents.ZPOWER_USED.subscribe(Priority.NORMAL, (ZMoveUsedEvent event) -> onUsed(event.getPokemon(), Gimmick.Z_MOVE));
        DynamaxStartCallback.EVENT.register((battle, pokemon, gigantamax) -> onUsed(pokemon, Gimmick.DYNAMAX));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> USED_GIMMICKS.clear());
    }

    private static Unit onUsed(@Nullable BattlePokemon pokemon, Gimmick gimmick) {
        try {
            ServerPlayer player = pokemon == null ? null : getOwner(pokemon);
            RaidInstance raid = player == null ? null : SvRaidAccess.getRaidOf(player);
            if (raid != null) {
                USED_GIMMICKS.computeIfAbsent(raid, key -> new HashMap<>())
                        .computeIfAbsent(player.getUUID(), key -> new EnumMap<>(Gimmick.class))
                        .putIfAbsent(gimmick, pokemon.getActor().getBattle().getBattleId());
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't record a {} use in a raid", gimmick.label, e);
        }
        return Unit.INSTANCE;
    }

    private static @Nullable ServerPlayer getOwner(BattlePokemon pokemon) {
        if (!(pokemon.getActor() instanceof PlayerBattleActor actor)) return null;
        ServerPlayer owner = pokemon.getEffectedPokemon().getOwnerPlayer();
        if (owner != null) return owner;
        return actor.getBattle().getPlayers().stream().filter(player -> player.getUUID().equals(actor.getUuid())).findFirst().orElse(null);
    }

    public static void removeUsedKeyItems(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.getRaidOf(player);
        if (raid == null) return;
        var keyItems = Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems();
        if (SvRaidAccess.isInOurDen(raid) && !MaxRaids.isMax(raid)) keyItems.remove(Gimmick.DYNAMAX.key);
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        UUID currentBattle = battle == null ? null : battle.getBattleId();
        USED_GIMMICKS.getOrDefault(raid, Map.of()).getOrDefault(player.getUUID(), Map.of()).forEach((gimmick, usedInBattle) -> {
            if (!usedInBattle.equals(currentBattle)) keyItems.remove(gimmick.key);
        });
    }

    private static void tick(MinecraftServer server) {
        if (++currentTick % PRUNE_TICKS != 0) return;
        USED_GIMMICKS.keySet().removeIf(raid -> !SvRaidAccess.isActive(raid));
        USED_GIMMICKS.forEach((raid, players) -> players.keySet().removeIf(id -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            return player != null && SvRaidAccess.getRaidOf(player) != raid;
        }));
    }
}
