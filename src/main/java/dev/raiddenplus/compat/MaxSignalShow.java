package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaCamera;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The "Dynamax Energy gathered around...!" scene on this client, for the trainer holding a Max raid's Dynamax chance. */
public final class MaxSignalShow {
    static final double FPS = 60;
    static final double SOUND = 12 / FPS;
    static final double END = SvRaidStageFx.SIGNAL_END / FPS;
    private static final String SOUND_ID = "max_raid.dyn_signal";
    static final double PLACE = 3.0;
    static final double RISE = 1.4;
    static final double PITCH = 0.3;
    private static final double[] NEARER = {1, 0.8, 0.65, 0.5};
    static final double CHEST_X = 0.5;
    static final double CHEST_Y = 1.15;
    static final double LENS = 35.5;

    private record Row(Vec3 place, Vec3 look, double lens) {
    }

    private static @Nullable List<Row> rows;
    private static int step = 3;

    private static final class Show {
        final int entity;
        final double began = now();
        boolean gestured, sounded;
        boolean shot, own, mirror, crowded;
        double turn;
        double near = 1;
        boolean battle, den;
        @Nullable
        CameraType before;

        Show(int entity) {
            this.entity = entity;
        }
    }

    private static final List<Show> SHOWS = new ArrayList<>();

    private MaxSignalShow() {
    }

    static void register() {
        Packets.onClient(MaxChance.Signal.TYPE, payload -> arrived(Minecraft.getInstance(), payload.entity()));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            pending(Minecraft.getInstance());
            update();
        });
        RaidRender.init();
        RaidRender.collect(false, context -> {
            update();
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || SHOWS.isEmpty()) return;
            float partial = context.getPartialTick().getGameTimeDeltaPartialTick(false);
            for (Show s : SHOWS) {
                if (!(mc.level.getEntity(s.entity) instanceof LivingEntity who) || who.isRemoved()) continue;
                Vec3 feet = who.getPosition(partial);
                float yaw = Mth.rotLerp(partial, who.yBodyRotO, who.yBodyRot);
                SvRaidStageFx.signal(context, feet, hand(who, feet, yaw), yaw, who.getScale(), (now() - s.began) * FPS);
            }
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> Minecraft.getInstance().execute(() -> {
            for (Show s : SHOWS) {
                back(Minecraft.getInstance(), s, "disconnected");
            }
            SHOWS.clear();
        }));
        CutsceneFov.register("max raid signal", CutsceneFov.ORDER_OTHER - 6, game -> {
            Show s = shot();
            return s == null ? CutsceneFov.OFF : row((now() - s.began) * FPS).lens;
        });
    }

    private static double now() {
        return System.nanoTime() / 1e9;
    }

    private static @Nullable Show shot() {
        for (Show s : SHOWS) {
            if (s.shot) return s;
        }
        return null;
    }

    private static Vec3 hand(LivingEntity who, Vec3 feet, float yaw) {
        Vec3 seen = BattleAnims.handAt(who.getId(), 0.25);
        if (seen != null) return seen;
        Vec3 f = Vec3.directionFromRotation(0, yaw);
        Vec3 r = new Vec3(-f.z, 0, f.x);
        double side = band(who) == HumanoidArm.LEFT ? -1 : 1;
        double k = who.getScale();
        return feet.add(r.scale(0.8 * side * k)).add(f.scale(0.1 * k)).add(0, 0.85 * k, 0);
    }

    private static HumanoidArm band(LivingEntity who) {
        return who.getMainArm();
    }

    private static List<Row> rows() {
        if (rows != null) return rows;
        List<Row> read = new ArrayList<>();
        try (InputStreamReader in = new InputStreamReader(
                Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("max_raid/signal_camera.json")), StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(in).getAsJsonObject();
            step = json.get("step").getAsInt();
            for (JsonElement e : json.getAsJsonArray("rows")) {
                JsonArray a = e.getAsJsonArray();
                read.add(new Row(new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()),
                        new Vec3(a.get(3).getAsDouble(), a.get(4).getAsDouble(), a.get(5).getAsDouble()), a.get(7).getAsDouble()));
            }
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the Dynamax signal camera ({}); using a fixed shot", e.toString());
        }
        if (read.isEmpty()) {
            read.add(new Row(new Vec3(-0.629, 0.700, -0.090), new Vec3(0.84, 0.16, 0.52).normalize(), LENS));
        }
        rows = read;
        return read;
    }

    private static Row row(double fr) {
        List<Row> r = rows();
        double f = Math.max(0, fr / step);
        int i = Math.min(r.size() - 1, (int) Math.floor(f));
        int j = Math.min(r.size() - 1, i + 1);
        double u = Math.min(1, f - i);
        Row a = r.get(i);
        Row b = r.get(j);
        return new Row(a.place.lerp(b.place, u), a.look.lerp(b.look, u).normalize(), a.lens + (b.lens - a.lens) * u);
    }

    private static Vec3 world(Vec3 v, float yaw, boolean mirror) {
        Vec3 f = Vec3.directionFromRotation(0, yaw);
        Vec3 right = new Vec3(-f.z, 0, f.x);
        double x = mirror ? v.x : -v.x;
        return right.scale(x).add(f.scale(v.z)).add(0, v.y, 0);
    }

    private static Vec3[] place(Show s, Vec3 feet, float yaw, double k, double fr) {
        Row r = row(fr);
        Vec3 ground = world(new Vec3(r.place.x, 0, r.place.z), yaw, s.mirror).scale(PLACE * s.near * k);
        Vec3 cam = feet.add(ground).add(0, r.place.y * RISE * k, 0);
        Vec3 look = world(new Vec3(r.look.x, r.look.y * PITCH, r.look.z), yaw, s.mirror);
        double c = Math.cos(s.turn);
        double sn = Math.sin(s.turn);
        look = new Vec3(look.x * c - look.z * sn, look.y, look.x * sn + look.z * c);
        return new Vec3[]{cam, cam.add(look)};
    }

    private static double[] screen(Vec3 cam, Vec3 look, double lens, double aspect, Vec3 p) {
        Vec3 fwd = look.subtract(cam).normalize();
        Vec3 right = fwd.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 up = right.cross(fwd);
        Vec3 v = p.subtract(cam);
        double z = v.dot(fwd);
        double h = Math.tan(Math.toRadians(lens) / 2);
        if (z <= 0.01) return new double[]{9, 9, z};
        return new double[]{v.dot(right) / z / h / aspect, v.dot(up) / z / h, z};
    }

    private static boolean inPicture(Vec3 cam, Vec3 look, double lens, double aspect, AABB box) {
        double[] xs = {box.minX, box.maxX};
        double[] ys = {box.minY, (box.minY + box.maxY) / 2, box.maxY};
        double[] zs = {box.minZ, box.maxZ};
        for (double x : xs) {
            for (double y : ys) {
                for (double z : zs) {
                    double[] q = screen(cam, look, lens, aspect, new Vec3(x, y, z));
                    if (q[2] > 0.01 && Math.abs(q[0]) < 1.05 && Math.abs(q[1]) < 1.05) return true;
                }
            }
        }
        double[] c = screen(cam, look, lens, aspect, box.getCenter());
        return c[2] > 0.01 && Math.abs(c[0]) < 1.05 && Math.abs(c[1]) < 1.05;
    }

    private static double aspect(Minecraft mc) {
        return Math.max(0.5, mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight()));
    }

    private static @Nullable String pick(Minecraft mc, Show s, LivingEntity who) {
        Vec3 feet = who.position();
        float yaw = who.yBodyRot;
        double k = who.getScale();
        double aspect = aspect(mc);
        double last = END * FPS;
        s.mirror = band(who) == HumanoidArm.LEFT;
        String why = "no place clear on the band's side";
        for (int pass = 0; pass < 2; pass++) {
            for (double near : NEARER) {
                s.near = near;
                s.turn = turn(s, feet, yaw, k, aspect);
                Vec3[] a = place(s, feet, yaw, k, 0);
                Vec3[] b = place(s, feet, yaw, k, last);
                double lens = row(0).lens;
                boolean clear = pass == 0
                        ? ArenaCamera.portraitClear(who, a[0], a[1], lens) && ArenaCamera.portraitClear(who, b[0], b[1], lens)
                        : ArenaCamera.portraitOpen(who, a[0]) && ArenaCamera.portraitOpen(who, b[0]);
                if (!clear) continue;
                if (!s.own && (inPicture(a[0], a[1], lens, aspect, mc.player.getBoundingBox())
                        || inPicture(b[0], b[1], lens, aspect, mc.player.getBoundingBox()))) {
                    why = "this player's own trainer would be in the picture";
                    continue;
                }
                s.crowded = pass == 1;
                return null;
            }
        }
        return why;
    }

    private static double turn(Show s, Vec3 feet, float yaw, double k, double aspect) {
        s.turn = 0;
        Vec3[] at = place(s, feet, yaw, k, 0);
        Vec3 d = at[1].subtract(at[0]);
        Vec3 to = feet.add(0, CHEST_Y * k, 0).subtract(at[0]);
        double lookYaw = Math.atan2(-d.x, d.z);
        double chestYaw = Math.atan2(-to.x, to.z);
        double off = Math.atan(CHEST_X * aspect * Math.tan(Math.toRadians(row(0).lens) / 2));
        double wantLook = chestYaw + (s.mirror ? -off : off);
        return Math.toRadians(Mth.wrapDegrees(Math.toDegrees(wantLook - lookYaw)));
    }

    private static int waitingFor = -1;
    private static double waitingSince;
    static final double WAIT_MAX = 30;

    private static void arrived(Minecraft mc, int entity) {
        if (SvRaidIntroClient.active() || CutsceneHud.film() != null || SvRaidFxClient.playing()) {
            waitingFor = entity;
            waitingSince = now();
            RaidDenPlus.LOGGER.debug("Dynamax signal for entity {} waits for the current scene", entity);
            return;
        }
        waitingFor = -1;
        start(mc, entity);
    }

    private static void pending(Minecraft mc) {
        if (waitingFor < 0) return;
        if (mc.level == null || now() - waitingSince > WAIT_MAX || SvRaidDensClient.type() == null && !SvRaidIntroClient.active()) {
            RaidDenPlus.LOGGER.debug("Dropped a waiting Dynamax signal");
            waitingFor = -1;
            return;
        }
        if (SvRaidIntroClient.active() || CutsceneHud.film() != null || SvRaidFxClient.playing()
                || CobblemonClient.INSTANCE.getBattle() == null)
            return;
        int entity = waitingFor;
        waitingFor = -1;
        start(mc, entity);
    }

    private static void start(Minecraft mc, int entity) {
        if (mc.level == null || mc.player == null) return;
        Show s = new Show(entity);
        for (Show old : SHOWS) {
            if (old.entity == s.entity || old.shot) back(mc, old, "another signal");
        }
        SHOWS.removeIf(old -> old.entity == s.entity);
        SHOWS.add(s);
        s.own = entity == mc.player.getId();
        s.den = SvRaidDensClient.type() != null;
        s.battle = CobblemonClient.INSTANCE.getBattle() != null;
        Entity e = mc.level.getEntity(entity);
        if (!(e instanceof LivingEntity who)) {
            RaidDenPlus.LOGGER.debug("Dynamax signal for entity {}, which isn't loaded", entity);
            return;
        }
        String name = e.getName().getString();
        String not = over(mc, s, 0);
        if (not == null) not = pick(mc, s, who);
        if (not == null) {
            s.shot = true;
            if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
                s.before = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            RaidDenPlus.LOGGER.debug(
                    String.format(Locale.ROOT, "Dynamax signal for %s (%s): %s side (the band's), %.0f%% distance, turned %.1f degrees%s",
                            name, s.own ? "this player" : "another raider", s.mirror ? "the left" : "the right", s.near * 100,
                            Math.toDegrees(s.turn), s.crowded ? ", others in the picture" : ""));
        } else {
            RaidDenPlus.LOGGER.debug("Dynamax signal for {} ({}): no shot ({})", name, s.own ? "this player" : "another raider", not);
        }
        update();
    }

    private static @Nullable String over(Minecraft mc, Show s, double t) {
        if (t >= END) return "over";
        if (mc.level == null || mc.player == null || !mc.player.isAlive()) return "the player's gone";
        if (!(mc.level.getEntity(s.entity) instanceof LivingEntity who) || who.isRemoved() || who.isDeadOrDying())
            return "the trainer's gone";
        if (s.battle && CobblemonClient.INSTANCE.getBattle() == null) return "the battle's over";
        if (s.den && SvRaidDensClient.type() == null) return "out of the den";
        if (ArenaCamera.transforming(s.entity) || ArenaCamera.transforming(mc.player.getId())) return "a transformation starts";
        if (SvRaidFxClient.playing()) return "a raid scene starts";
        if (SvRaidIntroClient.active() || CutsceneHud.film() != null) return "a film has the camera";
        return null;
    }

    private static void back(Minecraft mc, Show s, String why) {
        if (!s.shot) return;
        s.shot = false;
        if (s.before != null) mc.options.setCameraType(s.before);
        s.before = null;
        RaidDenPlus.LOGGER.debug(String.format(Locale.ROOT, "Dynamax signal shot ended at %.2f s (%s)", now() - s.began, why));
    }

    private static void update() {
        if (SHOWS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        for (Show s : List.copyOf(SHOWS)) {
            double t = now() - s.began;
            if (s.shot) {
                String why = over(mc, s, t);
                if (why != null) back(mc, s, why);
            }
            if (!s.gestured) {
                s.gestured = true;
                if (mc.level != null && mc.level.getEntity(s.entity) instanceof LivingEntity who) {
                    int wrist = band(who) == HumanoidArm.LEFT ? 2 : 1;
                    BattleAnims.transform(s.entity, -1, Gestures.SIGNAL, 0, "mega_showdown:dynamax_band", wrist);
                    RaidDenPlus.LOGGER.debug(String.format(Locale.ROOT, "Dynamax signal gesture at %.2f s (band on the %s wrist)", t,
                            wrist == 2 ? "left" : "right"));
                }
            }
            if (!s.sounded && t >= SOUND) {
                s.sounded = true;
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(RaidDenPlus.id(SOUND_ID)), 1f));
                RaidDenPlus.LOGGER.debug(String.format(Locale.ROOT, "Dynamax signal sound at %.2f s", t));
            }
            if (t >= END) SHOWS.remove(s);
        }
    }

    public static SvRaidIntroClient.@Nullable View view(float partial) {
        update();
        Show s = shot();
        Minecraft mc = Minecraft.getInstance();
        if (s == null || mc.level == null || !(mc.level.getEntity(s.entity) instanceof LivingEntity who)) return null;
        Vec3 feet = who.getPosition(partial);
        float yaw = Mth.rotLerp(partial, who.yBodyRotO, who.yBodyRot);
        Vec3[] at = place(s, feet, yaw, who.getScale(), (now() - s.began) * FPS);
        return SvRaidIntroClient.toView(at[0], at[1]);
    }
}
