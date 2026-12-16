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

/**
 * The "Dynamax Energy gathered around ...!" scene on this client, for the trainer holding a Max raid's Dynamax chance
 * (MaxChance.Signal). The gesture, camera, energy and sound all run off one clock from when the packet arrives, following Sword's
 * eg_signal01.bseq (60 frames a second, 167 frames):
 * <ul>
 * <li>0: cut to the camera and start the trainer's motion (battleanim.gestures.SignalGesture, for the game's ba_g_change01: the band
 *     arm swung out and down, the head turned to the band);</li>
 * <li>2: the energy fills round the trainer; 12: the sound; 36: it charges into the band; 61: the flash at the band
 *     (SvRaidStageFx.signal draws the energy);</li>
 * <li>70 to 85: the camera eases back; 167: cut back to the battle.</li>
 * </ul>
 * The camera path (max_raid/signal_camera.json) is in metres round the trainer's feet: beside the trainer on the band's side, a
 * little behind, at the waist, looking across their front towards the boss, with the trainer on the left of the picture (mirrored
 * for a band on the left wrist). It is placed at PLACE times the game's ground distances and RISE times its heights, because a
 * Minecraft trainer's straight arm sticks out further and would hit the lens at the game's distance. Only PITCH of the game's
 * upward tilt is kept, and the shot is turned so the chest sits CHEST_X of the half width left of centre. It is always on the band's
 * side, since from the other side the band arm and its energy are behind the body: each NEARER distance clear of blocks and bodies
 * (ArenaCamera.portraitClear) at its start and end, then the same with others allowed in the picture (ArenaCamera.portraitOpen: no
 * block at the camera, nobody in front of the head or chest), else no cut.
 * <ul>
 * <li>On the trainer's own client the shot plays whenever one is clear.</li>
 * <li>Other raiders get the same shot only if their own character is also out of the picture at its start and end; otherwise they
 *     watch the gesture and energy from their normal battle camera.</li>
 * </ul>
 * A signal that arrives while a film or raid scene has the camera waits for it to finish, up to WAIT_MAX seconds. The camera
 * always hands back: at frame 167, or when the battle ends, the player leaves the den, the trainer goes, or a transformation, raid
 * scene or film starts.
 */
public final class MaxSignalShow {
    static final double FPS = 60, SOUND = 12 / FPS, END = SvRaidStageFx.SIGNAL_END / FPS;
    private static final String SOUND_ID = "max_raid.dyn_signal";
    /** Multipliers on the game's ground distances (PLACE) and heights (RISE), and the share of its upward tilt kept (PITCH; the full
     *  tilt puts the band hand off the bottom of the frame). NEARER lists the distance shares tried. */
    static final double PLACE = 3.0, RISE = 1.4, PITCH = 0.3;
    private static final double[] NEARER = {1, 0.8, 0.65, 0.5};
    /** Where the chest goes in the picture: CHEST_X of the half width left of centre, as in the game's framing; CHEST_Y is the chest
     *  height in blocks for a trainer of scale 1. */
    static final double CHEST_X = 0.5, CHEST_Y = 1.15;
    /** The vertical field of view in degrees when the camera file can't be read (the game's value). */
    static final double LENS = 35.5;

    private record Row(Vec3 place, Vec3 look, double lens) {
    }

    private static @Nullable List<Row> rows;
    private static int step = 3;

    private static final class Show {
        final int entity;
        final double began = now();
        boolean gestured, sounded;
        /** This client's shot: whether it's on, whether it's the trainer's own, whether it is mirrored (band on the left), whether
         *  others are in the picture (pick's second pass), its turn in radians and its distance share. */
        boolean shot, own, mirror, crowded;
        double turn, near = 1;
        boolean battle, den;
        @Nullable CameraType before;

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
            for (Show s : SHOWS) back(Minecraft.getInstance(), s, "disconnected");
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
        for (Show s : SHOWS) if (s.shot) return s;
        return null;
    }

    /** The band's wrist: where BattleAnims last drew it, or else roughly where a straight arm swung out would put it. */
    private static Vec3 hand(LivingEntity who, Vec3 feet, float yaw) {
        Vec3 seen = BattleAnims.handAt(who.getId(), 0.25);
        if (seen != null) return seen;
        Vec3 f = Vec3.directionFromRotation(0, yaw), r = new Vec3(-f.z, 0, f.x);
        double side = band(who) == HumanoidArm.LEFT ? -1 : 1, k = who.getScale();
        return feet.add(r.scale(0.8 * side * k)).add(f.scale(0.1 * k)).add(0, 0.85 * k, 0);
    }

    private static HumanoidArm band(LivingEntity who) {
        return who.getMainArm();
    }

    private static List<Row> rows() {
        if (rows != null) return rows;
        List<Row> read = new ArrayList<>();
        try (InputStreamReader in = new InputStreamReader(Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("max_raid/signal_camera.json")), StandardCharsets.UTF_8)) {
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
        if (read.isEmpty()) read.add(new Row(new Vec3(-0.629, 0.700, -0.090), new Vec3(0.84, 0.16, 0.52).normalize(), LENS));
        rows = read;
        return read;
    }

    /** The game's camera at frame fr, interpolated between rows. */
    private static Row row(double fr) {
        List<Row> r = rows();
        double f = Math.max(0, fr / step);
        int i = Math.min(r.size() - 1, (int) Math.floor(f));
        int j = Math.min(r.size() - 1, i + 1);
        double u = Math.min(1, f - i);
        Row a = r.get(i), b = r.get(j);
        return new Row(a.place.lerp(b.place, u), a.look.lerp(b.look, u).normalize(), a.lens + (b.lens - a.lens) * u);
    }

    /** Converts the game's offsets (x to the trainer's left, y up, z ahead) to the world for a trainer facing yaw. */
    private static Vec3 world(Vec3 v, float yaw, boolean mirror) {
        Vec3 f = Vec3.directionFromRotation(0, yaw), right = new Vec3(-f.z, 0, f.x);
        double x = mirror ? v.x : -v.x;
        return right.scale(x).add(f.scale(v.z)).add(0, v.y, 0);
    }

    /** The camera position and look-at point at frame fr for a trainer at feet facing yaw, at scale k. */
    private static Vec3[] place(Show s, Vec3 feet, float yaw, double k, double fr) {
        Row r = row(fr);
        Vec3 ground = world(new Vec3(r.place.x, 0, r.place.z), yaw, s.mirror).scale(PLACE * s.near * k);
        Vec3 cam = feet.add(ground).add(0, r.place.y * RISE * k, 0);
        Vec3 look = world(new Vec3(r.look.x, r.look.y * PITCH, r.look.z), yaw, s.mirror);
        double c = Math.cos(s.turn), sn = Math.sin(s.turn);
        look = new Vec3(look.x * c - look.z * sn, look.y, look.x * sn + look.z * c);
        return new Vec3[] {cam, cam.add(look)};
    }

    /** Where p appears in the picture from cam looking at look: x and y from -1 to 1 across and up, and its depth. */
    private static double[] screen(Vec3 cam, Vec3 look, double lens, double aspect, Vec3 p) {
        Vec3 fwd = look.subtract(cam).normalize(), right = fwd.cross(new Vec3(0, 1, 0)).normalize(), up = right.cross(fwd);
        Vec3 v = p.subtract(cam);
        double z = v.dot(fwd), h = Math.tan(Math.toRadians(lens) / 2);
        if (z <= 0.01) return new double[] {9, 9, z};
        return new double[] {v.dot(right) / z / h / aspect, v.dot(up) / z / h, z};
    }

    /** Whether any of this body's box is in the picture. */
    private static boolean inPicture(Vec3 cam, Vec3 look, double lens, double aspect, AABB box) {
        double[] xs = {box.minX, box.maxX}, ys = {box.minY, (box.minY + box.maxY) / 2, box.maxY}, zs = {box.minZ, box.maxZ};
        for (double x : xs)
            for (double y : ys)
                for (double z : zs) {
                    double[] q = screen(cam, look, lens, aspect, new Vec3(x, y, z));
                    if (q[2] > 0.01 && Math.abs(q[0]) < 1.05 && Math.abs(q[1]) < 1.05) return true;
                }
        double[] c = screen(cam, look, lens, aspect, box.getCenter());
        return c[2] > 0.01 && Math.abs(c[0]) < 1.05 && Math.abs(c[1]) < 1.05;
    }

    private static double aspect(Minecraft mc) {
        return Math.max(0.5, mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight()));
    }

    /** Picks the shot on the band's side (clear of everything, then with others in the picture; nearer each time). Returns why none
     *  would do, or null when one was found. */
    private static @Nullable String pick(Minecraft mc, Show s, LivingEntity who) {
        Vec3 feet = who.position();
        float yaw = who.yBodyRot;
        double k = who.getScale(), aspect = aspect(mc), last = END * FPS;
        s.mirror = band(who) == HumanoidArm.LEFT;
        String why = "no place clear on the band's side";
        for (int pass = 0; pass < 2; pass++)
            for (double near : NEARER) {
                s.near = near;
                s.turn = turn(s, feet, yaw, k, aspect);
                Vec3[] a = place(s, feet, yaw, k, 0), b = place(s, feet, yaw, k, last);
                double lens = row(0).lens;
                boolean clear = pass == 0 ? ArenaCamera.portraitClear(who, a[0], a[1], lens) && ArenaCamera.portraitClear(who, b[0], b[1], lens)
                        : ArenaCamera.portraitOpen(who, a[0]) && ArenaCamera.portraitOpen(who, b[0]);
                if (!clear) continue;
                if (!s.own && (inPicture(a[0], a[1], lens, aspect, mc.player.getBoundingBox()) || inPicture(b[0], b[1], lens, aspect, mc.player.getBoundingBox()))) {
                    why = "this player's own trainer would be in the picture";
                    continue;
                }
                s.crowded = pass == 1;
                return null;
            }
        return why;
    }

    /** The turn about the vertical that puts the chest CHEST_X of the half width off centre, away from the band's side. */
    private static double turn(Show s, Vec3 feet, float yaw, double k, double aspect) {
        s.turn = 0;
        Vec3[] at = place(s, feet, yaw, k, 0);
        Vec3 d = at[1].subtract(at[0]), to = feet.add(0, CHEST_Y * k, 0).subtract(at[0]);
        double lookYaw = Math.atan2(-d.x, d.z), chestYaw = Math.atan2(-to.x, to.z);
        // Minecraft's yaw grows to the right; the chest should sit this far to the left (to the right when mirrored)
        double off = Math.atan(CHEST_X * aspect * Math.tan(Math.toRadians(row(0).lens) / 2));
        double wantLook = chestYaw + (s.mirror ? -off : off);
        // place() turns (x, z) as Minecraft's yaw grows by turn
        return Math.toRadians(Mth.wrapDegrees(Math.toDegrees(wantLook - lookYaw)));
    }

    /** A signal that arrived while a film or raid scene had the camera, played once that is over if within WAIT_MAX seconds. */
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
        if (SvRaidIntroClient.active() || CutsceneHud.film() != null || SvRaidFxClient.playing() || CobblemonClient.INSTANCE.getBattle() == null) return;
        int entity = waitingFor;
        waitingFor = -1;
        start(mc, entity);
    }

    private static void start(Minecraft mc, int entity) {
        if (mc.level == null || mc.player == null) return;
        Show s = new Show(entity);
        for (Show old : SHOWS) if (old.entity == s.entity || old.shot) back(mc, old, "another signal");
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
            RaidDenPlus.LOGGER.debug(String.format(Locale.ROOT, "Dynamax signal for %s (%s): %s side (the band's), %.0f%% distance, turned %.1f degrees%s",
                    name, s.own ? "this player" : "another raider", s.mirror ? "the left" : "the right", s.near * 100, Math.toDegrees(s.turn),
                    s.crowded ? ", others in the picture" : ""));
        } else {
            RaidDenPlus.LOGGER.debug("Dynamax signal for {} ({}): no shot ({})", name, s.own ? "this player" : "another raider", not);
        }
        update();
    }

    /** Why the shot is over, or null if it isn't. */
    private static @Nullable String over(Minecraft mc, Show s, double t) {
        if (t >= END) return "over";
        if (mc.level == null || mc.player == null || !mc.player.isAlive()) return "the player's gone";
        if (!(mc.level.getEntity(s.entity) instanceof LivingEntity who) || who.isRemoved() || who.isDeadOrDying()) return "the trainer's gone";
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

    /** Run each frame and tick: starts the gesture and sound when due, and ends the shot. */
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
                    // draw a Dynamax Band on that wrist for the gesture
                    BattleAnims.transform(s.entity, -1, Gestures.SIGNAL, 0, "mega_showdown:dynamax_band", wrist);
                    RaidDenPlus.LOGGER.debug(String.format(Locale.ROOT, "Dynamax signal gesture at %.2f s (band on the %s wrist)", t, wrist == 2 ? "left" : "right"));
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

    /** This frame's shot for look.mixin.RaidCameraMixin, or null. */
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
