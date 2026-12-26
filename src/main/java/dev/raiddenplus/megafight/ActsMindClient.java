package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Client side of the acts that work on a trainer or the boss itself. */
public final class ActsMindClient {
    private static final List<Shown> ALL = new ArrayList<>();
    private static final PenPainter PAINTER = new PenPainter();
    private static float partial;

    private ActsMindClient() {
    }

    static void add() {
        view("bulkup", new Raise(true));
        view("calmmind", new Raise(false));
        view("detect", DETECT);
        view("teleport", new Teleport());
        view("wish", new Wish());
        view("charm", new Charm());
        view("confuseray", new Confuse());
        view("willowisp", new Wisps());
        view("hypnosis", new Gaze());
        view("dazzlinggleam", new Gleam());
        view("psychic", new Lift());
        view("freezedry", new Freeze());
        RaidRender.collect(false, ActsMindClient::submit);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> ActsMindClient.tick(Minecraft.getInstance()));
    }

    private static void view(String move, Shown view) {
        ALL.add(view);
        BossActsClient.add(move, view);
    }

    private static @Nullable Entity entity(int id) {
        Minecraft mc = Minecraft.getInstance();
        return id < 0 || mc.level == null ? null : mc.level.getEntity(id);
    }

    private static double tall(Entity e) {
        return e.getId() == MegaFightClient.state().boss() ? Math.max(MegaFight.BOSS_TALL * MegaFight.METRE, e.getBbHeight())
                : e.getBbHeight();
    }

    private abstract static class Shown implements BossActsClient.View {
        record On(int step, int who, Vec3 at, double since, double until) {
        }

        int step;
        int user = -1;
        double since, lasts;
        Vec3 at = Vec3.ZERO;
        Vec3 way = Vec3.ZERO;
        final List<On> on = new ArrayList<>();

        @Override
        public final void handle(MegaFightNet.Fx fx) {
            user = fx.user();
            said(fx, fx.target(), new Vec3(fx.x(), fx.y(), fx.z()), new Vec3(fx.dx(), fx.dy(), fx.dz()), HandFxClient.now());
        }

        abstract void said(MegaFightNet.Fx fx, int step, Vec3 at, Vec3 way, double t);

        final void goes(int next, MegaFightNet.Fx fx, Vec3 at, Vec3 way, double t) {
            this.at = at;
            this.way = way;
            step = next;
            since = t;
            lasts = Math.max(1, fx.ticks()) / 20.0;
        }

        final void puts(MegaFightNet.Fx fx, int step, Vec3 at, double t) {
            int who = (int) fx.grow();
            on.removeIf(o -> o.step == step && o.who == who);
            on.add(new On(step, who, at, t, t + fx.ticks() / 20.0));
        }

        final void takes(int step) {
            on.removeIf(o -> o.step == step);
        }

        final double k(double t) {
            return Mth.clamp((t - since) / lasts, 0, 1);
        }

        final @Nullable Vec3 boss() {
            Entity e = entity(user);
            return e == null ? null : e.getPosition(partial);
        }

        final double bossWide() {
            Entity e = entity(user);
            return e == null ? 1.5 : e.getBbWidth();
        }

        final double bossTall() {
            Entity e = entity(user);
            return e == null ? MegaFight.BOSS_TALL : tall(e);
        }

        final Vec3 mouth(double ahead) {
            Entity e = entity(user);
            if (e == null) return at;
            Vec3 mouth = BodyPoints.muzzle(e);
            Vec3 out = Vec3.directionFromRotation(0, e.getYRot());
            return (mouth != null ? mouth : e.getPosition(partial).add(out.scale(e.getBbWidth() / 2)).add(0, tall(e) * 0.7, 0))
                    .add(out.scale(ahead));
        }

        void draw(GuardPen p, double t) {
            for (Iterator<On> it = on.iterator(); it.hasNext();) {
                On o = it.next();
                Entity e = entity(o.who);
                if (t >= o.until || e == null || MegaFightRoll.isDown(e)) {
                    it.remove();
                } else if (!e.isSpectator()) {
                    drawOn(p, o, e.getPosition(partial), e.getBbWidth(), e.getBbHeight(), Mth.clamp((o.until - t) / 0.6, 0, 1), t);
                }
            }
        }

        void drawOn(GuardPen p, On o, Vec3 at, double w, double h, double left, double t) {
        }

        @Override
        public void clear() {
            step = GuardAct.OFF;
            on.clear();
        }
    }

    private abstract static class Drifting extends Shown {
        private static final class Out {
            Vec3 from, to, way;
            double saidAt;
            double goneAt = -1;
            double ends;
            boolean met;
        }

        private static final double SAID = 0.1;
        private static final double FADES = 0.5;
        private static final double KEPT = 0.8;
        private final Map<Integer, Out> out = new HashMap<>();
        double wide;

        final boolean drifts(MegaFightNet.Fx fx, int step, Vec3 at, Vec3 way, double t) {
            if (step == MindDrifts.AT) {
                Out o = out.get(fx.flags());
                if (o == null || o.goneAt >= 0) {
                    out.put(fx.flags(), o = new Out());
                    o.from = at;
                } else {
                    o.from = where(o, t);
                }
                o.to = at;
                o.way = way.scale(20);
                o.saidAt = t;
                o.ends = t + fx.ticks() / 20.0;
                wide = fx.radius();
                return true;
            }
            if (step != MindDrifts.GONE) return false;
            Out o = out.get(fx.flags());
            if (o != null) {
                o.from = o.to = at;
                o.goneAt = t;
                o.met = way.y > 0;
            }
            return true;
        }

        private static Vec3 where(Out o, double t) {
            double since = Math.min(t - o.saidAt, 3 * SAID);
            return o.from.lerp(o.to, Mth.clamp(since / SAID, 0, 1)).add(o.way.scale(since));
        }

        final void all(double t) {
            for (Out o : out.values()) {
                if (o.goneAt < 0) {
                    o.from = o.to = where(o, t);
                    o.goneAt = t;
                }
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            super.draw(p, t);
            out.values().removeIf(o -> o.goneAt >= 0 && t - o.goneAt > KEPT);
            for (Out o : out.values()) {
                if (o.goneAt >= 0) {
                    gone(p, o.from, o.met, t - o.goneAt);
                } else {
                    Vec3 at = where(o, t);
                    drift(p, at, o.way, Mth.clamp((o.ends - t) / FADES, 0.1, 1), t);
                }
            }
        }

        abstract void drift(GuardPen p, Vec3 at, Vec3 way, double going, double t);

        abstract void gone(GuardPen p, Vec3 at, boolean met, double age);

        @Override
        public void clear() {
            super.clear();
            out.clear();
        }
    }

    private static final class Raise extends Shown {
        private final boolean bulk;

        Raise(boolean bulk) {
            this.bulk = bulk;
        }

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            goes(next, fx, at, way, t);
        }

        @Override
        void draw(GuardPen p, double t) {
            Vec3 b = boss();
            if (step == GuardAct.OFF || b == null) return;
            double age = step == RaiseAct.RAISED ? t - since : 99;
            double left = step == RaiseAct.RAISED ? 1 : 1 - k(t);
            if (bulk) {
                MindFx.bulk(p, b.x, b.y, b.z, bossWide(), bossTall(), age, left, t);
            } else {
                MindFx.calm(p, b.x, b.y, b.z, bossWide(), bossTall(), age, left, t);
            }
        }
    }

    private static final Detect DETECT = new Detect();

    private static final class Detect extends Shown {
        private int left;
        private double slipAt = -99;
        private double far;
        private double side;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            left = fx.flags();
            if (next == DetectAct.SLIPS) {
                slipAt = t;
                far = fx.radius();
                side = fx.grow();
            } else {
                goes(next, fx, at, way, t);
            }
        }

        double aside(int id) {
            if (id != user) return 0;
            double age = (HandFxClient.now() - slipAt) * 20 / DetectAct.SLIP;
            if (age < 0 || age >= 1) return 0;
            double k = age < 0.22 ? age / 0.22 : age < 0.5 ? 1 : 1 - (age - 0.5) / 0.5;
            return side * far * k * k * (3 - 2 * k);
        }

        @Override
        void draw(GuardPen p, double t) {
            Vec3 b = boss();
            if (b == null) return;
            if (step == DetectAct.WATCHES) MindFx.watches(p, b.x, b.y, b.z, bossWide(), bossTall(), left, t - since, t);
            Entity e = entity(user);
            float yaw = (e instanceof PokemonEntity pokemon ? Mth.rotLerp(partial, pokemon.yBodyRotO, pokemon.yBodyRot) : e.getYRot())
                    * Mth.DEG_TO_RAD;
            if (t - slipAt < 0.5) {
                MindFx.slips(p, b.x, b.y, b.z, bossWide(), bossTall(), Mth.cos(yaw) * side, Mth.sin(yaw) * side, far, t - slipAt);
            }
        }

        @Override
        public void clear() {
            super.clear();
            slipAt = -99;
        }
    }

    public static float aside(PokemonEntity e) {
        return (float) DETECT.aside(e.getId());
    }

    private static final class Teleport extends Shown {
        private record Slit(Vec3 at, double h, boolean comes, double since) {
        }

        private final List<Slit> slits = new ArrayList<>();

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == TeleportAct.GOES || next == TeleportAct.COMES) {
                slits.add(new Slit(at, Math.max(MegaFight.BOSS_TALL, fx.radius()), next == TeleportAct.COMES, t));
            }
            goes(next == TeleportAct.COMES ? TeleportAct.RESTS : next, fx, at, way, t);
        }

        @Override
        void draw(GuardPen p, double t) {
            slits.removeIf(s -> t - s.since > 0.5);
            for (Slit s : slits) {
                MindFx.slit(p, s.at.x, s.at.y, s.at.z, s.h, s.comes, t - s.since);
            }
            Vec3 b = boss();
            if (b == null) return;
            if (step == TeleportAct.READY) {
                MindFx.ready(p, b.x, b.y, b.z, bossWide(), bossTall(), t - since, t);
            } else if (step == TeleportAct.RESTS) {
                MindFx.rests(p, b.x, b.y, b.z, bossWide(), k(t));
            }
        }

        @Override
        public void clear() {
            super.clear();
            slits.clear();
        }
    }

    private static final class Wish extends Shown {
        private static final double OVER = 0.95;
        private static final double WIDE = 1.3;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            goes(next, fx, at, way, t);
        }

        @Override
        void draw(GuardPen p, double t) {
            Vec3 b = boss();
            if (b == null || step == GuardAct.OFF) return;
            double h = bossTall();
            double over = b.y + h + OVER + 0.08 * Math.sin(t * 1.7);
            double k = k(t);
            double up;
            switch (step) {
                case WishAct.WISHES -> {
                    up = k * k * (3 - 2 * k);
                    Vec3 from = mouth(0.3);
                    double y = Mth.lerp(up, from.y, over);
                    MindFx.star(p, Mth.lerp(up, from.x, b.x), y, Mth.lerp(up, from.z, b.z), WIDE * (0.3 + 0.7 * k), t);
                }
                case WishAct.WAITS -> MindFx.star(p, b.x, over, b.z, WIDE, t);
                case WishAct.FALLS -> {
                    double y = k < 0.35 ? over + 1.2 * Math.sin(Math.PI / 2 * k / 0.35)
                            : Mth.lerp((k - 0.35) / 0.65 * ((k - 0.35) / 0.65), over + 1.2, b.y + h * 0.6);
                    MindFx.star(p, b.x, y, b.z, WIDE * (1.2 - 0.5 * k), t);
                    if (k > 0.35) MindFx.starTrail(p, b.x, y, b.z, 2.2 * (k - 0.35), t);
                }
                default -> MindFx.healed(p, b.x, b.y, b.z, bossWide(), h, t - since, lasts, t);
            }
        }
    }

    private static final class Charm extends Drifting {
        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (drifts(fx, next, at, way, t)) return;
            if (next == CharmAct.CHARMED) {
                puts(fx, next, at, t);
            } else {
                goes(next, fx, at, way, t);
                if (next == GuardAct.OFF) all(t);
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            super.draw(p, t);
            if (step != CharmAct.BLOWS || t - since > lasts) return;
            Vec3 m = mouth(0.5);
            MindFx.kiss(p, m.x, m.y, m.z, k(t), t);
        }

        @Override
        void drift(GuardPen p, Vec3 at, Vec3 way, double going, double t) {
            MindFx.heart(p, at.x, at.y, at.z, way.x, way.z, at.y - CharmAct.HIGH, wide, going, t);
        }

        @Override
        void gone(GuardPen p, Vec3 at, boolean met, double age) {
            MindFx.heartGone(p, at.x, at.y, at.z, met, age);
        }

        @Override
        void drawOn(GuardPen p, On o, Vec3 at, double w, double h, double left, double t) {
            MindFx.charmed(p, at.x, at.y, at.z, h, left, t);
        }
    }

    private static final class Confuse extends Drifting {
        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (drifts(fx, next, at, way, t)) return;
            if (next == ConfuseAct.MUDDLED || next == ConfuseAct.TURNED) {
                puts(fx, next, at, t);
            } else {
                goes(next, fx, at, way, t);
                if (next == GuardAct.OFF) all(t);
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            super.draw(p, t);
            if (step != ConfuseAct.GATHERS || t - since > lasts) return;
            Vec3 m = mouth(0.7);
            MindFx.gathers(p, m.x, m.y, m.z, k(t), t);
        }

        @Override
        void drift(GuardPen p, Vec3 at, Vec3 way, double going, double t) {
            MindFx.light(p, at.x, at.y, at.z, way.x, way.z, at.y - ConfuseAct.HIGH, wide, going, t);
        }

        @Override
        void gone(GuardPen p, Vec3 at, boolean met, double age) {
            MindFx.lightGone(p, at.x, at.y, at.z, met, age);
        }

        @Override
        void drawOn(GuardPen p, On o, Vec3 at, double w, double h, double left, double t) {
            MindFx.muddled(p, at.x, at.y, at.z, w, h, left, t);
        }
    }

    private static final class Wisps extends Drifting {
        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (drifts(fx, next, at, way, t)) return;
            if (next == WispAct.BURNS) {
                puts(fx, next, at, t);
            } else {
                goes(next, fx, at, way, t);
                if (next == GuardAct.OFF) all(t);
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            super.draw(p, t);
            if (step != WispAct.AIMS || t - since > lasts) return;
            Vec3 m = mouth(0.8);
            MindFx.wispForms(p, m.x, m.y, m.z, k(t), t);
        }

        @Override
        void drift(GuardPen p, Vec3 at, Vec3 way, double going, double t) {
            MindFx.wisp(p, at.x, at.y, at.z, way.x, way.z, at.y - WispAct.HIGH, wide, t);
        }

        @Override
        void gone(GuardPen p, Vec3 at, boolean met, double age) {
            MindFx.wispGone(p, at.x, at.y, at.z, met, age);
        }

        @Override
        void drawOn(GuardPen p, On o, Vec3 at, double w, double h, double left, double t) {
            MindFx.burns(p, at.x, at.y, at.z, h, left, t);
        }
    }

    private static final class Gaze extends Shown {
        private boolean set;
        private double gotAt = -99;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == GazeAct.HELD || next == GazeAct.BALKS) {
                puts(fx, next, at, t);
                return;
            }
            if (next == GuardAct.OFF) takes(GazeAct.HELD);
            if (next == GazeAct.COMMANDS || next == GazeAct.MISSED) gotAt = t;
            goes(next, fx, at, way, t);
            if (next != GazeAct.LOOKS) return;
            set = fx.flags() == 1;
            since = t - fx.grow() / 20.0;
        }

        @Override
        void draw(GuardPen p, double t) {
            super.draw(p, t);
            double age = (t - since) * 20;
            switch (step) {
                case GazeAct.LOOKS -> MindFx.gaze(p, at.x, at.y, at.z, way.x, way.z, bossTall(), set,
                        Mth.clamp((age - GazeAct.FOLLOWS) / GazeAct.STAYS, 0, 1), t);
                case GazeAct.COMMANDS -> MindFx.commands(p, at.x, at.y, at.z, way.x, way.z, bossTall(), t);
                default -> {
                }
            }
            if (t - gotAt < 0.5) MindFx.gazed(p, at.x, at.y, at.z, way.x, way.z, t - gotAt);
        }

        @Override
        void drawOn(GuardPen p, On o, Vec3 at, double w, double h, double left, double t) {
            if (o.step == GazeAct.HELD) {
                MindFx.held(p, at.x, at.y, at.z, w, h, left, t);
            } else {
                MindFx.balks(p, at.x, at.y + h * 0.6, at.z, w, t - o.since);
            }
        }

        @Override
        public void clear() {
            super.clear();
            gotAt = -99;
        }
    }

    private static final class Gleam extends Shown {
        private double floor, wide;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == GleamAct.BLINDS) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null && mc.player.getId() == (int) fx.grow()) MindFlash.start(fx.ticks());
                return;
            }
            if (next == GuardAct.OFF && step == GleamAct.FLASH) return;
            goes(next, fx, at, way, t);
            floor = fx.grow();
            wide = fx.radius();
        }

        @Override
        void draw(GuardPen p, double t) {
            MegaFightNet.State s = MegaFightClient.state();
            if (step == GleamAct.GATHERS) {
                MindFx.gleams(p, at.x, at.y, at.z, s.wallX(), s.wallZ(), floor, wide, k(t), t);
            } else if (step == GleamAct.FLASH) {
                MindFx.flash(p, at.x, at.y, at.z, s.wallX(), s.wallZ(), floor, wide, t - since, t);
            }
        }

        @Override
        public void clear() {
            super.clear();
            MindFlash.clear();
        }
    }

    private static final class Lift extends Shown {
        private double wide;
        private double shutAt = -99;
        private final List<Vec3> rings = new ArrayList<>();
        private @Nullable Vec3 mine;
        private int age;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            Minecraft mc = Minecraft.getInstance();
            boolean me = mc.player != null && mc.player.getId() == (int) fx.grow();
            switch (next) {
                case LiftAct.TAKEN -> {
                    puts(fx, next, at, t);
                    if (me) {
                        mine = mc.player.position();
                        age = 0;
                    }
                }
                case LiftAct.SLAMMED -> {
                    on.removeIf(o -> o.step == LiftAct.TAKEN && o.who == (int) fx.grow());
                    puts(fx, next, at, t);
                    if (me) mine = null;
                }
                case LiftAct.LET_GO -> {
                    on.removeIf(o -> o.step == LiftAct.TAKEN && o.who == (int) fx.grow());
                    if (me) mine = null;
                }
                case GuardAct.OFF -> {
                    takes(LiftAct.TAKEN);
                    mine = null;
                    step = next;
                }
                default -> {
                    if (step == LiftAct.WARN && next != LiftAct.WARN) shutAt = t;
                    if (next == LiftAct.WARN && fx.flags() == 0) rings.clear();
                    if (next == LiftAct.WARN) rings.add(at);
                    goes(next, fx, at, way, t);
                    wide = fx.radius();
                }
            }
        }

        void moves(LocalPlayer player) {
            if (mine == null) return;
            if (++age > LiftAct.UP + LiftAct.HANGS + LiftAct.SLAM + 4 || player.isSpectator() || MegaFightRoll.isDown(player)) {
                mine = null;
                return;
            }
            double to = mine.y + MindShape.lifted(age);
            boolean down = age > LiftAct.UP + LiftAct.HANGS;
            player.setDeltaMovement((mine.x - player.getX()) * 0.3, to - player.getY() - (down ? 0.1 : 0), (mine.z - player.getZ()) * 0.3);
        }

        @Override
        void draw(GuardPen p, double t) {
            double over = 0;
            for (Vec3 r : rings) {
                if (step == LiftAct.WARN) {
                    MindFx.mindRing(p, r.x, r.y + over, r.z, wide, k(t), t);
                } else if (t - shutAt < 0.6) {
                    MindFx.mindShut(p, r.x, r.y + over, r.z, wide, t - shutAt);
                }
                over += 0.05;
            }
            super.draw(p, t);
        }

        @Override
        void drawOn(GuardPen p, On o, Vec3 at, double w, double h, double left, double t) {
            if (o.step == LiftAct.TAKEN) {
                MindFx.grip(p, at.x, at.y, at.z, w, h, o.at.y, t);
            } else {
                MindFx.slam(p, o.at.x, this.at.y, o.at.z, t - o.since);
            }
        }

        @Override
        public void clear() {
            super.clear();
            rings.clear();
            mine = null;
            shutAt = -99;
        }
    }

    private static final class Freeze extends Shown {
        private double far;
        private double coldAt = -99;

        @Override
        void said(MegaFightNet.Fx fx, int next, Vec3 at, Vec3 way, double t) {
            if (next == FreezeAct.FROZEN) {
                puts(fx, next, at, t);
                return;
            }
            if (next == FreezeAct.BREAKS) {
                on.removeIf(o -> o.step == FreezeAct.FROZEN && o.who == (int) fx.grow());
                puts(fx, next, at, t);
                return;
            }
            if (next == GuardAct.OFF) {
                takes(FreezeAct.FROZEN);
                step = next;
                return;
            }
            goes(next, fx, at, way, t);
            far = fx.radius();
            if (next == FreezeAct.COLD) {
                coldAt = t;
            } else {
                since = t - fx.grow() / 20.0;
            }
        }

        @Override
        void draw(GuardPen p, double t) {
            if (step == FreezeAct.BREATHES) {
                double age = (t - since) * 20;
                Vec3 m = mouth(0.3);
                MindFx.breath(p, m.x, m.y, m.z, at.x, at.y, at.z, way.x, way.z, far,
                        Mth.clamp((age - FreezeAct.FOLLOWS) / FreezeAct.STAYS, 0, 1), age > FreezeAct.FOLLOWS, t);
            }
            if (t - coldAt < 1) MindFx.cold(p, at.x, at.y, at.z, way.x, way.z, far, t - coldAt, t);
            super.draw(p, t);
        }

        @Override
        void drawOn(GuardPen p, On o, Vec3 at, double w, double h, double left, double t) {
            if (o.step == FreezeAct.FROZEN) {
                MindFx.ice(p, at.x, at.y, at.z, w, h, t - o.since, Mth.clamp((t - o.since) / (o.until - o.since), 0, 1), t);
            } else {
                MindFx.breaks(p, o.at.x, o.at.y, o.at.z, h, t - o.since, t);
            }
        }

        @Override
        public void clear() {
            super.clear();
            coldAt = -99;
        }
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || !MegaFightClient.active()) return;
        for (Shown s : ALL) {
            if (s instanceof Lift l) l.moves(mc.player);
        }
    }

    private static void submit(RenderLevelStageEvent ctx) {
        if (!MegaFightClient.active()) return;
        partial = ctx.getPartialTick().getGameTimeDeltaPartialTick(false);
        GuardPen pen = PAINTER.pen(ctx);
        double t = HandFxClient.now();
        for (Shown s : ALL) {
            try {
                s.draw(pen, t);
            } catch (RuntimeException e) {
                s.clear();
                RaidDenPlus.LOGGER.error("Mega fight: drawing {} failed and was stopped", s.getClass().getSimpleName(), e);
            }
        }
        PAINTER.submit();
    }
}
