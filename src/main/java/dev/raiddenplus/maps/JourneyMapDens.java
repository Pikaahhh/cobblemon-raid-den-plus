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

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Puts the raid dens on JourneyMap's minimap and fullscreen map as this mod's own marker overlays. */
public final class JourneyMapDens {
    private static final String IMPL = "journeymap.api.client.impl.ClientAPI";
    private static final String API = "journeymap.api.v2.client.";
    private static final double REACH = 10;
    private static final int CHECK_EVERY = 20;
    private static boolean failed;
    private static Object api;
    private static @Nullable Method remove;
    private static Method show;
    private static Method removeAll;
    private static Method exists;
    private static Method setDimension;
    private static Method setTitle;
    private static Method setListener;
    private static Method setOrder;
    private static Method centre;
    private static Constructor<?> marker, image;
    private static @Nullable Constructor<?> imageOf;
    private static Class<?> listenerType;
    private static Field stateDimension, stateBlockSize;
    private static Object shownFor, probe, shownIn, listener;
    private static int ticks;
    private static final Map<Place, Shown> SHOWN = new HashMap<>();

    private record Place(ResourceLocation dimension, BlockPos pos) {
    }

    private record Shown(ResourceLocation texture, String title, Object overlay) {
    }

    private JourneyMapDens() {
    }

    public static void tick(Minecraft minecraft) {
        if (failed) return;
        try {
            if (minecraft.level == null) {
                if (shownFor != null && api != null) removeAll.invoke(api, RaidDenPlus.NAMESPACE);
                shownFor = probe = shownIn = null;
                SHOWN.clear();
                return;
            }
            List<Object> now = Arrays.asList(DenIcons.dens(), minecraft.level, DenMark.den());
            boolean dropped = probe != null && ++ticks % CHECK_EVERY == 0 && !(Boolean) exists.invoke(api, probe);
            if (now.equals(shownFor) && !dropped) return;
            if (api == null) lookUp();
            shownFor = now;
            boolean all = dropped || remove == null || shownIn != minecraft.level;
            shownIn = minecraft.level;
            put(all);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't put raid dens on JourneyMap; leaving them off", e);
        }
    }

    private static void put(boolean all) throws ReflectiveOperationException {
        if (all) {
            removeAll.invoke(api, RaidDenPlus.NAMESPACE);
            SHOWN.clear();
        }
        if (listener == null) {
            listener = Proxy.newProxyInstance(listenerType.getClassLoader(), new Class<?>[]{listenerType}, JourneyMapDens::listen);
        }
        Set<Place> gone = new HashSet<>(SHOWN.keySet());
        for (MapDens.Den den : DenIcons.dens()) {
            Place place = new Place(den.dimension(), den.pos());
            gone.remove(place);
            ResourceLocation texture = DenMark.marked(den) ? DenIcons.marked(den) : DenIcons.icon(den);
            String title = DenIcons.tooltip(den).stream().map(Component::getString).collect(Collectors.joining("\n"));
            Shown was = SHOWN.get(place);
            if (was != null && was.texture().equals(texture) && was.title().equals(title)) continue;
            if (was != null) remove.invoke(api, was.overlay());
            ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, den.dimension());
            SHOWN.put(place, new Shown(texture, title, show(texture, den.pos(), dimension, title, 99)));
        }
        for (Place place : gone) {
            remove.invoke(api, SHOWN.remove(place).overlay());
        }
        probe = SHOWN.isEmpty() ? null : SHOWN.values().iterator().next().overlay();
    }

    private static Object show(ResourceLocation texture, BlockPos pos, ResourceKey<Level> dimension, String title, int order)
            throws ReflectiveOperationException {
        NativeImage made = DenIconTextures.image(texture);
        Object icon = made != null && imageOf != null ? imageOf.newInstance(made) : image.newInstance(texture, 16, 16);
        centre.invoke(icon);
        Object overlay = marker.newInstance(RaidDenPlus.NAMESPACE, pos, icon);
        setDimension.invoke(overlay, dimension);
        setTitle.invoke(overlay, title);
        setOrder.invoke(overlay, order);
        setListener.invoke(overlay, listener);
        show.invoke(api, overlay);
        return overlay;
    }

    @SuppressWarnings("unchecked")
    private static Object listen(Object proxy, Method method, Object[] args) throws Throwable {
        switch (method.getName()) {
            case "onMouseClick" -> {
                if ((Integer) args[3] != InputConstants.MOUSE_BUTTON_LEFT || !(args[2] instanceof BlockPos at)) return true;
                Object state = args[0];
                if (stateDimension == null) {
                    stateDimension = state.getClass().getField("dimension");
                    stateBlockSize = state.getClass().getField("blockSize");
                }
                double reach = Math.max(1.5, REACH / Math.max(stateBlockSize.getDouble(state), 1.0E-3));
                MapDens.Den den = nearestDen(at, (ResourceKey<Level>) stateDimension.get(state), reach);
                if (den == null) return true;
                DenMark.toggle(den);
                return false;
            }
            case "equals" -> {
                return proxy == args[0];
            }
            case "hashCode" -> {
                return System.identityHashCode(proxy);
            }
            case "toString" -> {
                return "raid_den_plus raid den listener";
            }
            default -> {
                return method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, args) : null;
            }
        }
    }

    private static MapDens.Den nearestDen(BlockPos at, ResourceKey<Level> shown, double reach) {
        MapDens.Den best = null;
        double bestDistance = reach * reach;
        for (MapDens.Den den : DenIcons.dens()) {
            if (!den.in(shown)) continue;
            double dx = den.pos().getX() - at.getX();
            double dz = den.pos().getZ() - at.getZ();
            double distance = dx * dx + dz * dz;
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = den;
            }
        }
        return best;
    }

    private static void lookUp() throws ReflectiveOperationException {
        api = Class.forName(IMPL).getField("INSTANCE").get(null);
        Class<?> clientApi = Class.forName(API + "IClientAPI");
        Class<?> displayable = Class.forName(API + "display.Displayable");
        Class<?> overlay = Class.forName(API + "display.Overlay");
        Class<?> markerType = Class.forName(API + "display.MarkerOverlay");
        Class<?> imageType = Class.forName(API + "model.MapImage");
        listenerType = Class.forName(API + "display.IOverlayListener");
        show = clientApi.getMethod("show", displayable);
        removeAll = clientApi.getMethod("removeAll", String.class);
        try {
            remove = clientApi.getMethod("remove", displayable);
        } catch (NoSuchMethodException e) {
            remove = null;
        }
        exists = clientApi.getMethod("exists", displayable);
        setDimension = overlay.getMethod("setDimension", ResourceKey.class);
        setTitle = overlay.getMethod("setTitle", String.class);
        setListener = overlay.getMethod("setOverlayListener", listenerType);
        setOrder = overlay.getMethod("setDisplayOrder", int.class);
        centre = imageType.getMethod("centerAnchors");
        marker = markerType.getConstructor(String.class, BlockPos.class, imageType);
        image = imageType.getConstructor(ResourceLocation.class, int.class, int.class);
        try {
            imageOf = imageType.getConstructor(NativeImage.class);
        } catch (NoSuchMethodException e) {
            imageOf = null;
        }
    }
}
