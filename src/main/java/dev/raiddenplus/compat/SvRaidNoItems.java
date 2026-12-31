package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.item.PokeBallItem;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.block.MegaArenaBlocks;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public final class SvRaidNoItems {
    public static void register() {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack held = player.getItemInHand(hand);
            if (isAllowed(player, hand)) return InteractionResultHolder.pass(held);
            sendRefusal(player);
            return InteractionResultHolder.fail(held);
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (isAllowed(player, hand) || isRaidBlock(level.getBlockState(hit.getBlockPos()).getBlock())) return InteractionResult.PASS;
            sendRefusal(player);
            return InteractionResult.FAIL;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (isAllowed(player, hand)) return InteractionResult.PASS;
            sendRefusal(player);
            return InteractionResult.FAIL;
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
