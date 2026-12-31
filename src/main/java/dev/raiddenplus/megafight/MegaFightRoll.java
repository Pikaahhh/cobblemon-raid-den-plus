package dev.raiddenplus.megafight;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Map;

public final class MegaFightRoll {
    private static final int SPIN_TICKS = MegaFight.ROLL_TICKS;

    private record Roll(int startTick, int ticks, float dx, float dz, boolean handsLanded) {}

    private static final Map<Integer, Roll> ROLLS = new HashMap<>();
    private static final Map<Integer, Integer> FELL_AT = new HashMap<>();
    private static final Map<Integer, Integer> GOT_UP_AT = new HashMap<>();

    private MegaFightRoll() {}

    static void start(Entity player, float dx, float dz, int ticks) {
        float length = Mth.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4f) return;
        GOT_UP_AT.remove(player.getId());
        ROLLS.put(player.getId(), new Roll(player.tickCount, Math.max(SPIN_TICKS, ticks), dx / length, dz / length, false));
        spawnDust(player);
    }

    static void fallOver(Entity player) {
        ROLLS.remove(player.getId());
        GOT_UP_AT.remove(player.getId());
        if (FELL_AT.putIfAbsent(player.getId(), player.tickCount) == null) spawnDust(player);
    }

    static void getUp(Entity player) {
        if (FELL_AT.remove(player.getId()) != null) GOT_UP_AT.put(player.getId(), player.tickCount);
    }

    public static boolean isDown(@Nullable Entity player) {
        return player != null && FELL_AT.containsKey(player.getId());
    }

    public static boolean isGettingUp(@Nullable Entity player) {
        double upSeconds = player == null ? -1 : getUpSeconds(player, 0);
        return upSeconds >= 0 && upSeconds < 0.5;
    }

    public static boolean isPosed(Entity player) {
        int id = player.getId();
        return ROLLS.containsKey(id) || FELL_AT.containsKey(id) || GOT_UP_AT.containsKey(id);
    }

    private static double getUpSeconds(Entity player, float partial) {
        double upSeconds = secondsSince(GOT_UP_AT, player, partial);
        return upSeconds < RollPose.GET_UP_SECONDS ? upSeconds : -1;
    }

    private static double secondsSince(Map<Integer, Integer> startTicks, Entity player, float partial) {
        Integer startTick = startTicks.get(player.getId());
        if (startTick == null) return -1;
        return Math.max(0, (player.tickCount - startTick + partial) / 20.0);
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        FELL_AT.keySet().removeIf(id -> mc.level.getEntity(id) == null);
        GOT_UP_AT.entrySet().removeIf(entry -> !(mc.level.getEntity(entry.getKey()) instanceof Entity player)
                || player.tickCount - entry.getValue() > RollPose.GET_UP_SECONDS * 20);
        ROLLS.entrySet().removeIf(entry -> {
            Entity player = mc.level.getEntity(entry.getKey());
            Roll roll = entry.getValue();
            if (player == null || player.tickCount - roll.startTick > roll.ticks || player.tickCount < roll.startTick) return true;
            if (!roll.handsLanded && player.tickCount - roll.startTick >= SPIN_TICKS * 0.52f) {
                spawnDust(player);
                entry.setValue(new Roll(roll.startTick, roll.ticks, roll.dx, roll.dz, true));
            }
            return false;
        });
    }

    static void clear() {
        ROLLS.clear();
        FELL_AT.clear();
        GOT_UP_AT.clear();
    }

    private static float getRollProgress(Entity player, float partial) {
        Roll roll = ROLLS.get(player.getId());
        if (roll == null) return -1;
        float progress = (player.tickCount - roll.startTick + partial) / SPIN_TICKS;
        if (progress < 0 || progress > 1) return -1;
        return progress;
    }

    private static float easeInAndOut(float progress) {
        float amount = Mth.clamp(Math.min(progress / 0.12f, (1 - progress) / 0.14f), 0, 1);
        return amount * amount * (3 - 2 * amount);
    }

    public static void rotateBody(LivingEntity player, float partial, PoseStack pose) {
        double downSeconds = secondsSince(FELL_AT, player, partial);
        double upSeconds = getUpSeconds(player, partial);
        if (downSeconds >= 0 || upSeconds >= 0) {
            double backOffset;
            double lift;
            if (upSeconds >= 0) {
                backOffset = 0.6 * (1 - Mth.smoothstep(Mth.clamp((upSeconds - 0.14) / 0.46, 0, 1)));
                lift = RollPose.getLift(RollPose.getGettingUp(upSeconds));
            } else {
                double fallProgress = Mth.clamp(downSeconds / 0.44, 0, 1);
                backOffset = 0.6 * (fallProgress * (2 - fallProgress));
                lift = RollPose.getLift(RollPose.getKnockedDown(downSeconds));
            }

            double yaw = Math.toRadians(Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
            pose.translate(Math.sin(yaw) * backOffset, lift - RollPose.getPivotHeight(), -Math.cos(yaw) * backOffset);
            return;
        }

        float progress = getRollProgress(player, partial);
        if (progress < 0) return;
        Roll roll = ROLLS.get(player.getId());
        double[] rollPose = RollPose.getRoll(progress);
        pose.translate(0, RollPose.getLift(rollPose), 0);
        pose.mulPose(new Quaternionf().rotateAxis((float) rollPose[RollPose.TURN], roll.dz, 0, -roll.dx));
        float bodyYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        float rollYaw = (float) Math.toDegrees(Math.atan2(-roll.dx, roll.dz));
        pose.mulPose(new Quaternionf().rotateY((float) Math.toRadians(Mth.wrapDegrees(bodyYaw - rollYaw) * easeInAndOut(progress))));
        pose.translate(0, -RollPose.getPivotHeight(), 0);
    }

    public static boolean poseLimbs(PlayerModel<?> model, Entity player, float partial) {
        double downSeconds = secondsSince(FELL_AT, player, partial);
        double upSeconds = getUpSeconds(player, partial);
        double[] rollPose;
        float amount;
        if (upSeconds >= 0) {
            rollPose = RollPose.getGettingUp(upSeconds);
            amount = (float) Math.min(1, (RollPose.GET_UP_SECONDS - upSeconds) / 0.2);
        } else if (downSeconds >= 0) {
            rollPose = RollPose.getKnockedDown(downSeconds);
            amount = (float) Math.min(1, downSeconds / 0.12);
        } else {
            float progress = getRollProgress(player, partial);
            if (progress < 0) return false;
            rollPose = RollPose.getRoll(progress);
            amount = easeInAndOut(progress);
        }

        model.body.xRot = Mth.lerp(amount, model.body.xRot, (float) rollPose[RollPose.CHEST]);
        model.body.yRot = Mth.lerp(amount, model.body.yRot, 0);
        model.head.xRot = Mth.lerp(amount, model.head.xRot, (float) (rollPose[RollPose.HEAD] + rollPose[RollPose.CHEST]));
        model.head.yRot = Mth.lerp(amount, model.head.yRot, 0);
        poseLimb(model.rightArm, amount, rollPose[RollPose.RIGHT_ARM], rollPose[RollPose.ARM_SPREAD]);
        poseLimb(model.leftArm, amount, rollPose[RollPose.LEFT_ARM], -rollPose[RollPose.ARM_SPREAD]);
        poseLimb(model.rightLeg, amount, rollPose[RollPose.RIGHT_LEG], 0);
        poseLimb(model.leftLeg, amount, rollPose[RollPose.LEFT_LEG], 0);
        model.rightLeg.y = model.leftLeg.y = Mth.lerp(amount, model.rightLeg.y, (float) RollPose.getHipY(rollPose));
        model.rightLeg.z = model.leftLeg.z = Mth.lerp(amount, model.rightLeg.z, (float) RollPose.getHipZ(rollPose));
        return true;
    }

    private static void poseLimb(ModelPart part, float amount, double xRot, double zRot) {
        part.xRot = Mth.lerp(amount, part.xRot, (float) xRot);
        part.yRot = Mth.lerp(amount, part.yRot, 0);
        part.zRot = Mth.lerp(amount, part.zRot, (float) zRot);
    }

    private static void spawnDust(Entity player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 pos = player.position();
        BlockState ground = mc.level.getBlockState(BlockPos.containing(pos.x, pos.y - 0.2, pos.z));
        RandomSource random = mc.level.random;
        for (int i = 0; i < 10 && !ground.isAir(); i++) {
            mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), pos.x + randomOffset(random, 0.8), pos.y + 0.05,
                    pos.z + randomOffset(random, 0.8), randomOffset(random, 0.2), 0.15, randomOffset(random, 0.2));
        }
        for (int i = 0; i < 3; i++) {
            mc.level.addParticle(ParticleTypes.POOF, pos.x + randomOffset(random, 0.6), pos.y + 0.1, pos.z + randomOffset(random, 0.6),
                    randomOffset(random, 0.05), 0.02, randomOffset(random, 0.05));
        }
    }

    private static double randomOffset(RandomSource random, double width) {
        return (random.nextDouble() - 0.5) * width;
    }
}
