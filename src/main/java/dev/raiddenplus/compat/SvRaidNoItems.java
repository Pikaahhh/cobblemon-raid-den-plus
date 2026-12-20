package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.item.PokeBallItem;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * No items in the raid dens, as in Scarlet and Violet. The raid battle menu has no Bag tile (RaidBattleMenuMixin); this stops every
 * other way in. It applies anywhere in Raid Dens' raid dimension (every Tera and Max den, the lobby wait and the catch after a win),
 * for every player, creative too:
 * <ul>
 * <li>In battle: no bag item (potions, revives, status heals, X items, Dire Hit, Guard Spec, Raid Dens' own cheer items). Each of
 *     them asks BattleActor.canFitForcedAction before the item is used up, and mixin.RaidNoBagItemsMixin answers false for a
 *     player's side in the raid dimension (battleBlocked). Our raid menu's Cheer (SvRaidCheer, which drives Raid Dens'
 *     CheerItem.handleInteraction and so asks the same thing) goes through while it runs (SvRaidCheer.running); the boss, RaidTurns'
 *     forced turns and the helpers (not battle actors) never ask it as a player.</li>
 * <li>In the world: right-click use of anything held (food, ender pearls, potions, buckets, bows, shields, Cobblemon items, the
 *     Pokédex...), an item used on a block (placing one too) and an item used on an entity (candies or medicine on a Pokémon, a name
 *     tag) do nothing, on the client (so nothing starts there) and on the server alike. An empty hand still
 *     works on blocks and entities.</li>
 * </ul>
 * Still allowed: Poké Balls, always (the end-of-raid catch is the player's own throw of the ball in their hand, SvRaidWin for Tera
 * and MaxCatch for Max); raid blocks clicked with anything in hand (Raid Dens' home block, which turns any item click into an
 * empty-hand one, the crystal, and this mod's blocks); the Dynamax Band and Tera Orb, which are only worn or carried. Each refusal
 * puts KEY on the action bar and is logged once per player per raid (a visit to the raid dimension, forgotten when they change
 * dimension or log out; the client logs its own once each time it enters).
 */
public final class SvRaidNoItems {
    private static final String RAID_DIMENSION = "cobblemonraiddens:raid_dimension";
    public static final String KEY = "raid_den_plus.sv_raid.no_items";
    private static final Set<UUID> LOGGED = ConcurrentHashMap.newKeySet();
    /** The client level the client last logged a refusal in (its identity: a new one each time it enters a dimension). */
    private static volatile int clientLogged;

    private SvRaidNoItems() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickItem.class, event -> {
            ItemStack held = event.getItemStack();
            if (!inRaid(event.getLevel()) || allowed(held)) return;
            refuse(event.getEntity(), held, "use");
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
            ItemStack held = event.getItemStack();
            if (!inRaid(event.getLevel()) || allowed(held) || raidBlock(event.getLevel(), event.getPos())) return;
            refuse(event.getEntity(), held, "use on a block");
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        });
        // using an item on an entity posts two events, one for the exact spot and one for the entity
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.EntityInteractSpecific.class, event -> {
            if (refusedOn(event.getEntity(), event.getItemStack(), event.getTarget())) {
                event.setCancellationResult(InteractionResult.FAIL);
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.EntityInteract.class, event -> {
            if (refusedOn(event.getEntity(), event.getItemStack(), event.getTarget())) {
                event.setCancellationResult(InteractionResult.FAIL);
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> LOGGED.remove(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> LOGGED.remove(event.getEntity().getUUID()));
    }

    /** Whether this level is Raid Dens' raid dimension (client or server). */
    public static boolean inRaid(@Nullable Level level) {
        return level != null && level.dimension().location().toString().equals(RAID_DIMENSION);
    }

    /** What can still be used in a den: an empty hand, and a Poké Ball (the end-of-raid catch). */
    private static boolean allowed(ItemStack held) {
        return held.isEmpty() || held.getItem() instanceof PokeBallItem;
    }

    private static boolean refusedOn(Player player, ItemStack held, Entity entity) {
        if (!inRaid(player.level()) || allowed(held)) return false;
        refuse(player, held, "use on " + entity.getName().getString());
        return true;
    }

    /** Raid Dens' blocks (the home block, the crystal) and ours work whatever is in the hand. */
    private static boolean raidBlock(Level level, BlockPos pos) {
        String ns = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getNamespace();
        return ns.equals("cobblemonraiddens") || ns.equals(RaidDenPlus.NAMESPACE);
    }

    /** mixin.RaidNoBagItemsMixin, BattleActor.canFitForcedAction (when it could fit): whether to answer no, for a player's side in a
     *  battle in the raid dimension wanting to use a bag item. Our raid menu's Cheer goes through. */
    public static boolean battleBlocked(BattleActor actor) {
        if (SvRaidCheer.running() || !(actor instanceof PlayerBattleActor side)) return false;
        ServerPlayer player = side.getEntity();
        if (player == null || !inRaid(player.level())) return false;
        refuse(player, null, "a bag item in battle");
        return true;
    }

    /** The action bar line, and the log once per player per raid (server) or once per visit to the raid dimension (client). */
    public static void refuse(Player player, @Nullable ItemStack item, String how) {
        player.displayClientMessage(Component.translatable(KEY).withStyle(ChatFormatting.RED), true);
        String what = item == null || item.isEmpty() ? "" : " (" + BuiltInRegistries.ITEM.getKey(item.getItem()) + ")";
        if (player.level().isClientSide()) {
            int here = System.identityHashCode(player.level());
            if (clientLogged == here) return;
            clientLogged = here;
            RaidDenPlus.LOGGER.debug("Raid den items: {}{} refused on the client (logged once per raid)", how, what);
        } else if (LOGGED.add(player.getUUID())) {
            RaidDenPlus.LOGGER.debug("Raid den items: {} tried {}{}, refused (logged once per raid)", player.getName().getString(), how, what);
        }
    }
}
