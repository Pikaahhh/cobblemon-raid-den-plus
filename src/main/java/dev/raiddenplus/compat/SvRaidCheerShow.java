package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaCamera;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The raid cheer on this client: the camera, the gesture and the sound all run off one clock that starts when the cheer's packet
 * arrives (SvRaidCheerAnim.Cheer). Timed from the game's ej_raid_cheer01-03 timelines, at 60 frames a second:
 * <ul>
 * <li>0: the cut to the cheerer's face (camera from the head 0.3 m to their right, 0.1 up, 0.7 ahead);</li>
 * <li>30: the cheer's animation starts (CheerGesture);</li>
 * <li>31-47: the camera pulls back quickly, easing out, to 0.7 right, 0.3 below the head, 1.3 ahead;</li>
 * <li>56: its one sound (PLAY_EJ_RAID_CHEER_01: three bursts on the two pumps and the thrust, then the swell of the effect);</li>
 * <li>60, 76, 114: the bursts of light round the trainer, the last with the ring (SvRaidStageFx.cheer);</li>
 * <li>160: the cut back to the battle; 175 the effect on the Pokemon (SvRaidCheer holds the battles' messages till then).</li>
 * </ul>
 * Only the cheerer's own screen cuts; the other raiders hear the sound and see the gesture from where they are. The shot is framed
 * for a Minecraft body (the raised fist, the face, down to the waist) on the trainer's right as in the game, else their left, else
 * closer in (ArenaCamera.portraitClear). It always hands the camera back: at frame 160, or when the battle ends, the player leaves
 * the den, the Pokémon goes down, or a transformation or another scene starts.
 */
public final class SvRaidCheerShow {
    static final double FPS = 60, TRIGGER = 30 / FPS, OUT_FROM = 31 / FPS, OUT_TO = 47 / FPS, SOUND = 56 / FPS, BACK = 160 / FPS;
    /** The sound event (sounds/sv_raid) and the lens in degrees, at which hair to waist fills the height from 1.5 m. */
    private static final String CHEER_SOUND = "raid_cheer";
    static final double LENS = 37;
    /** The camera and its target, in blocks ahead of the trainer's feet, to their right and up: the face, then the whole gesture. */
    private static final double[][] FACE = {{1.43, 0.6, 1.7}, {0, 0.04, 1.56}}, WHOLE = {{2.13, 1.13, 1.22}, {0.05, -0.05, 1.4}};
    /** Closer distances to try, as shares of the game's, when the game's spot is blocked. */
    private static final double[] NEARER = {1, 0.8, 0.62};

    private static final class Show {
        final int entity, kind;
        final double began = now();
        boolean gestured, sounded;
        /** For this player's own cheer: whether the shot is on, and what ends it. */
        boolean shot, battle, den;
        int pokemon = -1;
        Vec3 @Nullable [] from, to;
        @Nullable CameraType before;

        Show(int entity, int kind) {
            this.entity = entity;
            this.kind = kind;
        }
    }

    private static final List<Show> SHOWS = new ArrayList<>();

    private SvRaidCheerShow() {
    }

    static void register() {
        Packets.onClient(SvRaidCheerAnim.Cheer.TYPE, payload -> start(Minecraft.getInstance(), payload));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> update());
        RaidRender.collect(false, context -> {
            update();
            Show s = own();
            Minecraft mc = Minecraft.getInstance();
            if (s != null && mc.player != null) SvRaidStageFx.cheer(context, mc.player.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)),
                    (now() - s.began) * FPS, Math.max(0, Math.min(2, s.kind)), LENS);
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> Minecraft.getInstance().execute(() -> {
            for (Show s : SHOWS) back(Minecraft.getInstance(), s, "disconnected");
            SHOWS.clear();
        }));
        CutsceneFov.register("sv raid cheer", CutsceneFov.ORDER_OTHER - 7, game -> own() != null ? LENS : CutsceneFov.OFF);
    }

    private static double now() {
        return SceneClock.seconds();
    }

    /** This player's cheer with the shot on, or null. */
    private static @Nullable Show own() {
        for (Show s : SHOWS) if (s.shot) return s;
        return null;
    }

    private static void start(Minecraft mc, SvRaidCheerAnim.Cheer payload) {
        if (mc.level == null || mc.player == null) return;
        Show s = new Show(payload.entity(), payload.kind());
        for (Show old : SHOWS) if (old.entity == s.entity) back(mc, old, "another cheer");
        SHOWS.removeIf(old -> old.entity == s.entity);
        SHOWS.add(s);
        if (s.entity == mc.player.getId()) {
            s.den = SvRaidDensClient.type() != null;
            s.battle = CobblemonClient.INSTANCE.getBattle() != null;
            var mon = s.den ? SvRaidIntroClient.ownPokemon(mc) : null;
            if (mon != null) s.pokemon = mon.getId();
            String not = over(mc, s, 0);
            if (not == null) {
                String where = place(mc, s);
                s.shot = true;
                if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
                    s.before = mc.options.getCameraType();
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
                RaidDenPlus.LOGGER.debug("Cheer shot on ({})", where);
            } else RaidDenPlus.LOGGER.debug("Cheer shot not taken ({})", not);
        } else RaidDenPlus.LOGGER.debug("Entity {} cheers (no shot: not this player)", s.entity);
        update();
    }

    /** Picks the shot's start and end placements and returns a description of the one taken. */
    private static String place(Minecraft mc, Show s) {
        Vec3 base = mc.player.position(), f = Vec3.directionFromRotation(0, mc.player.yBodyRot), r = new Vec3(-f.z, 0, f.x);
        for (double near : NEARER)
            for (int side = 1; side >= -1; side -= 2) {
                Vec3[] from = {at(f, r, FACE[0], side, near), at(f, r, FACE[1], side, 1)}, to = {at(f, r, WHOLE[0], side, near), at(f, r, WHOLE[1], side, 1)};
                if (!ArenaCamera.portraitClear(mc.player, base.add(from[0]), base.add(from[1]), LENS) || !ArenaCamera.portraitClear(mc.player, base.add(to[0]), base.add(to[1]), LENS)) continue;
                s.from = from;
                s.to = to;
                return (side > 0 ? "from their right" : "from their left") + (near < 1 ? String.format(Locale.ROOT, ", %.0f%% of the way out", near * 100) : "");
            }
        Vec3 head = base.add(0, 1.6, 0);
        s.from = new Vec3[] {ArenaCamera.pulled(head, base.add(at(f, r, FACE[0], 1, 1))).subtract(base), at(f, r, FACE[1], 1, 1)};
        s.to = new Vec3[] {ArenaCamera.pulled(head, base.add(at(f, r, WHOLE[0], 1, 1))).subtract(base), at(f, r, WHOLE[1], 1, 1)};
        return "none clear: from their right, pulled in short of the blocks";
    }

    private static Vec3 at(Vec3 f, Vec3 r, double[] p, int side, double near) {
        return f.scale(p[0] * near).add(r.scale(p[1] * side * near)).add(0, p[2], 0);
    }

    /** Why the shot is over, or null if it isn't. */
    private static @Nullable String over(Minecraft mc, Show s, double t) {
        if (t >= BACK) return "over";
        if (mc.level == null || mc.player == null || mc.player.getId() != s.entity || !mc.player.isAlive()) return "the player's gone";
        if (s.battle && CobblemonClient.INSTANCE.getBattle() == null) return "the battle's over";
        if (s.den && SvRaidDensClient.type() == null) return "out of the den";
        if (s.pokemon >= 0 && (!(mc.level.getEntity(s.pokemon) instanceof LivingEntity e) || e.isRemoved() || e.isDeadOrDying())) return "the Pokemon's down";
        if (ArenaCamera.transforming(s.entity)) return "a transformation starts";
        if (SvRaidFxClient.playing()) return "a raid scene starts";
        if (SvRaidIntroClient.active() || CutsceneHud.film() != null) return "a film has the camera";
        return null;
    }

    private static void back(Minecraft mc, Show s, String why) {
        if (!s.shot) return;
        s.shot = false;
        if (s.before != null) mc.options.setCameraType(s.before);
        s.before = null;
        RaidDenPlus.LOGGER.debug(String.format(Locale.ROOT, "Cheer shot over at %.2f s (%s)", now() - s.began, why));
    }

    /** Run each frame and tick: starts each cheer's gesture and sound on time and ends the shot. */
    private static void update() {
        if (SHOWS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        for (Show s : List.copyOf(SHOWS)) {
            double t = now() - s.began;
            if (s.shot) {
                String why = over(mc, s, t);
                if (why != null) back(mc, s, why);
            }
            if (!s.gestured && t >= TRIGGER) {
                s.gestured = true;
                BattleAnims.transform(s.entity, -1, Gestures.CHEER);
                RaidDenPlus.LOGGER.debug(String.format(Locale.ROOT, "Cheer gesture at %.2f s", t));
            }
            if (!s.sounded && t >= SOUND) {
                s.sounded = true;
                SvRaidIntroClient.sfx(CHEER_SOUND);
                RaidDenPlus.LOGGER.debug(String.format(Locale.ROOT, "Cheer sound %s at %.2f s", CHEER_SOUND, t));
            }
            if (t >= BACK) SHOWS.remove(s);
        }
    }

    /** This frame's camera for look.mixin.RaidCameraMixin, or null. */
    public static SvRaidIntroClient.@Nullable View view(float partial) {
        update();
        Show s = own();
        Minecraft mc = Minecraft.getInstance();
        if (s == null || mc.player == null || s.from == null || s.to == null) return null;
        double u = Math.max(0, Math.min(1, (now() - s.began - OUT_FROM) / (OUT_TO - OUT_FROM)));
        u = 1 - Math.pow(1 - u, 3);
        Vec3 base = mc.player.getPosition(partial);
        return SvRaidIntroClient.toView(base.add(s.from[0].lerp(s.to[0], u)), base.add(s.from[1].lerp(s.to[1], u)));
    }
}
