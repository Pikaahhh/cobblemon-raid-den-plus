package dev.raiddenplus.maps;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidStars;
import dev.raiddenplus.mega.*;
import dev.raiddenplus.megaden.MegaDens;
import dev.raiddenplus.screen.PokemonIcons;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class DenIcons {
    private record Icon(ResourceLocation plain, ResourceLocation marked) {
        Icon(String name) {
            this(RaidDenPlus.id("textures/map/" + name + ".png"), RaidDenPlus.id("textures/map/" + name + "_marked.png"));
        }
    }

    private static final Map<String, Icon> TYPE_ICONS = PokemonIcons.TERA_TYPES.stream()
            .collect(Collectors.toMap(Function.identity(), type -> new Icon("raid_den_" + type)));
    private static final Icon TERA_STELLAR = new Icon("raid_den_tera_stellar");
    private static final Icon INACTIVE = new Icon("raid_den_inactive");
    private static final Icon MAX = TYPE_ICONS.get(MaxRaids.STELLAR);
    private static final Icon MAX_INACTIVE = new Icon("raid_den_max_inactive");
    private static final Icon MEGA = new Icon("raid_den_mega");
    private static final Icon MEGA_INACTIVE = new Icon("raid_den_mega_inactive");
    private static final String LANG_KEY = "map_dens.raid_den_plus.";

    private static volatile List<MapDens.Den> dens = List.of();
    private static volatile Map<ResourceLocation, Map<BlockPos, MapDens.Den>> densByPos = Map.of();

    public static void register() {
        Packets.setClientHandler(MapDens.Dens.TYPE, payload -> {
            List<MapDens.Den> newDens = List.copyOf(payload.dens());
            DenMark.onDensChanged(dens, newDens);
            densByPos = newDens.stream().collect(Collectors.groupingBy(MapDens.Den::dimension,
                    Collectors.toMap(MapDens.Den::pos, den -> den, (first, second) -> second)));
            dens = newDens;
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> DenMark.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
            dens = List.of();
            densByPos = Map.of();
            // These turn off after an error but they get another go in the next world
            JourneyMapDens.failed = XaeroMinimapDens.failed = TeraLayers.broken = TeraRim.broken = TeraCrystal.broken = false;
        });
    }

    public static List<MapDens.Den> getDens() { return dens; }

    static boolean isMax(MapDens.Den den) {
        return den.max() || den.active() && den.type().equals(MaxRaids.STELLAR);
    }

    static boolean isMega(MapDens.Den den) { return MegaDens.MAP_CARD.equals(den.type()); }
    static int getStars(MapDens.Den den) { return Math.clamp(den.stars(), 1, 7); }

    private static @Nullable MapDens.Den getInactiveDen(ResourceLocation dimension, BlockPos pos) {
        MapDens.Den den = densByPos.getOrDefault(dimension, Map.of()).get(pos);
        if (den == null || den.active()) return null;
        return den;
    }

    public static @Nullable Boolean isInactiveMaxDen(ResourceLocation dimension, BlockPos pos) {
        MapDens.Den den = getInactiveDen(dimension, pos);
        if (den == null) return null;
        return isMax(den);
    }

    public static @Nullable Boolean isInactiveMegaDen(ResourceLocation dimension, BlockPos pos) {
        MapDens.Den den = getInactiveDen(dimension, pos);
        if (den == null) return null;
        return isMega(den);
    }

    private static Icon getIcon(MapDens.Den den) {
        if (isMega(den)) {
            return den.active() ? MEGA : MEGA_INACTIVE;
        }
        if (isMax(den)) {
            return den.active() ? MAX : MAX_INACTIVE;
        }
        if (!den.active()) return INACTIVE;
        if (SvRaidStars.isStellar(den.stars(), false)) return TERA_STELLAR;
        return TYPE_ICONS.getOrDefault(den.type(), TYPE_ICONS.get("normal"));
    }

    public static ResourceLocation getTexture(MapDens.Den den) { return getIcon(den).plain; }
    public static ResourceLocation getMarkedTexture(MapDens.Den den) { return getIcon(den).marked; }

    public static List<Component> createTooltip(MapDens.Den den) {
        boolean mega = isMega(den);
        boolean max = isMax(den) || mega;
        List<Component> lines = new ArrayList<>();
        Component stars = Component.literal("★".repeat(getStars(den))).withStyle(ChatFormatting.GOLD);
        String kind = "tera";
        if (mega) kind = "mega";
        else if (max) kind = "max";
        lines.add(Component.translatable(LANG_KEY + kind, stars).withStyle(ChatFormatting.LIGHT_PURPLE));
        String type = SvRaidStars.getShownTera(den.type(), den.stars(), max);
        if (max) {
            MutableComponent types = Component.empty();
            for (String bossType : den.bossTypes()) {
                if (!types.getSiblings().isEmpty()) types.append(Component.literal(" / ").withStyle(ChatFormatting.GRAY));
                types.append(getTypeName(bossType));
            }
            if (!types.getSiblings().isEmpty()) lines.add(types);
            else if (!mega) lines.add(Component.translatable(LANG_KEY + "dynamax").withStyle(Style.EMPTY.withColor(0xE22470)));
        } else if (!type.isEmpty() && !type.equals("none")) lines.add(getTypeName(type));
        if (!den.active()) lines.add(Component.translatable(LANG_KEY + "inactive").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private static Component getTypeName(String type) {
        ElementalType elemental = ElementalTypes.get(type);
        if (elemental != null) return elemental.getDisplayName().copy().withStyle(Style.EMPTY.withColor(elemental.getHue()));
        String name = type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1);
        return Component.translatableWithFallback("cobblemon.type." + type, name);
    }

    public static @Nullable MapDens.Den findNearestDen(double mouseX, double mouseY, double maxDistance, ResourceKey<Level> dimension,
            Function<BlockPos, double[]> toScreen) {
        MapDens.Den nearest = null;
        double nearestDistance = maxDistance * maxDistance;
        for (MapDens.Den den : dens) {
            if (!den.isIn(dimension)) continue;
            double[] screenPos = toScreen.apply(den.pos());
            double distance = (screenPos[0] - mouseX) * (screenPos[0] - mouseX) + (screenPos[1] - mouseY) * (screenPos[1] - mouseY);
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearest = den;
            }
        }
        return nearest;
    }
}
