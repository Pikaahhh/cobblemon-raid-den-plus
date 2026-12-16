package dev.raiddenplus.compat;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Limits each transformation to once per raid. A raider whose Pokémon faints gets a new battle once it revives (SvRaidTimer), and
 * Showdown's once-per-battle flags reset in it, so each raider's used transformations are remembered here and removed in their
 * later battles of that raid.
 * <ul>
 * <li>Tracked: Mega Evolution (Cobblemon's MEGA_EVOLUTION), Terastallization (TERASTALLIZATION), Z-Moves (ZPOWER_USED) and Dynamax
 *     or Gigantamax (Mega Showdown's DynamaxStartCallback), for players in any raid, ours or Raid Dens' own, Tera or Max. It is per
 *     player, so one raider's use doesn't affect the others.</li>
 * <li>Removed: the move screen only offers a gimmick when the player has its Cobblemon key item (key_stone, tera_orb, dynamax_band,
 *     z_ring), which Mega Showdown's GimmickTurnCheck.check sets before every battle request. strip runs after that check (from
 *     RaidOrbMixin through SvRaidOrb, and from mega.mixin.RaidGimmickCheckMixin, both at its TAIL) and takes the used ones away
 *     again in every battle of the raid except the one they were used in, where a Dynamaxed Pokémon still needs its band for Max
 *     Moves.</li>
 * <li>It also removes Dynamax in our Tera raids, since Mega Showdown's own Dynamax grant (its dynamaxAnywhere
 *     option or a Power Spot) may give the band back after SvRaidOrb removed it.</li>
 * <li>Cleared when the raid ends, and for a raider when they leave it while online. A raider who logs out keeps theirs.</li>
 * </ul>
 * Mega Showdown reverts fainted Pokémon and resets every Pokémon when a battle ends or starts, so a revived Pokémon comes back in
 * its normal form. The key items only matter with Mega Showdown installed.
 */
public final class RaidGimmicks {
    enum Gimmick {
        MEGA("Mega Evolution", "key_stone"), TERA("Terastallization", "tera_orb"), DYNAMAX("Dynamax", "dynamax_band"), Z_MOVE("Z-Move", "z_ring");

        final String label;
        final ResourceLocation key;

        Gimmick(String label, String key) {
            this.label = label;
            this.key = ResourceLocation.fromNamespaceAndPath("cobblemon", key);
        }
    }

    private static final ResourceLocation BAND = Gimmick.DYNAMAX.key;
    private static final int PRUNE = 20;

    /** Per player in one raid: each used gimmick and the id of the battle it was used in. */
    private static final class Raid {
        final String id;
        final Map<UUID, EnumMap<Gimmick, UUID>> used = new HashMap<>();
        /** Per player, the last battle a block was logged for, so it's logged once per battle. */
        final Map<UUID, UUID> logged = new HashMap<>();

        Raid(String id) {
            this.id = id;
        }
    }

    private static final Map<RaidInstance, Raid> RAIDS = new WeakHashMap<>();
    private static long now;

    public static void register() {
        CobblemonEvents.MEGA_EVOLUTION.subscribe(Priority.NORMAL, event -> {
            used(event.getPokemon(), Gimmick.MEGA, null);
            return Unit.INSTANCE;
        });
        CobblemonEvents.TERASTALLIZATION.subscribe(Priority.NORMAL, event -> {
            used(event.getPokemon(), Gimmick.TERA, null);
            return Unit.INSTANCE;
        });
        CobblemonEvents.ZPOWER_USED.subscribe(Priority.NORMAL, event -> {
            used(event.getPokemon(), Gimmick.Z_MOVE, null);
            return Unit.INSTANCE;
        });
        // Mega Showdown's Dynamax start, an Architectury event
        DynamaxStartCallback.EVENT.register((battle, pokemon, gigantamax) -> {
            if (pokemon != null) used(pokemon, Gimmick.DYNAMAX, Boolean.TRUE.equals(gigantamax) ? "Gigantamax" : null);
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> RaidGimmicks.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> RAIDS.clear());
    }

    /** Records a gimmick used on this Pokémon against its player's raid, if they are in one. */
    private static void used(@Nullable BattlePokemon pokemon, Gimmick gimmick, @Nullable String as) {
        if (pokemon == null) return;
        try {
            PokemonBattle battle = pokemon.getActor().getBattle();
            ServerPlayer player = owner(pokemon, battle);
            if (player == null) return;
            RaidInstance raid = SvRaidAccess.raidOf(player);
            if (raid == null) return;
            Raid r = of(raid);
            EnumMap<Gimmick, UUID> mine = r.used.computeIfAbsent(player.getUUID(), k -> new EnumMap<>(Gimmick.class));
            if (mine.containsKey(gimmick)) return;
            mine.put(gimmick, battle.getBattleId());
            RaidDenPlus.LOGGER.debug("{} used {} (raid {}): off for the rest of the raid", player.getName().getString(), as != null ? as : gimmick.label, r.id);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't record a {} use in a raid", gimmick.label, e);
        }
    }

    /** The player who owns this Pokémon in the battle, or null if it isn't a player's. */
    private static @Nullable ServerPlayer owner(BattlePokemon pokemon, PokemonBattle battle) {
        if (!(pokemon.getActor() instanceof PlayerBattleActor actor)) return null;
        ServerPlayer owner = pokemon.getEffectedPokemon().getOwnerPlayer();
        if (owner != null) return owner;
        for (ServerPlayer p : battle.getPlayers()) if (p.getUUID().equals(actor.getUuid())) return p;
        return null;
    }

    private static Raid of(RaidInstance raid) {
        return RAIDS.computeIfAbsent(raid, k -> new Raid(SvRaidAccess.id(raid)));
    }

    /**
     * Called after Mega Showdown's GimmickTurnCheck.check (from SvRaidOrb.check and mega.mixin.RaidGimmickCheckMixin). Removes the
     * key items of gimmicks this raider used earlier in the raid, unless this is the battle they were used in.
     */
    public static void strip(ServerPlayer player) {
        RaidInstance raid = SvRaidAccess.raidOf(player);
        if (raid == null) return;
        var keys = Cobblemon.INSTANCE.getPlayerDataManager().getGenericData(player).getKeyItems();
        // no Dynamax in our Tera raids (see SvRaidOrb), whichever of the two TAIL injections runs last
        if (SvRaidAccess.ours(raid) && !MaxRaids.isMax(raid)) keys.remove(BAND);
        Raid r = RAIDS.get(raid);
        EnumMap<Gimmick, UUID> mine = r == null ? null : r.used.get(player.getUUID());
        if (mine == null || mine.isEmpty()) return;
        PokemonBattle battle = BattleRegistry.getBattleByParticipatingPlayer(player);
        UUID current = battle == null ? null : battle.getBattleId();
        List<String> off = new ArrayList<>();
        for (Map.Entry<Gimmick, UUID> e : mine.entrySet()) {
            if (e.getValue().equals(current)) continue;
            if (keys.remove(e.getKey().key)) off.add(e.getKey().label);
        }
        if (off.isEmpty() || current == null || current.equals(r.logged.get(player.getUUID()))) return;
        r.logged.put(player.getUUID(), current);
        RaidDenPlus.LOGGER.debug("{}'s new battle (raid {}): {} off, used earlier in the raid", player.getName().getString(), r.id, String.join(", ", off));
    }

    /** Forgets finished raids and raiders who have left theirs. */
    private static void tick(MinecraftServer server) {
        if (++now % PRUNE != 0 || RAIDS.isEmpty()) return;
        for (RaidInstance raid : List.copyOf(RAIDS.keySet())) {
            Raid r = RAIDS.get(raid);
            if (r == null) continue;
            if (!SvRaidAccess.active(raid)) {
                RAIDS.remove(raid);
                RaidDenPlus.LOGGER.debug("raid {} is over: its used transformations forgotten", r.id);
                continue;
            }
            for (UUID id : List.copyOf(r.used.keySet())) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p == null || SvRaidAccess.raidOf(p) == raid) continue;
                r.used.remove(id);
                r.logged.remove(id);
                RaidDenPlus.LOGGER.debug("{} left raid {}: their used transformations forgotten", p.getName().getString(), r.id);
            }
        }
    }
}
