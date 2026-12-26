package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.item.HealingSource;
import com.cobblemon.mod.common.api.item.PokemonSelectingItem;
import com.cobblemon.mod.common.api.pokemon.status.Statuses;
import com.cobblemon.mod.common.item.berry.StatusCuringBerryItem;
import com.cobblemon.mod.common.item.interactive.HealPowderItem;
import com.cobblemon.mod.common.item.interactive.ReviveItem;
import com.cobblemon.mod.common.item.interactive.StatusCureItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.status.PersistentStatus;
import com.cobblemon.mod.common.pokemon.status.PersistentStatusContainer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The items that can be used in a Mega fight. */
final class MegaItems {
    private MegaItems() {
    }

    static boolean heals(ItemStack stack) {
        var item = stack.getItem();
        return revives(stack) || item instanceof PokemonSelectingItem && (item instanceof HealingSource || item instanceof StatusCureItem
                || item instanceof StatusCuringBerryItem || item instanceof HealPowderItem);
    }

    static boolean revives(ItemStack stack) {
        return stack.getItem() instanceof ReviveItem;
    }

    static boolean use(ServerPlayer player, ItemStack stack, Pokemon pokemon, boolean down, @Nullable Combatant out) {
        if (stack.getItem() instanceof ReviveItem revive) {
            if (!down) return false;
            pokemon.setCurrentHealth(revive.getMax() ? pokemon.getMaxHealth() : (int) Math.ceil(pokemon.getMaxHealth() / 2.0));
            stack.consume(1, player);
            return true;
        }
        if (down || !(stack.getItem() instanceof PokemonSelectingItem item)) return false;
        PersistentStatusContainer had = pokemon.getStatus();
        PersistentStatus mine = out == null ? null : status(out.status);
        if (mine != null) pokemon.setStatus(new PersistentStatusContainer(mine, 0));
        InteractionResultHolder<ItemStack> result = item.applyToPokemon(player, stack, pokemon);
        if (mine != null) {
            if (pokemon.getStatus() == null) {
                out.status = 0;
            } else {
                pokemon.setStatus(had);
            }
        }
        if (result == null || !result.getResult().consumesAction()) return false;
        if (out != null) out.hp = Math.max(out.hp, pokemon.getCurrentHealth());
        return true;
    }

    private static @Nullable PersistentStatus status(int id) {
        if (id == ZaDamage.PARALYSIS) return Statuses.PARALYSIS;
        if (id == ZaDamage.SLEEP) return Statuses.SLEEP;
        if (id == ZaDamage.FREEZE) return Statuses.FROZEN;
        if (id == ZaDamage.BURN) return Statuses.BURN;
        return id == ZaDamage.POISON ? Statuses.POISON : null;
    }
}
