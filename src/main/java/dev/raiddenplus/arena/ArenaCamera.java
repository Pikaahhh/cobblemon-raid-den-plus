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

/**
 * The camera for transformation sequences in raid dens. While a sequence plays (ArenaShow) it takes over from the raid's own battle
 * camera (raidView, asked each frame by compat.SvRaidIntroClient.battleView). The shots: close on the trainer from the front
 * three-quarters on their item hand's side, framed chest up with room above the head for the raised arm, easing in; then a cut to one
 * shot of the Pokémon with as much of the effect in view as fits (planStepped: front on first, nobody in the way or filling the
 * picture). A Dynamax adds a shot from behind the trainer through the throw (dynamaxBeats). Every camera position is checked first:
 * clear of blocks, not in or against a trainer or Pokémon, and with a clear line to its subject. The raid cheer and Max signal shots
 * reuse the close shot checks (portraitClear, pulled). Client only.
 */
public final class ArenaCamera {
    public record View(Vec3 position, float yaw, float pitch, double fov) {
    }

    /** The view last handed out (its fov goes to CutsceneFov), the sequence's planned shots, and whether one was on last frame. */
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

    /** A camera over the trainer's shoulder towards a point, pulled in short of the first block in the way. */
    private static Vec3 shoulder(LivingEntity me, Vec3 at, double back, double aside, double up) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = me.getEyePosition();
        Vec3 dir = at.subtract(eye).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-6 ? Vec3.directionFromRotation(0, me.getYRot()) : dir.normalize();
        Vec3 right = new Vec3(-dir.z, 0, dir.x);
        Vec3 want = eye.add(dir.scale(-back)).add(right.scale(aside)).add(0, up, 0);
        if (mc.level == null) return eye;
        var hit = mc.level.clip(new ClipContext(eye, want, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return want;
        double len = eye.distanceTo(want), d = Math.max(0, eye.distanceTo(hit.getLocation()) - SAFE_SHORT);
        return len < 1e-6 ? eye : eye.lerp(want, d / len);
    }

    private static final double SAFE_SHORT = 0.35;

    /** The raid as the camera sees it: this player, the boss (foe), the transforming Pokémon (own), the other trainers to keep clear of
     *  (others), and the Pokémon out on the players' side (ownMons) and the boss's (foeMons). */
    private record Scene(Player me, LivingEntity foe, @Nullable PokemonEntity own, List<Entity> others, List<PokemonEntity> ownMons,
                         List<PokemonEntity> foeMons) {
        /** Every Pokémon out in the raid, the players' side first. */
        List<PokemonEntity> mons() {
            List<PokemonEntity> all = new ArrayList<>(ownMons);
            all.addAll(foeMons);
            return all;
        }
    }

    /** Whether a raid den transformation is being shown (raidView), the sequence and shot logged last, a sequence that failed (not tried
     *  again), and the direction the transforming Pokémon faces meanwhile (towards its effect shot's camera; null if not planned). */
    private static boolean raidOn;

    private static int raidToken = -1, raidFailed = -1, raidMon = -1;

    private static String raidShot = "";

    private static @Nullable Vec3 raidFace;

    /**
     * The camera for a transformation in a raid den, asked each frame by compat.SvRaidIntroClient.battleView before the raid's own
     * battle camera: the sequence's shots (transformShot) from its start to its end. Returns null when there is no sequence or it can't
     * be shown (boss or Pokémon gone, no clear shot), and the raid's battle camera keeps the view.
     */
    public static @Nullable View raidView(@Nullable PokemonEntity boss) {
        ArenaShow.Show s = ArenaShow.current();
        Minecraft mc = Minecraft.getInstance();
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        // in a Max raid an ally's transformation is shown too (compat.RaidCamClient.films)
        String not = s == null ? "over" : mc.level == null || mc.player == null || battle == null ? "no battle"
                : s.trainer != mc.player.getId() && !RaidCamClient.films(s.trainer) || s.token == raidFailed ? "not shown"
                : boss == null || boss.isRemoved() ? "the boss is gone" : !(mc.level.getEntity(s.pokemon) instanceof PokemonEntity p) || p.isRemoved() || p.isDeadOrDying() ? "the Pokémon is gone" : null;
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
                if (e instanceof PokemonEntity p) ours.add(p);
                else if (e instanceof Player || e instanceof NPCEntity) trainers.add(e);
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
            RaidDenPlus.LOGGER.debug("Transformation camera on ({} of {})", ArenaTransform.name(s.kind), mon.getPokemon().getSpecies().getName());
            Entity trainer = mc.level.getEntity(s.trainer);
            RaidDenPlus.LOGGER.debug("Showing {}'s {} of {}", trainer == mc.player ? "this player" : trainer == null ? "someone" : trainer.getName().getString(),
                    ArenaTransform.name(s.kind), mon.getPokemon().getSpecies().getName());
        }
        ShowShot p = showShot;
        // the Pokémon turns to face its effect shot's camera (at most RAID_TURN off the boss) while the close-up is on
        raidFace = null;
        if (p != null && p.wide != null) {
            Vec3 toBoss = new Vec3(boss.getX() - p.monAt.x, 0, boss.getZ() - p.monAt.z), toCam = new Vec3(p.wide.x - p.monAt.x, 0, p.wide.z - p.monAt.z);
            if (toBoss.lengthSqr() > 1e-4 && toCam.lengthSqr() > 1e-4 && toBoss.normalize().dot(toCam.normalize()) > Math.cos(Math.toRadians(RAID_TURN))) raidFace = toCam.normalize();
        }
        String now = p != null && v.position.distanceToSqr(mc.player.position()) < 4.5 * 4.5 ? "close on the trainer" : "the effect on the Pokémon";
        if (!now.equals(raidShot)) {
            raidShot = now;
            RaidDenPlus.LOGGER.debug("Transformation camera shot: {} ({} {} {}, fov {})", now, f1(v.position.x), f1(v.position.y), f1(v.position.z), Math.round(v.fov));
        }
        last = v;
        return v;
    }

    /** Gives the view back to the raid's battle camera (or the battle is over) and turns the sequence's fov off. */
    public static void raidBack(String why) {
        if (!raidOn) return;
        raidOn = false;
        last = null;
        showShot = null;
        wasShowing = false;
        raidFace = null;
        RaidDenPlus.LOGGER.debug("Transformation camera off ({})", why);
    }

    /** Whether a raid den transformation has the view (raidView). */
    public static boolean raidOn() {
        return raidOn;
    }

    /** The direction this Pokémon faces for its transformation's shots in a raid den, or null. */
    public static @Nullable Vec3 raidFacing(int id) {
        return raidOn && id == raidMon ? raidFace : null;
    }

    /** Whether this trainer's transformation is playing (compat.SvRaidCheerShow's shot gives way to it). */
    public static boolean transforming(int trainer) {
        ArenaShow.Show s = ArenaShow.current();
        return s != null && s.trainer == trainer;
    }

    /** Whether a close shot of this trainer is clear (compat.SvRaidCheerShow): the camera in no block or body, a clear line to the head,
     *  nobody between it and the head or chest, and nobody else filling the picture. */
    public static boolean portraitClear(LivingEntity of, Vec3 cam, Vec3 at, double fov) {
        Vec3 head = of.position().add(0, 1.6, 0), chest = of.position().add(0, 1.1, 0);
        if (solidNear(cam, CLEARANCE) || !sightClear(cam, head)) return false;
        View v = look(cam, at, fov);
        double far = cam.distanceTo(chest);
        for (Entity e : of.level().getEntities(of, of.getBoundingBox().inflate(24, 8, 24), e -> e instanceof PokemonEntity || e instanceof Player || e instanceof NPCEntity)) {
            if (e.isInvisible() || e.isRemoved()) continue;
            if (e.getBoundingBox().inflate(0.4).contains(cam) || hides(cam, head, e.position(), e.getBbHeight(), e.getBbWidth())
                    || hides(cam, chest, e.position(), e.getBbHeight(), e.getBbWidth())) return false;
            if (taken(v, e.getBoundingBox()) > (cam.distanceTo(e.getBoundingBox().getCenter()) < far ? 0.12 : 0.75)) return false;
        }
        return true;
    }

    /** portraitClear's looser pass (compat.MaxSignalShow, when nothing on the band's side is clear of everything): the camera in no
     *  block or body, a clear line to the head, and nobody between it and the head or chest; others may be elsewhere in the picture. */
    public static boolean portraitOpen(LivingEntity of, Vec3 cam) {
        Vec3 head = of.position().add(0, 1.6, 0), chest = of.position().add(0, 1.1, 0);
        if (solidNear(cam, CLEARANCE) || !sightClear(cam, head)) return false;
        for (Entity e : of.level().getEntities(of, of.getBoundingBox().inflate(24, 8, 24), e -> e instanceof PokemonEntity || e instanceof Player || e instanceof NPCEntity)) {
            if (e.isInvisible() || e.isRemoved()) continue;
            if (e.getBoundingBox().inflate(0.4).contains(cam) || hides(cam, head, e.position(), e.getBbHeight(), e.getBbWidth())
                    || hides(cam, chest, e.position(), e.getBbHeight(), e.getBbWidth())) return false;
        }
        return true;
    }

    /** pulledIn, for compat.SvRaidCheerShow. */
    public static Vec3 pulled(Vec3 from, Vec3 want) {
        return pulledIn(from, want);
    }

    /** The most the transforming Pokémon turns away from the boss (degrees); further round, the effect shot shows it from the side. */
    private static final double RAID_TURN = 62;

    /** A raid den's effect shot: the shares of the effect's reach to try, most first, no further than RAID_FAR from the Pokémon,
     *  RAID_OUT from the boss's centre or RAID_HIGH above it (the den dome's crystals start 29 blocks out, its roof at 23). RAID_PASSES,
     *  a strict pass then a loose one: the most of the picture somebody nearer the camera than the Pokémon may fill, the most anybody
     *  else may fill, and the smallest share of the reach the pass applies to. */
    private static final double[] RAID_SHARES = {1.0, 0.9, 0.8, 0.7, 0.6, 0.5, 0.4, 0.3, 0.2};

    private static final double RAID_FAR = 12.5, RAID_OUT = 26, RAID_HIGH = 14;

    private static final double[][] RAID_PASSES = {{0.12, 0.45, 0.5}, {0.3, 0.75, 0.0}};

    /** Everybody in the raid but this one: the boss, every Pokémon out, this player and the other trainers. */
    private static List<Entity> raidBodies(Scene scene, @Nullable Entity but) {
        List<Entity> all = new ArrayList<>(scene.mons());
        all.add(scene.me);
        all.addAll(scene.others);
        all.remove(but);
        return all;
    }

    /** Nobody stands between the camera and the point. */
    private static boolean raidSees(Scene scene, Vec3 cam, Vec3 point, Entity of) {
        for (Entity e : raidBodies(scene, of)) if (hides(cam, point, e.position(), e.getBbHeight(), e.getBbWidth())) return false;
        return true;
    }

    /** Somebody else fills the picture of this one (of, at ofAt): RAID_PASSES' shares. */
    private static boolean raidFilled(Scene scene, View v, Entity of, Vec3 ofAt, double[] pass) {
        double far = v.position.distanceTo(ofAt);
        for (Entity e : raidBodies(scene, of))
            if (taken(v, e.getBoundingBox()) > (v.position.distanceTo(e.position()) < far ? pass[0] : pass[1])) return true;
        return false;
    }

    /** How much of the picture's height or width (the larger) a box takes, 0 out of it. */
    private static double taken(View v, AABB box) {
        Vec3 look = Vec3.directionFromRotation(v.pitch, v.yaw), right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look);
        double tanV = Math.tan(Math.toRadians(v.fov) * 0.5), tanH = tanV * aspect();
        double x0 = 9e9, x1 = -9e9, y0 = 9e9, y1 = -9e9;
        for (int i = 0; i < 8; i++) {
            Vec3 to = new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ).subtract(v.position);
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

    private static final double CLEARANCE = 0.25, ON_SCREEN = 0.8;

    private static double aspect() {
        var w = Minecraft.getInstance().getWindow();
        return w.getScreenHeight() > 0 ? (double) w.getScreenWidth() / w.getScreenHeight() : 16.0 / 9.0;
    }

    /** Whether a point is inside the picture's inner ON_SCREEN part. */
    private static boolean onScreen(View v, Vec3 point) {
        return onScreen(v, point, ON_SCREEN);
    }

    /** Whether a point is inside the picture's inner part (that share of its width and height). */
    private static boolean onScreen(View v, Vec3 point, double inner) {
        Vec3 look = Vec3.directionFromRotation(v.pitch, v.yaw);
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look);
        double tanV = Math.tan(Math.toRadians(v.fov) * 0.5) * inner, tanH = tanV * aspect();
        Vec3 to = point.subtract(v.position);
        double f = to.dot(look);
        return f > 0.1 && Math.abs(to.dot(right)) <= f * tanH && Math.abs(to.dot(up)) <= f * tanV;
    }

    /** A visible block with a collision shape within r of the point. */
    private static boolean solidNear(Vec3 c, double r) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return true;
        AABB box = new AABB(c, c).inflate(r);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            var state = mc.level.getBlockState(pos);
            if (state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE) continue;
            for (AABB part : state.getCollisionShape(mc.level, pos).toAabbs())
                if (part.move(pos).intersects(box)) return true;
        }
        return false;
    }

    /** No visible block between the two points (a step every quarter block; the last half block before the target is left out, so a
     *  Pokémon's feet on the floor still count as seen). */
    private static boolean sightClear(Vec3 from, Vec3 to) {
        double len = from.distanceTo(to);
        for (double d = 0.25; d < len - 0.5; d += 0.25)
            if (solidNear(from.lerp(to, d / len), 0.0)) return false;
        return true;
    }

    private static double smoother(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * x * (x * (6 * x - 15) + 10);
    }

    /** A sequence's planned shots: the close shot's ends and what it looks at, the effect shot's position (null if none was clear), fov
     *  and the extra points it frames (the effect's reach), the trainer's feet, the Pokémon's spot and height (grown size included),
     *  and a Dynamax's shot from behind the trainer. The effect shot is cut to rather than swung round the trainer. */
    private record ShowShot(int token, Vec3 closeFrom, Vec3 closeTo, Vec3 closeAt, @Nullable Vec3 wide, double wideFov, Vec3 base, Vec3 monAt,
                            double monHeight, Vec3[] extra, @Nullable Vec3 behind) {
    }

    /** Mega Showdown's default Dynamax size (MegaShowdownConfig.dynamaxScaleFactor). */
    private static final double DYNAMAX_GROW = 4.0;

    /** The close shot's positions on the item hand's side (blocks ahead of the trainer and to the side, at the end and the start), then
     *  the look point (CLOSE_AT, CLOSE_Y) and the fov at the start and end. */
    private static final double[][] CLOSE = {{2.0, 2.0, 2.6, 2.6}, {1.4, 2.4, 1.9, 3.0}};

    private static final double CLOSE_AT = 1.95, CLOSE_Y = 1.6, CLOSE_FOV = 54, CLOSE_FOV_IN = 50;

    /** Extra room round the effect's reach when framing it. */
    private static final double VFX_ROOM = 1.1;

    /** The effect shot's positions: blocks in front of the Pokémon (nearest first), and how far to the side (FRONT_ASIDE, a share of the
     *  distance, straight on first). */
    private static final double[] FRONT_DIST = {4, 5, 6, 7, 8, 9, 10, 12, 14, 16, 18, 21, 24, 28, 33, 39, 46};

    private static final double FRONT_ASIDE = 0.12;

    /**
     * The transformation sequence's camera (see the class doc), or null: no sequence now, it isn't one of this battle's trainers, or the
     * part now has no clear shot.
     */
    private static @Nullable View transformShot(Scene scene) {
        ArenaShow.update();
        ArenaShow.Show s = ArenaShow.current();
        if (s == null) {
            if (wasShowing) {
                // back to the battle cameras
                wasShowing = false;
                RaidDenPlus.LOGGER.debug("Transformation sequence over");
            }
            showShot = null;
            return null;
        }
        // another raider's transformation is shown too
        LivingEntity who = s.trainer == scene.me.getId() ? scene.me : otherTrainer(scene, s.trainer);
        if (who == null) return null;
        Minecraft mc = Minecraft.getInstance();
        Entity mon = s.pokemon < 0 || mc.level == null ? null : mc.level.getEntity(s.pokemon);
        if (mon == null && who == scene.me) mon = scene.own;
        if (showShot == null || showShot.token != s.token) showShot = planStepped(scene, s, who, mon);
        ShowShot p = showShot;
        if (p == null) return null;
        double now = ArenaShow.now();
        // before the close shot's lead-in, hold its start position until it moves
        if (s.timed() && now < s.closeFrom()) {
            wasShowing = true;
            return look(p.closeFrom, p.closeAt, CLOSE_FOV);
        }
        // Terastallization, Mega Evolution and form changes: the close shot, then the effect shot (beats)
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
        // cut straight to the effect shot, drifting in a touch
        Vec3 at = aim(p.wide, concat(new Vec3[] {p.monAt.add(0, 0.1, 0), p.monAt.add(0, p.monHeight + 0.15, 0), p.monAt.add(0, p.monHeight * 0.5, 0)}, p.extra));
        double held = smooth((now - s.pull) / Math.max(1, s.end - s.pull));
        return look(p.wide.lerp(at, 0.04 * held), at, p.wideFov);
    }

    /**
     * A held transformation's shots: close on the trainer, framed for the raised arm, through the raise, the hold and the streaks
     * leaving; then, as the streaks are halfway over, a cut to the front-on shot of the Pokémon with its effect in view (planStepped),
     * held to the end. Null when the Pokémon or trainer isn't loaded or no front shot was clear.
     */
    private static @Nullable View beats(Scene scene, ArenaShow.Show s, ShowShot p, double now) {
        if (p.wide == null) return null;
        double raised = s.raised(), cut = s.released() + ArenaFx.STREAK_FLIGHT * 0.5;
        if (now < cut) {
            double u = smooth((now - s.closeFrom()) / Math.max(0.5, raised - s.closeFrom()));
            return look(p.closeFrom.lerp(p.closeTo, u), p.closeAt, CLOSE_FOV + (CLOSE_FOV_IN - CLOSE_FOV) * u);
        }
        Vec3 monMid = p.monAt.add(0, p.monHeight * 0.5, 0);
        Vec3 wideAt = aim(p.wide, concat(new Vec3[] {p.monAt.add(0, 0.1, 0), p.monAt.add(0, p.monHeight + 0.15, 0), monMid}, p.extra));
        // held, drifting in a touch
        double held = smooth((now - cut) / Math.max(1, s.end - cut));
        return look(p.wide.lerp(wideAt, 0.04 * held), wideAt, p.wideFov);
    }

    /** The Dynamax shot from behind the trainer through the throw and the ball's flight: blocks back, aside (to their right) and up, the
     *  look point ahead and up, and the fov. */
    private static final double[] DYN_BEHIND = {3.4, 1.25, 2.3, 6.5, 1.9, 60};

    private static final double DYNAMAX_CLOSE_AT = 1.45;

    /**
     * The Dynamax shots, following Sword and Shield where the camera stays behind the trainer for the throw: close on the trainer
     * through the recall and the ball growing (looking at the chest, DYNAMAX_CLOSE_AT); a cut as the wind-up starts to behind the
     * trainer over the right shoulder (DYN_BEHIND), the look rising after the ball on its arc; then just before the burst a cut to the
     * front-on shot of the Pokémon with its grown size, clouds and burst in view (planStepped), drifting in a touch to the end. Null when
     * no front shot was clear.
     */
    private static @Nullable View dynamaxBeats(ArenaShow.Show s, ShowShot p, double now) {
        if (p.wide == null) return null;
        double wind = s.gesture + DynamaxGesture.WIND_FROM - 0.1, cut = s.effect - 0.05;
        if (now < wind) {
            double from = s.closeFrom(), u = smooth((now - from) / Math.max(0.5, s.gesture + DynamaxGesture.GROW_TO - from));
            return look(p.closeFrom.lerp(p.closeTo, u), p.closeAt, CLOSE_FOV + (CLOSE_FOV_IN - CLOSE_FOV) * u);
        }
        if (now < cut) {
            Vec3 fwd = new Vec3(p.monAt.x - p.base.x, 0, p.monAt.z - p.base.z);
            fwd = fwd.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : fwd.normalize();
            Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
            Vec3 cam = p.behind != null ? p.behind : p.base.add(fwd.scale(-DYN_BEHIND[0])).add(right.scale(DYN_BEHIND[1])).add(0, DYN_BEHIND[2], 0);
            if (p.behind == null && solidNear(cam, CLEARANCE)) cam = p.base.add(fwd.scale(-DYN_BEHIND[0] * 0.6)).add(right.scale(DYN_BEHIND[1])).add(0, DYN_BEHIND[2], 0);
            Vec3 at = p.base.add(fwd.scale(DYN_BEHIND[3])).add(0, DYN_BEHIND[4], 0);
            // follow the ball up over its arc and back down onto the spot
            double rel = s.gesture + DynamaxGesture.RELEASE, u = (now - rel) / DynamaxShow.FLIGHT;
            double rise = u <= 0 ? 0 : Math.sin(Math.PI * Math.min(1, u));
            at = at.add(fwd.scale(2.5 * smooth(u))).add(0, DynamaxShow.APEX * 0.55 * rise, 0);
            return look(cam, at, DYN_BEHIND[5]);
        }
        Vec3 monMid = p.monAt.add(0, p.monHeight * 0.5, 0);
        Vec3 wideAt = aim(p.wide, concat(new Vec3[] {p.monAt.add(0, 0.1, 0), p.monAt.add(0, p.monHeight + 0.15, 0), monMid}, p.extra));
        double held = smooth((now - cut) / Math.max(1, s.end - cut));
        return look(p.wide.lerp(wideAt, 0.04 * held), wideAt, p.wideFov);
    }

    private static Vec3[] concat(Vec3[] a, Vec3[] b) {
        Vec3[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /** A point to look at from cam so the keys sit round the middle of the picture (their directions averaged). */
    private static Vec3 aim(Vec3 cam, Vec3[] keys) {
        Vec3 sum = Vec3.ZERO;
        for (Vec3 k : keys) {
            Vec3 d = k.subtract(cam);
            if (d.lengthSqr() > 1e-6) sum = sum.add(d.normalize());
        }
        return sum.lengthSqr() < 1e-6 ? keys[0] : cam.add(sum.normalize().scale(8));
    }

    /** Whether the Pokémon (this tall and wide, with a little room) stands between the camera and the trainer's chest. */
    private static boolean hides(Vec3 cam, Vec3 chest, Vec3 monAt, double h, double w) {
        Vec3 line = chest.subtract(cam);
        double len2 = line.x * line.x + line.z * line.z;
        if (len2 < 1e-6) return false;
        double u = ((monAt.x - cam.x) * line.x + (monAt.z - cam.z) * line.z) / len2;
        if (u <= 0 || u >= 1) return false;
        Vec3 p = cam.add(line.scale(u));
        return Math.hypot(p.x - monAt.x, p.z - monAt.z) < w / 2 + 0.3 && p.y < monAt.y + h + 0.2;
    }

    /** A Pokémon's box at a size, with room round it (its model is often wider than its box). */
    private static AABB monBox(Vec3 at, double h, double w) {
        return new AABB(at.x - w / 2, at.y, at.z - w / 2, at.x + w / 2, at.y + h, at.z + w / 2).inflate(Math.max(0.5, 0.3 * Math.max(h, w)));
    }

    /** Nearer gesture close-ups tried after the two in CLOSE (ahead and aside at the end, ahead and aside at the start). */
    private static final double[][] HELD_CLOSE_NEAR = {{1.6, 1.5, 2.0, 1.9}, {1.3, 1.1, 1.6, 1.4}};

    /** The shares of the effect's reach the effect shot tries to hold, most first. */
    private static final double[] HELD_SHARES = {1.0, 0.9, 0.8, 0.7, 0.6};

    /** Ways round from straight in front of the Pokémon (degrees, both sides after the front): front on first. */
    private static final double[] HELD_TURNS = {30, 55, 80};

    private static final double[] HELD_ELEVATION = {4, 8, 12, 18, 26}, HELD_FOVS = {58, 64, 70, 76};

    /** The effect's core kept in the close fallbacks' picture (a share of its reach). */
    private static final double HELD_CORE = 0.3;

    /** Positions for the Dynamax shot from behind the trainer (back, aside): DYN_BEHIND's, its other side, then closer each side, then
     *  closer in and straight behind. */
    private static final double[][] HELD_DYN_BEHIND = {{3.4, 1.25}, {3.4, -1.25}, {2.2, 1.0}, {2.2, -1.0}, {1.6, 0.8}, {1.6, -0.8}, {1.2, 0.5},
            {1.2, -0.5}, {2.2, 0.0}};

    /** Close-up positions beside the trainer, short of the line of Pokémon 2.5 blocks ahead (ahead and aside at the end, ahead and aside
     *  at the start). Each close-up set is tried framed on the transforming Pokémon, then framed on the middle between this player and
     *  the boss, since a Pokémon off to one side would turn the first framing towards its neighbour. */
    private static final double[][] BESIDE_CLOSE = {{1.0, 1.9, 1.15, 2.3}, {0.9, 1.4, 1.1, 1.8}};

    private static String f1(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    /** Another raider by entity id, or null. */
    private static @Nullable LivingEntity otherTrainer(Scene scene, int id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || id < 0 || !(mc.level.getEntity(id) instanceof LivingEntity e)) return null;
        if (scene.others.contains(e)) return e;
        for (int t : BattleAnims.heldTrainers())
            if (t == id && e.distanceToSqr(scene.me) < 48 * 48) return e;
        return null;
    }

    /** From a point towards where a camera is wanted, pulled in short of the first block in the way (shoulder's way). */
    private static Vec3 pulledIn(Vec3 from, Vec3 want) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return from;
        var hit = mc.level.clip(new ClipContext(from, want, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return want;
        double len = from.distanceTo(want), d = Math.max(0, from.distanceTo(hit.getLocation()) - 0.35);
        return len < 1e-6 ? from : from.lerp(want, d / len);
    }

    /** The effect's box at a share of its reach (left and right of the Pokémon, up): across the Pokémon's front (a little depth), at
     *  its feet and its top (never below the Pokémon's own top), and over the middle. */
    private static Vec3[] vfxBox(Vec3 monAt, Vec3 fwd, Vec3 right, double[] reach, double h, double share) {
        double t = Math.max(h + 0.3, reach[2] * share);
        Vec3[] v = new Vec3[9];
        int n = 0;
        for (double a : new double[] {-1, 1})
            for (double b : new double[] {-1, 1}) {
                Vec3 c = monAt.add(fwd.scale(a * 0.6)).add(right.scale(b * (b < 0 ? reach[0] : reach[1]) * share));
                v[n++] = c.add(0, 0.05, 0);
                v[n++] = c.add(0, t, 0);
            }
        v[n] = monAt.add(0, t, 0);
        return v;
    }

    /** The narrowest of HELD_FOVS holding every point in the picture's inner 85% from cam (aimed at them), or NaN. */
    private static double heldFov(Vec3 cam, Vec3[] pts) {
        Vec3 at = aim(cam, pts);
        for (double fov : HELD_FOVS) {
            View v = look(cam, at, fov);
            boolean fits = true;
            for (Vec3 k : pts) fits &= onScreen(v, k, 0.85);
            if (fits) return fov;
        }
        return Double.NaN;
    }

    /**
     * The effect's reach where it can be seen (blocks left and right of the Pokémon along right, up from its feet): its whole reach cut
     * at the first block (a wall each side, the ceiling over it), the farthest of a few rays each way (the Pokémon's middle and top
     * height, either side of its front; over its middle and a block to each side), never inside the Pokémon's own size.
     */
    private static double[] reachIn(Vec3 monAt, Vec3 fwd, Vec3 right, double out, double top, double h, double w) {
        double[] r = new double[3];
        for (int side = 0; side < 2; side++) {
            double sgn = side == 0 ? -1 : 1, far = 0;
            for (double y : new double[] {h * 0.5, Math.max(h, 1.5)})
                for (double a : new double[] {-0.6, 0.6})
                    far = Math.max(far, rayTo(monAt.add(fwd.scale(a)).add(0, y, 0), right.scale(sgn), out));
            r[side] = Math.max(Math.min(out, w * 0.5 + 0.5), far);
        }
        double up = 0;
        for (double a : new double[] {-1, 0, 1})
            up = Math.max(up, h * 0.5 + rayTo(monAt.add(right.scale(a)).add(0, h * 0.5, 0), new Vec3(0, 1, 0), Math.max(0, top - h * 0.5)));
        r[2] = Math.max(Math.min(top, h + 0.3), up);
        return r;
    }

    /** How far from a point along a way before a block (a quarter-block step), at most max. */
    private static double rayTo(Vec3 from, Vec3 dir, double max) {
        for (double d = 0.25; d < max; d += 0.25)
            if (solidNear(from.add(dir.scale(d)), 0.0)) return Math.max(0, d - 0.25);
        return max;
    }

    /** How much of the effect's reach a shot holds (the largest share, in steps of 5%, whose box is all in the picture's inner 85%). */
    private static double heldShare(Vec3 cam, Vec3 at, double fov, Vec3 monAt, Vec3 fwd, Vec3 right, double[] reach, double h) {
        View v = look(cam, at, fov);
        for (int i = 20; i > 0; i--) {
            boolean fits = true;
            for (Vec3 k : vfxBox(monAt, fwd, right, reach, h, i / 20.0)) fits &= onScreen(v, k, 0.85);
            if (fits) return i / 20.0;
        }
        return 0;
    }

    /**
     * Plans a held battle's sequence shots:
     * <ul>
     * <li>The gesture close-up: the two positions in CLOSE on the item's side, then the other side, then nearer ones each side
     *     (HELD_CLOSE_NEAR), each path checked all the way. If none is clear, the view from the trainer's head towards the first,
     *     pulled in short of the first block and held still.</li>
     * <li>The effect and the reveal: one shot of the Pokémon, front on first, at the largest share of the effect's reach that fits
     *     (HELD_SHARES, with the Pokémon always whole), then turned round to its sides (HELD_TURNS). Below that come close fallbacks with
     *     the Pokémon and the effect's core (HELD_CORE) in the picture, then the Pokémon alone: over the trainer's shoulder, low from
     *     beside the Pokémon, close from its trainer's side, and as a last resort the trainer's shoulder view pulled in short of the
     *     blocks. Every one but the last needs no block within CLEARANCE, to be outside the grown Pokémon and every body, a clear line to
     *     the Pokémon's centre and top with no other Pokémon in front, and (except for the Pokémon-alone shots) a clear line to most of
     *     the effect's core. The reach is cut at the room's walls and ceiling (reachIn), since nothing past them can be seen. The effect
     *     shot is cut to from the close-up rather than reached by an arc.</li>
     * <li>A Dynamax: the shot from behind the trainer through the throw (HELD_DYN_BEHIND, checked), or else their shoulder view.</li>
     * </ul>
     * A big Pokémon on the other side (BIG or more, such as a Dynamax giant) doesn't count as a wall. The effect shot keeps out of its box
     * with otherRoom round it, and it may be in the picture or partly in front of the effect as long as the transforming Pokémon's centre
     * and top and 3 of the 5 points of the effect's core can be seen past it (through). At each share, positions where it hides none of
     * those (or the Pokémon's feet) are taken first.
     */
    private static ShowShot planStepped(Scene scene, ArenaShow.Show s, LivingEntity who, @Nullable Entity mon) {
        Vec3 base = who.position();
        // towards the middle between this player and the boss
        Vec3 towardsMid = new Vec3((scene.me.getX() + scene.foe.getX()) / 2 - base.x, 0, (scene.me.getZ() + scene.foe.getZ()) / 2 - base.z);
        towardsMid = towardsMid.lengthSqr() < 1e-6 ? Vec3.directionFromRotation(0, who.getYRot()).multiply(1, 0, 1).normalize() : towardsMid.normalize();
        Vec3 monAt = mon != null ? mon.position() : base.add(towardsMid.scale(3));
        Vec3 fwd = new Vec3(monAt.x - base.x, 0, monAt.z - base.z);
        fwd = fwd.lengthSqr() < 0.25 ? towardsMid : fwd.normalize();
        if (s.behind != null) monAt = s.behind;   // a Dynamax: out behind its trainer (DynamaxBehind)
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        double grow = s.kind == ArenaNet.DYNAMAX ? (s.fromScale > 0 && s.toScale > 0 ? s.toScale / s.fromScale : DYNAMAX_GROW) : 1.0;
        double own = s.kind == ArenaNet.DYNAMAX && mon instanceof PokemonEntity pm && pm.getPokemon().getScaleModifier() > 1e-4 ? s.fromScale / pm.getPokemon().getScaleModifier() : 1.0;
        double h0 = mon == null ? 1.0 : Math.max(0.4, mon.getBbHeight() * own), w0 = mon == null ? 1.0 : Math.max(0.4, mon.getBbWidth() * own);
        double h = h0 * grow, w = w0 * grow;
        AABB atClose = monBox(monAt, h0, w0), grown = monBox(monAt, h, w);
        double itemSide = s.wrist == ArenaNet.LEFT_WRIST && s.kind != ArenaNet.DYNAMAX ? -1 : 1;
        Vec3 head = base.add(0, 1.6, 0), monMid = monAt.add(0, h * 0.5, 0), monTop = monAt.add(0, h + 0.1, 0);
        ArenaVfx.Reach reach = ArenaVfx.of(s.kind, s.item, s.revealAfter, h0, w0);
        double out = reach.out() * VFX_ROOM, top = Math.max(h, reach.top()) * VFX_ROOM;
        int token = s.token, id = mon == null ? -1 : mon.getId();

        // the gesture close-up
        Vec3 closeFrom = null, closeTo = null, closeAt = null;
        String closeName = null;
        int closeTried = 0;
        double[][][] closeSets = {CLOSE, HELD_CLOSE_NEAR, BESIDE_CLOSE};
        String[] setNames = {"the usual", "nearer", "beside them, short of the Pokémon"};
        // the same places framed on the field after (fieldFwd: the trainer facing the middle between this player and the boss)
        Vec3 fieldFwd = towardsMid, fieldRight = new Vec3(-towardsMid.z, 0, towardsMid.x);
        Vec3[][] frames = {{fwd, right}, {fieldFwd, fieldRight}};
        for (int fr = 0; fr < frames.length && closeTo == null; fr++)
            for (int set = 0; set < closeSets.length && closeTo == null; set++)
                for (double sgn : new double[] {itemSide, -itemSide}) {
                    if (closeTo != null) break;
                    Vec3 f = frames[fr][0], r = frames[fr][1];
                    Vec3 at = base.add(r.scale(0.15 * sgn)).add(0, s.kind == ArenaNet.DYNAMAX ? DYNAMAX_CLOSE_AT : CLOSE_AT, 0);
                    for (double[] c : closeSets[set]) {
                        Vec3 to = base.add(f.scale(c[0])).add(r.scale(sgn * c[1])).add(0, CLOSE_Y, 0);
                        Vec3 from = base.add(f.scale(c[2])).add(r.scale(sgn * c[3])).add(0, CLOSE_Y + 0.05, 0);
                        closeTried++;
                        if (!pathClear(scene, from, to, at, at, CLOSE_FOV, CLOSE_FOV_IN, atClose, atClose, head)) continue;
                        // nobody between the camera and the trainer, nobody filling the picture
                        if (!raidSees(scene, from, head, who) || !raidSees(scene, to, head, who) || raidFilled(scene, look(from, at, CLOSE_FOV), who, base, RAID_PASSES[0])
                                || raidFilled(scene, look(to, at, CLOSE_FOV_IN), who, base, RAID_PASSES[0])) continue;
                        closeFrom = from;
                        closeTo = to;
                        closeAt = at;
                        closeName = setNames[set] + " on the " + (sgn == itemSide ? "item's" : "other") + " side" + (fr == 0 ? "" : ", framed on the field");
                        break;
                    }
                }
        if (closeTo == null) {
            closeAt = base.add(right.scale(0.15 * itemSide)).add(0, s.kind == ArenaNet.DYNAMAX ? DYNAMAX_CLOSE_AT : CLOSE_AT, 0);
            closeTo = closeFrom = pulledIn(head, base.add(fwd.scale(CLOSE[0][0])).add(right.scale(itemSide * CLOSE[0][1])).add(0, CLOSE_Y, 0));
            closeName = "pulled in short of the blocks (none clear)";
        }

        // the effect and the reveal
        // every other Pokémon out, the boss too
        List<PokemonEntity> otherMons = othersThan(scene, mon);
        // a big one of them (a Dynamax giant): seen past where it hides nothing that matters, not a wall
        List<AABB> bigBoxes = new ArrayList<>();
        PokemonEntity tallest = null;
        for (PokemonEntity o : otherMons)
            if (Math.max(o.getBbHeight(), o.getBbWidth()) >= BIG) {
                bigBoxes.add(o.getBoundingBox());
                if (tallest == null || o.getBbHeight() > tallest.getBbHeight()) tallest = o;
            }
        boolean big = !bigBoxes.isEmpty();
        // front on is from the boss's side whichever way the battle camera has it turned (raidFacing turns it to the shot)
        Vec3 face = new Vec3(scene.foe.getX() - monAt.x, 0, scene.foe.getZ() - monAt.z).normalize();
        Vec3 faceRight = new Vec3(-face.z, 0, face.x);
        Vec3[] monKeys = {monAt.add(0, 0.1, 0), monAt.add(0, h + 0.15, 0), monMid};
        Map<Vec3, Boolean> spotOk = new HashMap<>();
        Predicate<Vec3> ok = spot -> spotOk.computeIfAbsent(spot, c -> {
            if (grown.contains(c) || solidNear(c, CLEARANCE) || nearBody(scene, c, mon) || !sightClear(c, monMid) || !sightClear(c, monTop)) return false;
            // inside the dome, and no trainer in the way
            if (Math.hypot(c.x - scene.foe.getX(), c.z - scene.foe.getZ()) > RAID_OUT || c.y - scene.foe.getY() > RAID_HIGH) return false;
            if (hides(c, monMid, scene.me.position(), scene.me.getBbHeight(), scene.me.getBbWidth())) return false;
            for (Entity o : scene.others) if (hides(c, monMid, o.position(), o.getBbHeight(), o.getBbWidth())) return false;
            for (PokemonEntity o : otherMons) {
                boolean isBig = Math.max(o.getBbHeight(), o.getBbWidth()) >= BIG;
                if (isBig ? through(c, monMid, o.getBoundingBox()) || through(c, monTop, o.getBoundingBox())
                        : hides(c, monMid, o.position(), Math.max(0.4, o.getBbHeight()), Math.max(0.4, o.getBbWidth()))) return false;
            }
            return true;
        });
        // and the effect's core in sight too (its sides at the Pokémon's middle height: not seen past a pillar or through a gap)
        // the effect's reach in the room (cut at its walls and ceiling: what's past them can't be seen), and its core in sight from the
        // camera (most of HELD_CORE of it each side and over it: not seen past a pillar or through a gap)
        double[] room = reachIn(monAt, fwd, right, out, top, h, w);
        Vec3[] coreSeen = {monMid.add(right.scale(-room[0] * HELD_CORE)), monMid.add(right.scale(room[1] * HELD_CORE)),
                monAt.add(right.scale(-room[0] * HELD_CORE)).add(0, Math.max(h, room[2] * HELD_CORE), 0),
                monAt.add(right.scale(room[1] * HELD_CORE)).add(0, Math.max(h, room[2] * HELD_CORE), 0), monAt.add(0, Math.max(h + 0.3, room[2] * 0.6), 0)};
        Predicate<Vec3> okCore = spot -> {
            if (!ok.test(spot)) return false;
            int seen = 0;
            for (Vec3 k : coreSeen) if (sightClear(spot, k) && !throughAny(spot, k, bigBoxes)) seen++;
            return seen >= 3;
        };
        // how many of the Pokémon's and the core's points the big Pokémon hides from a place (0 without one): the places where it
        // hides none are taken first at each share
        Vec3[] bigKeys = concat(monKeys, coreSeen);
        ToIntFunction<Vec3> inTheWay = spot -> {
            if (!big) return 0;
            int n = 0;
            for (Vec3 k : bigKeys) if (throughAny(spot, k, bigBoxes)) n++;
            return n;
        };
        boolean[] passes = big ? new boolean[] {true, false} : new boolean[] {false};
        // the places round the Pokémon: front on (straight, then a little to each side), then turned round to its sides
        List<Vec3> spots = new ArrayList<>();
        List<String> spotNames = new ArrayList<>();
        for (double d : FRONT_DIST)
            for (double el : HELD_ELEVATION)
                for (double off : new double[] {0, itemSide * FRONT_ASIDE, -itemSide * FRONT_ASIDE}) {
                    spots.add(monAt.add(face.scale(d)).add(faceRight.scale(off * d)).add(0, 1.0 + d * Math.tan(Math.toRadians(el)), 0));
                    spotNames.add("front on");
                }
        for (double turn : HELD_TURNS)
            for (double d : FRONT_DIST)
                for (double el : HELD_ELEVATION)
                    for (double sgn : new double[] {itemSide, -itemSide}) {
                        double a = Math.toRadians(turn * sgn);
                        Vec3 dir = face.scale(Math.cos(a)).add(faceRight.scale(Math.sin(a)));
                        spots.add(monAt.add(dir.scale(d)).add(0, 1.0 + d * Math.tan(Math.toRadians(el)), 0));
                        spotNames.add(Math.round(turn) + " degrees round to its " + (sgn > 0 ? "right" : "left"));
                    }
        Vec3 wide = null;
        double wideFov = HELD_FOVS[0];
        Vec3[] extra = new Vec3[0];
        String wideName = null;
        int tried = 0;
        if (mon != null) {
            // near, nobody in the way or filling the picture, then what that leaves (RAID_PASSES)
            String side = Math.round(HELD_TURNS[HELD_TURNS.length - 1]) + " ";
            for (double[] pass : RAID_PASSES)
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
        for (double share : HELD_SHARES) {
            if (wide != null) break;
            Vec3[] box = vfxBox(monAt, fwd, right, room, h, share);
            Vec3[] all = concat(monKeys, box);
            for (boolean strict : passes)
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
            if (wide != null) break;
        }
        if (wide == null) {
            // the close fallbacks: over the trainer's shoulder onto their Pokémon, low from beside it, close on it from its trainer's side
            List<Vec3> close = new ArrayList<>();
            List<String> closeNames = new ArrayList<>();
            for (double[] c : new double[][] {{2.6, 1.0, 2.4}, {2.0, 0.9, 2.1}, {1.5, 0.8, 1.9}})
                for (double sgn : new double[] {itemSide, -itemSide}) {
                    close.add(base.add(fwd.scale(-c[0])).add(right.scale(sgn * c[1])).add(0, c[2], 0));
                    closeNames.add("over the trainer's shoulder onto their Pokémon");
                }
            for (double m : new double[] {2.6, 1.9, 1.3})
                for (double sgn : new double[] {itemSide, -itemSide}) {
                    double side = w * 0.5 + m + 0.4 * h;
                    close.add(monAt.add(faceRight.scale(sgn * side)).add(face.scale(side * 0.5)).add(0, 0.5, 0));
                    closeNames.add("low from beside the Pokémon");
                }
            for (double m : new double[] {2.4, 1.8, 1.3})
                for (double off : new double[] {0.6 * itemSide, -0.6 * itemSide}) {
                    double back = w * 0.5 + m + 0.5 * h;
                    close.add(monAt.add(fwd.scale(-back)).add(right.scale(off)).add(0, 1.2 + 0.3 * h, 0));
                    closeNames.add("close on the Pokémon from its trainer's side");
                }
            Vec3[] core = vfxBox(monAt, fwd, right, room, h, HELD_CORE);
            for (Vec3[] need : new Vec3[][] {concat(monKeys, core), monKeys}) {
                for (boolean strict : passes)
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

        // a Dynamax: behind the trainer through the throw
        Vec3 behind = null;
        String behindName = "";
        if (s.kind == ArenaNet.DYNAMAX) {
            if (s.behind != null) {   // thrown behind: the trainer turned round
                Vec3 back = new Vec3(s.behind.x - base.x, 0, s.behind.z - base.z).normalize();
                frames = new Vec3[][] {{back, new Vec3(-back.z, 0, back.x)}};
            }
            Vec3 at = base.add(frames[0][0].scale(DYN_BEHIND[3])).add(0, DYN_BEHIND[4], 0), chest = base.add(0, 1.2, 0);
            // framed on the Pokémon and then on the field (the look stays dynamaxBeats', at)
            double[][] places = HELD_DYN_BEHIND;
            int behindTried = 0;
            for (int fr = 0; fr < frames.length && behind == null; fr++)
                for (int i = 0; i < places.length && behind == null; i++, behindTried++) {
                    Vec3 c = base.add(frames[fr][0].scale(-places[i][0])).add(frames[fr][1].scale(places[i][1])).add(0, DYN_BEHIND[2], 0);
                    if (solidNear(c, CLEARANCE) || nearBody(scene, c) || !sightClear(c, at) || !sightClear(c, chest)) continue;
                    behind = c;
                    behindName = String.format(Locale.ROOT, "; the throw from behind: %.1f back, %.1f aside%s%s", places[i][0], places[i][1],
                            fr == 0 ? "" : ", framed on the field", behindTried == 0 ? "" : " (" + behindTried + " not clear)");
                }
            if (behind == null) {
                behind = shoulder(who, at, 2.4, 0.8, 0.9);
                behindName = "; the throw from the trainer's shoulder view (none behind clear)";
            }
        }
        if (RaidDenPlus.LOGGER.isDebugEnabled()) {
            double share = heldShare(wide, aim(wide, concat(monKeys, extra)), wideFov, monAt, fwd, right, room, h);
            RaidDenPlus.LOGGER.debug("Transformation shots: the gesture close-up {} ({} tried); the effect and the reveal {}, fov {}, holding {}% of the effect's reach in the room ({} left, {} right, {} up of its {} out, {} up; {} tried){}",
                    closeName, closeTried, wideName, Math.round(wideFov), Math.round(share * 100), f1(room[0]), f1(room[1]), f1(room[2]), f1(out), f1(top), tried, behindName);
        }
        return new ShowShot(token, closeFrom, closeTo, closeAt, wide, wideFov, base, monAt, h, extra, behind);
    }

    /**
     * Whether an eased move from one place to another (looking from one point to another, the fov going between) is good all the way:
     * never in or against a block, never in or against a trainer or a Pokémon (the transforming one at its size along the way, from
     * monFrom to monTo), a clear line to the trainer's head along the way while it's in the picture.
     */
    private static boolean pathClear(Scene scene, Vec3 from, Vec3 to, Vec3 lookFrom, Vec3 lookTo, double fovFrom, double fovTo, AABB monFrom, AABB monTo,
                                     Vec3 head) {
        int n = Math.max(14, (int) Math.ceil(from.distanceTo(to) / 0.6));
        for (int i = 0; i <= n; i++) {
            double v = smoother(i / (double) n);
            Vec3 c = from.lerp(to, v);
            View view = look(c, lookFrom.lerp(lookTo, v), fovFrom + (fovTo - fovFrom) * v);
            double g = i / (double) n;
            AABB mon = new AABB(monFrom.minX + (monTo.minX - monFrom.minX) * g, monFrom.minY + (monTo.minY - monFrom.minY) * g, monFrom.minZ + (monTo.minZ - monFrom.minZ) * g,
                    monFrom.maxX + (monTo.maxX - monFrom.maxX) * g, monFrom.maxY + (monTo.maxY - monFrom.maxY) * g, monFrom.maxZ + (monTo.maxZ - monFrom.maxZ) * g);
            if (solidNear(c, CLEARANCE) || mon.contains(c) || nearBody(scene, c)) return false;
            if (onScreen(view, head) && !sightClear(c, head)) return false;
        }
        return true;
    }

    /** In or against a Pokémon (its box with 0.6 of its size round it) or within BODY_NEAR of a trainer. */
    private static boolean nearBody(Scene scene, Vec3 c) {
        for (PokemonEntity e : scene.mons())
            if (e.getBoundingBox().inflate(Math.max(0.5, 0.6 * Math.max(e.getBbHeight(), e.getBbWidth()))).contains(c)) return true;
        if (scene.me.getBoundingBox().inflate(BODY_NEAR).contains(c)) return true;
        for (Entity o : scene.others)
            if (o.getBoundingBox().inflate(o instanceof PokemonEntity e ? Math.max(0.5, 0.6 * Math.max(e.getBbHeight(), e.getBbWidth())) : BODY_NEAR).contains(c))
                return true;
        return false;
    }

    /** planStepped's effect shot places: nearBody, but every Pokémon other than the transforming one with otherRoom round it. */
    private static boolean nearBody(Scene scene, Vec3 c, @Nullable Entity transforming) {
        for (PokemonEntity e : scene.mons())
            if (e.getBoundingBox().inflate(room(e, transforming)).contains(c)) return true;
        if (scene.me.getBoundingBox().inflate(BODY_NEAR).contains(c)) return true;
        for (Entity o : scene.others)
            if (o.getBoundingBox().inflate(o instanceof PokemonEntity e ? room(e, transforming) : BODY_NEAR).contains(c)) return true;
        return false;
    }

    private static double room(PokemonEntity e, @Nullable Entity transforming) {
        double size = Math.max(e.getBbHeight(), e.getBbWidth());
        return e == transforming ? Math.max(0.5, 0.6 * size) : otherRoom(size);
    }

    /** The room kept round a Pokémon that isn't the one transforming: nearBody's 0.6 of its size for an ordinary one (up to 1.67
     *  blocks: unchanged), a big one (a Dynamax giant) a block or monBox's 0.3 of its size: near it is fine, in it never. */
    static double otherRoom(double size) {
        return Math.max(0.5, Math.min(0.6 * size, Math.max(1.0, 0.3 * size)));
    }

    /** From this size (blocks, its box's larger side) the other side's Pokémon is a big one to planStepped (a 2x Dynamax and up). */
    private static final double BIG = 2.0;

    /** Through any of the boxes (through). */
    private static boolean throughAny(Vec3 a, Vec3 b, List<AABB> boxes) {
        for (AABB box : boxes) if (through(a, b, box)) return true;
        return false;
    }

    /** Every Pokémon out but this one. */
    private static List<PokemonEntity> othersThan(Scene scene, @Nullable Entity mon) {
        List<PokemonEntity> out = scene.mons();
        out.remove(mon);
        return out;
    }

    /** Whether the line from a to b passes through the box (a in it counts). */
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
