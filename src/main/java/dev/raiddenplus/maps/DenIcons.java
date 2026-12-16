package dev.raiddenplus.maps;

import com.cobblemon.mod.common.api.types.ElementalType;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.SvRaidStars;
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

/**
 * Client side of the raid den map icons: keeps the dens this player has discovered (MapDens) and finds the one under the mouse.
 * The map hooks draw them: XaeroWorldMapDens on Xaero's World Map, XaeroMinimapDens on Xaero's Minimap, JourneyMapDens on
 * JourneyMap. A den's icon is Raid Dens' crystal model drawn flat from the front, one image per type in that type's colours and a
 * grey one for a den that isn't active right now, 16 x 16 with a black outline (textures/map); a Max den shows a Dynamax Candy.
 * Hovering a den on Xaero's World Map shows its card (DenCard); JourneyMap draws its markers' titles itself, so it shows the
 * tooltip lines instead. A click on Xaero's World Map or JourneyMap marks a den (DenMark). The icon ids are made once (ICONS),
 * because the minimap asks for them every frame.
 */
public final class DenIcons {
    private static final List<String> TYPES = List.of("normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost", "steel",
            "fire", "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy", "stellar");
    private static final Map<String, ResourceLocation> ICONS = new HashMap<>();
    /** Each icon with its outline gold: a marked den's (DenMark). */
    private static final Map<ResourceLocation, ResourceLocation> MARKED = new HashMap<>();
    private static final ResourceLocation INACTIVE = RaidDenPlus.id("textures/map/raid_den_inactive.png");
    private static final ResourceLocation MAX_INACTIVE = RaidDenPlus.id("textures/map/raid_den_max_inactive.png");
    /** A 6 star Tera den's (Tera Stellar; raid_den_stellar is the Max dens' Dynamax Candy): the crystal in Stellar's colours. */
    private static final ResourceLocation TERA_STELLAR = RaidDenPlus.id("textures/map/raid_den_tera_stellar.png");
    private static volatile List<MapDens.Den> dens = List.of();
    /** The same dens by dimension and place (maxOut). */
    private static volatile Map<ResourceLocation, Map<BlockPos, MapDens.Den>> places = Map.of();

    static {
        for (String type : TYPES) ICONS.put(type, RaidDenPlus.id("textures/map/raid_den_" + type + ".png"));
        for (ResourceLocation icon : ICONS.values()) MARKED.put(icon, icon.withPath(path -> path.replace(".png", "_marked.png")));
        MARKED.put(INACTIVE, INACTIVE.withPath(path -> path.replace(".png", "_marked.png")));
        MARKED.put(MAX_INACTIVE, MAX_INACTIVE.withPath(path -> path.replace(".png", "_marked.png")));
        MARKED.put(TERA_STELLAR, TERA_STELLAR.withPath(path -> path.replace(".png", "_marked.png")));
    }

    private DenIcons() {}

    public static void register() {
        Packets.onClient(MapDens.Dens.TYPE, payload -> {
            List<MapDens.Den> now = List.copyOf(payload.dens());
            DenMark.changed(dens, now);
            Map<ResourceLocation, Map<BlockPos, MapDens.Den>> by = new HashMap<>();
            for (MapDens.Den den : now) by.computeIfAbsent(den.dimension(), d -> new HashMap<>()).put(den.pos(), den);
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

    /** Whether to show a den as a Max den, as the server decides (MapDens.Den.max): its crystal is one, or it's out and will be one
     *  at its next boss (a Power Spot's den, or a Max place with the 3 x 3 round it free). Never worked out here from the den's
     *  place, because the client can't see the room round a den it hasn't loaded. */
    static boolean isMax(MapDens.Den den) {
        return den.max() || den.active() && den.type().equals(MaxRaids.STELLAR);
    }

    /** For compat.MaxDenSpot drawing a crystal that's out: whether this player's den list has it out and Max, so the den in the
     *  world looks as its icon does. Null when the list doesn't have it out (not discovered yet, a second at most once its chunk is in
     *  view, or out only a moment ago). */
    public static Boolean maxOut(ResourceLocation dimension, BlockPos pos) {
        Map<BlockPos, MapDens.Den> in = places.get(dimension);
        MapDens.Den den = in == null ? null : in.get(pos);
        return den == null || den.active() ? null : isMax(den);
    }

    public static ResourceLocation icon(MapDens.Den den) {
        // an active den is Max only when its crystal is, so the raid it starts is Max on the server too; an emptied one goes by its
        // place, because Raid Dens gives an emptied crystal another type. A Max den keeps its Dynamax Candy, greyed when out
        boolean max = isMax(den);
        if (!den.active()) return max ? MAX_INACTIVE : INACTIVE;
        if (max) return ICONS.get(MaxRaids.STELLAR);
        if (SvRaidStars.stellarTera(den.stars(), false)) return TERA_STELLAR;
        return ICONS.getOrDefault(den.type(), ICONS.get("normal"));
    }

    /** The marked den's icon, with its outline gold. */
    public static ResourceLocation marked(MapDens.Den den) {
        return MARKED.get(icon(den));
    }

    /**
     * The den's hover lines, shown on JourneyMap:
     * <pre>
     * Max Raid Den ★★★★
     * type / type
     * Not active right now
     * </pre>
     * A Max den's second line is its boss's own type or types (MapDens.Den.bossTypes) and a Tera den's is its Tera type, each in its
     * type's colour; a Max den whose boss isn't known yet reads "Dynamax" in pink. The last line only shows when the den is out.
     */
    public static List<Component> tooltip(MapDens.Den den) {
        List<Component> lines = new ArrayList<>();
        boolean max = isMax(den);
        lines.add(Component.translatable(max ? "map_dens.raid_den_plus.max" : "map_dens.raid_den_plus.tera",
                Component.literal("★".repeat(stars(den))).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.LIGHT_PURPLE));
        String type = SvRaidStars.shownTera(den.type(), den.stars(), max);
        if (max) {
            MutableComponent types = Component.empty();
            for (String each : den.bossTypes()) {
                if (!types.getSiblings().isEmpty()) types.append(Component.literal(" / ").withStyle(ChatFormatting.GRAY));
                types.append(typeName(each));
            }
            lines.add(types.getSiblings().isEmpty() ? Component.translatable("map_dens.raid_den_plus.dynamax").withStyle(Style.EMPTY.withColor(0xE22470)) : types);
        } else if (!type.isEmpty() && !type.equals("none")) {
            lines.add(typeName(type));
        }
        if (!den.active()) lines.add(Component.translatable("map_dens.raid_den_plus.inactive").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    /** The stars shown for a den, 1 to 7 (a tier that couldn't be read shows 1). */
    static int stars(MapDens.Den den) {
        return Math.clamp(den.stars(), 1, 7);
    }

    /** A type's name in its colour, Cobblemon's own. */
    private static Component typeName(String type) {
        ElementalType elemental = ElementalTypes.get(type);
        return elemental != null ? elemental.getDisplayName().copy().withStyle(Style.EMPTY.withColor(elemental.getHue()))
                : Component.translatableWithFallback("cobblemon.type." + type, type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1));
    }

    public static MapDens.Den under(double mouseX, double mouseY, double reach, ResourceKey<Level> shown, Function<BlockPos, double[]> screen) {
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
