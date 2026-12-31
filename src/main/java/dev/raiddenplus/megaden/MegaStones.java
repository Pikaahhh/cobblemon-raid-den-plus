package dev.raiddenplus.megaden;

import com.github.yajatkaul.mega_showdown.datapack.MegaShowdownDatapackRegister;
import com.github.yajatkaul.mega_showdown.gimmick.MegaGimmick;
import com.github.yajatkaul.mega_showdown.utils.RegistryLocator;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.StandardDens;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Stones from other packs are normal items with components so an id isn't enough
public final class MegaStones {
    private static final Map<ResourceLocation, String> FROM_PACKS = new ConcurrentHashMap<>();

    private MegaStones() {}

    static void clear() { FROM_PACKS.clear(); }

    public static String serialize(@Nullable ResourceLocation stone) {
        if (stone == null) return "";
        if (BuiltInRegistries.ITEM.containsKey(stone)) return stone.toString();
        return FROM_PACKS.computeIfAbsent(stone, MegaStones::fromRecipes);
    }

    private static String fromRecipes(ResourceLocation stone) {
        MinecraftServer server = StandardDens.getServer();
        MegaGimmick mega = null;
        if (MegaShowdownDatapackRegister.MEGA_REGISTRY != null) mega = MegaShowdownDatapackRegister.MEGA_REGISTRY.get(stone);
        if (server == null || mega == null) return "";
        for (RecipeHolder<?> recipe : server.getRecipeManager().getRecipes()) {
            try {
                ItemStack result = recipe.value().getResultItem(server.registryAccess());
                if (result.isEmpty() || RegistryLocator.getComponent(MegaGimmick.class, result) != mega) continue;
                return ItemStack.CODEC.encodeStart(server.registryAccess().createSerializationContext(NbtOps.INSTANCE),
                        result.copyWithCount(1)).getOrThrow().toString();
            } catch (RuntimeException ignored) {} // Skip the recipes that can't say what they make
        }
        return "";
    }

    public static ItemStack deserialize(@Nullable String text, HolderLookup.Provider lookup) {
        if (text == null || text.isEmpty()) return ItemStack.EMPTY;
        if (!text.startsWith("{")) {
            ResourceLocation id = ResourceLocation.tryParse(text);
            if (id == null) return ItemStack.EMPTY;
            return BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
        }
        try {
            return ItemStack.CODEC.parse(lookup.createSerializationContext(NbtOps.INSTANCE), TagParser.parseTag(text)).result()
                    .orElse(ItemStack.EMPTY);
        } catch (Exception e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Mega Stone {}", text, e);
            return ItemStack.EMPTY;
        }
    }
}
