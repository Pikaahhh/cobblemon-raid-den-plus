package dev.raiddenplus.maps;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The den map icons, made from the dependencies' own textures whenever resources load, so this mod ships none of their art. */
public final class DenIconTextures implements SimpleSynchronousResourceReloadListener {
    private static final String RAID_DENS = "cobblemonraiddens";
    private static final ResourceLocation GEOMETRY = ResourceLocation.fromNamespaceAndPath(RAID_DENS, "geo/raid_crystal_block.geo.json");
    private static final ResourceLocation CANDY = ResourceLocation.fromNamespaceAndPath("mega_showdown", "textures/item/dynamax_candy.png");
    private static final ResourceLocation MEGA_GAUGE = RaidDenPlus.id("textures/gui/megafight/mega_gauge.png");
    private static final int GAUGE_CELL = 72;
    private static final int CELL_SYMBOL = 1;
    private static final List<String> TYPES = List.of("normal", "fighting", "flying", "poison", "ground", "rock", "bug", "ghost", "steel",
            "fire", "water", "grass", "electric", "psychic", "ice", "dragon", "dark", "fairy");
    private static final int OUTLINE = 0x000000;
    private static final int CANDY_EDGE = 0x140A14;
    private static final int GREY_EDGE = 0x1B1B1B;
    private static final int MARKED = 0xFFC828;
    private static final int FIT = 14;
    private static final Map<ResourceLocation, NativeImage> IMAGES = new HashMap<>();

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new DenIconTextures());
    }

    public static @Nullable NativeImage image(ResourceLocation texture) {
        return IMAGES.get(texture);
    }

    @Override
    public ResourceLocation getFabricId() {
        return RaidDenPlus.id("den_icons");
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        crystals(manager);
        candy(manager);
        megaSymbol(manager);
    }

    private static void megaSymbol(ResourceManager manager) {
        try (InputStream in = open(manager, MEGA_GAUGE);
                NativeImage gauge = NativeImage.read(in);
                NativeImage cell = new NativeImage(GAUGE_CELL, GAUGE_CELL, true)) {
            for (int y = 0; y < GAUGE_CELL && y < gauge.getHeight(); y++) {
                for (int x = 0; x < GAUGE_CELL && CELL_SYMBOL * GAUGE_CELL + x < gauge.getWidth(); x++) {
                    cell.setPixelRGBA(x, y, gauge.getPixelRGBA(CELL_SYMBOL * GAUGE_CELL + x, y));
                }
            }
            for (boolean grey : new boolean[]{false, true}) {
                NativeImage icon = shrink(cell, grey);
                String name = grey ? "raid_den_mega_inactive" : "raid_den_mega";
                put(name, outlined(icon, grey ? GREY_EDGE : OUTLINE));
                put(name + "_marked", outlined(icon, MARKED));
                icon.close();
            }
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Mega gauge texture, so Mega dens have no map icon", e);
        }
    }

    private static void crystals(ResourceManager manager) {
        CrystalIcon model;
        try (InputStream in = open(manager, GEOMETRY)) {
            model = new CrystalIcon(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Raid Dens' crystal model, so Tera dens have no map icon", e);
            return;
        }
        for (String type : TYPES) {
            crystal(manager, model, "raid_crystal_block_" + type, "raid_den_" + type, false);
        }
        crystal(manager, model, "raid_crystal_block_stellar", "raid_den_tera_stellar", false);
        crystal(manager, model, "raid_crystal_block", "raid_den_inactive", true);
    }

    private static void crystal(ResourceManager manager, CrystalIcon model, String texture, String name, boolean grey) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(RAID_DENS, "textures/block/" + texture + ".png");
        try (InputStream in = open(manager, id); NativeImage skin = NativeImage.read(in); NativeImage drawn = model.draw(skin)) {
            NativeImage icon = shrink(drawn, grey);
            put(name, outlined(icon, OUTLINE));
            put(name + "_marked", outlined(icon, MARKED));
            icon.close();
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Raid Dens' {} texture for a den map icon", texture, e);
        }
    }

    private static void candy(ResourceManager manager) {
        try (InputStream in = open(manager, CANDY); NativeImage candy = NativeImage.read(in)) {
            put("raid_den_stellar", edged(candy, false, CANDY_EDGE));
            put("raid_den_stellar_marked", edged(candy, false, MARKED));
            put("raid_den_max_inactive", edged(candy, true, GREY_EDGE));
            put("raid_den_max_inactive_marked", edged(candy, true, MARKED));
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read Mega Showdown's Dynamax Candy texture, so Max dens have no map icon", e);
        }
    }

    private static InputStream open(ResourceManager manager, ResourceLocation id) throws IOException {
        Optional<Resource> resource = manager.getResource(id);
        if (resource.isEmpty()) throw new IOException("missing " + id);
        return resource.get().open();
    }

    private static void put(String name, NativeImage image) {
        ResourceLocation id = RaidDenPlus.id("textures/map/" + name + ".png");
        NativeImage old = IMAGES.put(id, image);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        if (old != null && old != image) old.close();
    }

    private static NativeImage shrink(NativeImage drawn, boolean grey) {
        int minX = drawn.getWidth();
        int minY = drawn.getHeight();
        int maxX = -1;
        int maxY = -1;
        for (int y = 0; y < drawn.getHeight(); y++) {
            for (int x = 0; x < drawn.getWidth(); x++) {
                if (FastColor.ABGR32.alpha(drawn.getPixelRGBA(x, y)) == 0) continue;
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
            }
        }
        NativeImage out = new NativeImage(16, 16, true);
        if (maxX < 0) return out;
        int w = maxX - minX + 1;
        int h = maxY - minY + 1;
        double k = (double) FIT / Math.max(w, h);
        int ow = Math.max(1, (int) Math.round(w * k));
        int oh = Math.max(1, (int) Math.round(h * k));
        int left = (16 - ow) / 2;
        int top = 15 - oh;
        for (int oy = 0; oy < oh; oy++) {
            for (int ox = 0; ox < ow; ox++) {
                int x0 = minX + (int) (ox * w / (double) ow);
                int x1 = minX + Math.max((int) ((ox + 1) * w / (double) ow), (int) (ox * w / (double) ow) + 1);
                int y0 = minY + (int) (oy * h / (double) oh);
                int y1 = minY + Math.max((int) ((oy + 1) * h / (double) oh), (int) (oy * h / (double) oh) + 1);
                long r = 0;
                long g = 0;
                long b = 0;
                long a = 0;
                long n = 0;
                for (int y = y0; y < y1; y++) {
                    for (int x = x0; x < x1; x++) {
                        int c = drawn.getPixelRGBA(x, y);
                        int alpha = FastColor.ABGR32.alpha(c);
                        r += (long) FastColor.ABGR32.red(c) * alpha;
                        g += (long) FastColor.ABGR32.green(c) * alpha;
                        b += (long) FastColor.ABGR32.blue(c) * alpha;
                        a += alpha;
                        n++;
                    }
                }
                if (n == 0 || a * 100 / (255 * n) < 38) continue;
                int colour = FastColor.ABGR32.color(255, (int) (b / a), (int) (g / a), (int) (r / a));
                out.setPixelRGBA(left + ox, top + oy, grey ? grey(colour) : colour);
            }
        }
        return out;
    }

    private static NativeImage outlined(NativeImage icon, int outline) {
        NativeImage out = new NativeImage(icon.getWidth(), icon.getHeight(), true);
        out.copyFrom(icon);
        int colour = abgr(outline);
        for (int y = 0; y < icon.getHeight(); y++) {
            for (int x = 0; x < icon.getWidth(); x++) {
                if (!opaque(icon, x, y)
                        && (opaque(icon, x - 1, y) || opaque(icon, x + 1, y) || opaque(icon, x, y - 1) || opaque(icon, x, y + 1))) {
                    out.setPixelRGBA(x, y, colour);
                }
            }
        }
        return out;
    }

    private static NativeImage edged(NativeImage candy, boolean grey, int edge) {
        int w = candy.getWidth();
        int h = candy.getHeight();
        int colour = abgr(edge);
        NativeImage out = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int pixel = candy.getPixelRGBA(x, y);
                if (FastColor.ABGR32.alpha(pixel) == 0) continue;
                boolean onEdge = !opaque(candy, x - 1, y) || !opaque(candy, x + 1, y) || !opaque(candy, x, y - 1)
                        || !opaque(candy, x, y + 1);
                out.setPixelRGBA(x, y, onEdge ? colour : grey ? grey(pixel) : pixel);
            }
        }
        return out;
    }

    private static boolean opaque(NativeImage image, int x, int y) {
        return x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight() && FastColor.ABGR32.alpha(image.getPixelRGBA(x, y)) > 0;
    }

    private static int grey(int abgr) {
        int r = FastColor.ABGR32.red(abgr);
        int g = FastColor.ABGR32.green(abgr);
        int b = FastColor.ABGR32.blue(abgr);
        int v = Math.round((0.299f * r + 0.587f * g + 0.114f * b) * 0.55f + 20f);
        return FastColor.ABGR32.color(FastColor.ABGR32.alpha(abgr), v, v, v);
    }

    private static int abgr(int rgb) {
        return FastColor.ABGR32.color(255, rgb & 0xFF, (rgb >> 8) & 0xFF, (rgb >> 16) & 0xFF);
    }
}
