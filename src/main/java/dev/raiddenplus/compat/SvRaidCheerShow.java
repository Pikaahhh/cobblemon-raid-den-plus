package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.arena.ArenaCamera;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.look.CutsceneHud;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class SvRaidCheerShow {
    private static final double FPS = 60;
    private static final double GESTURE_AT = 30 / FPS;
    private static final double ZOOM_OUT_FROM = 31 / FPS;
    private static final double ZOOM_OUT_TO = 47 / FPS;
    private static final double SOUND_AT = 56 / FPS;
    private static final double END_AT = 160 / FPS;
    private static final double CAMERA_FOV = 37;
    private static final double[][] CLOSE_UP = {{1.43, 0.6, 1.7}, {0, 0.04, 1.56}};
    private static final double[][] FULL_BODY = {{2.13, 1.13, 1.22}, {0.05, -0.05, 1.4}};
    private static final double[] DISTANCE_SCALES = {1, 0.8, 0.62};

    private static final class PlayingCheer {
        final int entityId;
        final int kind;
        final double startedAt = now();
        boolean gestured;
        boolean soundPlayed;
        boolean cameraOn;
        boolean inBattle;
        boolean inDen;
        int pokemonId = -1;
        Vec3[] startView;
        Vec3[] endView;
        @Nullable
        CameraType cameraBefore;

        PlayingCheer(int entityId, int kind) {
            this.entityId = entityId;
            this.kind = kind;
        }
    }

    private static final List<PlayingCheer> SHOWS = new ArrayList<>();

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidCheerAnim.ShowCheerPacket.TYPE,
                (payload, context) -> start(context.client(), payload));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> update());
        RaidRender.addCollector(false, context -> {
            update();
            PlayingCheer show = getCameraShow();
            Minecraft mc = Minecraft.getInstance();
            if (show != null && show.kind >= 0 && mc.player != null) {
                CheerFx.drawCheer(context, mc.player.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)),
                        (now() - show.startedAt) * FPS, Math.min(2, show.kind), CAMERA_FOV);
            }
        });

        LeftWorld.onLeave(() -> {
            for (PlayingCheer show : SHOWS) restoreCamera(Minecraft.getInstance(), show);
            SHOWS.clear();
        });
        CutsceneFov.register("sv raid cheer", CutsceneFov.BASE_ORDER - 7, game -> getCameraShow() != null ? CAMERA_FOV : CutsceneFov.OFF);
    }

    private static double now() { return SceneClock.seconds(); }

    private static @Nullable PlayingCheer getCameraShow() {
        return SHOWS.stream().filter(show -> show.cameraOn).findFirst().orElse(null);
    }

    private static void start(Minecraft mc, SvRaidCheerAnim.ShowCheerPacket payload) {
        if (mc.level == null || mc.player == null) return;

        PlayingCheer show = new PlayingCheer(payload.entityId(), payload.kind());
        for (PlayingCheer oldShow : SHOWS) if (oldShow.entityId == show.entityId) restoreCamera(mc, oldShow);
        SHOWS.removeIf(oldShow -> oldShow.entityId == show.entityId);
        SHOWS.add(show);
        if (show.entityId == mc.player.getId()) {
            show.inDen = SvRaidDensClient.getDenType() != null;
            show.inBattle = CobblemonClient.INSTANCE.getBattle() != null;
            var ownPokemon = show.inDen ? RaidBattleCamera.findOwnPokemon(mc) : null;
            if (ownPokemon != null) show.pokemonId = ownPokemon.getId();
            if (!shouldEndCamera(mc, show, 0)) {
                placeCamera(mc, show);
                show.cameraOn = true;
                if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
                    show.cameraBefore = mc.options.getCameraType();
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
            }
        }
        update();
    }

    private static void placeCamera(Minecraft mc, PlayingCheer show) {
        Vec3 feet = mc.player.position();
        Vec3 forward = Vec3.directionFromRotation(0, mc.player.yBodyRot);
        for (double distanceScale : DISTANCE_SCALES) {
            for (int side = 1; side >= -1; side -= 2) {
                show.startView = createView(forward, CLOSE_UP, side, distanceScale);
                show.endView = createView(forward, FULL_BODY, side, distanceScale);
                if (hasClearView(mc, feet, show.startView) && hasClearView(mc, feet, show.endView)) return;
            }
        }
        show.startView = createView(forward, CLOSE_UP, 1, 1);
        show.endView = createView(forward, FULL_BODY, 1, 1);
        Vec3 head = feet.add(0, 1.6, 0);
        show.startView[0] = ArenaCamera.moveUntilBlocked(head, feet.add(show.startView[0])).subtract(feet);
        show.endView[0] = ArenaCamera.moveUntilBlocked(head, feet.add(show.endView[0])).subtract(feet);
    }

    private static boolean hasClearView(Minecraft mc, Vec3 feet, Vec3[] view) {
        return ArenaCamera.isPortraitClear(mc.player, feet.add(view[0]), feet.add(view[1]), CAMERA_FOV);
    }

    private static Vec3[] createView(Vec3 forward, double[][] points, int side, double distanceScale) {
        return new Vec3[]{toOffset(forward, points[0], side, distanceScale), toOffset(forward, points[1], side, 1)};
    }

    private static Vec3 toOffset(Vec3 forward, double[] point, int side, double distanceScale) {
        return forward.scale(point[0] * distanceScale).add(new Vec3(-forward.z, 0, forward.x).scale(point[1] * side * distanceScale))
                .add(0, point[2], 0);
    }

    private static boolean shouldEndCamera(Minecraft mc, PlayingCheer show, double seconds) {
        if (seconds >= END_AT || mc.level == null || mc.player == null) return true;
        if (mc.player.getId() != show.entityId || !mc.player.isAlive()) return true;
        if (show.inBattle && CobblemonClient.INSTANCE.getBattle() == null) return true;
        if (show.inDen && SvRaidDensClient.getDenType() == null) return true;
        if (show.pokemonId >= 0 && (!(mc.level.getEntity(show.pokemonId) instanceof LivingEntity entity) || entity.isRemoved()
                || entity.isDeadOrDying())) {
            return true;
        }
        return ArenaCamera.isTransforming(show.entityId) || SvRaidFxClient.isPlaying() || SvRaidIntroClient.isActive()
                || CutsceneHud.getPlayingFilm() != null;
    }

    private static void restoreCamera(Minecraft mc, PlayingCheer show) {
        if (show.cameraOn && show.cameraBefore != null) mc.options.setCameraType(show.cameraBefore);
        show.cameraOn = false;
    }

    private static void update() {
        Minecraft mc = Minecraft.getInstance();
        for (PlayingCheer show : List.copyOf(SHOWS)) {
            double seconds = now() - show.startedAt;
            if (show.cameraOn && shouldEndCamera(mc, show, seconds)) restoreCamera(mc, show);
            if (!show.gestured && seconds >= GESTURE_AT) {
                show.gestured = true;
                BattleAnims.startGesture(show.entityId, -1, Gestures.CHEER);
            }
            if (mc.isPaused() && show.gestured) BattleAnims.holdGestureAt(show.entityId, Gestures.CHEER, seconds - GESTURE_AT);
            if (!show.soundPlayed && seconds >= SOUND_AT) {
                show.soundPlayed = true;
                SvRaidIntroClient.playRaidSound("raid_cheer");
            }
            if (seconds >= END_AT) SHOWS.remove(show);
        }
    }

    public static SvRaidIntroClient.@Nullable View getView(float partialTick) {
        update();
        PlayingCheer show = getCameraShow();
        Minecraft mc = Minecraft.getInstance();
        if (show == null || mc.player == null) return null;
        double progress = 1 - Math.pow(1 - Mth.clamp((now() - show.startedAt - ZOOM_OUT_FROM) / (ZOOM_OUT_TO - ZOOM_OUT_FROM), 0, 1), 3);
        Vec3 feet = mc.player.getPosition(partialTick);
        return IntroCamera.toView(feet.add(show.startView[0].lerp(show.endView[0], progress)),
                feet.add(show.startView[1].lerp(show.endView[1], progress)));
    }
}
