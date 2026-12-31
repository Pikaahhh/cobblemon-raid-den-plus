package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.ShaderPacks;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

// Fading each pixel doesn't work with a shader pack on so this uses a texture with holes in it
public final class MegaFightFade {
    // Pokemon fade out by getting more holes. This is how many pixels out of 16 are holes at each step
    private static final int[] HOLE_STEPS = {0, 2, 4, 5, 6, 8, 10, 12, 14};
    private static final int[] HOLE_ORDER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
    private static final int BOSS_HOLES = 10;
    private static final int BOSS_ATTACK_HOLES = 5;
    private static final int BOSS_CLOSE_ATTACK_HOLES = 8;

    private static final int PARTNER_HOLES = 8;
    private static final int INSIDE_HOLES = 12;
    private static final int ALL_HOLES = 16;
    private static final int MIN_HOLES = 4;
    private static final int MAX_TEXTURE_SIZE = 1024;

    private static final double HIDE_COVER = 0.28;
    private static final double STAY_HIDDEN_COVER = 0.16;
    private static final double THIN_COVER = 0.14;
    private static final double PLAYER_HIDDEN_SHARE = 0.5;
    private static final double PLAYER_STAY_SHARE = 0.3;
    private static final double BEHIND_PLAYER_EXTRA = 0.2;
    private static final double BOSS_HIDDEN_SHARE = 0.4;
    private static final double BOSS_STAY_SHARE = 0.25;
    private static final double CLOSE_BLOCKS = 3;
    private static final double RUSH_TICKS_AHEAD = 0.5;

    private static final long BOSS_RUSH_HIDE_MS = 200;
    private static final long BOSS_STAY_THIN_MS = 200;
    private static final long PLAYER_WAIT_MS = 150;
    private static final long BOSS_WAIT_MS = 900;
    private static final long CHECK_INTERVAL_MS = 80;

    private static final float FADE_OUT_MS = 400;
    private static final float FADE_IN_MS = 700;
    private static final float BOSS_FADE_IN_MS = 250;
    private static final float FAST_FADE_OUT_MS = 120;

    private static final double[] PLAYER_CHECK_HEIGHTS = {0.2, 0.6, 1.0, 1.4, 1.75};
    private static final double[] PLAYER_CHECK_SIDES = {-0.25, 0, 0.25};
    private static final double[] BOSS_CHECK_HEIGHTS = {0.1, 0.3, 0.5, 0.7, 0.9};
    private static final double[] BOSS_CHECK_SIDES = {-0.8, -0.4, 0, 0.4, 0.8};

    private static final class FadeState {
        float holes;
        int maxHoles;
        int cellsAcross;
        boolean hidesPlayer;
        boolean hidesBoss;
        boolean hidesWholePlayer;
        boolean isGone;
        boolean isClose;
        long hidesPlayerSince;
        long hidesBossSince;
        long goneSince = -1;
        long lastThinnedAt;
        double playerHiddenAmount;
        double viewCover;

        boolean isInTheWay(long now) {
            if (isClose) return true;
            if (hidesPlayer && (hidesWholePlayer || now - hidesPlayerSince >= PLAYER_WAIT_MS)) return true;
            return hidesBoss && now - hidesBossSince >= BOSS_WAIT_MS;
        }
    }

    private static final Map<Integer, FadeState> FADES = new HashMap<>();
    private static final Set<Integer> NEARBY = new HashSet<>();
    private static final Map<String, RenderType> RENDER_TYPES = new HashMap<>();
    private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();
    private static long lastFrame;
    private static long lastCheck;
    private static double cameraDistance = 5;

    private MegaFightFade() {}

    private static boolean usesShader() {
        return RaidRender.getMegaFadeShader() != null && !ShaderPacks.isPackOn();
    }

    private static double getThinDistance() { return Math.min(4.5, cameraDistance * 0.92); }

    public static @Nullable RenderType getRenderType(int entityId, ResourceLocation texture, RenderType original, boolean isGlowing) {
        if (!NEARBY.contains(entityId) || !usesShader()) return null;
        boolean hasCulling = !original.toString().contains("no_cull");
        return RENDER_TYPES.computeIfAbsent(entityId + "/" + hasCulling + isGlowing + texture,
                key -> RaidRender.createMegaFadeType(texture, hasCulling, () -> {
            ShaderInstance shader = RaidRender.getMegaFadeShader();
            if (shader == null) return;
            FadeState fade = FADES.get(entityId);
            shader.safeGetUniform("Fade").set(fade == null ? 0 : fade.holes, (float) cameraDistance, (float) getThinDistance(),
                    (float) Math.min(1.8, cameraDistance * 0.42));
            shader.safeGetUniform("Dot")
                    .set((float) Math.max(1, Math.round(Minecraft.getInstance().getMainRenderTarget().height / 1300.0)));
            shader.safeGetUniform("Glows").set(isGlowing ? 1 : 0);
        }));
    }

    static float[] getFadeEdge(int entityId) {
        if (!NEARBY.contains(entityId)) return new float[]{0.3f, 1, 1};
        FadeState fade = FADES.get(entityId);
        float thinDistance = (float) getThinDistance();
        float visibleAmount;
        if (fade == null) visibleAmount = 1;
        else if (fade.isGone) visibleAmount = 0;
        else visibleAmount = Mth.clamp(1 - fade.holes / MIN_HOLES, 0, 1);
        return new float[]{thinDistance, thinDistance + 3, visibleAmount};
    }

    public static boolean isGone(int entityId) {
        FadeState fade = FADES.get(entityId);
        return fade != null && fade.isGone;
    }

    static void register() {
        WorldRenderEvents.START.register(context -> update(Minecraft.getInstance(), context.camera(),
                context.tickCounter().getGameTimeDeltaPartialTick(true)));
        LeftWorld.onLeave(() -> {
            FADES.clear();
            NEARBY.clear();
            RENDER_TYPES.clear();
            TEXTURES.values().forEach(Minecraft.getInstance().getTextureManager()::release);
            TEXTURES.clear();
        });
    }

    private static void update(Minecraft mc, Camera camera, float partial) {
        long now = Util.getMillis();
        float elapsed = Math.min(100, now - lastFrame);
        lastFrame = now;
        PokemonEntity boss = MegaFightCamera.isActive() ? MegaFightClient.getBoss() : null;
        NEARBY.clear();
        if (boss == null || mc.player == null || mc.level == null) {
            FADES.clear();
            RENDER_TYPES.clear();
            return;
        }

        Vec3 player = mc.player.getPosition(partial);
        cameraDistance = Math.max(1, player.add(0, 1, 0).distanceTo(camera.getPosition()));
        boolean shouldCheck = now - lastCheck >= CHECK_INTERVAL_MS;
        if (shouldCheck) lastCheck = now;
        for (PokemonEntity entity : PartnerSizesClient.getNearbyPokemon(mc)) {
            if (entity != boss && !PartnerPlace.getSize(entity).isLarge()) continue;
            NEARBY.add(entity.getId());
            if (!usesShader()) checkViewCover(entity, camera, partial, entity == boss ? player : null, now);
            else if (FADES.get(entity.getId()) instanceof FadeState fade) fade.isGone = fade.isClose = false;
            if (shouldCheck) checkInTheWay(entity, boss, player, camera.getPosition(), partial, now);
        }

        FADES.entrySet().removeIf(entry -> {
            FadeState fade = entry.getValue();
            if (entry.getKey() == boss.getId()) {
                updateBoss(boss, fade, elapsed, now);
                return !fade.hidesPlayer && !fade.isGone && fade.viewCover <= 0 && fade.holes <= 0;
            }
            boolean isInTheWay = fade.isInTheWay(now);
            int maxHoles = fade.isClose ? INSIDE_HOLES : fade.maxHoles;
            if (fade.isGone) fade.holes = ALL_HOLES;
            else if (isInTheWay && fade.holes <= maxHoles) {
                fade.holes = Math.min(maxHoles, fade.holes + elapsed * 16
                        / (fade.hidesWholePlayer || fade.isClose ? FAST_FADE_OUT_MS : FADE_OUT_MS));
            } else {
                fade.holes = Math.max(isInTheWay ? maxHoles : 0, fade.holes - elapsed * 16 / FADE_IN_MS);
            }
            return mc.level.getEntity(entry.getKey()) == null
                    || !fade.hidesPlayer && !fade.hidesBoss && !fade.isGone && !fade.isClose && fade.holes <= 0;
        });
    }

    private static void updateBoss(PokemonEntity boss, FadeState fade, float elapsed, long now) {
        if (fade.isGone) return;

        boolean isAttacking = HandFxClient.isUsingMove(boss.getId())
                || boss.getDelegate() instanceof PosableState state && HeldPoseAnimation.getCurrent(state) != null;
        double playerHidden = 0;
        if (fade.hidesPlayer && now - fade.hidesPlayerSince >= PLAYER_WAIT_MS) {
            playerHidden = Mth.clamp((fade.playerHiddenAmount - 0.2) / 0.6, 0, 1);
        }
        double viewCovered = 0;
        if (!usesShader()) viewCovered = Mth.clamp((fade.viewCover - THIN_COVER) / 0.4, 0, 1);
        double playerHoles = 0;
        if (playerHidden > 0) {
            playerHoles = Math.max(MIN_HOLES, playerHidden * (isAttacking ? BOSS_ATTACK_HOLES : BOSS_HOLES));
        }
        double viewHoles = 0;
        if (viewCovered > 0) {
            viewHoles = Math.max(MIN_HOLES, viewCovered * (isAttacking ? BOSS_CLOSE_ATTACK_HOLES : BOSS_HOLES));
        }
        double wantedHoles = Math.max(playerHoles, viewHoles);
        if (wantedHoles > 0 && wantedHoles >= fade.holes - 1) fade.lastThinnedAt = now;
        if (wantedHoles > fade.holes) {
            fade.holes = (float) Math.min(wantedHoles, fade.holes + elapsed * 16 / (viewCovered > 0 ? FAST_FADE_OUT_MS : FADE_OUT_MS));
        } else if (now - fade.lastThinnedAt > BOSS_STAY_THIN_MS) {
            fade.holes = (float) Math.max(wantedHoles, fade.holes - elapsed * 16 / BOSS_FADE_IN_MS);
        }
    }

    private static void checkViewCover(PokemonEntity entity, Camera camera, float partial, @Nullable Vec3 player, long now) {
        Vec3 cameraPos = camera.getPosition();
        Vec3 pos = UserMoves.getDrawnPos(entity, partial);
        Vec3 cameraOffset = cameraPos.subtract(pos);
        PartnerPlace.Size size = PartnerPlace.getSize(entity);
        Vec3 movement = new Vec3(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo);
        boolean isRushing = movement.lengthSqr() > 0.35 * 0.35;
        double checkDistance = Math.max(size.side(), Math.max(size.front(), size.back())) * 1.3 + CLOSE_BLOCKS
                + (isRushing ? movement.length() * RUSH_TICKS_AHEAD : 0);
        FadeState fade = FADES.get(entity.getId());
        double viewCover = 0;
        boolean isNear = Math.hypot(cameraOffset.x, cameraOffset.z) < checkDistance && cameraOffset.y > -CLOSE_BLOCKS - 1
                && cameraOffset.y < size.height() * 1.3 + CLOSE_BLOCKS && !entity.isInvisible();
        BodyShape shape = isNear ? BodyShape.capture(entity, partial) : null;
        if (shape != null) {
            Vec3 forward = new Vec3(camera.getLookVector());
            Vec3 right = new Vec3(camera.getLeftVector()).scale(-1);
            Vec3 up = new Vec3(camera.getUpVector());
            viewCover = shape.getViewShare(cameraOffset, forward, right, up, CLOSE_BLOCKS);
            // A fast one could already be past the camera by the next frame
            if (isRushing) {
                viewCover = Math.max(viewCover, shape.getViewShare(cameraOffset.subtract(movement.scale(RUSH_TICKS_AHEAD)), forward, right,
                        up, CLOSE_BLOCKS));
            }
            if (fade == null && viewCover >= THIN_COVER) FADES.put(entity.getId(), fade = new FadeState());
            if (fade != null && fade.cellsAcross == 0) fade.cellsAcross = getCellsAcross(shape, cameraOffset, entity.getBbWidth() / 2);
        }

        if (fade == null) return;
        fade.viewCover = viewCover;
        if (player == null) {
            double hideAt = HIDE_COVER;
            if (isRushing) hideAt = THIN_COVER;
            else if (fade.isGone) hideAt = STAY_HIDDEN_COVER;
            fade.isGone = viewCover >= hideAt;
            fade.isClose = !fade.isGone && viewCover >= THIN_COVER;
        } else if (isRushing && viewCover >= HIDE_COVER && pos.subtract(cameraPos).horizontalDistance() < player.subtract(cameraPos)
                .horizontalDistance()) {
            if (fade.goneSince < 0) fade.goneSince = now;
            fade.isGone = now - fade.goneSince < BOSS_RUSH_HIDE_MS;
            if (!fade.isGone) fade.holes = Math.max(fade.holes, BOSS_CLOSE_ATTACK_HOLES);
        } else {
            if (!isRushing) fade.goneSince = -1;
            if (fade.isGone) fade.holes = BOSS_HOLES;
            fade.isGone = false;
        }
    }

    private static void checkInTheWay(PokemonEntity entity, PokemonEntity boss, Vec3 player, Vec3 camera, float partial, long now) {
        Vec3 pos = UserMoves.getDrawnPos(entity, partial);
        Vec3 cameraOffset = camera.subtract(pos);
        Vec3 playerOffset = player.subtract(pos);
        double distance = Math.hypot(cameraOffset.x, cameraOffset.z);
        double halfWidth = entity.getBbWidth() / 2;
        float yaw = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
        PartnerPlace.Size size = PartnerPlace.getSize(entity);
        FadeState fade = FADES.get(entity.getId());
        BodyShape shape = null;
        double hiddenAmount = 0;
        double toPlayerX = playerOffset.x - cameraOffset.x, toPlayerZ = playerOffset.z - cameraOffset.z;
        double playerDistance = Math.hypot(toPlayerX, toPlayerZ);
        double distanceAhead = -(cameraOffset.x * toPlayerX + cameraOffset.z * toPlayerZ) / playerDistance;
        double distanceToSide = Math.abs(cameraOffset.x * toPlayerZ - cameraOffset.z * toPlayerX) / playerDistance;
        double widestSide = Math.max(size.side(), Math.max(size.front(), size.back()));
        if (playerDistance > 0.1 && distanceAhead < playerDistance + size.back() + size.front() && distanceToSide < widestSide + 0.3) {
            shape = BodyShape.capture(entity, partial);
            if (shape != null) {
                hiddenAmount = getHiddenAmount(shape, cameraOffset, playerOffset, PLAYER_CHECK_HEIGHTS, 1, PLAYER_CHECK_SIDES, 1, yaw,
                        entity == boss ? size.withoutLimbs() : null);
            }
        }

        boolean hidesPlayer = shape != null && hiddenAmount >= (distance < playerDistance ? 0 : BEHIND_PLAYER_EXTRA)
                + (fade != null && fade.hidesPlayer ? PLAYER_STAY_SHARE : PLAYER_HIDDEN_SHARE);
        boolean hidesBoss = false;
        Vec3 bossPos = boss.getPosition(partial);
        if (entity != boss && PartnerPlace.getHiddenAmount(camera, bossPos, PartnerPlace.getSize(boss), pos, yaw, size) > 0.15) {
            if (shape == null) shape = BodyShape.capture(entity, partial);
            hidesBoss = shape != null && getHiddenAmount(shape, cameraOffset, bossPos.subtract(pos), BOSS_CHECK_HEIGHTS, boss.getBbHeight(),
                    BOSS_CHECK_SIDES, boss.getBbWidth() / 2, yaw, null) >= (fade != null && fade.hidesBoss ? BOSS_STAY_SHARE
                    : BOSS_HIDDEN_SHARE);
        }

        if (fade == null) {
            if (!hidesPlayer && !hidesBoss) return;
            FADES.put(entity.getId(), fade = new FadeState());
        }
        if (hidesPlayer && !fade.hidesPlayer) fade.hidesPlayerSince = now;
        if (hidesBoss && !fade.hidesBoss) fade.hidesBossSince = now;
        fade.hidesPlayer = hidesPlayer;
        fade.hidesWholePlayer = entity != boss && hidesPlayer && hiddenAmount >= 1;
        fade.playerHiddenAmount = hiddenAmount;
        fade.hidesBoss = hidesBoss;
        if (distance < halfWidth * 0.9 && cameraOffset.y > 0 && cameraOffset.y < entity.getBbHeight()) {
            fade.maxHoles = INSIDE_HOLES;
        } else if (entity == boss) {
            fade.maxHoles = BOSS_HOLES;
        } else {
            fade.maxHoles = PARTNER_HOLES;
        }

        if (fade.holes <= 0 && shape != null && shape.getTextureWidth() > 0) {
            fade.cellsAcross = getCellsAcross(shape, cameraOffset, halfWidth);
        }
    }

    private static double getHiddenAmount(BodyShape shape, Vec3 cameraOffset, Vec3 targetOffset, double[] heights, double height,
            double[] sides, double halfWidth, float yaw, PartnerPlace.@Nullable Size core) {
        double toTargetX = targetOffset.x - cameraOffset.x;
        double toTargetZ = targetOffset.z - cameraOffset.z;
        double distance = Math.max(0.1, Math.hypot(toTargetX, toTargetZ));
        int hiddenSpots = 0;
        for (double heightShare : heights) {
            for (double side : sides) {
                Vec3 spot = targetOffset.add(-toTargetZ / distance * side * halfWidth, heightShare * height,
                        toTargetX / distance * side * halfWidth);
                if (shape.isBetween(cameraOffset, spot, yaw, core)) hiddenSpots++;
            }
        }
        return hiddenSpots / (double) (heights.length * sides.length);
    }

    // Keeps the holes about the same size on the screen for all of them
    private static int getCellsAcross(BodyShape shape, Vec3 cameraOffset, double halfWidth) {
        double distance = Math.max(1.5, Math.hypot(cameraOffset.x, cameraOffset.z) - halfWidth);
        double cells = shape.getTextureWidth() / (1 / 200.0 * 1.4 * distance) * 0.75;
        return Mth.smallestEncompassingPowerOfTwo((int) Math.ceil(Mth.clamp(cells, 16, MAX_TEXTURE_SIZE)));
    }

    public static @Nullable ResourceLocation getHoledTexture(int entityId, ResourceLocation original, boolean isWhite) {
        FadeState fade = FADES.get(entityId);
        if (fade == null || fade.cellsAcross == 0 || usesShader()) return null;
        int holes = 0;
        for (int step : HOLE_STEPS) if (step <= fade.holes + 0.01f) holes = step;
        if (holes == 0) return null;
        int finalHoles = holes;
        return TEXTURES.computeIfAbsent(original + "/" + holes + "/" + fade.cellsAcross + isWhite,
                key -> createHoledTexture(original, finalHoles, fade.cellsAcross, isWhite));
    }

    private static ResourceLocation createHoledTexture(ResourceLocation original, int holes, int cells, boolean isWhite) {
        Minecraft mc = Minecraft.getInstance();
        try (InputStream input = mc.getResourceManager().open(original); NativeImage image = NativeImage.read(input)) {
            ZeraoraTexture.fillHole(original, image);
            int width = image.getWidth(), height = image.getHeight();
            int scale = 1;
            while (width * scale < cells && Math.max(width, height) * scale * 2 <= MAX_TEXTURE_SIZE) scale *= 2;
            int holeSize = Math.max(1, width * scale / cells);
            NativeImage holed = new NativeImage(width * scale, height * scale, false);
            for (int y = 0; y < height * scale; y++) {
                for (int x = 0; x < width * scale; x++) {
                    int colour = image.getPixelRGBA(x / scale, y / scale);
                    int pixel = colour;
                    if (HOLE_ORDER[(y / holeSize & 3) * 4 + (x / holeSize & 3)] < holes) pixel = 0;
                    else if (isWhite) pixel = colour | 0xFFFFFF;
                    holed.setPixelRGBA(x, y, pixel);
                }
            }
            String name = holes + "_" + cells + (isWhite ? "w/" : "/") + original.getNamespace() + "/" + original.getPath();
            ResourceLocation id = RaidDenPlus.id("mega_fade/" + name);
            mc.getTextureManager().register(id, new DynamicTexture(holed));
            return id;
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't make a faded copy of {}: {}", original, e.toString());
            return original;
        }
    }
}
