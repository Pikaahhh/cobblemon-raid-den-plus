package dev.raiddenplus.maps;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Puts the raid dens (DenIcons) on JourneyMap's minimap and fullscreen map as this mod's own marker overlays: each den this player
 * has found, in its dimension, titled with its lines (DenIcons.tooltip; JourneyMap shows a marker's title when the mouse is over it
 * on the fullscreen map), and the marked den (DenMark) with its gold outline. A left click on one on the fullscreen map marks it,
 * another unmarks it. The markers are put up again when any of them changes, on a new world, and whenever JourneyMap has dropped
 * them (checked every second).
 * <p>
 * Everything goes by reflection through JourneyMap's client API v2 (journeymap.api.client.impl.ClientAPI.INSTANCE, the object it
 * hands its plugins, which takes overlays from any mod id without a plugin), and the click through a proxy of its
 * IOverlayListener, so JourneyMap isn't needed to build or run and nothing here loads without it (RaidDenPlusClient only ticks this
 * with JourneyMap loaded). The overlays go under this mod's id (RaidDenPlus.NAMESPACE), so clearing them never touches other mods'
 * markers.
 */
public final class JourneyMapDens {
    private static final String IMPL = "journeymap.api.client.impl.ClientAPI";
    private static final String API = "journeymap.api.v2.client.";
    private static final double REACH = 10;
    private static final int CHECK_EVERY = 20;
    private static boolean failed;
    private static Object api;
    private static Method show, removeAll, exists, setDimension, setTitle, setListener, setOrder, centre;
    private static Constructor<?> marker, image;
    private static @Nullable Constructor<?> imageOf;
    private static Class<?> listenerType;
    private static Field stateDimension, stateBlockSize;
    private static Object shownFor, probe;
    private static int ticks;

    private JourneyMapDens() {}

    public static void tick(Minecraft minecraft) {
        if (failed) return;
        try {
            if (minecraft.level == null) {
                if (shownFor != null && api != null) removeAll.invoke(api, RaidDenPlus.NAMESPACE);
                shownFor = probe = null;
                return;
            }
            // put up again when the dens, the world or the marked den change
            List<Object> now = Arrays.asList(DenIcons.dens(), minecraft.level, DenMark.den());
            boolean dropped = probe != null && ++ticks % CHECK_EVERY == 0 && !(Boolean) exists.invoke(api, probe);
            if (now.equals(shownFor) && !dropped) return;
            if (api == null) lookUp();
            shownFor = now;
            put();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            failed = true;
            RaidDenPlus.LOGGER.warn("Couldn't put raid dens on JourneyMap; leaving them off", e);
        }
    }

    private static void put() throws ReflectiveOperationException {
        removeAll.invoke(api, RaidDenPlus.NAMESPACE);
        probe = null;
        Object listener = Proxy.newProxyInstance(listenerType.getClassLoader(), new Class<?>[]{listenerType}, JourneyMapDens::listen);
        for (MapDens.Den den : DenIcons.dens()) {
            ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, den.dimension());
            show(DenMark.marked(den) ? DenIcons.marked(den) : DenIcons.icon(den), den.pos(), dimension, DenIcons.tooltip(den), 99, listener);
        }
    }

    private static void show(ResourceLocation texture, BlockPos pos, ResourceKey<Level> dimension, List<Component> lines, int order, Object listener)
            throws ReflectiveOperationException {
        NativeImage made = DenIconTextures.image(texture);
        Object icon = made != null && imageOf != null ? imageOf.newInstance(made) : image.newInstance(texture, 16, 16);
        centre.invoke(icon);
        Object overlay = marker.newInstance(RaidDenPlus.NAMESPACE, pos, icon);
        setDimension.invoke(overlay, dimension);
        setTitle.invoke(overlay, lines.stream().map(Component::getString).collect(Collectors.joining("\n")));
        setOrder.invoke(overlay, order);
        if (listener != null) setListener.invoke(overlay, listener);
        show.invoke(api, overlay);
        if (probe == null) probe = overlay;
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
            double dx = den.pos().getX() - at.getX(), dz = den.pos().getZ() - at.getZ(), distance = dx * dx + dz * dz;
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
