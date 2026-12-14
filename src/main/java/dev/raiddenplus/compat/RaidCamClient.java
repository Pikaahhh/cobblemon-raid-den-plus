package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.maxmove.MaxMovesClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Client side of the Max raid camera. As in Sword and Shield's Max raids, the battle camera (SvRaidIntroClient.battleView) cuts to
 * whoever is acting, on every raider's client, as the server reports it ({@link RaidCam.Act}):
 * <ul>
 * <li>A raider's move: a short side-on shot of the trainer and Pokémon as the move is called (skipped for this player's own
 *     trainer, whom the battle camera never shows), then a low shot over the Pokémon's shoulder towards its target, pushing in
 *     slowly while Cobblemon's move animation plays.</li>
 * <li>A helper's attack at the end of a turn: the attack shot straight away.</li>
 * <li>The boss's move: a low shot up at the giant as it winds up ({@link #WIND}), then a cut to the Pokémon it hits, from the
 *     boss's side so their hurt animation faces the camera. Several targets are framed together.</li>
 * <li>A Dynamax running out ({@link RaidCam#SHRINK}): a wide shot of the giant whole from its boss's side and off to one, low, its
 *     trainer small in front of it, pushing in slowly as it shrinks in its red burst (arena.DynamaxShrinkClient); over once it is
 *     its normal size and has shone.</li>
 * <li>A Max Move: its own camera (maxmove.MaxMovesClient, which look.mixin.RaidCameraMixin puts ahead of this) while it plays,
 *     and no shot from here after it, since the move is over by then and the shot would hold on a still Pokémon. A Max Move seen
 *     without its camera (a spread move's copy from another battle) gets the usual shot while it plays.</li>
 * <li>Anyone's transformation: the same sequence as the player's own (arena.ArenaCamera.raidView), which ends the current shot
 *     ({@link #yieldTo}).</li>
 * </ul>
 * One shot at a time, in the order the server sends them. Each holds until the next arrives, until this player's move menu
 * opens (Cobblemon's mustChoose), or until {@link #LONGEST_AFTER} past the move's length. Shots are planned once from where
 * everyone stands, so a lunge or hop doesn't swing them, and each candidate is checked before use: the eye outside blocks and
 * {@link #ROOM} from every body, a clear line to the subjects, nobody in front of them (a second, looser pass drops this) and
 * everyone in frame. If nothing passes, the first candidate is pulled in short of the first block, as the battle camera does.
 */
public final class RaidCamClient {
    /** Seconds: the same user's same move within this is one action (a spread move told by every battle it's used in). */
    static final double MERGE = 1.5;
    /** Seconds: the call shot on a raider's trainer and Pokémon; the boss's wind-up shot. */
    static final double CALL = 0.7, WIND = 1.1;
    /** Seconds: a move's length when it isn't known (Cobblemon's action effects run 1.5 to 3 s before the damage), and the longest
     *  a shot is held past the move's length. */
    static final double GUESS = 2.5, LONGEST_AFTER = 7;
    /** The lenses (degrees, vertical). */
    static final double LENS_CALL = 42, LENS_ATTACK = 48, LENS_WIND = 55, LENS_HIT = 45, LENS_SHRINK = 52;
    /** Blocks kept from every body's drawn box. */
    static final double ROOM = 0.8;
    /** How much of the way to what it looks at each shot pushes in over its time. */
    static final double PUSH = 0.08;

    private static final class Shot {
        final RaidCam.Act act;
        final double start;
        final LinkedHashSet<Integer> targets = new LinkedHashSet<>();
        /** A Max Move filmed by its own camera here (MaxMovesClient.filming as it came): nothing of this shot is shown. */
        boolean maxFilmed;
        boolean shown, replan;
        int beat = -1;
        double beatFrom, beatTo;
        Vec3 from = Vec3.ZERO, to = Vec3.ZERO, look = Vec3.ZERO;
        double lens = LENS_ATTACK;

        Shot(RaidCam.Act act, double start) {
            this.act = act;
            this.start = start;
            for (int t : act.targets()) targets.add(t);
        }

        double length() {
            return act.length() > 0 ? act.length() : GUESS;
        }
    }

    private static @Nullable Shot shot;
    private static double lens = -1;

    private RaidCamClient() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RaidCam.Act.TYPE, (payload, context) -> context.client().execute(() -> got(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            shot = null;
            lens = -1;
        });
    }

    private static double now() {
        return SceneClock.seconds();
    }

    /** The lens of the shot on screen (degrees), or -1 (SvRaidIntroClient.battleLens). */
    static double lens() {
        return lens;
    }

    /** arena.ArenaCamera.raidView: whether another trainer's transformation is filmed here. In a Max den it always is; the server
     *  sends it to the raid's other players (RaidCam.audience). */
    public static boolean films(int trainer) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && SvRaidDensClient.max() && mc.level.getEntity(trainer) instanceof LivingEntity e && !e.isRemoved();
    }

    /** Something of the battle's own took the camera (a transformation's sequence): the shot before it is over. */
    static void yieldTo(String what) {
        Shot s = shot;
        if (s != null) end(s, what + " took the camera");
    }

    /** The battle camera's over (the battle's done, or a scene has the camera). */
    static void reset(String why) {
        Shot s = shot;
        if (s != null) end(s, why);
    }

    private static void got(RaidCam.Act a) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || SvRaidDensClient.type() == null) return;
        double now = now();
        Shot s = shot;
        if (s != null && s.act.user() == a.user() && s.act.move().equals(a.move()) && now - s.start < MERGE) {
            int had = s.targets.size();
            for (int t : a.targets()) s.targets.add(t);
            if (s.targets.size() != had) {
                s.replan = true;
                RaidDenPlus.LOGGER.debug("Raid camera: {}'s {} has {} target(s) after another battle's report", a.who(), moveName(a.move()), s.targets.size());
            }
            return;
        }
        if (s != null && s.shown) RaidDenPlus.LOGGER.debug("Raid action shot of {}'s {} over (the next action)", s.act.who(), moveName(s.act.move()));
        Shot next = new Shot(a, now);
        // the move's Play arrives before this report (MaxMoves sends it first), so its own camera is already known
        next.maxFilmed = a.max() && MaxMovesClient.filming(a.user());
        shot = next;
    }

    /** SvRaidIntroClient.battleView, after a transformation's sequence and before the battle camera: the action's shot this frame,
     *  or null when there is none or this player's move menu is up. */
    static SvRaidIntroClient.@Nullable View view(Minecraft mc, float partial, @Nullable PokemonEntity boss) {
        Shot s = shot;
        if (s == null || mc.level == null || mc.player == null) {
            lens = -1;
            return null;
        }
        // a Max Move filmed by its own camera has had its shot; RaidCameraMixin only asks here once that camera is done
        if (s.maxFilmed) return end(s, "the Max Move's own camera filmed it");
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle != null && battle.getMustChoose()) return end(s, "the move menu is up");
        double t = now() - s.start;
        if (t > s.length() + LONGEST_AFTER) return end(s, "nothing new came");
        if (s.act.kind() == RaidCam.SHRINK && t > s.length()) return end(s, "its normal size again");
        Entity user = mc.level.getEntity(s.act.user());
        if (!(user instanceof LivingEntity) || user.isRemoved()) return end(s, "its Pokémon is gone");
        List<Entity> targets = new ArrayList<>();
        for (int id : s.targets) {
            Entity e = mc.level.getEntity(id);
            if (e != null && !e.isRemoved() && e != user) targets.add(e);
        }
        if (targets.isEmpty() && s.act.kind() != RaidCam.BOSS && s.act.kind() != RaidCam.SHRINK && boss != null && boss != user) targets.add(boss);
        Entity trainer = s.act.trainer() < 0 ? null : mc.level.getEntity(s.act.trainer());
        boolean call = s.act.kind() == RaidCam.MOVE && !s.act.max() && trainer instanceof LivingEntity && trainer != mc.player && !trainer.isRemoved();
        int beat;
        double from, to;
        if (s.act.kind() == RaidCam.SHRINK) {
            beat = 0;
            from = 0;
            to = s.length();
        } else if (s.act.kind() == RaidCam.BOSS) {
            boolean wind = t < WIND && !targets.isEmpty();
            beat = wind ? 0 : 1;
            from = wind ? 0 : targets.isEmpty() ? 0 : WIND;
            to = wind ? WIND : Math.max(from + 3, s.length() + MaxPace.GAP_TICKS / 20.0);
        } else {
            boolean calling = call && t < CALL;
            beat = calling ? 0 : 1;
            from = calling ? 0 : call ? CALL : 0;
            to = calling ? CALL : Math.max(from + 3, s.length() + MaxPace.GAP_TICKS / 20.0);
        }
        if (beat != s.beat || s.replan) {
            boolean planned;
            try {
                planned = plan(mc, s, beat, user, trainer, targets, boss);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't plan a raid camera shot", e);
                planned = false;
            }
            if (!planned) return end(s, "no shot");
            s.beat = beat;
            s.replan = false;
            s.beatFrom = from;
            s.beatTo = to;
            if (!s.shown) {
                s.shown = true;
                RaidDenPlus.LOGGER.debug("Raid camera: showing {}'s {}{}", s.act.who(), moveName(s.act.move()), on(mc, targets));
            }
        }
        double u = ease((t - s.beatFrom) / Math.max(0.1, s.beatTo - s.beatFrom));
        lens = s.lens;
        return SvRaidIntroClient.toView(s.from.lerp(s.to, u), s.look);
    }

    private static SvRaidIntroClient.@Nullable View end(Shot s, String why) {
        if (shot == s) shot = null;
        lens = -1;
        if (s.shown) RaidDenPlus.LOGGER.debug("Raid action shot of {}'s {} over, back to the battle camera ({})", s.act.who(), moveName(s.act.move()), why);
        else RaidDenPlus.LOGGER.debug("Raid action shot of {}'s {} not shown ({})", s.act.who(), moveName(s.act.move()), why);
        return null;
    }

    // ------------------------------------------------------------------ the shots

    /** One candidate: the eye at the beat's start and end, what it looks at, the lens, what it's of. */
    private record Cand(Vec3 from, Vec3 to, Vec3 look, double lens, List<Entity> of, String name) {
    }

    private static boolean plan(Minecraft mc, Shot s, int beat, Entity user, @Nullable Entity trainer, List<Entity> targets, @Nullable Entity boss) {
        List<Cand> cands = new ArrayList<>();
        int first = (user.getId() & 1) == 0 ? 1 : -1;   // the side tried first, by the Pokémon, so the shots vary
        if (s.act.kind() == RaidCam.SHRINK) {
            shrinking(cands, user, boss, first);
        } else if (s.act.kind() == RaidCam.BOSS) {
            if (beat == 0) windUp(cands, user, targets, first);
            else hit(cands, user, targets, first);
        } else if (beat == 0 && trainer != null) {
            call(cands, trainer, user, first);
        } else {
            Entity target = targets.isEmpty() ? null : targets.getFirst();
            attack(cands, user, target, first);
        }
        if (cands.isEmpty()) return false;
        List<Entity> bodies = bodies(mc, user);
        String beatName = s.act.kind() == RaidCam.SHRINK ? "the Dynamax end" : s.act.kind() == RaidCam.BOSS ? beat == 0 ? "the boss winding up" : "the hit"
                : beat == 0 ? "the call" : "the attack";
        for (int pass = 0; pass < 2; pass++) {
            for (Cand c : cands) {
                if (!clear(mc, c, bodies, pass == 0)) continue;
                take(s, c.from, c.to, c.look, c.lens);
                RaidDenPlus.LOGGER.debug("Raid camera, {}: {} ({}), eye at {}, lens {}", beatName, c.name, pass == 0 ? "clear" : "clear of blocks, someone in front",
                        fmt(c.from), Math.round(c.lens));
                return true;
            }
        }
        // nothing clear: pull the first candidate in short of the first block, as the battle camera does
        Cand c = cands.getFirst();
        Vec3 aim = c.of.isEmpty() ? c.look : mid(c.of.getFirst(), 0.55);
        Vec3 from = pulledIn(mc, aim, c.from), to = pulledIn(mc, aim, c.to);
        take(s, from, to, c.look, c.lens);
        RaidDenPlus.LOGGER.debug("Raid camera, {}: none of {} shots clear, {} pulled in to {}, lens {}", beatName, cands.size(), c.name, fmt(from), Math.round(c.lens));
        return true;
    }

    private static void take(Shot s, Vec3 from, Vec3 to, Vec3 look, double lens) {
        s.from = from;
        s.to = to;
        s.look = look;
        s.lens = lens;
    }

    /** The attack: low behind the Pokémon, over its shoulder, its target ahead (the giant's chest), both in the frame. */
    private static void attack(List<Cand> out, Entity user, @Nullable Entity target, int first) {
        Vec3 up = user.position();
        double uh = height(user), uw = width(user);
        Vec3 f = target == null ? flat(user.getLookAngle()) : flat(target.position().subtract(up));
        Vec3 r = new Vec3(-f.z, 0, f.x);
        double rise = uh > 5 ? uh * 0.4 : Math.min(4, Math.max(0.8, uh * 0.55 + 0.5));
        Vec3 uMid = mid(user, 0.55);
        Vec3 tMid = target == null ? up.add(f.scale(10)).add(0, uh * 0.5, 0) : target.position().add(0, Math.min(height(target) * 0.45, 6), 0);
        List<Entity> of = target == null ? List.of(user) : List.of(user, target);
        for (double k : new double[] {1.0, 0.8, 0.62, 0.48, 1.3}) {
            for (int side : new int[] {first, -first}) {
                double back = Math.max(1.6 + uw * 0.5, (uh * 1.5 + uw * 0.5 + 2.6) * k), off = (uw * 0.5 + 1.2 + uh * 0.35) * k;
                Vec3 cam = up.subtract(f.scale(back)).add(r.scale(side * off)).add(0, rise, 0);
                Vec3 look = between(cam, uMid, tMid, 0.42);
                if (!inFrame(cam, look, LENS_ATTACK, uMid) || !inFrame(cam, look, LENS_ATTACK, tMid)) continue;
                out.add(new Cand(cam, cam.lerp(uMid, PUSH), look, LENS_ATTACK, of, "behind the Pokémon, " + (side > 0 ? "right" : "left") + " shoulder x" + k));
            }
        }
    }

    /** The call: the trainer and the Pokémon side-on, from a little ahead of them so their faces show. */
    private static void call(List<Cand> out, Entity trainer, Entity user, int first) {
        Vec3 a = flat(user.position().subtract(trainer.position()));
        double apart = Math.hypot(user.getX() - trainer.getX(), user.getZ() - trainer.getZ());
        Vec3 p = new Vec3(-a.z, 0, a.x), middle = trainer.position().lerp(user.position(), 0.5);
        double uh = height(user);
        Vec3 look = middle.add(0, Math.max(1.0, Math.min(uh * 0.45, 3)), 0);
        for (double k : new double[] {1.0, 0.8, 1.25, 0.65}) {
            for (int side : new int[] {first, -first}) {
                double d = Math.max(4, apart * 0.75 + uh * 0.8 + 1.5) * k;
                Vec3 cam = middle.add(p.scale(side * d)).add(a.scale(d * 0.45)).add(0, 1.5, 0);
                if (!inFrame(cam, look, LENS_CALL, mid(trainer, 0.6)) || !inFrame(cam, look, LENS_CALL, mid(user, 0.5))) continue;
                out.add(new Cand(cam, cam.lerp(look, PUSH * 0.75), look, LENS_CALL, List.of(trainer, user), "the trainer and the Pokémon, " + (side > 0 ? "right" : "left") + " x" + k));
            }
        }
    }

    /** The Dynamax end: the giant whole, from its boss's side (its face, its trainer in front of it) and off to one, low, looking up at
     *  its middle, pushing in a little more than the other shots as it shrinks. */
    private static void shrinking(List<Cand> out, Entity mon, @Nullable Entity boss, int first) {
        Vec3 mp = mon.position();
        Vec3 f = boss == null ? flat(mon.getLookAngle()) : flat(boss.position().subtract(mp)), r = new Vec3(-f.z, 0, f.x);
        double h = height(mon), w = width(mon);
        Vec3 look = mp.add(0, h * 0.42, 0);
        for (double k : new double[] {1.0, 0.85, 1.2, 0.7}) {
            for (int side : new int[] {first, -first}) {
                double d = (h * 0.95 + w * 0.5 + 3) * k;
                Vec3 cam = mp.add(f.scale(d)).add(r.scale(side * d * 0.45)).add(0, 1.4 + h * 0.08, 0);
                if (!inFrame(cam, look, LENS_SHRINK, mp.add(0, h * 0.95, 0)) || !inFrame(cam, look, LENS_SHRINK, mp.add(0, 0.2, 0))) continue;
                out.add(new Cand(cam, cam.lerp(look, PUSH * 2), look, LENS_SHRINK, List.of(mon), "the giant whole, " + (side > 0 ? "right" : "left") + " x" + k));
            }
        }
    }

    /** The boss winding up: low, between it and whom it attacks and off to a side, looking up at the giant whole. */
    private static void windUp(List<Cand> out, Entity boss, List<Entity> targets, int first) {
        Vec3 bp = boss.position(), tc = centre(targets);
        Vec3 f = flat(bp.subtract(tc)), r = new Vec3(-f.z, 0, f.x);
        double gap = Math.hypot(bp.x - tc.x, bp.z - tc.z), bh = height(boss), bw = width(boss);
        Vec3 look = bp.add(0, bh * 0.6, 0);
        for (double k : new double[] {0.7, 0.85, 1.0, 0.55}) {
            for (int side : new int[] {first, -first}) {
                double d = Math.max(bw * 0.5 + 3, gap * k);
                Vec3 cam = bp.subtract(f.scale(d)).add(r.scale(side * (bw * 0.3 + 2 + gap * 0.15))).add(0, 1.2, 0);
                if (!inFrame(cam, look, LENS_WIND, bp.add(0, bh * 0.92, 0)) || !inFrame(cam, look, LENS_WIND, bp.add(0, bh * 0.08, 0))) continue;
                out.add(new Cand(cam, cam.lerp(look, PUSH * 0.5), look, LENS_WIND, List.of(boss), "low up at the boss, " + (side > 0 ? "right" : "left") + " x" + k));
            }
        }
    }

    /** The hit: on the Pokémon it attacks, from the boss's side and off to one, so they face the camera as it lands; all of them
     *  framed together when there are several. */
    private static void hit(List<Cand> out, Entity boss, List<Entity> targets, int first) {
        if (targets.isEmpty()) return;
        Vec3 tc = centre(targets);
        Vec3 f = flat(boss.position().subtract(tc)), r = new Vec3(-f.z, 0, f.x);
        double th = 0, spread = 0;
        for (Entity e : targets) {
            th = Math.max(th, height(e));
            spread = Math.max(spread, Math.hypot(e.getX() - tc.x, e.getZ() - tc.z) + width(e) * 0.5);
        }
        Vec3 look = tc.add(0, Math.min(th * 0.5, 4), 0);
        for (double k : new double[] {1.0, 0.8, 1.25, 0.62}) {
            for (int side : new int[] {first, -first}) {
                double d = (th * 1.3 + spread + 2.5) * k;
                Vec3 cam = tc.add(f.scale(d)).add(r.scale(side * d * 0.7)).add(0, Math.min(5, th * 0.55 + 0.7), 0);
                boolean all = true;
                for (Entity e : targets) all &= inFrame(cam, look, LENS_HIT, mid(e, 0.5));
                if (!all) continue;
                out.add(new Cand(cam, cam.lerp(look, PUSH), look, LENS_HIT, targets, "on the Pokémon hit, " + (side > 0 ? "right" : "left") + " x" + k));
            }
        }
    }

    // ------------------------------------------------------------------ checks

    /** Everybody near: the Pokémon, players and helpers within 48 blocks of the acting one. */
    private static List<Entity> bodies(Minecraft mc, Entity near) {
        return mc.level.getEntities((Entity) null, near.getBoundingBox().inflate(48, 16, 48),
                e -> !e.isRemoved() && !e.isInvisible() && (e instanceof PokemonEntity || e instanceof Player || e instanceof HelperNpc));
    }

    /** The eye in no block and kept from every body, a clear line to each subject's middle and top, and (strict) nobody else
     *  between the eye and a subject. */
    private static boolean clear(Minecraft mc, Cand c, List<Entity> bodies, boolean strict) {
        for (Vec3 eye : new Vec3[] {c.from, c.to}) {
            if (SvRaidIntroClient.solidAt(mc, eye) != null) return false;
            for (Entity e : bodies) if (box(e).inflate(ROOM).contains(eye)) return false;
            for (Entity of : c.of) {
                if (blocked(mc, eye, mid(of, 0.5)) || blocked(mc, eye, mid(of, 0.9))) return false;
                if (!strict) continue;
                Vec3 m = mid(of, 0.5);
                for (Entity e : bodies) {
                    if (c.of.contains(e)) continue;
                    if (box(e).deflate(0.1).clip(eye, m).isPresent()) return false;
                }
            }
        }
        return true;
    }

    private static boolean blocked(Minecraft mc, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)).getType() != HitResult.Type.MISS;
    }

    /** The eye pulled in from want towards from, short of the first block, and out of any block it's still in. */
    private static Vec3 pulledIn(Minecraft mc, Vec3 from, Vec3 want) {
        var hit = mc.level.clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        Vec3 cam = want;
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 back = want.subtract(from);
            double len = back.length(), keep = Math.max(0.8, hit.getLocation().distanceTo(from) - 0.35);
            cam = len < 1e-6 ? want : from.add(back.scale(keep / len));
        }
        for (int i = 0; i < 16 && SvRaidIntroClient.solidAt(mc, cam) != null; i++) cam = cam.lerp(from, 0.12);
        return cam;
    }

    /** Whether a point is in the picture (inside 0.9 of it each way) from the eye looking at look with this vertical lens. */
    private static boolean inFrame(Vec3 eye, Vec3 look, double lensDeg, Vec3 point) {
        Vec3 fwd = look.subtract(eye).normalize(), right = fwd.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-6) return false;
        right = right.normalize();
        Vec3 up = right.cross(fwd), to = point.subtract(eye);
        double z = to.dot(fwd);
        if (z < 0.5) return false;
        Minecraft mc = Minecraft.getInstance();
        double aspect = Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
        double tanV = Math.tan(Math.toRadians(lensDeg) / 2), tanH = tanV * aspect;
        return Math.abs(to.dot(right) / z) < 0.9 * tanH && Math.abs(to.dot(up) / z) < 0.9 * tanV;
    }

    /** A point looked at between two, so both are in the picture: the directions to them mixed (w of the first). */
    private static Vec3 between(Vec3 eye, Vec3 a, Vec3 b, double w) {
        Vec3 d = a.subtract(eye).normalize().scale(w).add(b.subtract(eye).normalize().scale(1 - w));
        return eye.add((d.lengthSqr() < 1e-6 ? b.subtract(eye) : d).normalize().scale(10));
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 h = new Vec3(v.x, 0, v.z);
        return h.lengthSqr() < 1e-6 ? new Vec3(0, 0, -1) : h.normalize();
    }

    private static Vec3 centre(List<Entity> es) {
        if (es.isEmpty()) return Vec3.ZERO;
        Vec3 sum = Vec3.ZERO;
        for (Entity e : es) sum = sum.add(e.position());
        return sum.scale(1.0 / es.size());
    }

    private static Vec3 mid(Entity e, double share) {
        return e.position().add(0, height(e) * share, 0);
    }

    /** The drawn size: a Pokémon's form hitbox at its scale (Raid Dens enlarges the boss's real box for clicking), else the box. */
    private static double height(Entity e) {
        return e instanceof PokemonEntity ? Math.max(0.4, SvRaidIntroClient.drawnHeight(e)) : e.getBbHeight();
    }

    private static double width(Entity e) {
        return e instanceof PokemonEntity ? Math.max(0.4, SvRaidIntroClient.drawnWidth(e)) : e.getBbWidth();
    }

    private static AABB box(Entity e) {
        double h = height(e), w = width(e) * 0.5;
        Vec3 p = e.position();
        return new AABB(p.x - w, p.y, p.z - w, p.x + w, p.y + h, p.z + w);
    }

    private static double ease(double u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * (3 - 2 * u);
    }

    private static String moveName(String id) {
        var move = Moves.getByName(id);
        return move != null ? move.getDisplayName().getString() : id;
    }

    private static String on(Minecraft mc, List<Entity> targets) {
        if (targets.isEmpty()) return "";
        StringBuilder out = new StringBuilder(" on ");
        for (int i = 0; i < targets.size(); i++) {
            Entity e = targets.get(i);
            if (i > 0) out.append(i == targets.size() - 1 ? " and " : ", ");
            if (e instanceof PokemonEntity p) {
                String owner = p.getOwnerUUID() == null ? "" : mc.player.getUUID().equals(p.getOwnerUUID()) ? "this player's " : "";
                if (owner.isEmpty() && p.getOwnerUUID() != null && mc.level.getPlayerByUUID(p.getOwnerUUID()) instanceof Player o)
                    owner = o.getName().getString() + "'s ";
                out.append(owner).append(p.getPokemon().getSpecies().getName());
            } else out.append(e.getName().getString());
        }
        return out.toString();
    }

    private static String fmt(Vec3 v) {
        return String.format(Locale.ROOT, "(%.1f %.1f %.1f)", v.x, v.y, v.z);
    }
}
