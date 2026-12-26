package dev.raiddenplus.maps;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidStars;
import dev.raiddenplus.megaden.MegaDens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/** Client side of the raid den map icons: keeps the dens this player has discovered and finds the one under the mouse. */
public final class DenIcons {
    private static final List<String> TYPES = List.of("normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost", "steel",
            "fire", "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy", "stellar");
    private static final Map<String, ResourceLocation> ICONS = new HashMap<>();
    private static final Map<ResourceLocation, ResourceLocation> MARKED = new HashMap<>();
    private static final ResourceLocation INACTIVE = RaidDenPlus.id("textures/map/raid_den_inactive.png");
    private static final ResourceLocation MAX_INACTIVE = RaidDenPlus.id("textures/map/raid_den_max_inactive.png");
    private static final ResourceLocation TERA_STELLAR = RaidDenPlus.id("textures/map/raid_den_tera_stellar.png");
    private static final ResourceLocation MEGA = RaidDenPlus.id("textures/map/raid_den_mega.png");
    private static final ResourceLocation MEGA_INACTIVE = RaidDenPlus.id("textures/map/raid_den_mega_inactive.png");
    private static volatile List<MapDens.Den> dens = List.of();
    private static volatile Map<ResourceLocation, Map<BlockPos, MapDens.Den>> places = Map.of();

    static {
        for (String type : TYPES) {
            ICONS.put(type, RaidDenPlus.id("textures/map/raid_den_" + type + ".png"));
        }
        for (ResourceLocation icon : ICONS.values()) {
            MARKED.put(icon, icon.withPath(path -> path.replace(".png", "_marked.png")));
        }
        MARKED.put(INACTIVE, INACTIVE.withPath(path -> path.replace(".png", "_marked.png")));
        MARKED.put(MAX_INACTIVE, MAX_INACTIVE.withPath(path -> path.replace(".png", "_marked.png")));
        MARKED.put(TERA_STELLAR, TERA_STELLAR.withPath(path -> path.replace(".png", "_marked.png")));
        MARKED.put(MEGA, MEGA.withPath(path -> path.replace(".png", "_marked.png")));
        MARKED.put(MEGA_INACTIVE, MEGA_INACTIVE.withPath(path -> path.replace(".png", "_marked.png")));
    }

    private DenIcons() {
    }

    public static void register() {
        Packets.onClient(MapDens.Dens.TYPE, payload -> {
            List<MapDens.Den> now = List.copyOf(payload.dens());
            DenMark.changed(dens, now);
            Map<ResourceLocation, Map<BlockPos, MapDens.Den>> by = new HashMap<>();
            for (MapDens.Den den : now) {
                by.computeIfAbsent(den.dimension(), d -> new HashMap<>()).put(den.pos(), den);
            }
            places = by;
            dens = now;
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> DenMark.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
            dens = List.of();
            places = Map.of();
        });
    }

    public static List<MapDens.Den> dens() {
        return dens;
    }

    static boolean isMax(MapDens.Den den) {
        return den.max() || den.active() && den.type().equals(MaxRaids.STELLAR);
    }

    static boolean isMega(MapDens.Den den) {
        return MegaDens.CARD.equals(den.type());
    }

    public static Boolean maxOut(ResourceLocation dimension, BlockPos pos) {
        Map<BlockPos, MapDens.Den> in = places.get(dimension);
        MapDens.Den den = in == null ? null : in.get(pos);
        return den == null || den.active() ? null : isMax(den);
    }

    public static Boolean megaOut(ResourceLocation dimension, BlockPos pos) {
        Map<BlockPos, MapDens.Den> in = places.get(dimension);
        MapDens.Den den = in == null ? null : in.get(pos);
        return den == null || den.active() ? null : isMega(den);
    }

    public static ResourceLocation icon(MapDens.Den den) {
        if (isMega(den)) return den.active() ? MEGA : MEGA_INACTIVE;
        boolean max = isMax(den);
        if (!den.active()) return max ? MAX_INACTIVE : INACTIVE;
        if (max) return ICONS.get(MaxRaids.STELLAR);
        if (SvRaidStars.stellarTera(den.stars(), false)) return TERA_STELLAR;
        return ICONS.getOrDefault(den.type(), ICONS.get("normal"));
    }

    public static ResourceLocation marked(MapDens.Den den) {
        return MARKED.get(icon(den));
    }

    public static List<Component> tooltip(MapDens.Den den) {
        List<Component> lines = new ArrayList<>();
        boolean mega = isMega(den);
        boolean max = isMax(den) || mega;
        lines.add(Component
                .translatable(mega ? "map_dens.raid_den_plus.mega" : max ? "map_dens.raid_den_plus.max" : "map_dens.raid_den_plus.tera",
                        Component.literal("★".repeat(stars(den))).withStyle(ChatFormatting.GOLD))
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        String type = SvRaidStars.shownTera(den.type(), den.stars(), max);
        if (max) {
            MutableComponent types = Component.empty();
            for (String each : den.bossTypes()) {
                if (!types.getSiblings().isEmpty()) types.append(Component.literal(" / ").withStyle(ChatFormatting.GRAY));
                types.append(typeName(each));
            }
            if (!types.getSiblings().isEmpty()) {
                lines.add(types);
            } else if (!mega) {
                lines.add(Component.translatable("map_dens.raid_den_plus.dynamax").withStyle(Style.EMPTY.withColor(0xE22470)));
            }
        } else if (!type.isEmpty() && !type.equals("none")) {
            lines.add(typeName(type));
        }
        if (!den.active()) {
            lines.add(Component.translatable("map_dens.raid_den_plus.inactive").withStyle(ChatFormatting.DARK_GRAY));
        }
        return lines;
    }

    static int stars(MapDens.Den den) {
        return Math.clamp(den.stars(), 1, 7);
    }

    private static Component typeName(String type) {
        ElementalType elemental = ElementalTypes.get(type);
        return elemental != null ? elemental.getDisplayName().copy().withStyle(Style.EMPTY.withColor(elemental.getHue()))
                : Component.translatableWithFallback("cobblemon.type." + type,
                        type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1));
    }

    public static MapDens.Den under(double mouseX, double mouseY, double reach, ResourceKey<Level> shown,
            Function<BlockPos, double[]> screen) {
        MapDens.Den best = null;
        double bestDistance = reach * reach;
        for (MapDens.Den den : dens) {
            if (!den.in(shown)) continue;
            double[] at = screen.apply(den.pos());
            double distance = (at[0] - mouseX) * (at[0] - mouseX) + (at[1] - mouseY) * (at[1] - mouseY);
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = den;
            }
        }
        return best;
    }
}
