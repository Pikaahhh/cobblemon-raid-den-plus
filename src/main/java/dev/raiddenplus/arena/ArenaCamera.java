package dev.raiddenplus.arena;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.entity.npc.NPCEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import dev.raiddenplus.compat.RaidCamClient;
import dev.raiddenplus.look.CutsceneFov;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import static dev.raiddenplus.battleanim.Motion.smooth;

/** The camera for transformation sequences in raid dens. */
public final class ArenaCamera {
    public record View(Vec3 position, float yaw, float pitch, double fov) {
    }

    private static @Nullable View last;
    private static @Nullable ShowShot showShot;
    private static boolean wasShowing;

    private ArenaCamera() {
    }

    static void register() {
        CutsceneFov.register("arena camera", CutsceneFov.ORDER_OTHER - 4, game -> last == null ? CutsceneFov.OFF : last.fov);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> reset());
    }

    private static void reset() {
        last = null;
        showShot = null;
        wasShowing = false;
        raidOn = false;
        raidFace = null;
    }

    private static Vec3 shoulder(LivingEntity me, Vec3 at, double back, double aside, double up) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = me.getEyePosition();
        Vec3 dir = at.subtract(eye).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-6 ? Vec3.directionFromRotation(0, me.getYRot()) : dir.normalize();
        Vec3 right = new Vec3(-dir.z, 0, dir.x);
        Vec3 want = eye.add(dir.scale(-back)).add(right.scale(aside)).add(0, up, 0);
        if (mc.level == null) return eye;
        var hit = mc.level.clip(new ClipContext(eye, want, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return want;
        double len = eye.distanceTo(want);
        double d = Math.max(0, eye.distanceTo(hit.getLocation()) - SAFE_SHORT);
        return len < 1e-6 ? eye : eye.lerp(want, d / len);
    }

    private static final double SAFE_SHORT = 0.35;

    private record Scene(Player me, LivingEntity foe, @Nullable PokemonEntity own, List<Entity> others, List<PokemonEntity> ownMons,
            List<PokemonEntity> foeMons) {
        List<PokemonEntity> mons() {
            List<PokemonEntity> all = new ArrayList<>(ownMons);
            all.addAll(foeMons);
            return all;
        }
    }

    private static boolean raidOn;

    private static int raidToken = -1;
    private static int raidFailed = -1;
    private static int raidMon = -1;

    private static String raidShot = "";

    private static @Nullable Vec3 raidFace;

    public static @Nullable View raidView(@Nullable PokemonEntity boss) {
        ArenaShow.Show s = ArenaShow.current();
        Minecraft mc = Minecraft.getInstance();
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        String not = s == null ? "over"
                : mc.level == null || mc.player == null || battle == null ? "no battle"
                        : s.trainer != mc.player.getId() && !RaidCamClient.films(s.trainer) || s.token == raidFailed ? "not shown"
                                : boss == null || boss.isRemoved() ? "the boss is gone"
                                        : !(mc.level.getEntity(s.pokemon) instanceof PokemonEntity p) || p.isRemoved() || p.isDeadOrDying()
                                                ? "the Pokémon is gone"
                                                : null;
        if (not != null) {
            raidBack(not);
            return null;
        }
        PokemonEntity mon = (PokemonEntity) mc.level.getEntity(s.pokemon);
        View v = null;
        try {
            List<PokemonEntity> ours = new ArrayList<>(List.of(mon));
            List<Entity> trainers = new ArrayList<>();
            for (Entity e : mc.level.getEntities(mc.player, boss.getBoundingBox().inflate(30, 10, 30))) {
                if (e == boss || e == mon || e.isRemoved()) continue;
                if (e instanceof PokemonEntity p) {
                    ours.add(p);
                } else if (e instanceof Player || e instanceof NPCEntity) {
                    trainers.add(e);
                }
            }
            v = transformShot(new Scene(mc.player, boss, mon, trainers, ours, List.of(boss)));
        } catch (RuntimeException e) {
            raidFailed = s.token;
            RaidDenPlus.LOGGER.error("The transformation camera failed and is off for this sequence", e);
        }
        if (v == null) {
            raidBack("no shot");
            return null;
        }
        if (!raidOn || raidToken != s.token) {
            raidOn = true;
            raidToken = s.token;
            raidMon = mon.getId();
            raidShot = "";
            RaidDenPlus.LOGGER.debug("Transformation camera on ({} of {})", ArenaTransform.name(s.kind),
                    mon.getPokemon().getSpecies().getName());
            Entity trainer = mc.level.getEntity(s.trainer);
            RaidDenPlus.LOGGER.debug("Showing {}'s {} of {}",
                    trainer == mc.player ? "this player" : trainer == null ? "someone" : trainer.getName().getString(),
                    ArenaTransform.name(s.kind), mon.getPokemon().getSpecies().getName());
        }
        ShowShot p = showShot;
        raidFace = null;
        if (p != null && p.wide != null) {
            Vec3 toBoss = new Vec3(boss.getX() - p.monAt.x, 0, boss.getZ() - p.monAt.z);
            Vec3 toCam = new Vec3(p.wide.x - p.monAt.x, 0, p.wide.z - p.monAt.z);
            if (toBoss.lengthSqr() > 1e-4 && toCam.lengthSqr() > 1e-4
                    && toBoss.normalize().dot(toCam.normalize()) > Math.cos(Math.toRadians(RAID_TURN)))
                raidFace = toCam.normalize();
        }
        String now = p != null && v.position.distanceToSqr(mc.player.position()) < 4.5 * 4.5 ? "close on the trainer"
                : "the effect on the Pokémon";
        if (!now.equals(raidShot)) {
            raidShot = now;
            RaidDenPlus.LOGGER.debug("Transformation camera shot: {} ({} {} {}, fov {})", now, f1(v.position.x), f1(v.position.y),
                    f1(v.position.z), Math.round(v.fov));
        }
        last = v;
        return v;
    }

    public static void raidBack(String why) {
        if (!raidOn) return;
        raidOn = false;
        last = null;
        showShot = null;
        wasShowing = false;
        raidFace = null;
        RaidDenPlus.LOGGER.debug("Transformation camera off ({})", why);
    }

    public static boolean raidOn() {
        return raidOn;
    }

    public static @Nullable Vec3 raidFacing(int id) {
        return raidOn && id == raidMon ? raidFace : null;
    }

    public static boolean transforming(int trainer) {
        ArenaShow.Show s = ArenaShow.current();
        return s != null && s.trainer == trainer;
    }

    public static boolean portraitClear(LivingEntity of, Vec3 cam, Vec3 at, double fov) {
        Vec3 head = of.position().add(0, 1.6, 0);
        Vec3 chest = of.position().add(0, 1.1, 0);
        if (solidNear(cam, CLEARANCE) || !sightClear(cam, head)) return false;
        View v = look(cam, at, fov);
        double far = cam.distanceTo(chest);
        for (Entity e : of.level()
                .getEntities(of, of.getBoundingBox().inflate(24, 8, 24),
                        e -> e instanceof PokemonEntity || e instanceof Player || e instanceof NPCEntity)) {
            if (e.isInvisible() || e.isRemoved()) continue;
            if (e.getBoundingBox().inflate(0.4).contains(cam) || hides(cam, head, e.position(), e.getBbHeight(), e.getBbWidth())
                    || hides(cam, chest, e.position(), e.getBbHeight(), e.getBbWidth()))
                return false;
            if (taken(v, e.getBoundingBox()) > (cam.distanceTo(e.getBoundingBox().getCenter()) < far ? 0.12 : 0.75)) return false;
        }
        return true;
    }

    public static boolean portraitOpen(LivingEntity of, Vec3 cam) {
        Vec3 head = of.position().add(0, 1.6, 0);
        Vec3 chest = of.position().add(0, 1.1, 0);
        if (solidNear(cam, CLEARANCE) || !sightClear(cam, head)) return false;
        for (Entity e : of.level()
                .getEntities(of, of.getBoundingBox().inflate(24, 8, 24),
                        e -> e instanceof PokemonEntity || e instanceof Player || e instanceof NPCEntity)) {
            if (e.isInvisible() || e.isRemoved()) continue;
            if (e.getBoundingBox().inflate(0.4).contains(cam) || hides(cam, head, e.position(), e.getBbHeight(), e.getBbWidth())
                    || hides(cam, chest, e.position(), e.getBbHeight(), e.getBbWidth()))
                return false;
        }
        return true;
    }

    public static Vec3 pulled(Vec3 from, Vec3 want) {
        return pulledIn(from, want);
    }

    private static final double RAID_TURN = 62;

    private static final double[] RAID_SHARES = {1.0, 0.9, 0.8, 0.7, 0.6, 0.5, 0.4, 0.3, 0.2};

    private static final double RAID_FAR = 12.5;
    private static final double RAID_OUT = 26;
    private static final double RAID_HIGH = 14;

    private static final double[][] RAID_PASSES = {{0.12, 0.45, 0.5}, {0.3, 0.75, 0.0}};

    private static List<Entity> raidBodies(Scene scene, @Nullable Entity but) {
        List<Entity> all = new ArrayList<>(scene.mons());
        all.add(scene.me);
        all.addAll(scene.others);
        all.remove(but);
        return all;
    }

    private static boolean raidSees(Scene scene, Vec3 cam, Vec3 point, Entity of) {
        for (Entity e : raidBodies(scene, of)) {
            if (hides(cam, point, e.position(), e.getBbHeight(), e.getBbWidth())) return false;
        }
        return true;
    }

    private static boolean raidFilled(Scene scene, View v, Entity of, Vec3 ofAt, double[] pass) {
        double far = v.position.distanceTo(ofAt);
        for (Entity e : raidBodies(scene, of)) {
            if (taken(v, e.getBoundingBox()) > (v.position.distanceTo(e.position()) < far ? pass[0] : pass[1])) return true;
        }
        return false;
    }

    private static double taken(View v, AABB box) {
        Vec3 look = Vec3.directionFromRotation(v.pitch, v.yaw);
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look);
        double tanV = Math.tan(Math.toRadians(v.fov) * 0.5);
        double tanH = tanV * aspect();
        double x0 = 9e9;
        double x1 = -9e9;
        double y0 = 9e9;
        double y1 = -9e9;
        for (int i = 0; i < 8; i++) {
            Vec3 to = new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ)
                    .subtract(v.position);
            double f = to.dot(look);
            if (f < 0.05) continue;
            x0 = Math.min(x0, to.dot(right) / f / tanH);
            x1 = Math.max(x1, to.dot(right) / f / tanH);
            y0 = Math.min(y0, to.dot(up) / f / tanV);
            y1 = Math.max(y1, to.dot(up) / f / tanV);
        }
        if (x1 < -1 || x0 > 1 || y1 < -1 || y0 > 1) return 0;
        return Math.max(Math.min(1, y1) - Math.max(-1, y0), Math.min(1, x1) - Math.max(-1, x0)) / 2;
    }

    private static final double CLEARANCE = 0.25;
    private static final double ON_SCREEN = 0.8;

    private static double aspect() {
        var w = Minecraft.getInstance().getWindow();
        return w.getScreenHeight() > 0 ? (double) w.getScreenWidth() / w.getScreenHeight() : 16.0 / 9.0;
    }

    private static boolean onScreen(View v, Vec3 point) {
        return onScreen(v, point, ON_SCREEN);
    }

    private static boolean onScreen(View v, Vec3 point, double inner) {
        Vec3 look = Vec3.directionFromRotation(v.pitch, v.yaw);
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look);
        double tanV = Math.tan(Math.toRadians(v.fov) * 0.5) * inner;
        double tanH = tanV * aspect();
        Vec3 to = point.subtract(v.position);
        double f = to.dot(look);
        return f > 0.1 && Math.abs(to.dot(right)) <= f * tanH && Math.abs(to.dot(up)) <= f * tanV;
    }

    private static boolean solidNear(Vec3 c, double r) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return true;
        AABB box = new AABB(c, c).inflate(r);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            var state = mc.level.getBlockState(pos);
            if (state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE) continue;
            for (AABB part : state.getCollisionShape(mc.level, pos).toAabbs()) {
                if (part.move(pos).intersects(box)) return true;
            }
        }
        return false;
    }

    private static boolean sightClear(Vec3 from, Vec3 to) {
        double len = from.distanceTo(to);
        for (double d = 0.25; d < len - 0.5; d += 0.25) {
            if (solidNear(from.lerp(to, d / len), 0.0)) return false;
        }
        return true;
    }

    private static double smoother(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * x * (x * (6 * x - 15) + 10);
    }

    private record ShowShot(int token, Vec3 closeFrom, Vec3 closeTo, Vec3 closeAt, @Nullable Vec3 wide, double wideFov, Vec3 base,
            Vec3 monAt, double monHeight, Vec3[] extra, @Nullable Vec3 behind) {
    }

    private static final double DYNAMAX_GROW = 4.0;

    private static final double[][] CLOSE = {{2.0, 2.0, 2.6, 2.6}, {1.4, 2.4, 1.9, 3.0}};

    private static final double CLOSE_AT = 1.95;
    private static final double CLOSE_Y = 1.6;
    private static final double CLOSE_FOV = 54;
    private static final double CLOSE_FOV_IN = 50;

    private static final double VFX_ROOM = 1.1;

    private static final double[] FRONT_DIST = {4, 5, 6, 7, 8, 9, 10, 12, 14, 16, 18, 21, 24, 28, 33, 39, 46};

    private static final double FRONT_ASIDE = 0.12;

    private static @Nullable View transformShot(Scene scene) {
        ArenaShow.update();
        ArenaShow.Show s = ArenaShow.current();
        if (s == null) {
            if (wasShowing) {
                wasShowing = false;
                RaidDenPlus.LOGGER.debug("Transformation sequence over");
            }
            showShot = null;
            return null;
        }
        LivingEntity who = s.trainer == scene.me.getId() ? scene.me : otherTrainer(scene, s.trainer);
        if (who == null) return null;
        Minecraft mc = Minecraft.getInstance();
        Entity mon = s.pokemon < 0 || mc.level == null ? null : mc.level.getEntity(s.pokemon);
        if (mon == null && who == scene.me) mon = scene.own;
        if (showShot == null || showShot.token != s.token) showShot = planStepped(scene, s, who, mon);
        ShowShot p = showShot;
        if (p == null) return null;
        double now = ArenaShow.now();
        if (s.timed() && now < s.closeFrom()) {
            wasShowing = true;
            return look(p.closeFrom, p.closeAt, CLOSE_FOV);
        }
        if (s.held) {
            View b = beats(scene, s, p, now);
            if (b != null) {
                wasShowing = true;
                return b;
            }
        }
        if (s.kind == ArenaNet.DYNAMAX) {
            View b = dynamaxBeats(s, p, now);
            if (b != null) {
                wasShowing = true;
                return b;
            }
        }
        if (now < s.pull) {
            wasShowing = true;
            double u = smooth((now - s.got) / Math.max(0.5, s.pull - s.got));
            return look(p.closeFrom.lerp(p.closeTo, u), p.closeAt, CLOSE_FOV + (CLOSE_FOV_IN - CLOSE_FOV) * u);
        }
        if (p.wide == null) return null;
        wasShowing = true;
        Vec3 at = aim(p.wide, concat(
                new Vec3[]{p.monAt.add(0, 0.1, 0), p.monAt.add(0, p.monHeight + 0.15, 0), p.monAt.add(0, p.monHeight * 0.5, 0)}, p.extra));
        double held = smooth((now - s.pull) / Math.max(1, s.end - s.pull));
        return look(p.wide.lerp(at, 0.04 * held), at, p.wideFov);
    }

    private static @Nullable View beats(Scene scene, ArenaShow.Show s, ShowShot p, double now) {
        if (p.wide == null) return null;
        double raised = s.raised();
        double cut = s.released() + (s.quick ? ArenaShow.QUICK_CUT : ArenaFx.STREAK_FLIGHT * 0.5);
        if (now < cut) {
            double u = smooth((now - s.closeFrom()) / Math.max(0.5, raised - s.closeFrom()));
            return look(p.closeFrom.lerp(p.closeTo, u), p.closeAt, CLOSE_FOV + (CLOSE_FOV_IN - CLOSE_FOV) * u);
        }
        Vec3 monMid = p.monAt.add(0, p.monHeight * 0.5, 0);
        Vec3 wideAt = aim(p.wide, concat(new Vec3[]{p.monAt.add(0, 0.1, 0), p.monAt.add(0, p.monHeight + 0.15, 0), monMid}, p.extra));
        double held = smooth((now - cut) / Math.max(1, s.end - cut));
        return look(p.wide.lerp(wideAt, 0.04 * held), wideAt, p.wideFov);
    }

    private static final double[] DYN_BEHIND = {3.4, 1.25, 2.3, 6.5, 1.9, 60};

    private static final double DYNAMAX_CLOSE_AT = 1.45;

    private static @Nullable View dynamaxBeats(ArenaShow.Show s, ShowShot p, double now) {
        if (p.wide == null) return null;
        double wind = s.gesture + DynamaxGesture.WIND_FROM - 0.1;
        double cut = s.effect - 0.05;
        if (now < wind) {
            double from = s.closeFrom();
            double u = smooth((now - from) / Math.max(0.5, s.gesture + DynamaxGesture.GROW_TO - from));
            return look(p.closeFrom.lerp(p.closeTo, u), p.closeAt, CLOSE_FOV + (CLOSE_FOV_IN - CLOSE_FOV) * u);
        }
        if (now < cut) {
            Vec3 fwd = new Vec3(p.monAt.x - p.base.x, 0, p.monAt.z - p.base.z);
            fwd = fwd.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : fwd.normalize();
            Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 cam = p.behind != null ? p.behind
                    : p.base.add(fwd.scale(-DYN_BEHIND[0])).add(right.scale(DYN_BEHIND[1])).add(0, DYN_BEHIND[2], 0);
            if (p.behind == null && solidNear(cam, CLEARANCE)) {
                cam = p.base.add(fwd.scale(-DYN_BEHIND[0] * 0.6)).add(right.scale(DYN_BEHIND[1])).add(0, DYN_BEHIND[2], 0);
            }
            Vec3 at = p.base.add(fwd.scale(DYN_BEHIND[3])).add(0, DYN_BEHIND[4], 0);
            double rel = s.gesture + DynamaxGesture.RELEASE;
            double u = (now - rel) / DynamaxShow.FLIGHT;
            double rise = u <= 0 ? 0 : Math.sin(Math.PI * Math.min(1, u));
            at = at.add(fwd.scale(2.5 * smooth(u))).add(0, DynamaxShow.APEX * 0.55 * rise, 0);
            return look(cam, at, DYN_BEHIND[5]);
        }
        Vec3 monMid = p.monAt.add(0, p.monHeight * 0.5, 0);
        Vec3 wideAt = aim(p.wide, concat(new Vec3[]{p.monAt.add(0, 0.1, 0), p.monAt.add(0, p.monHeight + 0.15, 0), monMid}, p.extra));
        double held = smooth((now - cut) / Math.max(1, s.end - cut));
        return look(p.wide.lerp(wideAt, 0.04 * held), wideAt, p.wideFov);
    }

    private static Vec3[] concat(Vec3[] a, Vec3[] b) {
        Vec3[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static Vec3 aim(Vec3 cam, Vec3[] keys) {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 k : keys) {
            Vec3 d = k.subtract(cam);
            if (d.lengthSqr() > 1e-6) sum = sum.add(d.normalize());
        }
        return sum.lengthSqr() < 1e-6 ? keys[0] : cam.add(sum.normalize().scale(8));
    }

    private static boolean hides(Vec3 cam, Vec3 chest, Vec3 monAt, double h, double w) {
        Vec3 line = chest.subtract(cam);
        double len2 = line.x * line.x + line.z * line.z;
        if (len2 < 1e-6) return false;
        double u = ((monAt.x - cam.x) * line.x + (monAt.z - cam.z) * line.z) / len2;
        if (u <= 0 || u >= 1) return false;
        Vec3 p = cam.add(line.scale(u));
        return Math.hypot(p.x - monAt.x, p.z - monAt.z) < w / 2 + 0.3 && p.y < monAt.y + h + 0.2;
    }

    private static AABB monBox(Vec3 at, double h, double w) {
        return new AABB(at.x - w / 2, at.y, at.z - w / 2, at.x + w / 2, at.y + h, at.z + w / 2)
                .inflate(Math.max(0.5, 0.3 * Math.max(h, w)));
    }

    private static final double[][] HELD_CLOSE_NEAR = {{1.6, 1.5, 2.0, 1.9}, {1.3, 1.1, 1.6, 1.4}};

    private static final double[] HELD_SHARES = {1.0, 0.9, 0.8, 0.7, 0.6};

    private static final double[] HELD_TURNS = {30, 55, 80};

    private static final double[] HELD_ELEVATION = {4, 8, 12, 18, 26};
    private static final double[] HELD_FOVS = {58, 64, 70, 76};

    private static final double HELD_CORE = 0.3;

    private static final double[][] HELD_DYN_BEHIND = {{3.4, 1.25}, {3.4, -1.25}, {2.2, 1.0}, {2.2, -1.0}, {1.6, 0.8}, {1.6, -0.8},
            {1.2, 0.5}, {1.2, -0.5}, {2.2, 0.0}};

    private static final double[][] BESIDE_CLOSE = {{1.0, 1.9, 1.15, 2.3}, {0.9, 1.4, 1.1, 1.8}};

    private static String f1(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static @Nullable LivingEntity otherTrainer(Scene scene, int id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || id < 0 || !(mc.level.getEntity(id) instanceof LivingEntity e)) return null;
        if (scene.others.contains(e)) return e;
        for (int t : BattleAnims.heldTrainers()) {
            if (t == id && e.distanceToSqr(scene.me) < 48 * 48) return e;
        }
        return null;
    }

    private static Vec3 pulledIn(Vec3 from, Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return from;
        var hit = mc.level.clip(new ClipContext(from, want, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return want;
        double len = from.distanceTo(want);
        double d = Math.max(0, from.distanceTo(hit.getLocation()) - 0.35);
        return len < 1e-6 ? from : from.lerp(want, d / len);
    }

    private static Vec3[] vfxBox(Vec3 monAt, Vec3 fwd, Vec3 right, double[] reach, double h, double share) {
        double t = Math.max(h + 0.3, reach[2] * share);
        Vec3[] v = new Vec3[9];
        int n = 0;
        for (double a : new double[]{-1, 1}) {
            for (double b : new double[]{-1, 1}) {
                Vec3 c = monAt.add(fwd.scale(a * 0.6)).add(right.scale(b * (b < 0 ? reach[0] : reach[1]) * share));
                v[n++] = c.add(0, 0.05, 0);
                v[n++] = c.add(0, t, 0);
            }
        }
        v[n] = monAt.add(0, t, 0);
        return v;
    }

    private static double heldFov(Vec3 cam, Vec3[] pts) {
        Vec3 at = aim(cam, pts);
        for (double fov : HELD_FOVS) {
            View v = look(cam, at, fov);
            boolean fits = true;
            for (Vec3 k : pts) {
                fits &= onScreen(v, k, 0.85);
            }
            if (fits) return fov;
        }
        return Double.NaN;
    }

    private static double[] reachIn(Vec3 monAt, Vec3 fwd, Vec3 right, double out, double top, double h, double w) {
        double[] r = new double[3];
        for (int side = 0; side < 2; side++) {
            double sgn = side == 0 ? -1 : 1;
            double far = 0;
            for (double y : new double[]{h * 0.5, Math.max(h, 1.5)}) {
                for (double a : new double[]{-0.6, 0.6}) {
                    far = Math.max(far, rayTo(monAt.add(fwd.scale(a)).add(0, y, 0), right.scale(sgn), out));
                }
            }
            r[side] = Math.max(Math.min(out, w * 0.5 + 0.5), far);
        }
        double up = 0;
        for (double a : new double[]{-1, 0, 1}) {
            up = Math.max(up, h * 0.5 + rayTo(monAt.add(right.scale(a)).add(0, h * 0.5, 0), new Vec3(0, 1, 0), Math.max(0, top - h * 0.5)));
        }
        r[2] = Math.max(Math.min(top, h + 0.3), up);
        return r;
    }

    private static double rayTo(Vec3 from, Vec3 dir, double max) {
        for (double d = 0.25; d < max; d += 0.25) {
            if (solidNear(from.add(dir.scale(d)), 0.0)) return Math.max(0, d - 0.25);
        }
        return max;
    }

    private static double heldShare(Vec3 cam, Vec3 at, double fov, Vec3 monAt, Vec3 fwd, Vec3 right, double[] reach, double h) {
        View v = look(cam, at, fov);
        for (int i = 20; i > 0; i--) {
            boolean fits = true;
            for (Vec3 k : vfxBox(monAt, fwd, right, reach, h, i / 20.0)) {
                fits &= onScreen(v, k, 0.85);
            }
            if (fits) return i / 20.0;
        }
        return 0;
    }

    private static ShowShot planStepped(Scene scene, ArenaShow.Show s, LivingEntity who, @Nullable Entity mon) {
        Vec3 base = who.position();
        Vec3 towardsMid = new Vec3((scene.me.getX() + scene.foe.getX()) / 2 - base.x, 0, (scene.me.getZ() + scene.foe.getZ()) / 2 - base.z);
        towardsMid = towardsMid.lengthSqr() < 1e-6 ? Vec3.directionFromRotation(0, who.getYRot()).multiply(1, 0, 1).normalize()
                : towardsMid.normalize();
        Vec3 monAt = mon != null ? mon.position() : base.add(towardsMid.scale(3));
        Vec3 fwd = new Vec3(monAt.x - base.x, 0, monAt.z - base.z);
        fwd = fwd.lengthSqr() < 0.25 ? towardsMid : fwd.normalize();
        if (s.behind != null) monAt = s.behind;
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        double grow = s.kind == ArenaNet.DYNAMAX ? (s.fromScale > 0 && s.toScale > 0 ? s.toScale / s.fromScale : DYNAMAX_GROW) : 1.0;
        double own = s.kind == ArenaNet.DYNAMAX && mon instanceof PokemonEntity pm && pm.getPokemon().getScaleModifier() > 1e-4
                ? s.fromScale / pm.getPokemon().getScaleModifier()
                : 1.0;
        double h0 = mon == null ? 1.0 : Math.max(0.4, mon.getBbHeight() * own);
        double w0 = mon == null ? 1.0 : Math.max(0.4, mon.getBbWidth() * own);
        double h = h0 * grow;
        double w = w0 * grow;
        AABB atClose = monBox(monAt, h0, w0);
        AABB grown = monBox(monAt, h, w);
        double itemSide = s.wrist == ArenaNet.LEFT_WRIST && s.kind != ArenaNet.DYNAMAX ? -1 : 1;
        Vec3 head = base.add(0, 1.6, 0);
        Vec3 monMid = monAt.add(0, h * 0.5, 0);
        Vec3 monTop = monAt.add(0, h + 0.1, 0);
        ArenaVfx.Reach reach = s.quick ? ArenaVfx.quick(h0, w0) : ArenaVfx.of(s.kind, s.item, s.revealAfter, h0, w0);
        double out = reach.out() * VFX_ROOM;
        double top = Math.max(h, reach.top()) * VFX_ROOM;
        int token = s.token;
        int id = mon == null ? -1 : mon.getId();

        Vec3 closeFrom = null;
        Vec3 closeTo = null;
        Vec3 closeAt = null;
        String closeName = null;
        int closeTried = 0;
        double[][][] closeSets = {CLOSE, HELD_CLOSE_NEAR, BESIDE_CLOSE};
        String[] setNames = {"the usual", "nearer", "beside them, short of the Pokémon"};
        Vec3 fieldFwd = towardsMid;
        Vec3 fieldRight = new Vec3(-towardsMid.z, 0, towardsMid.x);
        Vec3[][] frames = {{fwd, right}, {fieldFwd, fieldRight}};
        for (int fr = 0; fr < frames.length && closeTo == null; fr++) {
            for (int set = 0; set < closeSets.length && closeTo == null; set++) {
                for (double sgn : new double[]{itemSide, -itemSide}) {
                    if (closeTo != null) break;
                    Vec3 f = frames[fr][0];
                    Vec3 r = frames[fr][1];
                    Vec3 at = base.add(r.scale(0.15 * sgn)).add(0, s.kind == ArenaNet.DYNAMAX ? DYNAMAX_CLOSE_AT : CLOSE_AT, 0);
                    for (double[] c : closeSets[set]) {
                        Vec3 to = base.add(f.scale(c[0])).add(r.scale(sgn * c[1])).add(0, CLOSE_Y, 0);
                        Vec3 from = base.add(f.scale(c[2])).add(r.scale(sgn * c[3])).add(0, CLOSE_Y + 0.05, 0);
                        closeTried++;
                        if (!pathClear(scene, from, to, at, at, CLOSE_FOV, CLOSE_FOV_IN, atClose, atClose, head)) continue;
                        if (!raidSees(scene, from, head, who) || !raidSees(scene, to, head, who)
                                || raidFilled(scene, look(from, at, CLOSE_FOV), who, base, RAID_PASSES[0])
                                || raidFilled(scene, look(to, at, CLOSE_FOV_IN), who, base, RAID_PASSES[0]))
                            continue;
                        closeFrom = from;
                        closeTo = to;
                        closeAt = at;
                        closeName = setNames[set] + " on the " + (sgn == itemSide ? "item's" : "other") + " side"
                                + (fr == 0 ? "" : ", framed on the field");
                        break;
                    }
                }
            }
        }
        if (closeTo == null) {
            closeAt = base.add(right.scale(0.15 * itemSide)).add(0, s.kind == ArenaNet.DYNAMAX ? DYNAMAX_CLOSE_AT : CLOSE_AT, 0);
            closeTo = closeFrom = pulledIn(head,
                    base.add(fwd.scale(CLOSE[0][0])).add(right.scale(itemSide * CLOSE[0][1])).add(0, CLOSE_Y, 0));
            closeName = "pulled in short of the blocks (none clear)";
        }

        List<PokemonEntity> otherMons = othersThan(scene, mon);
        List<AABB> bigBoxes = new ArrayList<>();
        PokemonEntity tallest = null;
        for (PokemonEntity o : otherMons) {
            if (Math.max(o.getBbHeight(), o.getBbWidth()) >= BIG) {
                bigBoxes.add(o.getBoundingBox());
                if (tallest == null || o.getBbHeight() > tallest.getBbHeight()) tallest = o;
            }
        }
        boolean big = !bigBoxes.isEmpty();
        Vec3 face = new Vec3(scene.foe.getX() - monAt.x, 0, scene.foe.getZ() - monAt.z).normalize();
        Vec3 faceRight = new Vec3(-face.z, 0, face.x);
        Vec3[] monKeys = {monAt.add(0, 0.1, 0), monAt.add(0, h + 0.15, 0), monMid};
        Map<Vec3, Boolean> spotOk = new HashMap<>();
        Predicate<Vec3> ok = spot -> spotOk.computeIfAbsent(spot, c -> {
            if (grown.contains(c) || solidNear(c, CLEARANCE) || nearBody(scene, c, mon) || !sightClear(c, monMid) || !sightClear(c, monTop))
                return false;
            if (Math.hypot(c.x - scene.foe.getX(), c.z - scene.foe.getZ()) > RAID_OUT || c.y - scene.foe.getY() > RAID_HIGH) return false;
            if (hides(c, monMid, scene.me.position(), scene.me.getBbHeight(), scene.me.getBbWidth())) return false;
            for (Entity o : scene.others) {
                if (hides(c, monMid, o.position(), o.getBbHeight(), o.getBbWidth())) return false;
            }
            for (PokemonEntity o : otherMons) {
                boolean isBig = Math.max(o.getBbHeight(), o.getBbWidth()) >= BIG;
                if (isBig ? through(c, monMid, o.getBoundingBox()) || through(c, monTop, o.getBoundingBox())
                        : hides(c, monMid, o.position(), Math.max(0.4, o.getBbHeight()), Math.max(0.4, o.getBbWidth())))
                    return false;
            }
            return true;
        });
        double[] room = reachIn(monAt, fwd, right, out, top, h, w);
        Vec3[] coreSeen = {monMid.add(right.scale(-room[0] * HELD_CORE)), monMid.add(right.scale(room[1] * HELD_CORE)),
                monAt.add(right.scale(-room[0] * HELD_CORE)).add(0, Math.max(h, room[2] * HELD_CORE), 0),
                monAt.add(right.scale(room[1] * HELD_CORE)).add(0, Math.max(h, room[2] * HELD_CORE), 0),
                monAt.add(0, Math.max(h + 0.3, room[2] * 0.6), 0)};
        Predicate<Vec3> okCore = spot -> {
            if (!ok.test(spot)) return false;
            int seen = 0;
            for (Vec3 k : coreSeen) {
                if (sightClear(spot, k) && !throughAny(spot, k, bigBoxes)) seen++;
            }
            return seen >= 3;
        };
        Vec3[] bigKeys = concat(monKeys, coreSeen);
        ToIntFunction<Vec3> inTheWay = spot -> {
            if (!big) return 0;
            int n = 0;
            for (Vec3 k : bigKeys) {
                if (throughAny(spot, k, bigBoxes)) n++;
            }
            return n;
        };
        boolean[] passes = big ? new boolean[]{true, false} : new boolean[]{false};
        List<Vec3> spots = new ArrayList<>();
        List<String> spotNames = new ArrayList<>();
        for (double d : FRONT_DIST) {
            for (double el : HELD_ELEVATION) {
                for (double off : new double[]{0, itemSide * FRONT_ASIDE, -itemSide * FRONT_ASIDE}) {
                    spots.add(monAt.add(face.scale(d)).add(faceRight.scale(off * d)).add(0, 1.0 + d * Math.tan(Math.toRadians(el)), 0));
                    spotNames.add("front on");
                }
            }
        }
        for (double turn : HELD_TURNS) {
            for (double d : FRONT_DIST) {
                for (double el : HELD_ELEVATION) {
                    for (double sgn : new double[]{itemSide, -itemSide}) {
                        double a = Math.toRadians(turn * sgn);
                        Vec3 dir = face.scale(Math.cos(a)).add(faceRight.scale(Math.sin(a)));
                        spots.add(monAt.add(dir.scale(d)).add(0, 1.0 + d * Math.tan(Math.toRadians(el)), 0));
                        spotNames.add(Math.round(turn) + " degrees round to its " + (sgn > 0 ? "right" : "left"));
                    }
                }
            }
        }
        Vec3 wide = null;
        double wideFov = HELD_FOVS[0];
        Vec3[] extra = new Vec3[0];
        String wideName = null;
        int tried = 0;
        if (mon != null) {
            String side = Math.round(HELD_TURNS[HELD_TURNS.length - 1]) + " ";
            for (double[] pass : RAID_PASSES) {
                for (double share : RAID_SHARES) {
                    if (share < pass[2]) continue;
                    Vec3[] box = vfxBox(monAt, fwd, right, room, h, share);
                    Vec3[] all = concat(monKeys, box);
                    for (int i = 0; i < spots.size() && wide == null; i++) {
                        Vec3 spot = spots.get(i);
                        if (spot.distanceTo(monAt) > RAID_FAR || (pass == RAID_PASSES[0] && spotNames.get(i).startsWith(side))) continue;
                        double fov = heldFov(spot, all);
                        if (Double.isNaN(fov)) continue;
                        tried++;
                        if (!okCore.test(spot) || raidFilled(scene, look(spot, aim(spot, all), fov), mon, monAt, pass)) continue;
                        wide = spot;
                        wideFov = fov;
                        extra = box;
                        Vec3 rel = spot.subtract(monAt);
                        wideName = spotNames.get(i) + String.format(Locale.ROOT, " (%.1f out, %.1f up)", Math.hypot(rel.x, rel.z), rel.y);
                    }
                }
            }
        }
        for (double share : HELD_SHARES) {
            if (wide != null) break;
            Vec3[] box = vfxBox(monAt, fwd, right, room, h, share);
            Vec3[] all = concat(monKeys, box);
            for (boolean strict : passes) {
                for (int i = 0; i < spots.size() && wide == null; i++) {
                    Vec3 spot = spots.get(i);
                    double fov = heldFov(spot, all);
                    if (Double.isNaN(fov)) continue;
                    tried++;
                    if (!okCore.test(spot) || (strict && inTheWay.applyAsInt(spot) > 0)) continue;
                    wide = spot;
                    wideFov = fov;
                    extra = box;
                    Vec3 rel = spot.subtract(monAt);
                    wideName = spotNames.get(i) + String.format(Locale.ROOT, " (%.1f out, %.1f up)", Math.hypot(rel.x, rel.z), rel.y);
                }
            }
            if (wide != null) break;
        }
        if (wide == null) {
            List<Vec3> close = new ArrayList<>();
            List<String> closeNames = new ArrayList<>();
            for (double[] c : new double[][]{{2.6, 1.0, 2.4}, {2.0, 0.9, 2.1}, {1.5, 0.8, 1.9}}) {
                for (double sgn : new double[]{itemSide, -itemSide}) {
                    close.add(base.add(fwd.scale(-c[0])).add(right.scale(sgn * c[1])).add(0, c[2], 0));
                    closeNames.add("over the trainer's shoulder onto their Pokémon");
                }
            }
            for (double m : new double[]{2.6, 1.9, 1.3}) {
                for (double sgn : new double[]{itemSide, -itemSide}) {
                    double side = w * 0.5 + m + 0.4 * h;
                    close.add(monAt.add(faceRight.scale(sgn * side)).add(face.scale(side * 0.5)).add(0, 0.5, 0));
                    closeNames.add("low from beside the Pokémon");
                }
            }
            for (double m : new double[]{2.4, 1.8, 1.3}) {
                for (double off : new double[]{0.6 * itemSide, -0.6 * itemSide}) {
                    double back = w * 0.5 + m + 0.5 * h;
                    close.add(monAt.add(fwd.scale(-back)).add(right.scale(off)).add(0, 1.2 + 0.3 * h, 0));
                    closeNames.add("close on the Pokémon from its trainer's side");
                }
            }
            Vec3[] core = vfxBox(monAt, fwd, right, room, h, HELD_CORE);
            for (Vec3[] need : new Vec3[][]{concat(monKeys, core), monKeys}) {
                for (boolean strict : passes) {
                    for (int i = 0; i < close.size() && wide == null; i++) {
                        Vec3 spot = close.get(i);
                        double fov = heldFov(spot, need);
                        if (Double.isNaN(fov)) continue;
                        tried++;
                        if (!(need == monKeys ? ok : okCore).test(spot) || (strict && inTheWay.applyAsInt(spot) > 0)) continue;
                        wide = spot;
                        wideFov = fov;
                        extra = need == monKeys ? new Vec3[0] : core;
                        wideName = closeNames.get(i) + (need == monKeys ? ", the Pokémon alone" : ", with the effect's core");
                    }
                }
                if (wide != null) break;
            }
        }
        if (wide == null) {
            wide = shoulder(who, monMid, 2.4, 0.8, 0.7);
            wideFov = HELD_FOVS[HELD_FOVS.length - 1];
            wideName = "the trainer's shoulder view pulled in short of the blocks (nothing clear)";
        }
        if (big) {
            int hid = inTheWay.applyAsInt(wide);
            wideName += String.format(Locale.ROOT, " (the other side's big Pokémon, %.1f tall, %s)", tallest.getBbHeight(),
                    hid == 0 ? "in the way of nothing" : "hiding " + hid + " of " + bigKeys.length + " points of it and its effect's core");
        }

        Vec3 behind = null;
        String behindName = "";
        if (s.kind == ArenaNet.DYNAMAX) {
            if (s.behind != null) {
                Vec3 back = new Vec3(s.behind.x - base.x, 0, s.behind.z - base.z).normalize();
                frames = new Vec3[][]{{back, new Vec3(-back.z, 0, back.x)}};
            }
            Vec3 at = base.add(frames[0][0].scale(DYN_BEHIND[3])).add(0, DYN_BEHIND[4], 0);
            Vec3 chest = base.add(0, 1.2, 0);
            double[][] places = HELD_DYN_BEHIND;
            int behindTried = 0;
            for (int fr = 0; fr < frames.length && behind == null; fr++) {
                for (int i = 0; i < places.length && behind == null; i++, behindTried++) {
                    Vec3 c = base.add(frames[fr][0].scale(-places[i][0])).add(frames[fr][1].scale(places[i][1])).add(0, DYN_BEHIND[2], 0);
                    if (solidNear(c, CLEARANCE) || nearBody(scene, c) || !sightClear(c, at) || !sightClear(c, chest)) continue;
                    behind = c;
                    behindName = String.format(Locale.ROOT, "; the throw from behind: %.1f back, %.1f aside%s%s", places[i][0],
                            places[i][1], fr == 0 ? "" : ", framed on the field",
                            behindTried == 0 ? "" : " (" + behindTried + " not clear)");
                }
            }
            if (behind == null) {
                behind = shoulder(who, at, 2.4, 0.8, 0.9);
                behindName = "; the throw from the trainer's shoulder view (none behind clear)";
            }
        }
        if (RaidDenPlus.LOGGER.isDebugEnabled()) {
            double share = heldShare(wide, aim(wide, concat(monKeys, extra)), wideFov, monAt, fwd, right, room, h);
            RaidDenPlus.LOGGER.debug(
                    "Transformation shots: the gesture close-up {} ({} tried); the effect and the reveal {}, fov {}, holding {}% of the effect's reach in the room ({} left, {} right, {} up of its {} out, {} up; {} tried){}",
                    closeName, closeTried, wideName, Math.round(wideFov), Math.round(share * 100), f1(room[0]), f1(room[1]), f1(room[2]),
                    f1(out), f1(top), tried, behindName);
        }
        return new ShowShot(token, closeFrom, closeTo, closeAt, wide, wideFov, base, monAt, h, extra, behind);
    }

    private static boolean pathClear(Scene scene, Vec3 from, Vec3 to, Vec3 lookFrom, Vec3 lookTo, double fovFrom, double fovTo,
            AABB monFrom, AABB monTo, Vec3 head) {
        int n = Math.max(14, (int) Math.ceil(from.distanceTo(to) / 0.6));
        for (int i = 0; i <= n; i++) {
            double v = smoother(i / (double) n);
            Vec3 c = from.lerp(to, v);
            View view = look(c, lookFrom.lerp(lookTo, v), fovFrom + (fovTo - fovFrom) * v);
            double g = i / (double) n;
            AABB mon = new AABB(monFrom.minX + (monTo.minX - monFrom.minX) * g, monFrom.minY + (monTo.minY - monFrom.minY) * g,
                    monFrom.minZ + (monTo.minZ - monFrom.minZ) * g, monFrom.maxX + (monTo.maxX - monFrom.maxX) * g,
                    monFrom.maxY + (monTo.maxY - monFrom.maxY) * g, monFrom.maxZ + (monTo.maxZ - monFrom.maxZ) * g);
            if (solidNear(c, CLEARANCE) || mon.contains(c) || nearBody(scene, c)) return false;
            if (onScreen(view, head) && !sightClear(c, head)) return false;
        }
        return true;
    }

    private static boolean nearBody(Scene scene, Vec3 c) {
        for (PokemonEntity e : scene.mons()) {
            if (e.getBoundingBox().inflate(Math.max(0.5, 0.6 * Math.max(e.getBbHeight(), e.getBbWidth()))).contains(c)) return true;
        }
        if (scene.me.getBoundingBox().inflate(BODY_NEAR).contains(c)) return true;
        for (Entity o : scene.others) {
            if (o.getBoundingBox()
                    .inflate(o instanceof PokemonEntity e ? Math.max(0.5, 0.6 * Math.max(e.getBbHeight(), e.getBbWidth())) : BODY_NEAR)
                    .contains(c))
                return true;
        }
        return false;
    }

    private static boolean nearBody(Scene scene, Vec3 c, @Nullable Entity transforming) {
        for (PokemonEntity e : scene.mons()) {
            if (e.getBoundingBox().inflate(room(e, transforming)).contains(c)) return true;
        }
        if (scene.me.getBoundingBox().inflate(BODY_NEAR).contains(c)) return true;
        for (Entity o : scene.others) {
            if (o.getBoundingBox().inflate(o instanceof PokemonEntity e ? room(e, transforming) : BODY_NEAR).contains(c)) return true;
        }
        return false;
    }

    private static double room(PokemonEntity e, @Nullable Entity transforming) {
        double size = Math.max(e.getBbHeight(), e.getBbWidth());
        return e == transforming ? Math.max(0.5, 0.6 * size) : otherRoom(size);
    }

    static double otherRoom(double size) {
        return Math.max(0.5, Math.min(0.6 * size, Math.max(1.0, 0.3 * size)));
    }

    private static final double BIG = 2.0;

    private static boolean throughAny(Vec3 a, Vec3 b, List<AABB> boxes) {
        for (AABB box : boxes) {
            if (through(a, b, box)) return true;
        }
        return false;
    }

    private static List<PokemonEntity> othersThan(Scene scene, @Nullable Entity mon) {
        List<PokemonEntity> out = scene.mons();
        out.remove(mon);
        return out;
    }

    private static boolean through(Vec3 a, Vec3 b, AABB box) {
        return box.contains(a) || box.clip(a, b).isPresent();
    }

    private static final double BODY_NEAR = 0.8;

    private static View look(Vec3 cam, Vec3 at, double fov) {
        Vec3 d = at.subtract(cam);
        if (d.lengthSqr() < 1e-8) d = new Vec3(0, 0, 1);
        d = d.normalize();
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, d.y))));
        return new View(cam, yaw, pitch, Math.max(CutsceneFov.MIN, Math.min(CutsceneFov.MAX, fov)));
    }
}
