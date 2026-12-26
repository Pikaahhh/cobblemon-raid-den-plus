package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.moves.Moves;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidCamFrame.Body;
import dev.raiddenplus.compat.RaidCamFrame.Fit;
import dev.raiddenplus.compat.RaidCamFrame.Style;
import dev.raiddenplus.compat.RaidCamFrame.V;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.maxmove.MaxMovesClient;
import dev.raiddenplus.megafight.MegaDuelClient;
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
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Client side of the raids' action camera. */
public final class RaidCamClient {
    static final double MERGE = 1.5;
    static final double CALL = 0.7;
    static final double WIND = 1.1;
    static final double GUESS = 2.5;
    static final double LONGEST_AFTER = 7;
    static final double ROOM = 0.8;

    private static final class Shot {
        final RaidCam.Act act;
        final double start;
        final LinkedHashSet<Integer> targets = new LinkedHashSet<>();
        boolean maxFilmed;
        boolean shown, replan;
        int beat = -1;
        double beatFrom, beatTo;
        Vec3 from = Vec3.ZERO;
        Vec3 to = Vec3.ZERO;
        Vec3 look = Vec3.ZERO;
        double lens = RaidCamShots.LENS_ATTACK;

        Shot(RaidCam.Act act, double start) {
            this.act = act;
            this.start = start;
            for (int t : act.targets()) {
                targets.add(t);
            }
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

    static double lens() {
        return lens;
    }

    public static boolean films(int trainer) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && (SvRaidDensClient.max() || MegaDuelClient.people() > 1)
                && mc.level.getEntity(trainer) instanceof LivingEntity e && !e.isRemoved();
    }

    static void yieldTo(String what) {
        Shot s = shot;
        if (s != null) end(s, what + " took the camera");
    }

    static void reset(String why) {
        Shot s = shot;
        if (s != null) end(s, why);
    }

    private static void got(RaidCam.Act a) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || SvRaidDensClient.type() == null && !MegaDuelClient.on()) return;
        double now = now();
        Shot s = shot;
        if (s != null && s.act.user() == a.user() && s.act.move().equals(a.move()) && now - s.start < MERGE) {
            int had = s.targets.size();
            for (int t : a.targets()) {
                s.targets.add(t);
            }
            if (s.targets.size() != had) {
                s.replan = true;
                RaidDenPlus.LOGGER.debug("Raid camera: {}'s {} has {} target(s) after another battle's report", a.who(), moveName(a.move()),
                        s.targets.size());
            }
            return;
        }
        if (s != null && s.shown) {
            RaidDenPlus.LOGGER.debug("Raid action shot of {}'s {} over (the next action)", s.act.who(), moveName(s.act.move()));
        }
        Shot next = new Shot(a, now);
        next.maxFilmed = a.max() && MaxMovesClient.filming(a.user());
        shot = next;
    }

    static SvRaidIntroClient.@Nullable View view(Minecraft mc, @Nullable PokemonEntity boss) {
        Shot s = shot;
        if (s == null || mc.level == null || mc.player == null) {
            lens = -1;
            return null;
        }
        if (s.maxFilmed) return end(s, "the Max Move's own camera filmed it");
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        boolean look = s.act.kind() == RaidCam.LOOK;
        if (!look && (battle != null && battle.getMustChoose() || RaidMaxCheerClient.open())) return end(s, "the menu is up");
        double t = now() - s.start;
        if (t > s.length() + LONGEST_AFTER) return end(s, "nothing new came");
        if (look && t > s.length()) return end(s, "looked at for long enough");
        if (s.act.kind() == RaidCam.SHRINK && t > s.length()) return end(s, "its normal size again");
        Entity user = mc.level.getEntity(s.act.user());
        if (!(user instanceof LivingEntity) || user.isRemoved()) return end(s, "its Pokémon is gone");
        List<Entity> targets = new ArrayList<>();
        for (int id : s.targets) {
            Entity e = mc.level.getEntity(id);
            if (e != null && !e.isRemoved() && e != user) targets.add(e);
        }
        if (targets.isEmpty() && s.act.kind() == RaidCam.MOVE && boss != null && boss != user) targets.add(boss);
        Entity trainer = s.act.trainer() < 0 ? null : mc.level.getEntity(s.act.trainer());
        boolean call = s.act.kind() == RaidCam.MOVE && !s.act.max() && trainer instanceof LivingEntity && trainer != mc.player
                && !trainer.isRemoved();
        int beat;
        double from, to;
        if (s.act.kind() == RaidCam.SHRINK || look) {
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
        if (s.shown) {
            RaidDenPlus.LOGGER.debug("Raid action shot of {}'s {} over, back to the battle camera ({})", s.act.who(),
                    moveName(s.act.move()), why);
        } else {
            RaidDenPlus.LOGGER.debug("Raid action shot of {}'s {} not shown ({})", s.act.who(), moveName(s.act.move()), why);
        }
        return null;
    }

    private static boolean plan(Minecraft mc, Shot s, int beat, Entity user, @Nullable Entity trainer, List<Entity> targets,
            @Nullable Entity boss) {
        int first = (user.getId() & 1) == 0 ? 1 : -1;
        Map<Body, Entity> who = new IdentityHashMap<>();
        Body ub = s.act.kind() == RaidCam.SHRINK
                ? new Body(v(user.position()), Math.max(height(user), MaxGlow.highest(user, 0)), width(user))
                : body(who, user);
        who.put(ub, user);
        List<Style> styles;
        if (s.act.kind() == RaidCam.SHRINK || s.act.kind() == RaidCam.LOOK) {
            styles = RaidCamShots.shrinking(ub,
                    boss == null || boss == user ? v(user.getLookAngle()) : v(boss.position().subtract(user.position())), first);
        } else if (s.act.kind() == RaidCam.BOSS) {
            List<Body> tb = new ArrayList<>();
            for (Entity e : targets) {
                tb.add(body(who, e));
            }
            if (beat == 0) {
                styles = tb.isEmpty() ? List.of() : RaidCamShots.windUp(ub, RaidCamShots.centre(tb), first);
            } else {
                styles = RaidCamShots.hit(ub, tb, first);
            }
        } else if (beat == 0 && trainer != null) {
            styles = RaidCamShots.call(body(who, trainer), ub, first);
        } else {
            Entity target = targets.isEmpty() ? null : targets.getFirst();
            styles = RaidCamShots.attack(ub, target == null ? null : body(who, target), v(user.getLookAngle()), first);
        }
        if (styles.isEmpty()) return false;
        double aspect = aspect(mc);
        List<Fit> fits = RaidCamFrame.expand(styles, aspect);
        if (fits.isEmpty()) {
            fits = new ArrayList<>();
            for (Style st : styles) {
                Fit f = new Fit(st.eye(), st.eye().lerp(st.pushTo(), st.push()), st.look(), st.lens(), st.of(), st.name(), false);
                fits.add(RaidCamFrame.refit(f, f.from(), f.to(), aspect));
            }
        }
        List<Entity> bodies = bodies(mc, user);
        String beatName = s.act.kind() == RaidCam.SHRINK ? "the Dynamax end"
                : s.act.kind() == RaidCam.BOSS ? beat == 0 ? "the boss winding up" : "the hit" : beat == 0 ? "the call" : "the attack";
        String size = sizes(styles.getFirst().of());
        for (int pass = 0; pass < 3; pass++) {
            for (Fit c : fits) {
                if (!clear(mc, c, who, bodies, pass < 2, pass == 0, aspect)) continue;
                take(s, c);
                RaidDenPlus.LOGGER.debug("Raid camera, {}: {} ({}), the eye at {}, lens {}; {}", beatName, c.name(),
                        pass == 0 ? "clear" : pass == 1 ? "clear, this player's trainer in it" : "clear of blocks, someone in front",
                        fmt(vec(c.from())), Math.round(c.lens()), size);
                return true;
            }
        }
        Fit c = fits.getFirst();
        Entity of = who.get(c.of().getFirst());
        Vec3 aim = of == null ? vec(c.look()) : mid(of, 0.55);
        Vec3 from = pulledIn(mc, aim, vec(c.from()));
        Vec3 to = pulledIn(mc, aim, vec(c.to()));
        Fit in = RaidCamFrame.refit(c, v(from), v(to), aspect);
        take(s, in);
        RaidDenPlus.LOGGER.debug("Raid camera, {}: none of {} shots clear: {} pulled in to {}, lens {}; {}", beatName, fits.size(),
                c.name(), fmt(from), Math.round(in.lens()), size);
        return true;
    }

    private static void take(Shot s, Fit f) {
        s.from = vec(f.from());
        s.to = vec(f.to());
        s.look = vec(f.look());
        s.lens = f.lens();
    }

    private static Body body(Map<Body, Entity> who, Entity e) {
        Body b = new Body(v(e.position()), height(e), width(e));
        who.put(b, e);
        return b;
    }

    private static V v(Vec3 p) {
        return new V(p.x, p.y, p.z);
    }

    private static Vec3 vec(V p) {
        return new Vec3(p.x(), p.y(), p.z());
    }

    private static double aspect(Minecraft mc) {
        return Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
    }

    private static String sizes(List<Body> of) {
        StringBuilder out = new StringBuilder("framing ");
        for (int i = 0; i < of.size(); i++) {
            out.append(i == 0 ? "" : " + ").append(String.format(Locale.ROOT, "%.1f", of.get(i).h()));
        }
        return out.append(" tall").toString();
    }

    private static List<Entity> bodies(Minecraft mc, Entity near) {
        return mc.level.getEntities((Entity) null, near.getBoundingBox().inflate(48, 16, 48),
                e -> !e.isRemoved() && !e.isInvisible() && (e instanceof PokemonEntity || e instanceof Player || e instanceof HelperNpc));
    }

    private static boolean clear(Minecraft mc, Fit c, Map<Body, Entity> who, List<Entity> bodies, boolean strict, boolean notMe,
            double aspect) {
        for (Vec3 eye : new Vec3[]{vec(c.from()), vec(c.to())}) {
            if (SvRaidIntroClient.solidAt(mc, eye) != null) return false;
            for (Entity e : bodies) {
                if (box(e).inflate(room(e)).contains(eye)) return false;
            }
            for (Body ob : c.of()) {
                Entity of = who.get(ob);
                if (of == null) continue;
                if (blocked(mc, eye, mid(of, 0.5)) || blocked(mc, eye, mid(of, 0.9))) return false;
                if (!strict) continue;
                Vec3 m = mid(of, 0.5);
                for (Entity e : bodies) {
                    if (c.of().stream().anyMatch(b -> who.get(b) == e)) continue;
                    if (box(e).deflate(0.1).clip(eye, m).isPresent()) return false;
                }
            }
            if (notMe && mc.player != null && showsMe(mc.player, v(eye), c, aspect)) return false;
        }
        return true;
    }

    private static boolean showsMe(Player me, V eye, Fit c, double aspect) {
        for (double up : new double[]{0.1, 0.9, 1.7}) {
            double[] at = RaidCamFrame.onScreen(eye, c.look(), c.lens(), aspect, v(me.position()).add(0, up, 0));
            if (at[0] >= -0.02 && at[0] <= 1.02 && at[1] >= -0.02 && at[1] <= 1.02) return true;
        }
        return false;
    }

    private static boolean blocked(Minecraft mc, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player))
                .getType() != HitResult.Type.MISS;
    }

    private static Vec3 pulledIn(Minecraft mc, Vec3 from, Vec3 want) {
        var hit = mc.level.clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        Vec3 cam = want;
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 back = want.subtract(from);
            double len = back.length();
            double keep = Math.max(0.8, hit.getLocation().distanceTo(from) - 0.35);
            cam = len < 1e-6 ? want : from.add(back.scale(keep / len));
        }
        for (int i = 0; i < 16 && SvRaidIntroClient.solidAt(mc, cam) != null; i++) {
            cam = cam.lerp(from, 0.12);
        }
        return cam;
    }

    private static Vec3 mid(Entity e, double share) {
        return e.position().add(0, height(e) * share, 0);
    }

    private static final double TOP_MOST = 1.4;

    static double height(Entity e) {
        if (!(e instanceof PokemonEntity)) return e.getBbHeight();
        double drawn = SvRaidIntroClient.drawnHeight(e);
        return Math.max(0.4, Math.max(drawn, Math.min(MaxGlow.highest(e, 0), drawn * TOP_MOST)));
    }

    static double width(Entity e) {
        return e instanceof PokemonEntity ? Math.max(0.4, SvRaidIntroClient.drawnWidth(e)) : e.getBbWidth();
    }

    private static double room(Entity e) {
        return ROOM + 0.1 * Math.max(0, Math.max(height(e), width(e)) - 2);
    }

    private static AABB box(Entity e) {
        double h = height(e);
        double w = width(e) * 0.5;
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
            } else {
                out.append(e.getName().getString());
            }
        }
        return out.toString();
    }

    private static String fmt(Vec3 v) {
        return String.format(Locale.ROOT, "(%.1f %.1f %.1f)", v.x, v.y, v.z);
    }
}
