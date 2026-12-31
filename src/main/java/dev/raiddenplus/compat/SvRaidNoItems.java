package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.block.MegaArenaBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

public final class SvRaidNoItems {
    public static void register() {
        stopUsing(event -> {
            if (isAllowed(event.getEntity(), event.getHand())) return false;
            if (event instanceof PlayerInteractEvent.RightClickBlock
                    && isRaidBlock(event.getLevel().getBlockState(event.getPos()).getBlock())) return false;
            sendRefusal(event.getEntity());
            return true;
        });
    }

    static void stopUsing(Predicate<PlayerInteractEvent> shouldStop) {
        stopUsing(PlayerInteractEvent.RightClickItem.class, shouldStop, PlayerInteractEvent.RightClickItem::setCancellationResult);
        stopUsing(PlayerInteractEvent.RightClickBlock.class, shouldStop, PlayerInteractEvent.RightClickBlock::setCancellationResult);
        // Using an item on an entity sets off both of these
        stopUsing(PlayerInteractEvent.EntityInteractSpecific.class, shouldStop,
                PlayerInteractEvent.EntityInteractSpecific::setCancellationResult);
        stopUsing(PlayerInteractEvent.EntityInteract.class, shouldStop, PlayerInteractEvent.EntityInteract::setCancellationResult);
    }

    private static <E extends PlayerInteractEvent & ICancellableEvent> void stopUsing(Class<E> eventClass,
            Predicate<PlayerInteractEvent> shouldStop, BiConsumer<E, InteractionResult> setResult) {
        NeoForge.EVENT_BUS.addListener(eventClass, event -> {
            if (!shouldStop.test(event)) return;
            setResult.accept(event, InteractionResult.FAIL);
            event.setCanceled(true);
        });
    }

    private static boolean isInRaid(Player player) {
        return RaidUtils.isRaidDimension(player.level())
                && !StandardDens.isInStandardDen(player);
    }

    private static boolean isAllowed(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        return !isInRaid(player) || held.isEmpty() || held.getItem() instanceof PokeBallItem;
    }

    // Raid Dens has a block that takes you home
    private static boolean isRaidBlock(Block block) {
        if (block instanceof MegaArenaBlocks.Floor) return false;
        String namespace = BuiltInRegistries.BLOCK.getKey(block).getNamespace();
        return namespace.equals("cobblemonraiddens") || namespace.equals(RaidDenPlus.NAMESPACE);
    }

    public static boolean blockBattleItem(BattleActor actor) {
        // Raid Dens' cheers are items too
        if (SvRaidCheer.isCheering() || !(actor instanceof PlayerBattleActor playerActor)) return false;
        ServerPlayer player = playerActor.getEntity();
        if (player == null || !isInRaid(player)) return false;
        sendRefusal(player);
        return true;
    }

    private static void sendRefusal(Player player) {
        player.displayClientMessage(Component.translatable("raid_den_plus.sv_raid.no_items").withStyle(ChatFormatting.RED), true);
    }
}
