package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What the leaps, dashes and slams share: who they're after, the way the boss is moved, its hits, and how it's all put back. */
abstract class LeapAct extends BossAct {
    static final int OFF = 0;
    static final int STILL = 1;
    static final int GROUND = 2;
    static final int SEEN = 3;
    private static final int GRACE = 1;
    private static final double SWEPT = 3.5;

    @Nullable
    Fighter target;
    Vec3 from = Vec3.ZERO;
    Vec3 to = Vec3.ZERO;
    @Nullable
    Shot shot;
    private final List<Shot> flying = new ArrayList<>();
    private final Vec3[] been = new Vec3[SEEN + 2];
    private int met;
    private boolean held;

    LeapAct(MegaFight fight, ZaMoves.Move move, double partner) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        action.damageScale = partner;
        target = fight.pickFocus();
    }

    abstract void begun();

    final void begin(int next) {
        phase = next;
        age = 0;
        from = boss.entity.position();
        RaidDenPlus.LOGGER.debug("Mega fight {}: {}, step {}", fight.tick, move.id(), next);
        begun();
    }

    @Override
    void drop() {
        stopShot();
        for (Shot s : flying) {
            s.spent = true;
        }
        flying.clear();
        boss.gone = false;
        boss.entity.setInvisible(false);
        boss.entity.noPhysics = false;
        fight.stepTo(boss, fight.inside(boss.entity.position(), boss.halfWidth()));
        boss.aloft = false;
        if (held) pose("", -1, 0, false);
        phase = OFF;
        age = 0;
        tell(OFF, boss.entity.position(), Vec3.ZERO, 0, 0, 0, 0);
    }

    @Nullable
    Vec3 where() {
        Vec3 at = target == null ? null : fight.standing(target);
        if (at != null) return at;
        target = fight.pickFocus();
        return target == null ? null : fight.standing(target);
    }

    int targetId() {
        ServerPlayer p = target == null ? null : fight.player(target);
        return p == null ? -1 : p.getId();
    }

    @Nullable
    Vec3 under() {
        Vec3 at = where();
        return at == null ? null : onFloor(at);
    }

    double within(Vec3 at, Vec3 way, double length) {
        return Mth.clamp(flat(at, edge(onFloor(at), way)) - 0.5, 0.5, length);
    }

    Vec3 onFloor(Vec3 at) {
        return fight.inside(at, 0.5);
    }

    Vec3 towards(Vec3 at, Vec3 goal, double most) {
        Vec3 off = new Vec3(goal.x - at.x, 0, goal.z - at.z);
        double far = off.length();
        return onFloor(far <= most ? goal : at.add(off.scale(most / far)));
    }

    static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    final boolean ready(@Nullable Vec3 to, double room, int most) {
        if (to == null || age >= most) return true;
        Vec3 spot = roomFrom(to, front() + room);
        boolean there = stepsTo(spot, to, 0.34);
        if (there) boss.stand(null, 0.1, fight.tick);
        boss.turnTo(to, 1.6f);
        return there && offBy(to) < 15;
    }

    static double eased(double k) {
        k = Mth.clamp(k, 0, 1);
        return k * k * (3 - 2 * k);
    }

    void fly(Vec3 at) {
        go(at, PoseType.FLY);
    }

    void go(Vec3 at, PoseType pose) {
        fight.stepTo(boss, at);
        boss.aloft = true;
        boss.entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), pose);
        boss.entity.getEntityData().set(PokemonEntity.getMOVING(), true);
    }

    void land(Vec3 at) {
        fight.stepTo(boss, new Vec3(at.x, fight.floor(at), at.z));
        boss.aloft = false;
    }

    Vec3 edge(Vec3 at, Vec3 along) {
        Vec3 middle = fight.wallCentre;
        double x = at.x - middle.x;
        double z = at.z - middle.z;
        double r = fight.wallRadius;
        double half = x * along.x + z * along.z;
        double far = -half + Math.sqrt(Math.max(0, half * half - x * x - z * z + r * r));
        return new Vec3(at.x + along.x * far, fight.floor(middle), at.z + along.z * far);
    }

    void hide(boolean on) {
        boss.gone = on;
        boss.entity.setInvisible(on);
    }

    static float yaw(Vec3 way) {
        return (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90f;
    }

    void stand(@Nullable Vec3 face) {
        boss.stand(face, 0.05, fight.tick);
    }

    void strike(Vec3 at, double radius, double trainer, int in, int ticks, int every) {
        stopShot();
        if (every <= 0) action.trainersHit.clear();
        ZaMoves.Attack attack = move.attacks().getFirst();
        shot = new Shot(action, attack, attack.bullets().getFirst(), at.add(0, 1, 0), Vec3.ZERO, fight.tick + in + ticks - 1, radius);
        shot.starts = fight.tick + in;
        shot.repeatEvery = every;
        shot.trainer = trainer;
        shot.grace = GRACE;
        fight.add(shot);
    }

    void sweep(double wide, double trainer, int longest) {
        strike(boss.entity.position(), wide, trainer, 0, longest, 0);
        Arrays.fill(been, boss.entity.position());
        met = 0;
        shot.where = box -> false;
    }

    void swept() {
        System.arraycopy(been, 0, been, 1, been.length - 1);
        been[0] = boss.entity.position();
        if (shot == null) return;
        Vec3 b = been[SEEN];
        Vec3 a = been[SEEN + 1];
        double wide = shot.fullRadius;
        shot.pos = a.add(0, 1, 0);
        shot.where = box -> along(a, b, box) <= wide && box.minY < b.y + SWEPT && box.maxY > b.y - 1;
    }

    boolean ranInto() {
        int now = action.trainersHit.size() + (shot == null ? 0 : shot.hit.size());
        boolean more = now > met;
        met = now;
        return more;
    }

    Shot thrown(Vec3 at, Vec3 velocity, double radius, double trainer, int ticks) {
        ZaMoves.Attack attack = move.attacks().getFirst();
        Shot s = new Shot(action, attack, attack.bullets().getFirst(), at, velocity, fight.tick + ticks, radius);
        s.pierce = true;
        s.trainer = trainer;
        s.grace = GRACE;
        flying.removeIf(o -> o.spent || fight.tick > o.until);
        flying.add(s);
        fight.add(s);
        fight.fx(MegaFightNet.FX_SHOT, action, s.id, at, velocity, radius, ticks, MegaFightNet.FX_FULL | MegaFightNet.FX_SECOND, 0);
        return s;
    }

    static double along(Vec3 a, Vec3 b, AABB box) {
        double x = (box.minX + box.maxX) / 2 - a.x;
        double z = (box.minZ + box.maxZ) / 2 - a.z;
        double wx = b.x - a.x;
        double wz = b.z - a.z;
        double long2 = wx * wx + wz * wz;
        double k = long2 < 1.0E-6 ? 0 : Mth.clamp((x * wx + z * wz) / long2, 0, 1);
        return Math.hypot(x - wx * k, z - wz * k) - Math.max(box.getXsize(), box.getZsize()) / 2;
    }

    void stopShot() {
        if (shot != null) shot.spent = true;
        shot = null;
    }

    MegaFightNet.Mark ring(Vec3 at, double radius, int age, int over) {
        return new MegaFightNet.Mark(action.id * 8 + MegaFightNet.MARK_RING, MegaFightNet.MARK_RING, (float) at.x, (float) fight.floor(at),
                (float) at.z, (float) radius, 0, 0, 0, over > 0 ? age : 0, over > 0 ? over : NEVER);
    }

    MegaFightNet.Mark lane(Vec3 at, Vec3 way, double length, double wide, int age, int over) {
        return lane(0, at, way, length, wide, age, over);
    }

    MegaFightNet.Mark lane(int which, Vec3 at, Vec3 way, double length, double wide, int age, int over) {
        return new MegaFightNet.Mark(action.id * 8 + (which == 0 ? MegaFightNet.MARK_LINE : 2 + which), MegaFightNet.MARK_LINE,
                (float) at.x, (float) onFloor(at.add(way.scale(length / 2))).y, (float) at.z, (float) wide, (float) way.x, (float) way.z,
                (float) length, over > 0 ? age : 0, over > 0 ? over : NEVER);
    }

    private static final int NEVER = 100000;

    void looks(boolean own, int target, Vec3 at, double radius, int ticks) {
        shows(MegaFightNet.FX_CHARGE, own, target, at, radius, ticks);
    }

    void puff(Vec3 at) {
        shows(MegaFightNet.FX_SHOT, true, 0, at.add(0, 0.5, 0), LITTLE, 6);
    }

    private static final double LITTLE = 1;

    void shows(int kind, boolean own, int target, Vec3 at, double radius, int ticks) {
        fight.fx(kind, action, target, at, Vec3.ZERO, radius, ticks,
                MegaFightNet.FX_FULL | (own ? MegaFightNet.FX_SECOND : 0) | (kind == MegaFightNet.FX_SHOT ? MegaFightNet.FX_AREA : 0), 0);
    }

    void sound(Vec3 at, SoundEvent sound) {
        MegaFightSounds.play(fight.level, at, sound, SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 1f);
    }

    void charges() {
        sound(boss.centre(), MegaFightSounds.charge(move, true));
    }

    void releases(Vec3 at) {
        sound(at, MegaFightSounds.release(move, true));
    }

    void says() {
        fight.log(boss,
                Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), MegaFight.moveName(move)),
                move);
    }

    void pose(String does, int instead, int ticks, boolean held) {
        this.held = held;
        fight.pose(boss, does.isEmpty() ? "" : move.id() + "_" + does, instead, ticks);
    }

    void plays() {
        MegaFight.animate(boss.entity, MegaFight.animations(move));
    }
}
