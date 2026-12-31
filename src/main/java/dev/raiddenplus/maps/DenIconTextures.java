package dev.raiddenplus.maps;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.mega.TeraLayers;
import dev.raiddenplus.screen.PokemonIcons;
import dev.raiddenplus.screen.RaidModel;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor.ABGR32;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.util.HashMap;
import java.util.Map;

// Made from the other mods' textures when resources load. None of their art is in our files
public final class DenIconTextures implements SimpleSynchronousResourceReloadListener {
    private static final String RAID_DENS = "cobblemonraiddens";
    private static final ResourceLocation GEOMETRY = ResourceLocation.fromNamespaceAndPath(RAID_DENS, "geo/raid_crystal_block.geo.json");
    private static final ResourceLocation CANDY = ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/item/dynamax_candy.png");
    private static final ResourceLocation MEGA_GAUGE = RaidDenPlus.id("textures/gui/megafight/mega_gauge.png");
    private static final int GAUGE_CELL_SIZE = 72;
    private static final int MAX_ICON_SIZE = 14;
    private static final int OUTLINE_COLOUR = 0x000000;
    private static final int CANDY_OUTLINE = 0x140A14;
    private static final int INACTIVE_OUTLINE = 0x1B1B1B;
    private static final int MARKED_OUTLINE = 0xFFC828;
    private static final Map<ResourceLocation, NativeImage> IMAGES = new HashMap<>();

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new DenIconTextures());
    }

    public static @Nullable NativeImage getImage(ResourceLocation texture) { return IMAGES.get(texture); }
    @Override public ResourceLocation getFabricId() { return RaidDenPlus.id("den_icons"); }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        RaidModel.SILHOUETTE_TEXTURES.clear();
        TeraLayers.SOLID_TEXTURES.clear();
        addCrystals(manager);
        try (InputStream stream = manager.open(CANDY); NativeImage candy = NativeImage.read(stream); NativeImage grey = toGreyscale(candy)) {
            addIcon("raid_den_stellar", candy, true, CANDY_OUTLINE);
            addIcon("raid_den_max_inactive", grey, true, INACTIVE_OUTLINE);
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Mega Showdown's Dynamax Candy texture, so Max dens have no map icon", e);
        }

        try (InputStream stream = manager.open(MEGA_GAUGE); NativeImage gauge = NativeImage.read(stream);
                NativeImage symbol = new NativeImage(GAUGE_CELL_SIZE, GAUGE_CELL_SIZE, true)) {
            for (int y = 0; y < GAUGE_CELL_SIZE && y < gauge.getHeight(); y++) {
                for (int x = 0; x < GAUGE_CELL_SIZE && GAUGE_CELL_SIZE + x < gauge.getWidth(); x++) {
                    symbol.setPixelRGBA(x, y, gauge.getPixelRGBA(GAUGE_CELL_SIZE + x, y));
                }
            }
            try (NativeImage icon = shrinkToIcon(symbol); NativeImage grey = toGreyscale(icon)) {
                addIcon("raid_den_mega", icon, false, OUTLINE_COLOUR);
                addIcon("raid_den_mega_inactive", grey, false, INACTIVE_OUTLINE);
            }
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Mega gauge texture, so Mega dens have no map icon", e);
        }
    }

    private static void addCrystals(ResourceManager manager) {
        CrystalIcon model;
        try (Reader reader = manager.openAsReader(GEOMETRY)) {
            model = new CrystalIcon(JsonParser.parseReader(reader).getAsJsonObject());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Raid Dens' crystal model, so Tera dens have no map icon", e);
            return;
        }
        for (String type : PokemonIcons.TERA_TYPES) {
            addCrystal(manager, model, "raid_crystal_block_" + type,
                    type.equals("stellar") ? "raid_den_tera_stellar" : "raid_den_" + type, false);
        }
        addCrystal(manager, model, "raid_crystal_block", "raid_den_inactive", true);
    }

    private static void addCrystal(ResourceManager manager, CrystalIcon model, String textureName, String name, boolean inactive) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(RAID_DENS, "textures/block/" + textureName + ".png");
        try (InputStream stream = manager.open(id); NativeImage skin = NativeImage.read(stream); NativeImage rendered = model.draw(skin);
                NativeImage icon = shrinkToIcon(rendered); NativeImage grey = toGreyscale(icon)) {
            addIcon(name, inactive ? grey : icon, false, OUTLINE_COLOUR);
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Raid Dens' {} texture for a den map icon", textureName, e);
        }
    }

    private static void addIcon(String name, NativeImage icon, boolean inside, int outlineColour) {
        addTexture(name, addOutline(icon, inside, outlineColour));
        addTexture(name + "_marked", addOutline(icon, inside, MARKED_OUTLINE));
    }

    private static void addTexture(String name, NativeImage image) {
        ResourceLocation id = RaidDenPlus.id("textures/map/" + name + ".png");
        NativeImage old = IMAGES.put(id, image);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        if (old != null) old.close();
    }

    private static NativeImage shrinkToIcon(NativeImage image) {
        int minX = image.getWidth();
        int minY = image.getHeight();
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (!isOpaque(image, x, y)) continue;
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }
        }

        NativeImage icon = new NativeImage(16, 16, true);
        if (maxX < 0) return icon;
        int width = maxX - minX + 1, height = maxY - minY + 1;
        double scale = (double) MAX_ICON_SIZE / Math.max(width, height);
        int iconWidth = Math.max(1, (int) Math.round(width * scale));
        int iconHeight = Math.max(1, (int) Math.round(height * scale));
        for (int iconY = 0; iconY < iconHeight; iconY++) {
            for (int iconX = 0; iconX < iconWidth; iconX++) {
                int x0 = iconX * width / iconWidth;
                int x1 = Math.max((iconX + 1) * width / iconWidth, x0 + 1);
                int y0 = iconY * height / iconHeight;
                int y1 = Math.max((iconY + 1) * height / iconHeight, y0 + 1);
                int r = 0, g = 0, b = 0;
                int a = 0;
                for (int y = y0; y < y1; y++) {
                    for (int x = x0; x < x1; x++) {
                        int colour = image.getPixelRGBA(minX + x, minY + y);
                        int alpha = ABGR32.alpha(colour);
                        r += ABGR32.red(colour) * alpha;
                        g += ABGR32.green(colour) * alpha;
                        b += ABGR32.blue(colour) * alpha;
                        a += alpha;
                    }
                }
                if (a * 100 / (255 * (x1 - x0) * (y1 - y0)) < 38) continue;
                icon.setPixelRGBA((16 - iconWidth) / 2 + iconX, 15 - iconHeight + iconY, ABGR32.color(255, b / a, g / a, r / a));
            }
        }
        return icon;
    }

    private static NativeImage addOutline(NativeImage icon, boolean inside, int rgb) {
        NativeImage outlined = new NativeImage(icon.getWidth(), icon.getHeight(), true);
        for (int y = 0; y < icon.getHeight(); y++) {
            for (int x = 0; x < icon.getWidth(); x++) {
                boolean isOpaque = isOpaque(icon, x, y);
                boolean isEdge = isOpaque == inside && (isOpaque(icon, x - 1, y) != inside || isOpaque(icon, x + 1, y) != inside
                        || isOpaque(icon, x, y - 1) != inside || isOpaque(icon, x, y + 1) != inside);
                if (isEdge) outlined.setPixelRGBA(x, y, ABGR32.fromArgb32(0xFF000000 | rgb));
                else if (isOpaque) outlined.setPixelRGBA(x, y, icon.getPixelRGBA(x, y));
            }
        }
        return outlined;
    }

    private static boolean isOpaque(NativeImage image, int x, int y) {
        return x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight() && ABGR32.alpha(image.getPixelRGBA(x, y)) > 0;
    }

    private static NativeImage toGreyscale(NativeImage image) {
        return image.mappedCopy(abgr -> {
            float brightness = 0.299f * ABGR32.red(abgr) + 0.587f * ABGR32.green(abgr) + 0.114f * ABGR32.blue(abgr);
            int value = Math.round(brightness * 0.55f + 20f);
            return ABGR32.color(ABGR32.alpha(abgr), value, value, value);
        });
    }
}
