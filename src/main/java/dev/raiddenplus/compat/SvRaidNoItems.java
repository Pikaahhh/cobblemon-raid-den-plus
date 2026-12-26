package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.item.PokeBallItem;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.block.MegaArenaBlocks;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** No items in the raid dens, as in Scarlet and Violet. */
public final class SvRaidNoItems {
    private static final String RAID_DIMENSION = "cobblemonraiddens:raid_dimension";
    public static final String KEY = "raid_den_plus.sv_raid.no_items";
    private static final Set<UUID> LOGGED = ConcurrentHashMap.newKeySet();
    private static volatile int clientLogged;

    private SvRaidNoItems() {
    }

    public static void register() {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack held = player.getItemInHand(hand);
            if (!inRaid(player) || allowed(held)) return InteractionResultHolder.pass(held);
            refuse(player, held, "use");
            return InteractionResultHolder.fail(held);
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            ItemStack held = player.getItemInHand(hand);
            if (!inRaid(player) || allowed(held) || raidBlock(level, hit.getBlockPos())) return InteractionResult.PASS;
            refuse(player, held, "use on a block");
            return InteractionResult.FAIL;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            ItemStack held = player.getItemInHand(hand);
            if (!inRaid(player) || allowed(held)) return InteractionResult.PASS;
            refuse(player, held, "use on " + entity.getName().getString());
            return InteractionResult.FAIL;
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, from, to) -> LOGGED.remove(player.getUUID()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LOGGED.remove(handler.getPlayer().getUUID()));
    }

    private static boolean inRaid(Player player) {
        return player.level().dimension().location().toString().equals(RAID_DIMENSION) && !StandardDens.at(player);
    }

    private static boolean allowed(ItemStack held) {
        return held.isEmpty() || held.getItem() instanceof PokeBallItem;
    }

    private static boolean raidBlock(Level level, BlockPos pos) {
        Block block = level.getBlockState(pos).getBlock();
        if (block instanceof MegaArenaBlocks.Floor) return false;
        String ns = BuiltInRegistries.BLOCK.getKey(block).getNamespace();
        return ns.equals("cobblemonraiddens") || ns.equals(RaidDenPlus.NAMESPACE);
    }

    public static boolean battleBlocked(BattleActor actor) {
        if (SvRaidCheer.running() || !(actor instanceof PlayerBattleActor side)) return false;
        ServerPlayer player = side.getEntity();
        if (player == null || !inRaid(player)) return false;
        refuse(player, null, "a bag item in battle");
        return true;
    }

    public static void refuse(Player player, @Nullable ItemStack item, String how) {
        player.displayClientMessage(Component.translatable(KEY).withStyle(ChatFormatting.RED), true);
        String what = item == null || item.isEmpty() ? "" : " (" + BuiltInRegistries.ITEM.getKey(item.getItem()) + ")";
        if (player.level().isClientSide()) {
            int here = System.identityHashCode(player.level());
            if (clientLogged == here) return;
            clientLogged = here;
            RaidDenPlus.LOGGER.debug("Raid den items: {}{} refused on the client (logged once per raid)", how, what);
        } else if (LOGGED.add(player.getUUID())) {
            RaidDenPlus.LOGGER.debug("Raid den items: {} tried {}{}, refused (logged once per raid)", player.getName().getString(), how,
                    what);
        }
    }
}
