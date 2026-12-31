package dev.raiddenplus.compat;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.arena.ArenaCamera;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.megafight.*;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

// The camera while you're picking moves in a raid battle
public final class RaidBattleCamera {
    private static final double MAX_TURN_TO_CAMERA = 25;
    private static final double MIN_TURN_DISTANCE = 3;
    private static final double MAX_TURN_DISTANCE = 64;
    private static final double FOLLOW_DISTANCE = 0.75;

    private static @Nullable CameraType previousCameraType;

    static int lastBossId = -1;
    private static int ownId;
    static boolean isFilming;
    static @Nullable SvRaidIntroClient.Rig lastRig;
    static @Nullable SvRaidIntroClient.Rig easeFrom;
    private static @Nullable Vec3 ownSpot;
    private static @Nullable Vec3 bossSpot;
    private static long lastRigAt;
    static long ownSince;
    private static long movedSince;
    static BattleFraming.@Nullable Camera framing;
    private static final SvRaidIntroClient.Ally[] ALLIES = new SvRaidIntroClient.Ally[4];

    private RaidBattleCamera() {}

    static void turnTo(LivingEntity entity, float yaw) {
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.setYHeadRot(yaw);
        entity.yHeadRotO = yaw;
        entity.setYBodyRot(yaw);
        entity.yBodyRotO = yaw;
    }

    // Raiders look at the boss so you'd only see their backs if we didn't turn them a bit
    static void turnToCamera(Minecraft mc) {
        if (mc.level == null || !SvRaidIntroClient.isBattleCameraOn()) return;

        PokemonEntity boss = findBattleBoss(mc);
        if (boss == null) return;
        Vec3 camera = lastRig != null ? lastRig.camera() : mc.gameRenderer.getMainCamera().getPosition();
        for (PokemonEntity entity : mc.level.getEntitiesOfClass(PokemonEntity.class,
                boss.getBoundingBox().inflate(MAX_TURN_DISTANCE, 16, MAX_TURN_DISTANCE))) {
            double distance = Math.hypot(entity.getX() - boss.getX(), entity.getZ() - boss.getZ());
            if (entity == boss || entity.isRemoved() || distance < MIN_TURN_DISTANCE || distance > MAX_TURN_DISTANCE) continue;
            float yaw = SvRaidIntro.getYawTowards(entity.position(), boss.position());
            float cameraAngle = Mth.wrapDegrees(SvRaidIntro.getYawTowards(entity.position(), camera) - yaw);
            yaw += (float) Math.copySign(Math.min(SvRaidDensClient.isMax() ? 0 : MAX_TURN_TO_CAMERA, Math.abs(cameraAngle)), cameraAngle);
            Vec3 battleFacing = ArenaCamera.getRaidFacing(entity.getId());
            turnTo(entity, battleFacing == null ? yaw : SvRaidIntro.getYawTowards(entity.position(), entity.position().add(battleFacing)));
        }
    }

    private static @Nullable PokemonEntity findBattleBoss(Minecraft mc) {
        if (mc.level.getEntity(lastBossId) instanceof PokemonEntity pokemon && !pokemon.isRemoved() && pokemon.getOwnerUUID() == null) {
            return pokemon;
        }
        Vec3 spot = SvRaidDensClient.getBossPos();
        if (spot == null) return null;
        PokemonEntity boss = null;
        for (PokemonEntity entity : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(spot, spot).inflate(6, 4, 6))) {
            if (entity.getOwnerUUID() != null) continue;
            if (boss == null || entity.getPokemon().getAspects().stream().anyMatch(aspect -> aspect.startsWith("msd:tera_"))) boss = entity;
        }
        if (boss != null) lastBossId = boss.getId();
        return boss;
    }

    static void useThirdPerson(Minecraft mc) {
        if (previousCameraType != null || !mc.options.getCameraType().isFirstPerson()) return;
        previousCameraType = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    static void restoreCamera(Minecraft mc) {
        if (previousCameraType == null || SvRaidIntroClient.intro != null || SvRaidIntroClient.isBattleCameraOn()) return;
        mc.options.setCameraType(previousCameraType);
        previousCameraType = null;
    }

    static @Nullable PokemonEntity findOwnPokemon(Minecraft mc) {
        return mc.level.getEntitiesOfClass(PokemonEntity.class, mc.player.getBoundingBox().inflate(20, 6, 20)).stream()
                .filter(entity -> mc.player.getUUID().equals(entity.getOwnerUUID()) && entity.isBattling() && !entity.isRemoved())
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(mc.player))).orElse(null);
    }

    static double getBattleLens() {
        if (RaidCamClient.getLens() > 0) return RaidCamClient.getLens();
        if (!SvRaidDensClient.isMax()) return BattleFraming.FOV;
        return MaxWaitCams.getLens() > 0 ? MaxWaitCams.getLens() : BattleFraming.MAX_RAID_FOV;
    }

    static @Nullable SvRaidIntroClient.Rig updateBattleRig(Minecraft mc, float partialTick) {
        boolean isMaxRaid = SvRaidDensClient.isMax();
        Vec3 spot = MegaDuelClient.isActive() ? MegaDuelClient.getBossPos() : SvRaidDensClient.getBossPos();
        if (spot == null) return null;

        PokemonEntity boss = findBattleBoss(mc);
        if (boss != null) spot = boss.getPosition(partialTick);
        long now = System.nanoTime();
        if (now - lastRigAt > 1_000_000_000L) forgetLastBattle();
        lastRigAt = now;
        PokemonEntity own = findOwnPokemon(mc);
        if (own == null) {
            RaidClearView.keepHiding();
            return lastRig;
        }

        boolean hasMoved = followPokemon(own, own.getPosition(partialTick), spot, now);
        if (isMaxRaid) {
            Vec3[] waitCamera = MaxWaitCams.getView(mc, bossSpot, SvRaidIntroClient.arcForward, boss, own);
            if (waitCamera != null) return lastRig = new SvRaidIntroClient.Rig(waitCamera[0], waitCamera[1]);
        }
        Vec3 forward = new Vec3(bossSpot.x - ownSpot.x, 0, bossSpot.z - ownSpot.z);
        double gap = forward.length();
        forward = gap < 1e-6 ? new Vec3(0, 0, -1) : forward.scale(1 / gap);
        SvRaidIntroClient.BattleScene scene = new SvRaidIntroClient.BattleScene(mc, own, boss, ownSpot, bossSpot, forward,
                SvRaidIntro.rightOf(forward), gap, Math.max(0.5, SvRaidIntroClient.getDrawnHeight(own)),
                boss != null ? Math.max(0.8, SvRaidIntroClient.getDrawnHeight(boss)) : 2);
        scene.updateFraming(hasMoved, now);
        return scene.placeCamera(now);
    }

    private static void forgetLastBattle() {
        ownSpot = null;
        framing = null;
        easeFrom = null;
        Arrays.fill(ALLIES, null);
        MaxWaitCams.reset();
    }

    // The camera would never sit still if it followed every step so it waits until they've stayed somewhere new
    private static boolean followPokemon(PokemonEntity own, Vec3 ownPos, Vec3 bossPos, long now) {
        boolean shouldFollow = ownSpot == null || ownId != own.getId();
        if (shouldFollow) {
            ownId = own.getId();
            ownSince = now;
        } else {
            boolean isSettling = now - ownSince < SvRaidIntroClient.SETTLE_SECONDS * 1e9;
            double maxDistance = isSettling ? 0.2 : FOLLOW_DISTANCE;
            if (ownPos.distanceTo(ownSpot) <= maxDistance && bossPos.distanceTo(bossSpot) <= maxDistance) movedSince = now;
            if (isSettling) shouldFollow = movedSince != now;
            else shouldFollow = now - movedSince > SvRaidIntroClient.FOLLOW_AFTER_SECONDS * 1e9;
        }

        if (shouldFollow) {
            ownSpot = ownPos;
            bossSpot = bossPos;
            movedSince = now;
        }
        return shouldFollow;
    }

    static List<BattleFraming.Person> findObstacles(Minecraft mc, Vec3 spot, Vec3 ownPos, Vec3 forward, Vec3 right,
            @Nullable PokemonEntity boss, PokemonEntity own) {
        boolean isDuel = MegaDuelClient.isActive();
        List<BattleFraming.Person> obstacles = new ArrayList<>();
        Vec3[] places = new Vec3[4];
        int ownOrder = 0;
        for (int order = 0; order < 4; order++) {
            places[order] = IntroCamera.getArcSpot(new Vec3(spot.x, ownPos.y, spot.z), SvRaidIntroClient.arcForward,
                    SvRaidIntro.ARC_RADIUS * SvRaidIntroClient.arcScale + SvRaidIntroClient.extraDistance, order);
            if (places[order].distanceToSqr(ownPos) < places[ownOrder].distanceToSqr(ownPos)) ownOrder = order;
        }

        for (int order = 0; order < 4; order++) {
            if (order == ownOrder) continue;
            Vec3 place = places[order];
            PokemonEntity allyPokemon = mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(place, place).inflate(6, 4, 6)).stream()
                    .filter(entity -> entity != own && !entity.isRemoved() && (boss == null || entity.getId() != boss.getId()))
                    .min(Comparator.comparingDouble(entity -> entity.position().distanceToSqr(place))).orElse(null);
            if (allyPokemon != null) {
                double[] size;
                if (isDuel) {
                    size = MegaDuelClient.getDrawnSize(allyPokemon);
                } else {
                    size = new double[]{Math.max(0.5, SvRaidIntroClient.getDrawnHeight(allyPokemon)),
                            Math.max(0.6, SvRaidIntroClient.getDrawnWidth(allyPokemon))};
                }
                ALLIES[order] = new SvRaidIntroClient.Ally(allyPokemon.position(), size[0], size[1]);
            }
            if (ALLIES[order] == null && isDuel) continue;
            // Leave room for Pokemon that haven't been sent out yet
            SvRaidIntroClient.Ally ally;
            if (ALLIES[order] != null) ally = ALLIES[order];
            else ally = new SvRaidIntroClient.Ally(place, 1.2, 1.0);
            Vec3 offset = getOffset(ally.pos(), ownPos, forward, right);
            obstacles.add(new BattleFraming.Person(roundToHalf(offset.x), roundToHalf(offset.z), ally.height(), ally.width(),
                    BattleFraming.Kind.POKEMON));
        }

        for (Entity entity : mc.level.getEntities((Entity) null, new AABB(spot, spot).inflate(24, 6, 24),
                entity -> entity instanceof Player || entity instanceof HelperNpc)) {
            Vec3 offset = getOffset(entity.position(), ownPos, forward, right);
            obstacles.add(new BattleFraming.Person(roundToHalf(offset.x), roundToHalf(offset.z), 1.8, 0.7,
                    entity == mc.player ? BattleFraming.Kind.YOU : BattleFraming.Kind.TRAINER));
        }
        return obstacles;
    }

    private static double roundToHalf(double value) { return Math.round(value * 2) / 2.0; }

    private static Vec3 getOffset(Vec3 pos, Vec3 origin, Vec3 forward, Vec3 right) {
        Vec3 offset = pos.subtract(origin);
        return new Vec3(offset.dot(right), 0, -offset.dot(forward));
    }

    static List<Vec3> findTrainers(Minecraft mc, Vec3 ownPos, Vec3 forward, Vec3 right) {
        List<Vec3> offsets = new ArrayList<>();
        offsets.add(getOffset(mc.player.position(), ownPos, forward, right));
        for (LivingEntity entity : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(24, 6, 24))) {
            if (entity != mc.player && !(entity instanceof PokemonEntity) && !(entity instanceof ArmorStand)) {
                offsets.add(getOffset(entity.position(), ownPos, forward, right));
            }
        }
        return offsets;
    }

    public static @Nullable SvRaidIntroClient.View getBattleView(float partialTick) {
        if (!SvRaidIntroClient.isBattleCameraOn()) {
            ArenaCamera.stopRaidCamera();
            RaidCamClient.reset();
            return null;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean wasShowing = ArenaCamera.isRaidCameraOn();
        ArenaCamera.View transform = ArenaCamera.getRaidView(findBattleBoss(mc));
        if (transform != null) {
            RaidCamClient.yieldTo("a transformation");
            isFilming = false;
            useThirdPerson(mc);
            return new SvRaidIntroClient.View(transform.position(), transform.yaw(), transform.pitch());
        }

        if (wasShowing) turnToCamera(mc);
        SvRaidIntroClient.View view = RaidCamClient.getView(mc, findBattleBoss(mc));
        if (view == null) {
            SvRaidIntroClient.Rig rig = updateBattleRig(mc, partialTick);
            if (rig != null) view = IntroCamera.toView(rig.camera(), rig.look());
        }

        isFilming = view != null;
        if (isFilming) useThirdPerson(mc);
        return view;
    }
}
