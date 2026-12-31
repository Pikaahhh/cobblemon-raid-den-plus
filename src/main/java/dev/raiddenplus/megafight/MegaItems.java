package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.item.HealingSource;
import com.cobblemon.mod.common.api.item.PokemonSelectingItem;
import com.cobblemon.mod.common.api.pokemon.status.Statuses;
import com.cobblemon.mod.common.item.berry.StatusCuringBerryItem;
import com.cobblemon.mod.common.item.interactive.*;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.status.PersistentStatus;
import com.cobblemon.mod.common.pokemon.status.PersistentStatusContainer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

final class MegaItems {
    private MegaItems() {}

    static boolean isHealingItem(ItemStack stack) {
        var item = stack.getItem();
        return isRevive(stack) || item instanceof PokemonSelectingItem && (item instanceof HealingSource || item instanceof StatusCureItem
                || item instanceof StatusCuringBerryItem || item instanceof HealPowderItem);
    }

    static boolean isRevive(ItemStack stack) { return stack.getItem() instanceof ReviveItem; }

    static boolean useOn(ServerPlayer player, ItemStack stack, Pokemon pokemon, boolean isFainted, @Nullable Combatant combatant) {
        if (stack.getItem() instanceof ReviveItem revive) {
            if (!isFainted) return false;
            pokemon.setCurrentHealth(revive.getMax() ? pokemon.getMaxHealth() : (int) Math.ceil(pokemon.getMaxHealth() / 2.0));
            stack.consume(1, player);
            return true;
        }

        if (isFainted || !(stack.getItem() instanceof PokemonSelectingItem item)) return false;

        PersistentStatusContainer oldStatus = pokemon.getStatus();
        PersistentStatus fightStatus = combatant == null ? null : getStatus(combatant.status);
        if (fightStatus != null) pokemon.setStatus(new PersistentStatusContainer(fightStatus, 0));
        InteractionResultHolder<ItemStack> result = item.applyToPokemon(player, stack, pokemon);
        if (fightStatus != null) {
            if (pokemon.getStatus() == null) combatant.status = 0;
            else pokemon.setStatus(oldStatus);
        }

        if (result == null || !result.getResult().consumesAction()) return false;
        if (combatant != null) combatant.hp = Math.max(combatant.hp, pokemon.getCurrentHealth());
        return true;
    }

    private static @Nullable PersistentStatus getStatus(int id) {
        return switch (id) {
            case ZaDamage.PARALYSIS -> Statuses.PARALYSIS;
            case ZaDamage.SLEEP -> Statuses.SLEEP;
            case ZaDamage.FREEZE -> Statuses.FROZEN;
            case ZaDamage.BURN -> Statuses.BURN;
            case ZaDamage.POISON -> Statuses.POISON;
            default -> null;
        };
    }
}
