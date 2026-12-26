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

/** The raid cheer on this client: the camera, the gesture and the sound all run off one clock that starts when the cheer's packet
 * arrives. */
public final class SvRaidCheerShow {
    static final double FPS = 60;
    static final double TRIGGER = 30 / FPS;
    static final double OUT_FROM = 31 / FPS;
    static final double OUT_TO = 47 / FPS;
    static final double SOUND = 56 / FPS;
    static final double BACK = 160 / FPS;
    private static final String CHEER_SOUND = "raid_cheer";
    static final double LENS = 37;
    private static final double[][] FACE = {{1.43, 0.6, 1.7}, {0, 0.04, 1.56}};
    private static final double[][] WHOLE = {{2.13, 1.13, 1.22}, {0.05, -0.05, 1.4}};
    private static final double[] NEARER = {1, 0.8, 0.62};

    private static final class Show {
        final int entity, kind;
        final double began = now();
        boolean gestured, sounded;
        boolean shot, battle, den;
        int pokemon = -1;
        Vec3 @Nullable [] from, to;
        @Nullable
        CameraType before;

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
            if (s != null && s.kind >= 0 && mc.player != null) {
                SvRaidStageFx.cheer(context, mc.player.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)),
                        (now() - s.began) * FPS, Math.max(0, Math.min(2, s.kind)), LENS);
            }
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> Minecraft.getInstance().execute(() -> {
            for (Show s : SHOWS) {
                back(Minecraft.getInstance(), s, "disconnected");
            }
            SHOWS.clear();
        }));
        CutsceneFov.register("sv raid cheer", CutsceneFov.ORDER_OTHER - 7, game -> own() != null ? LENS : CutsceneFov.OFF);
    }

    private static double now() {
        return SceneClock.seconds();
    }

    private static @Nullable Show own() {
        for (Show s : SHOWS) {
            if (s.shot) return s;
        }
        return null;
    }

    private static void start(Minecraft mc, SvRaidCheerAnim.Cheer payload) {
        if (mc.level == null || mc.player == null) return;
        Show s = new Show(payload.entity(), payload.kind());
        for (Show old : SHOWS) {
            if (old.entity == s.entity) back(mc, old, "another cheer");
        }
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
            } else {
                RaidDenPlus.LOGGER.debug("Cheer shot not taken ({})", not);
            }
        } else {
            RaidDenPlus.LOGGER.debug("Entity {} cheers (no shot: not this player)", s.entity);
        }
        update();
    }

    private static String place(Minecraft mc, Show s) {
        Vec3 base = mc.player.position();
        Vec3 f = Vec3.directionFromRotation(0, mc.player.yBodyRot);
        Vec3 r = new Vec3(-f.z, 0, f.x);
        for (double near : NEARER) {
            for (int side = 1; side >= -1; side -= 2) {
                Vec3[] from = {at(f, r, FACE[0], side, near), at(f, r, FACE[1], side, 1)};
                Vec3[] to = {at(f, r, WHOLE[0], side, near), at(f, r, WHOLE[1], side, 1)};
                if (!ArenaCamera.portraitClear(mc.player, base.add(from[0]), base.add(from[1]), LENS)
                        || !ArenaCamera.portraitClear(mc.player, base.add(to[0]), base.add(to[1]), LENS))
                    continue;
                s.from = from;
                s.to = to;
                return (side > 0 ? "from their right" : "from their left")
                        + (near < 1 ? String.format(Locale.ROOT, ", %.0f%% of the way out", near * 100) : "");
            }
        }
        Vec3 head = base.add(0, 1.6, 0);
        s.from = new Vec3[]{ArenaCamera.pulled(head, base.add(at(f, r, FACE[0], 1, 1))).subtract(base), at(f, r, FACE[1], 1, 1)};
        s.to = new Vec3[]{ArenaCamera.pulled(head, base.add(at(f, r, WHOLE[0], 1, 1))).subtract(base), at(f, r, WHOLE[1], 1, 1)};
        return "none clear: from their right, pulled in short of the blocks";
    }

    private static Vec3 at(Vec3 f, Vec3 r, double[] p, int side, double near) {
        return f.scale(p[0] * near).add(r.scale(p[1] * side * near)).add(0, p[2], 0);
    }

    private static @Nullable String over(Minecraft mc, Show s, double t) {
        if (t >= BACK) return "over";
        if (mc.level == null || mc.player == null || mc.player.getId() != s.entity || !mc.player.isAlive()) return "the player's gone";
        if (s.battle && CobblemonClient.INSTANCE.getBattle() == null) return "the battle's over";
        if (s.den && SvRaidDensClient.type() == null) return "out of the den";
        if (s.pokemon >= 0 && (!(mc.level.getEntity(s.pokemon) instanceof LivingEntity e) || e.isRemoved() || e.isDeadOrDying()))
            return "the Pokemon's down";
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
