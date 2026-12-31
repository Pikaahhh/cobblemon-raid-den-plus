package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.megafight.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Stream;

public final class IntroCamera {
    private static final double FINAL_MIN_HEIGHT = 0.45;
    private static final double FINAL_MAX_HEIGHT = 3.2;
    private static final double FINAL_HEIGHT_STEP = 0.15;
    private static final double FINAL_BOSS_CLEARANCE = 1.3;
    private static final double FINAL_SEARCH_DISTANCE = 4;
    private static final double FINAL_SCREEN_MARGIN = 0.06;
    private static final double FINAL_MAX_LENS = 80;
    static double lens = -1;
    static float roll;
    static @Nullable SvRaidIntroClient.FinalRig finalRig;

    private IntroCamera() {}

    public static float getCrownScale(@Nullable Entity entity) {
        if (entity instanceof PokemonEntity pokemon && pokemon.getOwnerUUID() == null && SvRaidDensClient.getDenType() != null) {
            return 0.6f;
        }
        return 1f;
    }

    private static VoxelShape getShape(Minecraft mc, BlockPos pos) {
        return mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
    }

    static @Nullable String findBlockage(Minecraft mc, Vec3 point) {
        if (isInBlock(mc, point)) return "solid";
        return null;
    }

    private static boolean isInBlock(Minecraft mc, Vec3 point) {
        double margin = 0.12;
        for (double[] offset : new double[][]{{0, 0, 0}, {margin, 0, 0}, {-margin, 0, 0}, {0, margin, 0}, {0, -margin, 0}, {0, 0, margin},
                {0, 0, -margin}}) {
            Vec3 nearPoint = point.add(offset[0], offset[1], offset[2]);
            BlockPos pos = BlockPos.containing(nearPoint);
            if (getShape(mc, pos).toAabbs().stream().anyMatch(box -> box.move(pos).contains(nearPoint))) return true;
        }
        return false;
    }

    static Vec3 moveOutOfBlocks(Minecraft mc, Vec3 camera, Vec3 look) {
        for (int i = 0; i < 24 && isInBlock(mc, camera); i++) {
            BlockPos pos = BlockPos.containing(camera.x, camera.y - 0.12, camera.z);
            VoxelShape shape = getShape(mc, pos);
            double top = shape.isEmpty() ? Double.MAX_VALUE : pos.getY() + shape.max(Direction.Axis.Y);
            if (top - camera.y < 0.6) camera = new Vec3(camera.x, top + 0.25, camera.z);
            else camera = camera.lerp(look, 0.12);
        }
        return camera;
    }

    static double getRockReach(Minecraft mc, Vec3 boss, Vec3 direction, double floorY) {
        int sector = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(direction.z, direction.x)) / 15), 24);
        Double knownReach = SvRaidIntroClient.ROCK_REACHES.get(sector);
        if (knownReach != null) return knownReach;
        double angle = Math.toRadians(sector * 15.0);
        double reach = 0;
        for (double distance = 0; distance <= 14; distance += 0.25) {
            for (double y = floorY + 0.1; y < floorY + 4; y += 0.45) {
                BlockPos pos = BlockPos.containing(boss.x + Math.cos(angle) * distance, y, boss.z + Math.sin(angle) * distance);
                VoxelShape shape = getShape(mc, pos);
                if (!shape.isEmpty() && pos.getY() + shape.max(Direction.Axis.Y) > floorY + 0.2) reach = distance;
            }
            if (distance - reach > 3) break;
        }
        SvRaidIntroClient.ROCK_REACHES.put(sector, reach);
        return reach;
    }

    private static BlockHitResult raycast(Minecraft mc, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
    }

    private static boolean canSeeAll(Minecraft mc, Vec3 pos, List<Vec3[]> targets) {
        return targets.stream().flatMap(Stream::of).allMatch(target -> {
            BlockHitResult hit = raycast(mc, pos, target);
            return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceTo(target) <= 0.3;
        });
    }

    static double getAspectRatio(Minecraft mc) {
        return Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
    }

    static SvRaidIntroClient.FinalRig getFinalRig(Minecraft mc, Vec3 boss, Vec3 line, Vec3 forward, double scale) {
        if (finalRig != null) return finalRig;

        List<Vec3[]> targets = new ArrayList<>();
        for (int order = 0; order < 4; order++) {
            PokemonEntity entity = SvRaidIntroClient.getTeamMember(mc, order);
            if (entity == null) continue;
            Vec3 feet = new Vec3(entity.getX(), line.y, entity.getZ());
            targets.add(new Vec3[]{feet.add(0, 0.25, 0), feet.add(0, Math.max(0.5, SvRaidIntroClient.getDrawnHeight(entity)) * 0.6, 0)});
        }

        boolean noTeam = targets.isEmpty();
        for (int order = 0; noTeam && order < 4; order++) {
            Vec3 feet = getArcSpot(new Vec3(boss.x, line.y, boss.z), forward,
                    SvRaidIntro.ARC_RADIUS * scale + SvRaidIntroClient.extraDistance, order);
            targets.add(new Vec3[]{feet.add(0, 0.25, 0), feet.add(0, 0.9, 0)});
        }

        Vec3 camera = findFinalCamera(mc, new Vec3(boss.x, line.y, boss.z), forward, scale, targets);
        Vec3 middle = Vec3.ZERO;
        for (Vec3[] target : targets) middle = middle.add(target[0]);
        middle = middle.scale(1.0 / targets.size());
        Vec3 direction = new Vec3(middle.x - camera.x, 0, middle.z - camera.z);
        direction = direction.lengthSqr() < 1e-6 ? forward.scale(-1) : direction.normalize();
        double widestSlope = 0;
        double totalDepth = 0;
        double totalDrop = 0;
        double tallestSlope = 0;
        for (Vec3[] target : targets) {
            Vec3 offset = target[0].subtract(camera);
            double depth = Math.max(0.5, offset.dot(direction));
            if (MegaDuelClient.isActive()) tallestSlope = Math.max(tallestSlope, (target[1].y - target[0].y) / depth);
            widestSlope = Math.max(widestSlope, Math.abs(offset.dot(SvRaidIntro.rightOf(direction))) / depth);
            totalDepth += depth;
            totalDrop += camera.y - (target[0].y - 0.25);
        }

        double maxTan = Math.tan(Math.toRadians(FINAL_MAX_LENS / 2));
        double tan = Math.clamp(widestSlope / ((1 - 2 * FINAL_SCREEN_MARGIN) * getAspectRatio(mc)), Math.tan(Math.toRadians(9)), maxTan);
        tan = Math.max(tan, Math.min(maxTan, 1.4 * tallestSlope));
        double pitch = Math.atan(totalDrop / targets.size() / (totalDepth / targets.size())) - Math.atan(0.24 * tan);
        Vec3 look = camera.add(direction.scale(10 * Math.cos(pitch))).add(0, -10 * Math.sin(pitch), 0);
        finalRig = new SvRaidIntroClient.FinalRig(camera, look, Math.toDegrees(2 * Math.atan(tan)),
                !isInBlock(mc, camera.add(forward.scale(0.5 * scale))));
        return finalRig;
    }

    static Vec3 getArcSpot(Vec3 boss, Vec3 forward, double radius, int order) {
        double angle = Math.toRadians(SvRaidIntro.ARC_DEGREES[order]);
        return boss.add(forward.scale(-radius * Math.cos(angle))).add(SvRaidIntro.rightOf(forward).scale(radius * Math.sin(angle)));
    }

    private static Vec3 findFinalCamera(Minecraft mc, Vec3 boss, Vec3 forward, double scale, List<Vec3[]> targets) {
        double nearest = getRockReach(mc, boss, forward.scale(-1), boss.y) + FINAL_BOSS_CLEARANCE;
        for (double height = FINAL_MIN_HEIGHT; height <= FINAL_MAX_HEIGHT + 1e-6; height += FINAL_HEIGHT_STEP) {
            for (double distance = nearest; distance <= nearest + FINAL_SEARCH_DISTANCE + 1e-6; distance += 0.5) {
                Vec3 pos = boss.add(0, height, 0).add(forward.scale(-distance - SvRaidIntroClient.extraDistance));
                if (!isInBlock(mc, pos) && !isInBlock(mc, pos.add(forward.scale(0.6 * scale))) && canSeeAll(mc, pos, targets)) return pos;
            }
        }
        return boss.add(0, 1.5, 0).add(forward.scale(-(nearest + SvRaidIntroClient.extraDistance)));
    }

    public static @Nullable SvRaidIntroClient.View getView(float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (!SvRaidIntroClient.isActive() || mc.level == null || mc.player == null) return null;

        Entity bossEntity = mc.level.getEntity(SvRaidIntroClient.intro.bossId());
        Vec3 boss = bossEntity == null ? SvRaidIntroClient.intro.bossPos() : bossEntity.getPosition(partialTick);
        Vec3 line = SvRaidIntroClient.intro.lineSpot();
        Vec3 forward = new Vec3(boss.x - line.x, 0, boss.z - line.z);
        double gap = forward.length();
        forward = gap < 1e-6 ? new Vec3(0, 0, -1) : forward.scale(1 / gap);
        double scale = Math.max(0.5, SvRaidIntro.getLineScale(gap));
        SvRaidIntroClient.extraDistance = SvRaidIntro.getExtraDistance(gap);
        SvRaidIntroClient.arcForward = forward;
        SvRaidIntroClient.arcScale = scale;
        SvRaidIntroClient.Scene scene = new SvRaidIntroClient.Scene(mc, partialTick, bossEntity, boss,
                Math.max(0.8, SvRaidIntroClient.getDrawnHeight(bossEntity)), line, forward, SvRaidIntro.rightOf(forward), scale,
                SvRaidIntroClient.getFrame());

        double openingFrame = SvRaidIntroClient.getOpeningFrame();
        roll = 0;
        lens = 40;
        SvRaidIntroClient.Rig rig = openingFrame >= 0 ? scene.getOpeningShot(openingFrame) : scene.getShot();
        Vec3 camera = rig.camera();
        if (openingFrame >= 0 || scene.frame() >= SvRaidIntroClient.BOSS_REVEAL_FRAME) camera = moveOutOfBlocks(mc, camera, rig.look());
        RaidBattleCamera.useThirdPerson(mc);
        return toView(camera, rig.look());
    }

    static SvRaidIntroClient.View toView(Vec3 camera, Vec3 look) {
        Vec3 direction = look.subtract(camera);
        return new SvRaidIntroClient.View(camera, (float) (Mth.atan2(-direction.x, direction.z) * Mth.RAD_TO_DEG),
                (float) (-Mth.atan2(direction.y, direction.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    static Vec3 getShake(double frame, double startFrame, double endFrame, double strength, Vec3 right) {
        if (frame < startFrame || frame >= endFrame) return Vec3.ZERO;
        int step = (int) ((frame - startFrame) / 2) % 4;
        if (step % 2 == 0) return right.scale((step - 1) * strength);
        return new Vec3(0, (step - 2) * strength, 0);
    }

    static double clampToOne(double value) { return Math.clamp(value, 0.0, 1.0); }

    static Vec3 avoidWalls(Minecraft mc, Vec3 look, Vec3 camera) {
        BlockHitResult hit = raycast(mc, look, camera);
        Vec3 towardsCamera = camera.subtract(look);
        if (hit.getType() == HitResult.Type.MISS || towardsCamera.length() < 1e-6) return camera;
        return look.add(towardsCamera.scale(Math.max(0.8, hit.getLocation().distanceTo(look) - 0.35) / towardsCamera.length()));
    }
}
