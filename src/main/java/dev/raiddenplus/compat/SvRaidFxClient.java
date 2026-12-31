package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.*;

import static dev.raiddenplus.compat.SvRaidFxRenderer.ease;

// Times are in frames of the real scenes at 60 a second
public final class SvRaidFxClient {
    public record View(Vec3 position, float yaw, float pitch) {}
    public record Glow(ResourceLocation texture, int colour, float[] layerOffsets, float[] layerStrengths) {}
    private record Timing(double endFrame, double soundFrame, String sound) {}

    static final class Scene {
        final String kind;
        final String teraType;
        final long startedAt = SceneClock.nanos();
        final int entityId;
        final Component pokemonName;
        final @Nullable ClientLevel level = Minecraft.getInstance().level;
        Vec3 toPlayer;
        Vec3 sideways;
        Vec3 bossFeet;
        double height = 1.6, width = 1.2;
        boolean finished;
        boolean measured;
        boolean soundPlayed;

        Scene(SvRaidFx.PlayScenePacket play) {
            kind = play.kind();
            entityId = play.entityId();
            bossFeet = play.pos();
            teraType = play.teraType();
            pokemonName = play.pokemonName();
        }

        double getFrame() { return (SceneClock.nanos() - startedAt) / 1e9 * 60; }
        boolean isAnyOf(String... kinds) { return List.of(kinds).contains(kind); }

        void measure(Entity boss) {
            measured = true;
            height = Math.max(0.6, SvRaidIntroClient.getDrawnHeight(boss));
            width = Math.max(0.5, SvRaidIntroClient.getDrawnWidth(boss));
        }
    }
    private static final double NEVER = Double.MAX_VALUE;
    private static final Map<String, Timing> TIMINGS = Map.of(
            SvRaidFx.BEATEN, new Timing(334, 0, "raid_win_crystals_break"),
            SvRaidFx.NO_CATCH, new Timing(220, 11, "raid_no_catch"),
            SvRaidFx.RESEND, new Timing(270, NEVER, ""),
            SvRaidFx.TERA, new Timing(907, 19, "terastallize_sequence"),
            SvRaidFx.GAME_OVER, new Timing(190, 12, "raid_lose_energy"),
            SvRaidFx.LOSE, new Timing(340, 0, "raid_lose_blast"));
    private static final Timing NO_TIMING = new Timing(0, NEVER, "");

    static @Nullable Scene scene;
    private static @Nullable Vec3 lastBossFeet;
    private static WeakReference<ClientLevel> wonOutsideIn = new WeakReference<>(null);

    static final Map<Integer, ResourceLocation> ENTITY_TEXTURES = new HashMap<>();
    private static final ArrayDeque<Toast> HELD_TOASTS = new ArrayDeque<>();

    private static long endingSince;
    private static long reviveUntil = -1;
    private static long bossDownAt = -1;
    private static boolean bossYawKnown;
    private static int awayTicks;
    private static int toastWaitTicks;
    private static float bossYaw;
    private static float outsideYaw;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidFx.PlayScenePacket.TYPE, (payload, context) -> onPlayScene(payload));
        ClientTickEvents.END_CLIENT_TICK.register(SvRaidFxClient::tick);
        LeftWorld.onLeave(() -> {
            clearAll();
            RaidMusicHold.inEnding = false;
            HELD_TOASTS.clear();
        });
        RaidRender.init();
        RaidRender.addCollector(false, SvRaidFxRenderer::submitScene);
        CutsceneFov.register("sv raid fx", CutsceneFov.BASE_ORDER - 7, game -> RaidCamera.getView(1f) != null ? RaidCamera.getFov()
                : CutsceneFov.OFF);
    }

    private static double getSecondsSince(long startedAt) { return (SceneClock.nanos() - startedAt) / 1e9; }
    static boolean isBattling() { return CobblemonClient.INSTANCE.getBattle() != null; }

    public static boolean shouldHideBattleBars() {
        return shouldHideHud() || MegaDuelClient.isActive() && isBattling()
                || isInDen() && (isBattling() || SvRaidHudClient.isBetweenBattles());
    }

    public static boolean hasWonOutside() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && wonOutsideIn.get() == level;
    }

    public static boolean isInDen() { return SvRaidDensClient.getDenType() != null || hasWonOutside(); }

    private static void onPlayScene(SvRaidFx.PlayScenePacket payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        switch (payload.kind()) {
            case SvRaidFx.STOP -> clearAll();
            case SvRaidFx.REVIVE -> reviveUntil = SceneClock.nanos() + Math.max(1, payload.number()) * 1_000_000_000L;
            case SvRaidFx.WHITE_SCREEN -> SvRaidWinClient.previewFlash();
            default -> startScene(mc, new Scene(payload));
        }
    }

    private static void startScene(Minecraft mc, Scene newScene) {
        reviveUntil = -1;
        RaidCamera.heldView = null;
        Entity boss = mc.level.getEntity(newScene.entityId);
        if (boss != null && !newScene.isAnyOf(SvRaidFx.RESEND)) {
            if (!newScene.isAnyOf(SvRaidFx.TERA)) newScene.bossFeet = boss.position();
            newScene.measure(boss);
        }

        if (newScene.isAnyOf(SvRaidFx.BEATEN)) {
            lastBossFeet = newScene.bossFeet;
            wonOutsideIn.clear();
        }
        if (newScene.isAnyOf(SvRaidFx.BEATEN, SvRaidFx.GAME_OVER, SvRaidFx.LOSE) && isInDen()) startEnding();
        if (newScene.isAnyOf(SvRaidFx.BEATEN) && isInDen() && SvRaidDensClient.isMax()) {
            RaidMusic.playScene(SvRaidIntroClient.MAX_GET_MUSIC);
        }
        Vec3 toPlayer = mc.player.position().subtract(newScene.bossFeet).multiply(1, 0, 1);
        newScene.toPlayer = toPlayer.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : toPlayer.normalize();
        newScene.sideways = new Vec3(0, 1, 0).cross(newScene.toPlayer).normalize();
        scene = newScene;
        if (RaidCamera.cameraBefore == null) RaidCamera.switchToThirdPerson(mc);
    }

    public static void playGameOver(int bossId, Vec3 pos, Component pokemonName) {
        onPlayScene(new SvRaidFx.PlayScenePacket(SvRaidFx.GAME_OVER, bossId, pos, "normal", pokemonName, 0));
    }

    public static void playLose() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 pos = Vec3.ZERO;
        if (scene != null) pos = scene.bossFeet;
        else if (mc.player != null) pos = mc.player.position();
        int entityId = -1;
        if (scene != null) entityId = scene.entityId;
        Component pokemonName = scene == null ? Component.empty() : scene.pokemonName;
        onPlayScene(new SvRaidFx.PlayScenePacket(SvRaidFx.LOSE, entityId, pos, "normal", pokemonName, 0));
    }

    public static double getLoseWhiteness() {
        if (scene != null && scene.isAnyOf(SvRaidFx.LOSE)) return ease((scene.getFrame() - 260) / 50);
        return -1;
    }

    public static void onWonOutside(Vec3 bossFeet, Vec3 toPlayer) {
        scene = null;
        RaidCamera.heldView = null;
        reviveUntil = -1;
        lastBossFeet = bossFeet;
        wonOutsideIn = new WeakReference<>(Minecraft.getInstance().level);
        outsideYaw = (float) Math.toDegrees(Math.atan2(-toPlayer.x, toPlayer.z));
        startEnding();
    }

    public static void clearAll() {
        scene = null;
        RaidCamera.heldView = null;
        lastBossFeet = null;
        wonOutsideIn.clear();
        reviveUntil = -1;
        RaidCamera.restoreCamera();
        if (RaidCamera.cameraBeforeThrow != null) Minecraft.getInstance().options.setCameraType(RaidCamera.cameraBeforeThrow);
        RaidCamera.cameraBeforeThrow = null;
        ENTITY_TEXTURES.clear();
    }

    private static void tick(Minecraft mc) {
        // The clock only notices a pause when something asks it for the time
        SceneClock.nanos();
        RaidMusicHold.restartStoppedTheme(mc);
        tickEnding(mc);
        keepBossFacing(mc);
        if (mc.level == null || mc.player == null) {
            if (scene != null) clearAll();
            return;
        }
        if (reviveUntil >= 0 && (!isInDen() || getSecondsSince(reviveUntil) > 0.4)) reviveUntil = -1;
        if (RaidCamera.heldView != null && !hasWonOutside() && getSecondsSince(RaidCamera.heldSince) > 120) RaidCamera.releaseView();
        if ((scene != null || RaidCamera.heldView != null) && RaidCamera.lastCameraPos != null) RaidCamera.switchToThirdPerson(mc);
        Scene currentScene = scene;
        if (currentScene == null) return;
        double frame = currentScene.getFrame();
        if (currentScene.level != mc.level || frame > 60 * 120) {
            scene = null;
            if (RaidCamera.heldView == null) RaidCamera.restoreCamera();
            return;
        }

        if (!currentScene.measured && !currentScene.isAnyOf(SvRaidFx.RESEND, SvRaidFx.TERA)) {
            Entity boss = findBoss(currentScene);
            if (boss != null) currentScene.measure(boss);
        }
        Timing timing = TIMINGS.getOrDefault(currentScene.kind, NO_TIMING);
        if (frame >= timing.soundFrame && !currentScene.soundPlayed) {
            currentScene.soundPlayed = true;
            SvRaidIntroClient.playRaidSound(timing.sound);
        }

        if (frame < timing.endFrame || currentScene.finished) return;
        currentScene.finished = true;
        if (currentScene.isAnyOf(SvRaidFx.BEATEN)) {
            RaidCamera.heldView = RaidCamera.getSceneView(currentScene, frame, 1f);
            RaidCamera.heldSince = SceneClock.nanos();
        }
        if (!currentScene.isAnyOf(SvRaidFx.GAME_OVER)) scene = null;
        if (scene == null && RaidCamera.heldView == null) RaidCamera.restoreCamera();
    }

    static @Nullable Scene getScene() { return scene; }

    private static @Nullable PokemonEntity findNearest(Vec3 centre, double range, @Nullable UUID owner) {
        return Minecraft.getInstance().level.getEntitiesOfClass(PokemonEntity.class, new AABB(centre, centre).inflate(range)).stream()
                .filter(entity -> Objects.equals(entity.getOwnerUUID(), owner) && entity.position().distanceToSqr(centre) < range * range)
                .min(Comparator.comparingDouble(entity -> entity.position().distanceToSqr(centre))).orElse(null);
    }

    static @Nullable Entity findBoss(Scene scene) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Entity entity = mc.level.getEntity(scene.entityId);
        if (entity instanceof PokemonEntity && !entity.isRemoved() && entity.position().distanceToSqr(scene.bossFeet) < 9) return entity;
        // Once it's beaten everyone gets their own copy and those have a different id
        return findNearest(scene.bossFeet, 3, null);
    }

    static @Nullable PokemonEntity findOwnPokemon() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        return findNearest(mc.player.position(), 24, mc.player.getUUID());
    }

    static boolean isBoss(Scene scene, Entity entity) {
        if (scene.isAnyOf(SvRaidFx.TERA)) return entity.getId() == scene.entityId;
        return entity instanceof PokemonEntity pokemon && pokemon.getOwnerUUID() == null
                && (entity.getId() == scene.entityId || entity.position().distanceToSqr(scene.bossFeet) < 4);
    }

    public static boolean isPlaying() { return scene != null; }
    public static boolean isCatching() { return MaxCatchClient.isPlaying() || TeraCatchClient.isPlaying(); }

    public static boolean shouldHideHud() {
        return isCatching() || scene != null && !scene.isAnyOf(SvRaidFx.RESEND) || RaidCamera.heldView != null
                || RaidMusicHold.inEnding && !SvRaidWinClient.isThrowing();
    }

    public static boolean shouldHideChat() {
        return !(Minecraft.getInstance().screen instanceof ChatScreen) && (shouldHideHud() || SvRaidWinClient.isThrowing());
    }

    private static void startEnding() {
        RaidMusicHold.inEnding = true;
        endingSince = SceneClock.nanos();
        awayTicks = 0;
    }

    private static void tickEnding(Minecraft mc) {
        if (RaidMusicHold.inEnding) {
            boolean away = mc.level != null && !isInDen() && scene == null && RaidCamera.heldView == null && !SvRaidWinClient.isFlashing();
            if (away) awayTicks++;
            else awayTicks = 0;
            if (awayTicks < 40 && getSecondsSince(endingSince) <= 600) return;
            RaidMusicHold.inEnding = false;
            toastWaitTicks = 20;
        } else if (!HELD_TOASTS.isEmpty() && mc.player != null && --toastWaitTicks <= 0) {
            toastWaitTicks = 40;
            mc.getToasts().addToast(HELD_TOASTS.pollFirst());
        }
    }

    public static boolean shouldHoldToasts() { return RaidMusicHold.inEnding; }
    public static void holdToast(Toast toast) { if (HELD_TOASTS.size() < 16) HELD_TOASTS.addLast(toast); }

    public static @Nullable Toast findHeldToast(Class<?> type, Object token) {
        return HELD_TOASTS.stream().filter(toast -> type.isInstance(toast) && Objects.equals(toast.getToken(), token)).findFirst()
                .orElse(null);
    }

    // The fainting particles would cover up the scene
    public static boolean shouldDropParticle(Vec3 pos) {
        if (TeraCatchClient.isPlaying()) return false;
        Scene currentScene = scene; // Some mods run particles on another thread
        Vec3 bossPos = null;
        if (currentScene == null) {
            if (bossDownAt >= 0 && getSecondsSince(bossDownAt) < 2.0) bossPos = SvRaidDensClient.getBossPos();
        } else if (currentScene.isAnyOf(SvRaidFx.BEATEN, SvRaidFx.GAME_OVER, SvRaidFx.LOSE)) bossPos = currentScene.bossFeet;
        return bossPos != null && pos.distanceToSqr(bossPos) < 14 * 14;
    }

    public static boolean shouldDropPoof(Entity entity) {
        return entity instanceof PokemonEntity pokemon && pokemon.getOwnerUUID() == null && isInDen();
    }

    public static void onDenBattleEnded() { bossDownAt = SceneClock.nanos(); }

    // The boss likes to turn around in the middle of its own scene after it's beaten
    private static void keepBossFacing(Minecraft mc) {
        if (mc.level == null || !isInDen()) {
            bossYawKnown = false;
            return;
        }

        Vec3 denBossPos = SvRaidDensClient.getBossPos();
        if (scene == null && denBossPos != null && findWildPokemon(mc, denBossPos, 4).stream().anyMatch(PokemonEntity::isDeadOrDying)) {
            bossDownAt = SceneClock.nanos();
        }
        Vec3 bossPos = lastBossFeet == null ? denBossPos : lastBossFeet;
        if (bossPos == null) return;
        if (hasWonOutside()) {
            for (PokemonEntity pokemon : findWildPokemon(mc, bossPos, 1)) {
                if (pokemon.position().distanceToSqr(bossPos) < 1) setFacing(pokemon, outsideYaw);
            }
            return;
        }

        PokemonEntity boss = findNearest(bossPos, 3, null);
        if (boss == null) return;
        boolean isDown = RaidMusicHold.inEnding || boss.isDeadOrDying()
                || bossDownAt >= 0 && getSecondsSince(bossDownAt) < 5 && !isBattling() && !SvRaidHudClient.isBetweenBattles();
        if (!isDown || !bossYawKnown) {
            bossYaw = boss.yBodyRot;
            bossYawKnown = true;
        }
        if (isDown) setFacing(boss, bossYaw);
    }

    private static List<PokemonEntity> findWildPokemon(Minecraft mc, Vec3 centre, double range) {
        return mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(centre, centre).inflate(range)).stream()
                .filter(entity -> entity.getOwnerUUID() == null).toList();
    }

    private static void setFacing(PokemonEntity entity, float yaw) {
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.setYHeadRot(yaw);
        entity.yHeadRotO = yaw;
        entity.setYBodyRot(yaw);
        entity.yBodyRotO = yaw;
    }

    static void faceBoss() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        Vec3 bossPos = lastBossFeet == null ? SvRaidDensClient.getBossPos() : lastBossFeet;
        if (bossPos == null) return;
        PokemonEntity bossCopy = findNearest(bossPos, 4, null);
        Vec3 target;
        if (bossCopy != null) target = bossCopy.position().add(0, bossCopy.getBbHeight() * 0.5, 0);
        else target = bossPos.add(0, 1, 0);
        Vec3 toTarget = target.subtract(mc.player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(toTarget.y, Math.sqrt(toTarget.x * toTarget.x + toTarget.z * toTarget.z))) - 4f;
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
        mc.player.setYHeadRot(yaw);
    }

    public static boolean shouldHide(Entity entity) {
        if (MaxCatchClient.shouldHide(entity) || TeraCatchClient.isHidden(entity)) return true;
        if (scene == null || !(entity instanceof PokemonEntity)) return false;
        if (isBoss(scene, entity)) return scene.isAnyOf(SvRaidFx.NO_CATCH) && scene.getFrame() >= 100;
        if (scene.isAnyOf(SvRaidFx.RESEND)) return false;
        if (scene.isAnyOf(SvRaidFx.BEATEN) && SvRaidDensClient.isMax()) return true;
        if (RaidCamera.lastCameraPos == null || RaidCamera.lastLookTarget == null) return false;
        AABB box = entity.getBoundingBox().inflate(0.4);
        return box.contains(RaidCamera.lastCameraPos) || box.clip(RaidCamera.lastCameraPos, RaidCamera.lastLookTarget).isPresent();
    }

    record SceneCamera(Minecraft mc, Scene scene, double frame, float partialTick, @Nullable Entity boss, Vec3 feet, Vec3 bossFront,
            Vec3 player, Vec3 toPlayer, Vec3 sideways, double height, double bossScale) {
        @Nullable View getView() {
            return switch (scene.kind) {
                case SvRaidFx.BEATEN -> getBeatenView();
                case SvRaidFx.NO_CATCH -> getNoCatchView();
                case SvRaidFx.RESEND -> getResendView();
                case SvRaidFx.TERA -> RaidCamera.getTeraView(scene, frame, player, partialTick);
                case SvRaidFx.GAME_OVER -> getGameOverView();
                case SvRaidFx.LOSE -> getLoseView();
                default -> null;
            };
        }

        private View getBeatenView() {
            Vec3 bossMiddle = feet.add(0, height * 0.55, 0);
            Vec3 zoomStart = bossMiddle.add(toPlayer.scale(2.75 * height)).add(0, 0.25 * height, 0);
            Vec3 zoomEnd = bossMiddle.add(toPlayer.scale(2.4 * height)).add(0, 0.2 * height, 0);
            if (frame < 83) return RaidCamera.lookFrom(zoomStart.lerp(zoomEnd, ease((frame - 42) / 41)), bossMiddle);

            Vec3 frontTarget = bossFront.add(0, 0.5 * bossScale, 0);
            Vec3 frontCamera = frontTarget.add(toPlayer.scale(Math.max(4.0 * bossScale, 2.6 * height)));
            if (frame < 110) return RaidCamera.blendViews(zoomEnd, bossMiddle, frontCamera, frontTarget, ease((frame - 83) / 27));
            Vec3 backCamera = bossFront.add(sideways.scale(0.5 * bossScale)).add(0, 2.0 * bossScale, 0)
                    .add(toPlayer.scale(4.5 * bossScale));
            Vec3 waist = player.add(0, 0.9, 0);
            Vec3 endCamera = waist.add(sideways.scale(1.2)).add(0, 0.6, 0).add(toPlayer.scale(3.5));
            Vec3 endTarget = waist.add(toPlayer.scale(-6));
            if (SvRaidDensClient.isMax()) {
                endCamera = waist.add(sideways.scale(1.9)).add(0, 0.3, 0).add(toPlayer.scale(5.5));
                double bossDistance = Math.hypot(feet.x - endCamera.x, feet.z - endCamera.z);
                double targetDistance = Math.hypot(endTarget.x - endCamera.x, endTarget.z - endCamera.z);
                double extraTilt = Math.atan2(feet.y + MaxGlow.getTopHeight(boss, height * 1.3) - endCamera.y,
                        Math.max(1, bossDistance)) - Math.toRadians(16.5);
                if (extraTilt > 0) endTarget = new Vec3(endTarget.x, endCamera.y + targetDistance * Math.tan(extraTilt), endTarget.z);
            }
            if (frame < 244) return RaidCamera.blendViews(backCamera, frontTarget, endCamera, endTarget, ease((frame - 190) / 54));
            return RaidCamera.lookFrom(endCamera, endTarget);
        }

        private View getNoCatchView() {
            double orbitProgress = ease((frame - 11) / 87);
            if (frame < 98) {
                return RaidCamera.orbitView(bossFront, scene, (2.0 + 0.6 * orbitProgress) * bossScale, 5 - 20 * orbitProgress,
                        -15 + 30 * orbitProgress, 0.45 + 0.05 * orbitProgress);
            }
            double pullBackProgress = ease((frame - 98) / 62);
            return RaidCamera.orbitView(bossFront, scene, (5.0 + 0.5 * pullBackProgress) * bossScale, -70 + 5 * pullBackProgress, 10,
                    0.4 + 0.1 * pullBackProgress);
        }

        private @Nullable View getResendView() {
            if (frame < 16) return null;

            Vec3 head = player.add(0, mc.player.getEyeHeight() + 0.1, 0);
            Vec3 startCamera = head.add(sideways.scale(1.5)).add(0, -0.6, 0).add(toPlayer.scale(-3.75));
            Vec3 startTarget = head.add(sideways.scale(-0.45)).add(0, -0.75, 0);
            if (frame < 65) return RaidCamera.lookFrom(startCamera, startTarget);
            PokemonEntity ownPokemon = findOwnPokemon();
            double ownHeight = ownPokemon == null ? 1.0 : SvRaidIntroClient.getDrawnHeight(ownPokemon);
            double ownScale = 1;
            if (ownPokemon != null) ownScale = Math.clamp(ownHeight / 1.2, 0.6, 4);
            Vec3 ownMiddle = (ownPokemon != null ? ownPokemon.getPosition(partialTick) : player.add(toPlayer.scale(-3.5)))
                    .add(0, ownHeight * 0.5, 0);
            Vec3 ownCamera = ownMiddle.add(sideways.scale(1.65 * ownScale)).add(0, 0.4 * ownScale, 0)
                    .add(toPlayer.scale(-3.0 * ownScale));
            Vec3 ownTarget = ownMiddle.add(0, 0.3 * ownScale, 0);
            if (frame < 103) return RaidCamera.blendViews(startCamera, startTarget, ownCamera, ownTarget, ease((frame - 65) / 38));
            Vec3 farCamera = ownMiddle.add(sideways.scale(1.75 * ownScale)).add(0, 0.4 * ownScale, 0)
                    .add(toPlayer.scale(-3.3 * ownScale));
            return RaidCamera.lookFrom(ownCamera.lerp(farCamera, ease((frame - 103) / 43)),
                    ownTarget.lerp(ownMiddle.add(0, 0.25 * ownScale, 0), ease((frame - 123) / 23)));
        }

        private View getGameOverView() {
            double zoomProgress = ease((frame - 1) / 39);
            if (frame < 40) {
                return RaidCamera.orbitView(bossFront, scene, (10 - 3.5 * zoomProgress) * bossScale, -30 + 30 * zoomProgress, 0,
                        0.2 + 0.3 * zoomProgress);
            }
            double length;
            if (frame < 90) length = 6.5 - 0.35 * ease((frame - 40) / 50);
            else length = 6.15 - 0.7 * ease((frame - 90) / 60);
            return RaidCamera.orbitView(bossFront, scene, length * bossScale, 0, 0, 0.5);
        }

        private View getLoseView() {
            if (frame < 140) {
                double swingProgress = ease((frame - 11) / 71);
                double tiltProgress = ease((frame - 82) / 38);
                Vec3 mouth = feet.add(0, height * 0.85, 0).add(toPlayer.scale(scene.width * 0.35));
                return RaidCamera.orbitView(mouth, scene, 3.8 * bossScale, 3 * tiltProgress, 70 - 40 * swingProgress + 5 * tiltProgress,
                        0.55 - 0.05 * swingProgress - 0.04 * tiltProgress);
            }
            Vec3 cameraPos = player.add(0, mc.player.getEyeHeight(), 0).add(toPlayer.scale(2.6)).add(sideways.scale(-0.9))
                    .add(0, 0.5, 0);
            return RaidCamera.lookFrom(cameraPos.add(RaidCamera.getShake(frame, frame < 255 ? 0.06 : 0.1)), feet.add(0, height * 0.5, 0));
        }
    }

    static void drawReviveTimer(GuiGraphics graphics) {
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        long secondsLeft = (long) Math.ceil((reviveUntil - SceneClock.nanos()) / 1e9);
        if (reviveUntil < 0 || SvRaidHudClient.hasLost() || secondsLeft <= 0) return;
        int x0 = Math.round(width * 0.34f);
        int x1 = Math.round(width * 0.66f);
        int[] alphas = {0x30, 0x60, 0x90, 0xB0, 0xB0, 0x90, 0x60, 0x30};
        for (int i = 0; i < 8; i++) {
            graphics.fill(x0 + (x1 - x0) * i / 8, Math.round(height * 0.40f), x0 + (x1 - x0) * (i + 1) / 8, Math.round(height * 0.60f),
                    alphas[i] << 24 | 0x0A0A18);
        }
        drawText(graphics, Component.literal(secondsLeft + " s"), height * 0.47f, height * 0.061f, 0xFFFFD447);
        int lineY = Math.round(height * 0.52f);
        graphics.fill(Math.round(width * 0.39f), lineY, Math.round(width * 0.61f), lineY + Math.max(1, Math.round(height * 0.004f)),
                0xFFE8B83A);
        drawText(graphics, Component.translatable("raid_den_plus.sv_raid.until_revival"), height * 0.553f, height * 0.025f, 0xFFFFFFFF);
    }

    private static void drawText(GuiGraphics graphics, Component text, float y, float textHeight, int colour) {
        Minecraft mc = Minecraft.getInstance();
        float scale = Math.max(1, Math.round(textHeight / 7f));
        graphics.pose().pushPose();
        graphics.pose().translate(Math.round(graphics.guiWidth() * 0.5f - mc.font.width(text) * scale / 2f),
                Math.round(y - 3.5f * scale), 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(mc.font, text, 0, 0, colour, false);
        graphics.pose().popPose();
    }
}
