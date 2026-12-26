package dev.raiddenplus.megafight;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Map;

/** The trainer's dodge roll as everyone sees it: a leap and a roll out of it. */
public final class MegaFightRoll {
    static final int SPIN_TICKS = MegaFight.ROLL_TICKS;
    private static final float IN = 0.12f;
    private static final float OUT = 0.14f;
    private static final float HANDS = 0.52f;
    static final int DUST_BITS = 10;
    static final int DUST_POOFS = 3;

    private record Roll(int startTick, int ticks, float dx, float dz, boolean landed) {
    }

    private static final Map<Integer, Roll> ROLLS = new HashMap<>();
    private static final Map<Integer, Integer> DOWN = new HashMap<>();
    private static final Map<Integer, Integer> UP = new HashMap<>();

    private MegaFightRoll() {
    }

    static void start(Entity player, float dx, float dz, int ticks) {
        float len = Mth.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-4f) return;
        UP.remove(player.getId());
        ROLLS.put(player.getId(), new Roll(player.tickCount, Math.max(SPIN_TICKS, ticks), dx / len, dz / len, false));
        dust(player);
    }

    private static final double FELL_BACK = 0.6;
    private static final double FELL_IN = 0.44;

    static void down(Entity player) {
        ROLLS.remove(player.getId());
        UP.remove(player.getId());
        if (DOWN.putIfAbsent(player.getId(), player.tickCount) == null) dust(player);
    }

    static void up(Entity player) {
        if (DOWN.remove(player.getId()) != null) UP.put(player.getId(), player.tickCount);
    }

    public static boolean isDown(Entity player) {
        return player != null && DOWN.containsKey(player.getId());
    }

    private static double fell(Entity player, float partial) {
        return since(DOWN, player, partial);
    }

    private static double rising(Entity player, float partial) {
        double t = since(UP, player, partial);
        return t < RollPose.UP_TIME ? t : -1;
    }

    private static double since(Map<Integer, Integer> of, Entity player, float partial) {
        Integer at = of.get(player.getId());
        return at == null ? -1 : Math.max(0, (player.tickCount - at + partial) / 20.0);
    }

    public static boolean gettingUp(Entity player) {
        double t = player == null ? -1 : rising(player, 0);
        return t >= 0 && t < 0.5;
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) DOWN.keySet().removeIf(id -> mc.level.getEntity(id) == null);
        if (mc.level != null) {
            UP.entrySet()
                    .removeIf(e -> !(mc.level.getEntity(e.getKey()) instanceof Entity p)
                            || p.tickCount - e.getValue() > RollPose.UP_TIME * 20);
        }
        if (ROLLS.isEmpty() || mc.level == null) return;
        ROLLS.entrySet().removeIf(e -> {
            Entity p = mc.level.getEntity(e.getKey());
            Roll r = e.getValue();
            if (p == null || p.tickCount - r.startTick > r.ticks || p.tickCount < r.startTick) return true;
            if (!r.landed && p.tickCount - r.startTick >= SPIN_TICKS * HANDS) {
                dust(p);
                e.setValue(new Roll(r.startTick, r.ticks, r.dx, r.dz, true));
            }
            return false;
        });
    }

    static void clear() {
        ROLLS.clear();
        DOWN.clear();
        UP.clear();
    }

    private static float turn(Entity player, float partial) {
        Roll r = ROLLS.get(player.getId());
        if (r == null) return -1;
        float t = (player.tickCount - r.startTick + partial) / SPIN_TICKS;
        return t < 0 || t > 1 ? -1 : t;
    }

    public static boolean rolling(Entity player) {
        return ROLLS.containsKey(player.getId()) || UP.containsKey(player.getId()) || isDown(player);
    }

    private static float over(float t) {
        float k = Mth.clamp(Math.min(t / IN, (1 - t) / OUT), 0, 1);
        return k * k * (3 - 2 * k);
    }

    public static void spin(LivingEntity player, float partial, PoseStack pose) {
        double since = fell(player, partial);
        double up = rising(player, partial);
        if (since >= 0 || up >= 0) {
            double k = up >= 0 ? 1 - Mth.smoothstep(Mth.clamp((up - 0.14) / 0.46, 0, 1)) : Mth.clamp(since / FELL_IN, 0, 1);
            double back = FELL_BACK * (up >= 0 ? k : k * (2 - k));
            double yaw = Math.toRadians(Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
            pose.translate(Math.sin(yaw) * back, RollPose.height(up >= 0 ? RollPose.up(up) : RollPose.down(since)) - RollPose.pivot(),
                    -Math.cos(yaw) * back);
            return;
        }
        float t = turn(player, partial);
        if (t < 0) return;
        Roll r = ROLLS.get(player.getId());
        double[] p = RollPose.at(t);
        pose.translate(0, RollPose.height(p), 0);
        pose.mulPose(new Quaternionf().rotateAxis((float) p[RollPose.TURN], r.dz, 0, -r.dx));
        float faces = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
        float goes = (float) Math.toDegrees(Math.atan2(-r.dx, r.dz));
        pose.mulPose(new Quaternionf().rotateY((float) Math.toRadians(Mth.wrapDegrees(faces - goes) * over(t))));
        pose.translate(0, -RollPose.pivot(), 0);
    }

    public static boolean tuck(PlayerModel<?> m, Entity player, float partial) {
        double since = fell(player, partial);
        double up = rising(player, partial);
        float t = since >= 0 || up >= 0 ? 0 : turn(player, partial);
        if (t < 0) return false;
        double[] p = up >= 0 ? RollPose.up(up) : since >= 0 ? RollPose.down(since) : RollPose.at(t);
        float k = up >= 0 ? (float) Math.min(1, (RollPose.UP_TIME - up) / 0.2) : since >= 0 ? (float) Math.min(1, since / 0.12) : over(t);
        m.body.xRot = Mth.lerp(k, m.body.xRot, (float) p[RollPose.CHEST]);
        m.body.yRot = Mth.lerp(k, m.body.yRot, 0);
        m.head.xRot = Mth.lerp(k, m.head.xRot, (float) (p[RollPose.HEAD] + p[RollPose.CHEST]));
        m.head.yRot = Mth.lerp(k, m.head.yRot, 0);
        limb(m.rightArm, k, p[RollPose.ARM_R], p[RollPose.SPREAD]);
        limb(m.leftArm, k, p[RollPose.ARM_L], -p[RollPose.SPREAD]);
        limb(m.rightLeg, k, p[RollPose.LEG_R], 0);
        limb(m.leftLeg, k, p[RollPose.LEG_L], 0);
        m.rightLeg.y = m.leftLeg.y = Mth.lerp(k, m.rightLeg.y, (float) RollPose.hipY(p));
        m.rightLeg.z = m.leftLeg.z = Mth.lerp(k, m.rightLeg.z, (float) RollPose.hipZ(p));
        return true;
    }

    private static void limb(ModelPart part, float k, double x, double z) {
        part.xRot = Mth.lerp(k, part.xRot, (float) x);
        part.yRot = Mth.lerp(k, part.yRot, 0);
        part.zRot = Mth.lerp(k, part.zRot, (float) z);
    }

    private static void dust(Entity player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 at = player.position();
        BlockState under = mc.level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
        var random = mc.level.random;
        if (!under.isAir()) {
            for (int i = 0; i < DUST_BITS; i++) {
                mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, under), at.x + (random.nextDouble() - 0.5) * 0.8,
                        at.y + 0.05, at.z + (random.nextDouble() - 0.5) * 0.8, (random.nextDouble() - 0.5) * 0.2, 0.15,
                        (random.nextDouble() - 0.5) * 0.2);
            }
        }
        for (int i = 0; i < DUST_POOFS; i++) {
            mc.level.addParticle(ParticleTypes.POOF, at.x + (random.nextDouble() - 0.5) * 0.6, at.y + 0.1,
                    at.z + (random.nextDouble() - 0.5) * 0.6, (random.nextDouble() - 0.5) * 0.05, 0.02, (random.nextDouble() - 0.5) * 0.05);
        }
    }
}
