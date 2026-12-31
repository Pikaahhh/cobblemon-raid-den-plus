package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.bodyacts.*;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.maxmove.MaxMoveFx;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.*;

final class HandFxRenderer {
    private static final int ORDER_BLEND = 34;
    private static final int ORDER_ADD = 35;
    private static final double MAX_STAGE_SECONDS = 40;
    private static final double STUN_FADE_SECONDS = 0.4;

    static final List<HandFxClient.Extra> EXTRAS = new ArrayList<>();
    static int bossId = -1;
    static double stunStart = -1;
    static double stunEnd = -1;
    private static HandFx.Use stunStars;

    private static final HandFxClient.Sheet ATLAS = new HandFxClient.Sheet("atlas");
    private static final HandFxClient.Sheet CELLS = new HandFxClient.Sheet("cells");
    private static final List<HandFxClient.Sheet> SHEETS = new ArrayList<>(List.of(ATLAS, CELLS));

    private HandFxRenderer() {}

    private static HandFxClient.Quads getQuads(int argb, boolean isGlowing) {
        while (SHEETS.size() <= FxScript.atlas + 2) SHEETS.add(new HandFxClient.Sheet(FxScripts.atlasName(SHEETS.size() - 2)));
        HandFxClient.Sheet sheet = SHEETS.get(FxScript.atlas + 2);
        if (FxScript.isThin) return sheet.thin();
        if (FxScript.isOpaque && argb >>> 24 == 255) return sheet.firm();
        return isGlowing ? sheet.glow() : sheet.blend();
    }

    private static void drawChain(HandFx.Use use, Entity target, double effectTime, Vec3 cameraPos) {
        if (use.releaseTime < 0 || use.stopTime >= 0 || use.target == null || use.user == null || target == null) return;
        double[] direction = use.getDirection();
        double[] from = use.user.atHeight(0.6);
        double distanceOut = use.user.width() / 2 + 0.2;
        double hitSeconds;
        if (use.isMegaFight || use.hits.isEmpty()) hitSeconds = ChainPath.HIT_SECONDS;
        else hitSeconds = Math.max(0.5, use.hits.getFirst()[0] - use.releaseTime);
        from[0] += direction[0] * distanceOut;
        from[2] += direction[2] * distanceOut;
        Chain.drawThrown(effectTime - use.releaseTime, hitSeconds, from,
                new double[]{use.target.x(), use.target.y(), use.target.z(), use.target.height(), use.target.width(), target.getEyeHeight()},
                use.isMegaFight || !use.hits.isEmpty(), cameraPos);
    }

    private static double[] toArray(Vector3f vector) {
        return new double[]{vector.x(), vector.y(), vector.z()};
    }

    static void submit(WorldRenderContext context) {
        Level level = Minecraft.getInstance().level;
        if (HandFxClient.PLAYING.isEmpty() && stunStart < 0 && EXTRAS.stream().noneMatch(HandFxClient.Extra::isActive) || level == null) {
            return;
        }

        HandFxClient.partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
        double now = HandFxClient.now();
        Camera camera = context.camera();
        Vec3 cameraPos = camera.getPosition();
        Vector3f look = new Vector3f(camera.getLookVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        SHEETS.forEach(HandFxClient.Sheet::clear);
        FxScript.sink = (corners, uv, argb, isGlowing) -> getQuads(argb, isGlowing).add(corners, uv, argb, cameraPos);
        FxScript.modelDrawer = FxModels.startFrame(cameraPos);
        MaxMoveFx.Painter painter = new PixelPainter((corners, uv, argb, isGlowing) -> (isGlowing ? ATLAS.glow() : ATLAS.blend())
                .add(corners, uv, argb, cameraPos), (corners, uv, argb, isGlowing) -> (isGlowing ? CELLS.glow() : CELLS.blend())
                .add(corners, uv, argb, cameraPos), new double[]{cameraPos.x, cameraPos.y, cameraPos.z}, toArray(look.cross(up).normalize()),
                toArray(up));
        for (Iterator<HandFxClient.PlayingUse> playing = HandFxClient.PLAYING.iterator(); playing.hasNext();) {
            HandFxClient.PlayingUse live = playing.next();
            HandFx.Use use = live.use();
            double effectTime = live.clock().effectTime(now);
            Entity user = level.getEntity(live.userId());
            boolean isStillActing = use.isBoss && HandFxClient.LATEST_BY_USER.get(live.userId()) == live && effectTime < MAX_STAGE_SECONDS
                    && ZaBosses.getStage(use.moveNumber) != null;
            if (user == null || effectTime > use.effect.getDuration(use) && !isStillActing) {
                playing.remove();
                HandFxClient.LATEST_BY_USER.remove(live.userId(), live);
                continue;
            }
            Entity target = live.targetId() >= 0 ? level.getEntity(live.targetId()) : null;
            EffectBodies.updateBodies(use, user, target, effectTime);
            if (use.shoots || !use.originPart.isEmpty()) EffectBodies.followModel(use, user, effectTime);
            if (use.move.equals("malignantchain_pecharunt")) drawChain(use, target, effectTime, cameraPos);
            painter.phase = 0;
            if (!drawUse(use, effectTime, painter)) playing.remove();
        }

        for (HandFxClient.Extra extra : EXTRAS) {
            if (!extra.isActive()) continue;
            try {
                extra.draw(now, painter);
            } catch (RuntimeException exception) {
                RaidDenPlus.LOGGER.error("Mega fight: the look of a boss's own act failed and was stopped", exception);
                BossActsClient.clear();
            }
        }

        if (stunStart >= 0) drawStunStars(bossId >= 0 ? level.getEntity(bossId) : null, now, painter);
        FxModels.flush();
        for (HandFxClient.Sheet sheet : SHEETS) {
            sheet.firm().submit(sheet.atlas(), "_firm", RaidRender.Blend.NONE, true, ORDER_BLEND, false);
        }
        for (HandFxClient.Sheet sheet : SHEETS) {
            sheet.blend().submit(sheet.atlas(), "_blend", RaidRender.Blend.TRANSLUCENT, false, ORDER_BLEND, true);
        }
        for (HandFxClient.Sheet sheet : SHEETS) {
            sheet.glow().submit(sheet.atlas(), "_add", RaidRender.Blend.LIGHTNING, false, ORDER_ADD, false);
        }
        for (HandFxClient.Sheet sheet : SHEETS) {
            sheet.thin().nearestFirst().submit(sheet.atlas(), "_thin", RaidRender.Blend.TRANSLUCENT, true, ORDER_ADD, true);
        }
    }

    private static boolean drawUse(HandFx.Use use, double effectTime, MaxMoveFx.Painter painter) {
        painter.clock = effectTime;
        try {
            use.effect.draw(use, effectTime, painter);
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Mega fight: the effect for {} failed and was stopped", use.move, e);
            return false;
        }
    }

    private static void drawStunStars(@Nullable Entity boss, double now, MaxMoveFx.Painter painter) {
        if (boss == null || stunEnd >= 0 && now - stunEnd > STUN_FADE_SECONDS) {
            stunStart = stunEnd = -1;
            return;
        }
        if (stunStars == null) {
            stunStars = new HandFx.Use(HandFx.STUN, 0, 0, true, false, false, 1, HandFx.getEffect(HandFx.STUN, 0, false, false));
        }
        stunStars.user = EffectBodies.getBody(boss);
        stunStars.releaseTime = 0;
        stunStars.loopSeconds = stunEnd < 0 ? 1e6 : stunEnd - stunStart;
        if (!drawUse(stunStars, now - stunStart, painter)) {
            stunStars = new HandFx.Use(HandFx.STUN, 0, 0, true, false, false, 1, HandFxClient.NOTHING);
        }
    }
}
