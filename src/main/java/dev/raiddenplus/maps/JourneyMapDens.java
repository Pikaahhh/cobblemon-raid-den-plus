package dev.raiddenplus.maps;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.*;
import java.util.*;
import java.util.stream.Collectors;

// All reflection because JourneyMap is optional
public final class JourneyMapDens {
    private static final String API_PACKAGE = "journeymap.api.v2.client.";
    private static final double CLICK_REACH = 10;
    private static final int CHECK_INTERVAL = 20;

    static boolean failed;
    private static Object api;
    private static Method show;
    private static Method removeAll;
    private static Method exists;
    private static Method setDimension;
    private static Method setTitle;
    private static Method setListener;
    private static Method setOrder;
    private static Method centreAnchors;
    private static @Nullable Method setActiveUis;
    private static Object everyUi, allButMinimap;
    // Some versions don't have this and then everything just gets put on again
    private static @Nullable Method remove;
    private static Constructor<?> markerConstructor;
    private static Constructor<?> textureImageConstructor;
    private static @Nullable Constructor<?> pixelImageConstructor;
    private static @Nullable Field stateDimension, stateBlockSize;
    private static Object lastShown;
    private static Object checkedMarker;
    private static Object shownLevel;
    private static Object listener;
    private static int ticks;
    private static final Map<Place, ShownMarker> SHOWN_DENS = new HashMap<>();

    private record Place(ResourceLocation dimension, BlockPos pos) {}

    private record ShownMarker(ResourceLocation texture, String title, Object marker, boolean isOnMinimap) {}

    public static void tick(Minecraft minecraft) {
        if (failed) return;

        try {
            if (minecraft.level == null) {
                if (lastShown != null && api != null) removeAll.invoke(api, RaidDenPlus.NAMESPACE);
                lastShown = checkedMarker = shownLevel = null;
                SHOWN_DENS.clear();
                return;
            }
            List<Object> current = Arrays.asList(DenIcons.getDens(), minecraft.level, DenMark.getMarkedDen());
            // JourneyMap can drop all of our markers so checking one of them every second is enough to notice
            boolean isCheckDue = ++ticks % CHECK_INTERVAL == 0;
            boolean wasDropped = checkedMarker != null && isCheckDue && !(Boolean) exists.invoke(api, checkedMarker);
            if (current.equals(lastShown) && !wasDropped) {
                if (isCheckDue && !SHOWN_DENS.isEmpty()) updateMinimap();
                return;
            }
            if (api == null) findApi();
            lastShown = current;
            boolean replaceAll = wasDropped || remove == null || shownLevel != minecraft.level;
            shownLevel = minecraft.level;
            updateMarkers(replaceAll);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            failed = true;
            api = checkedMarker = null;
            RaidDenPlus.LOGGER.warn("Couldn't put raid dens on JourneyMap; leaving them off", e);
        }
    }

    private static void updateMarkers(boolean replaceAll) throws ReflectiveOperationException {
        if (replaceAll) {
            removeAll.invoke(api, RaidDenPlus.NAMESPACE);
            SHOWN_DENS.clear();
        }
        Set<Place> removed = new HashSet<>(SHOWN_DENS.keySet());
        for (MapDens.Den den : DenIcons.getDens()) {
            Place place = new Place(den.dimension(), den.pos());
            removed.remove(place);
            ResourceLocation texture;
            if (DenMark.isMarked(den)) texture = DenIcons.getMarkedTexture(den);
            else texture = DenIcons.getTexture(den);
            String title = DenIcons.createTooltip(den).stream().map(Component::getString).collect(Collectors.joining("\n"));
            ShownMarker previous = SHOWN_DENS.get(place);
            if (previous != null && previous.texture.equals(texture) && previous.title.equals(title)) continue;
            if (previous != null) remove.invoke(api, previous.marker);
            SHOWN_DENS.put(place, new ShownMarker(texture, title, showDen(den, texture, title), isOnMinimap(den.pos())));
        }

        for (Place place : removed) remove.invoke(api, SHOWN_DENS.remove(place).marker);
        checkedMarker = SHOWN_DENS.isEmpty() ? null : SHOWN_DENS.values().iterator().next().marker;
    }

    // JourneyMap goes through every marker on the minimap each frame, even the ones thousands of blocks away.
    // Dens too far away to be on it only go on the other maps, or the game gets slower with every den you find
    private static void updateMinimap() throws ReflectiveOperationException {
        for (Map.Entry<Place, ShownMarker> entry : SHOWN_DENS.entrySet()) {
            ShownMarker shown = entry.getValue();
            boolean isOnMinimap = isOnMinimap(entry.getKey().pos);
            if (isOnMinimap == shown.isOnMinimap) continue;
            setActiveUis.invoke(shown.marker, isOnMinimap ? everyUi : allButMinimap);
            show.invoke(api, shown.marker);
            entry.setValue(new ShownMarker(shown.texture, shown.title, shown.marker, isOnMinimap));
        }
    }

    private static boolean isOnMinimap(BlockPos pos) {
        if (setActiveUis == null) return true;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) return false;
        // Even a minimap as tall as the screen and zoomed all the way out doesn't reach further than this many blocks
        int reach = minecraft.getWindow().getHeight();
        return Math.abs(pos.getX() - minecraft.player.getBlockX()) <= reach && Math.abs(pos.getZ() - minecraft.player.getBlockZ()) <= reach;
    }

    private static Object showDen(MapDens.Den den, ResourceLocation texture, String title) throws ReflectiveOperationException {
        NativeImage pixels = DenIconTextures.getImage(texture);
        Object icon;
        if (pixels != null && pixelImageConstructor != null) icon = pixelImageConstructor.newInstance(pixels);
        else icon = textureImageConstructor.newInstance(texture, 16, 16);
        centreAnchors.invoke(icon);
        Object marker = markerConstructor.newInstance(RaidDenPlus.NAMESPACE, den.pos(), icon);
        setDimension.invoke(marker, ResourceKey.create(Registries.DIMENSION, den.dimension()));
        setTitle.invoke(marker, title);
        setOrder.invoke(marker, 99);
        setListener.invoke(marker, listener);
        if (!isOnMinimap(den.pos())) setActiveUis.invoke(marker, allButMinimap);
        show.invoke(api, marker);
        return marker;
    }

    private static Object handleListenerCall(Object proxy, Method method, Object[] args) throws Throwable {
        return switch (method.getName()) {
            case "onMouseClick" -> (Integer) args[3] != InputConstants.MOUSE_BUTTON_LEFT || !(args[2] instanceof BlockPos pos)
                    || !toggleDenAt(args[0], pos);
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "raid_den_plus raid den listener";
            default -> method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, args) : null;
        };
    }

    @SuppressWarnings("unchecked")
    private static boolean toggleDenAt(Object state, BlockPos clickPos) throws ReflectiveOperationException {
        if (stateDimension == null) {
            stateDimension = state.getClass().getField("dimension");
            stateBlockSize = state.getClass().getField("blockSize");
        }
        double maxDistance = Math.max(1.5, CLICK_REACH / Math.max(stateBlockSize.getDouble(state), 1.0E-3));
        MapDens.Den den = DenIcons.findNearestDen(clickPos.getX(), clickPos.getZ(), maxDistance,
                (ResourceKey<Level>) stateDimension.get(state), pos -> new double[]{pos.getX(), pos.getZ()});
        if (den != null) DenMark.toggle(den);
        return den != null;
    }

    private static void findApi() throws ReflectiveOperationException {
        api = Class.forName("journeymap.api.client.impl.ClientAPI").getField("INSTANCE").get(null);
        Class<?> clientApi = Class.forName(API_PACKAGE + "IClientAPI");
        Class<?> displayable = Class.forName(API_PACKAGE + "display.Displayable");
        Class<?> overlay = Class.forName(API_PACKAGE + "display.Overlay");
        Class<?> markerType = Class.forName(API_PACKAGE + "display.MarkerOverlay");
        Class<?> imageType = Class.forName(API_PACKAGE + "model.MapImage");
        Class<?> listenerType = Class.forName(API_PACKAGE + "display.IOverlayListener");
        show = clientApi.getMethod("show", displayable);
        removeAll = clientApi.getMethod("removeAll", String.class);
        exists = clientApi.getMethod("exists", displayable);
        setDimension = overlay.getMethod("setDimension", ResourceKey.class);
        setTitle = overlay.getMethod("setTitle", String.class);
        setListener = overlay.getMethod("setOverlayListener", listenerType);
        setOrder = overlay.getMethod("setDisplayOrder", int.class);
        centreAnchors = imageType.getMethod("centerAnchors");
        markerConstructor = markerType.getConstructor(String.class, BlockPos.class, imageType);
        textureImageConstructor = imageType.getConstructor(ResourceLocation.class, int.class, int.class);
        try {
            remove = clientApi.getMethod("remove", displayable);
        } catch (NoSuchMethodException e) {
            remove = null;
        }

        try {
            pixelImageConstructor = imageType.getConstructor(NativeImage.class);
        } catch (NoSuchMethodException e) {
            pixelImageConstructor = null;
        }

        try {
            Class<?> uiType = Class.forName(API_PACKAGE + "display.Context$UI");
            everyUi = uiType.getMethod("all").invoke(null);
            allButMinimap = Array.newInstance(uiType, 2);
            Array.set(allButMinimap, 0, uiType.getField("Fullscreen").get(null));
            Array.set(allButMinimap, 1, uiType.getField("Webmap").get(null));
            setActiveUis = overlay.getMethod("setActiveUIs", uiType.arrayType());
        } catch (ReflectiveOperationException e) {
            setActiveUis = null;
        }
        listener = Proxy.newProxyInstance(listenerType.getClassLoader(), new Class<?>[]{listenerType}, JourneyMapDens::handleListenerCall);
    }
}
