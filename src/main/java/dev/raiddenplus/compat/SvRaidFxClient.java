package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.mega.DynamaxPalette;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Client half of the raid scenes, timed on Scarlet and Violet's own frames at 60 a second. */
public final class SvRaidFxClient {
    public record View(Vec3 position, float yaw, float pitch) {
    }

    public record Glow(ResourceLocation texture, int rgb, float[] push, float[] strength) {
    }

    static final class Scene {
        final String kind;
        long start;
        final int entity;
        final Vec3 at;
        final String tera;
        final Component name;
        final int number;
        Vec3 fwd = new Vec3(0, 0, 1);
        Vec3 side = new Vec3(1, 0, 0);
        Vec3 bossFeet;
        Vec3 playerFeet;
        double height = 1.6;
        double width = 1.2;
        boolean done, sized;
        @Nullable
        ClientLevel level = Minecraft.getInstance().level;

        Scene(SvRaidFx.Play p) {
            kind = p.kind();
            start = SceneClock.nanos();
            entity = p.entity();
            at = p.at();
            tera = p.tera();
            name = p.name();
            number = p.number();
            bossFeet = at;
            playerFeet = at;
        }

        double frame() {
            return (SceneClock.nanos() - start) / 1e9 * 60;
        }
    }

    static final double SIZE = 1.6;
    static final double LENS = 40;
    static final double BEATEN_END = 334;
    static final double NO_CATCH_END = 220;
    static final double RESEND_END = 270;
    static final double GAME_OVER_END = 190;
    static final double LOSE_END = 340;
    static final double TERA_END = 907;

    private static @Nullable Scene scene;
    private static @Nullable View held;
    private static long heldSince;
    private static @Nullable Vec3 lastBossFeet;
    private static long reviveUntil = -1;
    private static @Nullable CameraType before;
    private static final Map<Integer, ResourceLocation> TEXTURES = new HashMap<>();
    private static final Set<Integer> SOUNDS = new HashSet<>();

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SvRaidFx.Play.TYPE, (payload, context) -> play(payload));
        ClientTickEvents.END_CLIENT_TICK.register(SvRaidFxClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            clearAll();
            ending = false;
            HELD_TOASTS.clear();
        });
        RaidRender.init();
        RaidRender.collect(false, SvRaidFxRenderer::submit);
        CutsceneFov.register("sv raid fx", CutsceneFov.ORDER_OTHER - 7, game -> view(1f) != null ? lens() : CutsceneFov.OFF);
    }

    public static boolean hidesBars() {
        return hidesHud() || inRaidBattle();
    }

    private static boolean inRaidBattle() {
        return MegaDuelClient.on() && CobblemonClient.INSTANCE.getBattle() != null
                || inDen() && (CobblemonClient.INSTANCE.getBattle() != null || SvRaidHudClient.betweenBattles());
    }

    private static WeakReference<ClientLevel> outside = new WeakReference<>(null);

    public static boolean outsideWin() {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && outside.get() == level;
    }

    public static boolean inDen() {
        ClientLevel level = Minecraft.getInstance().level;
        return SvRaidDensClient.type() != null || level != null && outside.get() == level;
    }

    public static void play(SvRaidFx.Play payload) {
        Minecraft mc = Minecraft.getInstance();
        String kind = payload.kind();
        if (mc.level == null || mc.player == null) {
            RaidDenPlus.LOGGER.debug("Raid scene {} skipped: no level or player", kind);
            return;
        }
        Entity target = mc.level.getEntity(payload.entity());
        RaidDenPlus.LOGGER.debug("Raid scene {}: entity {} ({}) at {}, {}, Tera {}, number {}", kind, payload.entity(),
                target == null ? "not on this client" : target.getName().getString(), fmt(payload.at()), payload.name().getString(),
                payload.tera(), payload.number());
        switch (kind) {
            case SvRaidFx.STOP -> {
                clearAll();
                return;
            }
            case SvRaidFx.REVIVE -> {
                reviveUntil = SceneClock.nanos() + Math.max(1, payload.number()) * 1_000_000_000L;
                return;
            }
            case SvRaidFx.WHITE -> {
                SvRaidWinClient.whiteOnly();
                return;
            }
            default -> {
            }
        }
        reviveUntil = -1;
        SOUNDS.clear();
        held = null;
        Scene s = new Scene(payload);
        Entity boss = mc.level.getEntity(payload.entity());
        boolean own = kind.equals(SvRaidFx.RESEND) || kind.equals(SvRaidFx.TERA);
        if (boss != null && !kind.equals(SvRaidFx.RESEND)) {
            s.sized = true;
            if (!own) s.bossFeet = boss.position();
            s.height = Math.max(0.6, SvRaidIntroClient.drawnHeight(boss));
            s.width = Math.max(0.5, SvRaidIntroClient.drawnWidth(boss));
        }
        s.playerFeet = mc.player.position();
        if (own) s.bossFeet = payload.at();
        if (kind.equals(SvRaidFx.BEATEN)) {
            lastBossFeet = s.bossFeet;
            outside.clear();
        }
        if ((kind.equals(SvRaidFx.BEATEN) || kind.equals(SvRaidFx.GAME_OVER) || kind.equals(SvRaidFx.LOSE)) && inDen()) endingStarts(kind);
        if (kind.equals(SvRaidFx.BEATEN) && inDen() && SvRaidDensClient.max()) {
            RaidMusic.playScene(SvRaidIntroClient.MAX_GET_MUSIC);
            RaidDenPlus.LOGGER.debug("Max raid boss beaten, playing {}", SvRaidIntroClient.MAX_GET_MUSIC);
        }
        Vec3 f = s.playerFeet.subtract(s.bossFeet).multiply(1, 0, 1);
        s.fwd = f.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : f.normalize();
        s.side = new Vec3(0, 1, 0).cross(s.fwd).normalize();
        scene = s;
        if (own) {
            RaidDenPlus.LOGGER.debug("Raid scene {}: their {} at ({}) is the scene's Pokémon (the boss's place only sets the facing)", kind,
                    boss != null ? boss.getName().getString() : "Pokémon (not on this client: shots from the trainer)",
                    boss != null ? fmt(boss.position()) : "-");
        }
        RaidDenPlus.LOGGER.debug("Raid scene {} starts: boss at {}, {} high, {} wide, facing {}, player at {}, {} frames", kind,
                fmt(s.bossFeet), String.format(Locale.ROOT, "%.2f", s.height), String.format(Locale.ROOT, "%.2f", s.width), fmt(s.fwd),
                fmt(s.playerFeet), (int) end(kind));
        if (before == null && mc.options.getCameraType().isFirstPerson()) {
            before = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
    }

    public static void outsideWon(Vec3 feet, Vec3 fwd) {
        scene = null;
        held = null;
        reviveUntil = -1;
        lastBossFeet = feet;
        outside = new WeakReference<>(Minecraft.getInstance().level);
        outsideYaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        endingStarts("a Mega den's boss beaten");
    }

    public static void holdOutside(SvRaidIntroClient.@Nullable View view, @Nullable CameraType was) {
        if (before == null) before = was;
        held = view == null ? null : new View(view.position(), view.yaw(), view.pitch());
        heldSince = SceneClock.nanos();
        if (view == null) restoreCamera();
    }

    static void release() {
        held = null;
        if (scene == null) restoreCamera();
    }

    public static void clearAll() {
        scene = null;
        held = null;
        lastBossFeet = null;
        outside.clear();
        reviveUntil = -1;
        restoreCamera();
        if (played != null) Minecraft.getInstance().options.setCameraType(played);
        played = null;
        TEXTURES.clear();
    }

    private static @Nullable CameraType played;

    static void ownEyes() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.getCameraType().isFirstPerson()) return;
        played = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    private static void restoreCamera() {
        Minecraft mc = Minecraft.getInstance();
        if (before != null) {
            mc.options.setCameraType(before);
            before = null;
        }
    }

    static String fmt(Vec3 v) {
        return String.format(Locale.ROOT, "%.1f %.1f %.1f", v.x, v.y, v.z);
    }

    private static boolean themeSeen;
    private static int themeQuiet;

    private static void keepTheme(Minecraft mc) {
        if (mc.level == null || !inDen()) {
            if (themeSeen) RaidMusic.forgetClock();
            themeSeen = false;
            themeQuiet = 0;
            return;
        }
        ResourceLocation theme = SvRaidIntroClient.music();
        var music = BattleMusicController.INSTANCE.getMusic();
        boolean on = music != null && theme.equals(music.getLocation()) && mc.getSoundManager().isActive(music);
        if (on) {
            themeSeen = true;
            themeQuiet = 0;
            return;
        }
        if (!themeSeen || ending || SvRaidHudClient.givingUp() || CobblemonClient.INSTANCE.getBattle() == null) {
            themeQuiet = 0;
            return;
        }
        if (++themeQuiet < 20) return;
        themeQuiet = 0;
        RaidMusic.resume(theme);
        RaidDenPlus.LOGGER.debug("Raid theme {} stopped mid-raid, resumed on its clock", theme);
    }

    private static void tick(Minecraft mc) {
        SceneClock.nanos();
        keepTheme(mc);
        endingTick(mc);
        if (scene == null) watchBoss(mc);
        holdBoss(mc);
        if (mc.level == null || mc.player == null) {
            if (scene != null) clearAll();
            return;
        }
        if (reviveUntil >= 0 && (!inDen() || SceneClock.nanos() > reviveUntil + 400_000_000L)) reviveUntil = -1;
        if (held != null && !outsideWin() && (SceneClock.nanos() - heldSince) / 1e9 > 120) release();
        if ((scene != null || held != null) && lastCam != null && mc.options.getCameraType().isFirstPerson()) {
            if (before == null) {
                before = mc.options.getCameraType();
                RaidDenPlus.LOGGER.debug("Raid scene {}: switching to third person", scene != null ? scene.kind : "held shot");
            }
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        Scene s = scene;
        if (s == null) return;
        double f = s.frame();
        if (s.level != mc.level || f > 60 * 120) {
            RaidDenPlus.LOGGER.debug("Raid scene {} dropped: {}", s.kind, s.level != mc.level ? "another level" : "held two minutes");
            scene = null;
            if (held == null) restoreCamera();
            return;
        }
        if (!s.sized && !s.kind.equals(SvRaidFx.RESEND) && !s.kind.equals(SvRaidFx.TERA)) {
            Entity b = boss(s);
            if (b != null) {
                s.sized = true;
                s.height = Math.max(0.6, SvRaidIntroClient.drawnHeight(b));
                s.width = Math.max(0.5, SvRaidIntroClient.drawnWidth(b));
                RaidDenPlus.LOGGER.debug("Raid scene {}: boss found at frame {}, {} high, {} wide", s.kind, (int) f,
                        String.format(Locale.ROOT, "%.2f", s.height), String.format(Locale.ROOT, "%.2f", s.width));
            }
        }
        sounds(s, f);
        double end = end(s.kind);
        if (f >= end && !s.done) {
            s.done = true;
            if (s.kind.equals(SvRaidFx.BEATEN)) {
                held = shot(s, f, 1f);
                heldSince = SceneClock.nanos();
            }
            RaidDenPlus.LOGGER.debug("Raid scene {} finished", s.kind);
            if (!s.kind.equals(SvRaidFx.GAME_OVER)) scene = null;
            if (scene == null && held == null) restoreCamera();
        }
    }

    static double end(String kind) {
        return switch (kind) {
            case SvRaidFx.BEATEN -> BEATEN_END;
            case SvRaidFx.NO_CATCH -> NO_CATCH_END;
            case SvRaidFx.RESEND -> RESEND_END;
            case SvRaidFx.TERA -> TERA_END;
            case SvRaidFx.GAME_OVER -> GAME_OVER_END;
            case SvRaidFx.LOSE -> LOSE_END;
            default -> 0;
        };
    }

    private static void sounds(Scene s, double f) {
        switch (s.kind) {
            case SvRaidFx.BEATEN -> once(0, f, "raid_win_crystals_break");
            case SvRaidFx.NO_CATCH -> once(11, f, "raid_no_catch");
            case SvRaidFx.TERA -> once(19, f, "terastallize_sequence");
            case SvRaidFx.GAME_OVER -> once(12, f, "raid_lose_energy");
            case SvRaidFx.LOSE -> once(0, f, "raid_lose_blast");
            default -> {
            }
        }
    }

    private static void once(int frame, double f, String name) {
        if (f < frame || !SOUNDS.add(frame)) return;
        SvRaidIntroClient.sfx(name);
    }

    public static void gameOver(int boss, Vec3 at, Component name) {
        play(new SvRaidFx.Play(SvRaidFx.GAME_OVER, boss, at, "normal", name, 0));
    }

    public static void lose() {
        Scene s = scene;
        Minecraft mc = Minecraft.getInstance();
        int boss = s != null ? s.entity : -1;
        Vec3 at = s != null ? s.bossFeet : mc.player != null ? mc.player.position() : Vec3.ZERO;
        play(new SvRaidFx.Play(SvRaidFx.LOSE, boss, at, "normal", s != null ? s.name : Component.empty(), 0));
    }

    public static double loseWhite() {
        Scene s = scene;
        if (s == null || !s.kind.equals(SvRaidFx.LOSE)) return -1;
        return ease((s.frame() - 260) / 50);
    }

    static @Nullable Scene scene() {
        return scene;
    }

    static boolean reviving() {
        return reviveUntil >= 0;
    }

    static @Nullable Entity boss(Scene s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Entity e = mc.level.getEntity(s.entity);
        if (e instanceof PokemonEntity && !e.isRemoved() && e.position().distanceToSqr(s.bossFeet) < 9) return e;
        PokemonEntity best = null;
        double d = 9;
        for (PokemonEntity p : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(s.bossFeet, s.bossFeet).inflate(3))) {
            if (p.getOwnerUUID() != null) continue;
            double dd = p.position().distanceToSqr(s.bossFeet);
            if (dd < d) {
                d = dd;
                best = p;
            }
        }
        return best;
    }

    static @Nullable PokemonEntity own() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        PokemonEntity best = null;
        double d = 24 * 24;
        for (PokemonEntity p : mc.level.getEntitiesOfClass(PokemonEntity.class, mc.player.getBoundingBox().inflate(40))) {
            if (!mc.player.getUUID().equals(p.getOwnerUUID())) continue;
            double dd = p.distanceToSqr(mc.player);
            if (dd < d) {
                d = dd;
                best = p;
            }
        }
        return best;
    }

    private static boolean isBoss(Scene s, Entity e) {
        if (s.kind.equals(SvRaidFx.TERA)) return e.getId() == s.entity;
        if (!(e instanceof PokemonEntity p) || p.getOwnerUUID() != null) return false;
        return e.getId() == s.entity || e.position().distanceToSqr(s.bossFeet) < 4;
    }

    public static boolean catching() {
        return MaxCatchClient.playing() || TeraCatchClient.playing();
    }

    public static boolean hidesHud() {
        if (catching()) return true;
        Scene s = scene;
        return s != null && !s.kind.equals(SvRaidFx.RESEND) || held != null || ending && !SvRaidWinClient.throwing();
    }

    private static boolean ending;
    private static long endingSince;
    private static int awayTicks, toastWait;
    private static final ArrayDeque<Toast> HELD_TOASTS = new ArrayDeque<>();

    private static void endingStarts(String kind) {
        if (!ending) RaidDenPlus.LOGGER.debug("Raid's end ({}): no HUD and toasts held till home", kind);
        ending = true;
        endingSince = SceneClock.nanos();
        awayTicks = 0;
    }

    private static void endingTick(Minecraft mc) {
        if (ending) {
            boolean away = mc.level != null && !inDen() && scene == null && held == null && !SvRaidWinClient.flashing();
            awayTicks = away ? awayTicks + 1 : 0;
            if (awayTicks >= 40 || (SceneClock.nanos() - endingSince) / 1e9 > 600) {
                ending = false;
                toastWait = 20;
                RaidDenPlus.LOGGER.debug("Raid over: HUD back, {} held toast(s) to show", HELD_TOASTS.size());
            }
            return;
        }
        if (HELD_TOASTS.isEmpty() || mc.player == null) return;
        if (--toastWait > 0) return;
        toastWait = 40;
        mc.getToasts().addToast(HELD_TOASTS.pollFirst());
    }

    public static boolean playing() {
        return scene != null;
    }

    public static boolean dropsParticle(Vec3 at) {
        if (TeraCatchClient.playing()) return false;
        Scene s = scene;
        if (s == null) {
            Vec3 spot = bossDownAt >= 0 && (SceneClock.nanos() - bossDownAt) / 1e9 < 2.0 ? SvRaidDensClient.bossSpot() : null;
            return spot != null && at.distanceToSqr(spot) < 14 * 14;
        }
        boolean kind = s.kind.equals(SvRaidFx.BEATEN) || s.kind.equals(SvRaidFx.GAME_OVER) || s.kind.equals(SvRaidFx.LOSE);
        return kind && at.distanceToSqr(s.bossFeet) < 14 * 14;
    }

    private static long bossDownAt = -1;

    public static void denBattleEnded() {
        bossDown("the battle's end");
    }

    private static void bossDown(String why) {
        if (bossDownAt < 0 || (SceneClock.nanos() - bossDownAt) / 1e9 > 2.0) {
            RaidDenPlus.LOGGER.debug("Den boss down ({})", why);
        }
        bossDownAt = SceneClock.nanos();
    }

    private static void watchBoss(Minecraft mc) {
        if (mc.level == null || !inDen()) return;
        Vec3 spot = SvRaidDensClient.bossSpot();
        if (spot == null) return;
        for (PokemonEntity p : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(spot, spot).inflate(4))) {
            if (p.getOwnerUUID() == null && p.isDeadOrDying()) {
                bossDown("its health at 0");
                return;
            }
        }
    }

    private static float bossYaw, outsideYaw;
    private static boolean bossSeen;

    private static void holdBoss(Minecraft mc) {
        if (mc.level == null || !inDen()) {
            bossSeen = false;
            return;
        }
        Vec3 spot = lastBossFeet != null ? lastBossFeet : SvRaidDensClient.bossSpot();
        if (spot == null) return;
        if (outsideWin()) {
            for (PokemonEntity p : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(spot, spot).inflate(1))) {
                if (p.getOwnerUUID() == null && p.position().distanceToSqr(spot) < 1) hold(p, outsideYaw);
            }
            return;
        }
        PokemonEntity best = null;
        double near = 9;
        for (PokemonEntity p : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(spot, spot).inflate(3))) {
            double d = p.position().distanceToSqr(spot);
            if (p.getOwnerUUID() != null || d >= near) continue;
            near = d;
            best = p;
        }
        if (best == null) return;
        boolean down = ending || best.isDeadOrDying() || bossDownAt >= 0 && (SceneClock.nanos() - bossDownAt) / 1e9 < 5
                && CobblemonClient.INSTANCE.getBattle() == null && !SvRaidHudClient.betweenBattles();
        if (!down || !bossSeen) {
            bossYaw = best.yBodyRot;
            bossSeen = true;
            if (!down) return;
        }
        hold(best, bossYaw);
    }

    private static void hold(PokemonEntity p, float yaw) {
        p.setYRot(yaw);
        p.yRotO = yaw;
        p.setYHeadRot(yaw);
        p.yHeadRotO = yaw;
        p.setYBodyRot(yaw);
        p.yBodyRotO = yaw;
    }

    public static boolean dropsPoof(Entity entity) {
        return entity instanceof PokemonEntity p && p.getOwnerUUID() == null && inDen();
    }

    private static long lastGapLog;

    public static boolean raidMusicHeld(String what) {
        if (!inDen() || ending || SvRaidHudClient.givingUp()) return false;
        var music = BattleMusicController.INSTANCE.getMusic();
        if (music == null || !SvRaidIntroClient.music().equals(music.getLocation())) return false;
        if (System.nanoTime() - lastGapLog > 2_000_000_000L) {
            lastGapLog = System.nanoTime();
            RaidDenPlus.LOGGER.debug("Keeping the raid theme between battles ({})", what);
        }
        return true;
    }

    public static boolean raidMusicPacket(@Nullable ResourceLocation music) {
        if (!inDen() || ending || SvRaidHudClient.givingUp()) return false;
        boolean raids = music != null && music.getNamespace().equals("cobblemonraiddens");
        var playing = BattleMusicController.INSTANCE.getMusic();
        boolean ours = playing != null && SvRaidIntroClient.music().equals(playing.getLocation())
                && Minecraft.getInstance().getSoundManager().isActive(playing);
        if (ours) {
            RaidDenPlus.LOGGER.debug("Keeping the raid theme instead of {}", music);
            return true;
        }
        if (raids) {
            RaidMusic.resume(SvRaidIntroClient.music());
            RaidDenPlus.LOGGER.debug("Restarting the raid theme instead of {}", music);
            return true;
        }
        return false;
    }

    public static boolean holdsToasts() {
        return ending;
    }

    public static void holdToast(Toast toast) {
        if (HELD_TOASTS.size() < 16) {
            HELD_TOASTS.addLast(toast);
            RaidDenPlus.LOGGER.debug("Holding toast {}", toast.getClass().getSimpleName());
        } else {
            RaidDenPlus.LOGGER.debug("Dropped toast {}: 16 already held", toast.getClass().getSimpleName());
        }
    }

    public static @Nullable Toast heldToast(Class<?> type, Object token) {
        for (Toast t : HELD_TOASTS) {
            if (type.isInstance(t) && Objects.equals(t.getToken(), token)) return t;
        }
        return null;
    }

    public static boolean hidesChat() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ChatScreen) return false;
        return hidesHud() || SvRaidWinClient.throwing();
    }

    static float bossLight(Scene s) {
        Entity e = boss(s);
        if (e == null) return 0;
        float white = whiteness(s, e);
        return s.kind.equals(SvRaidFx.BEATEN) ? Math.max(white, beatenRim(s.frame())) : white;
    }

    private static float beatenRim(double f) {
        if (f >= 34 && f < 83) return 1f;
        if (f >= 83 && f < 228) return (float) (1 - 0.75 * (f - 83) / 145);
        if (f >= 228 && f < 288) return (float) (0.25 * (1 - (f - 228) / 60));
        return 0;
    }

    static void faceForThrow() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Vec3 spot = lastBossFeet != null ? lastBossFeet : SvRaidDensClient.bossSpot();
        if (spot == null) {
            RaidDenPlus.LOGGER.debug("No boss position known to face for the throw");
            return;
        }
        PokemonEntity copy = null;
        double best = 16;
        for (PokemonEntity p : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(spot, spot).inflate(4))) {
            double d = p.position().distanceToSqr(spot);
            if (p.getOwnerUUID() == null && d < best) {
                best = d;
                copy = p;
            }
        }
        Vec3 aim = copy != null ? copy.position().add(0, copy.getBbHeight() * 0.5, 0) : spot.add(0, 1, 0);
        Vec3 to = aim.subtract(mc.player.getEyePosition());
        float yaw = (float) (Math.toDegrees(Math.atan2(-to.x, to.z)));
        float pitch = (float) (-Math.toDegrees(Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)))) - 4f;
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
        mc.player.setYHeadRot(yaw);
        RaidDenPlus.LOGGER.debug("Facing {} {} blocks away for the throw (yaw {}, pitch {})",
                copy != null ? copy.getName().getString() : "the boss's place",
                String.format(Locale.ROOT, "%.1f", Math.sqrt(to.lengthSqr())), Math.round(yaw), Math.round(pitch));
    }

    public static boolean hides(Entity entity) {
        if (MaxCatchClient.hides(entity) || TeraCatchClient.hides(entity)) return true;
        Scene s = scene;
        if (s == null) return false;
        if (blocks(s, entity)) return true;
        return s.kind.equals(SvRaidFx.NO_CATCH) && s.frame() >= 100 && isBoss(s, entity);
    }

    private static @Nullable Vec3 lastCam, lastAim;

    private static boolean blocks(Scene s, Entity entity) {
        if (!(entity instanceof PokemonEntity) || isBoss(s, entity)) return false;
        if (s.kind.equals(SvRaidFx.RESEND)) return false;
        if (s.kind.equals(SvRaidFx.BEATEN) && SvRaidDensClient.max()) return true;
        Vec3 cam = lastCam;
        Vec3 aim = lastAim;
        if (cam == null || aim == null) return false;
        AABB box = entity.getBoundingBox().inflate(0.4);
        return box.contains(cam) || box.clip(cam, aim).isPresent();
    }

    public static @Nullable ResourceLocation texture(Entity entity, ResourceLocation texture) {
        if (MaxCatchClient.owns(entity) || TeraCatchClient.owns(entity)) return null;
        Scene s = scene;
        if (s == null) return null;
        TEXTURES.put(entity.getId(), texture);
        return whiteness(s, entity) > 0.4f ? SvRaidIntroClient.whiteTexture(texture) : null;
    }

    static float whiteness(Scene s, Entity entity) {
        if (!isBoss(s, entity)) return 0;
        double f = s.frame();
        switch (s.kind) {
            case SvRaidFx.BEATEN -> {
                if (f >= 8 && f < 23) return (float) (0.5 * (f < 10 ? (f - 8) / 2 : 1 - (f - 10) / 13));
                if (f >= 28 && f < 73) return (float) ease((f - 28) / 45);
                if (f >= 73 && f < 130) return 1f;
                return f >= 130 && f < 200 ? (float) (1 - ease((f - 130) / 70)) : 0f;
            }
            case SvRaidFx.NO_CATCH -> {
                return f < 101 ? (float) Math.pow(Math.min(1, f / 101), 1.6) : 0f;
            }
            case SvRaidFx.TERA -> {
                if (f >= 323 && f < 356) return (float) ease((f - 323) / 33);
                return f >= 356 && f < 450 ? 1f : 0f;
            }
            default -> {
                return 0;
            }
        }
    }

    public static float crownWhite(Entity entity) {
        Scene s = scene;
        float white = SvRaidIntroClient.whiteness(entity);
        if (s == null || !(entity instanceof PokemonEntity p) || p.getOwnerUUID() != null || p.position().distanceToSqr(s.bossFeet) > 9)
            return white;
        Entity boss = boss(s);
        return boss == null ? white : Math.max(white, whiteness(s, boss));
    }

    public static @Nullable Glow glow(Entity entity) {
        if (MaxCatchClient.owns(entity) || TeraCatchClient.owns(entity)) return null;
        ResourceLocation texture = TEXTURES.get(entity.getId());
        Scene s = scene;
        if (s == null || !(entity instanceof PokemonEntity)) return null;
        if (texture == null || !isBoss(s, entity)) return null;
        double f = s.frame();
        float white = whiteness(s, entity);
        float rim = 0;
        int rgb = 0xFFFFFF;
        if (s.kind.equals(SvRaidFx.BEATEN)) {
            rim = beatenRim(f);
            if (SvRaidDensClient.max()) rgb = DynamaxPalette.of(entity).map(0xFF8CC8);
        } else if (s.kind.equals(SvRaidFx.NO_CATCH)) {
            rgb = 0x8CC4FF;
            rim = white;
        } else if (s.kind.equals(SvRaidFx.TERA)) {
            rgb = SvDenRenderer.teraColour(s.tera);
            if (f >= 358 && f < 450) {
                rim = 1f;
            } else if (f >= 450 && f < 520) {
                rim = (float) (1 - (f - 450) / 70);
            }
        }
        return shells(entity, texture, rgb, white, rim);
    }

    private static @Nullable Glow shells(Entity entity, ResourceLocation texture, int rgb, float white, float rim) {
        float a = Math.max(white, rim);
        if (a <= 0.02f) return null;
        double h = Math.max(0.5, SvRaidIntroClient.drawnHeight(entity));
        float unit = (float) (h * 0.03);
        return new Glow(SvRaidIntroClient.lightTexture(texture), rgb, new float[]{0, unit, 2.2f * unit, 3.8f * unit},
                new float[]{white, 0.4f * a, 0.2f * a, 0.08f * a});
    }

    public static @Nullable View view(float partial) {
        View catching = MaxCatchClient.view();
        if (catching == null) catching = TeraCatchClient.view();
        if (catching != null) {
            lastCam = lastAim = null;
            return catching;
        }
        Scene s = scene;
        View v = s == null ? held : shot(s, s.frame(), partial);
        if (v != null) {
            lastCam = v.position();
            Vec3 dir = Vec3.directionFromRotation(v.pitch(), v.yaw());
            Entity boss = s == null ? null : boss(s);
            double reach = boss != null ? boss.position().add(0, s.height * 0.5, 0).distanceTo(lastCam) : 8;
            lastAim = lastCam.add(dir.scale(Math.max(1, reach)));
        } else {
            lastCam = lastAim = null;
        }
        return v;
    }

    private static @Nullable View shot(Scene s, double f, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        double kb = Math.max(0.8, Math.min(5, s.height / SIZE));
        Vec3 up = new Vec3(0, 1, 0);
        Entity boss = boss(s);
        Vec3 feet = boss != null ? boss.getPosition(partial) : s.bossFeet;
        Vec3 head = feet.add(0, s.height * 0.85, 0);
        Vec3 centre = feet.add(0, s.height * 0.5, 0);
        Vec3 front = feet.add(s.fwd.scale(s.width * 0.5)).add(0, s.height * 0.35, 0);
        Vec3 fwd = s.fwd;
        Vec3 side = s.side;
        switch (s.kind) {
            case SvRaidFx.BEATEN -> {
                Vec3 mid = feet.add(0, s.height * 0.55, 0);
                Vec3 p0 = mid.add(fwd.scale(2.75 * s.height)).add(0, 0.25 * s.height, 0);
                Vec3 p1 = mid.add(fwd.scale(2.4 * s.height)).add(0, 0.2 * s.height, 0);
                Vec3 t2 = front.add(up.scale(0.5 * kb));
                Vec3 p2 = t2.add(fwd.scale(Math.max(4.0 * kb, 2.6 * s.height)));
                Vec3 p3 = front.add(side.scale(0.5 * kb)).add(up.scale(2.0 * kb)).add(fwd.scale(4.5 * kb));
                Vec3 waist = mc.player.getPosition(partial).add(0, 0.9, 0);
                Vec3 p4 = waist.add(side.scale(1.2)).add(0, 0.6, 0).add(fwd.scale(3.5));
                Vec3 t4 = waist.add(fwd.scale(-6));
                if (SvRaidDensClient.max()) {
                    p4 = waist.add(side.scale(1.9)).add(0, 0.3, 0).add(fwd.scale(5.5));
                    double away = Math.hypot(feet.x - p4.x, feet.z - p4.z);
                    double flat = Math.hypot(t4.x - p4.x, t4.z - p4.z);
                    double tilt = Math.atan2(feet.y + MaxGlow.highest(boss(s), s.height * 1.3) - p4.y, Math.max(1, away))
                            - Math.toRadians(16.5);
                    if (tilt > 0) t4 = new Vec3(t4.x, p4.y + flat * Math.tan(tilt), t4.z);
                }
                if (f < 42) return look(p0, mid);
                if (f < 83) return look(lerp(p0, p1, ease((f - 42) / 41)), mid);
                if (f < 110) {
                    double u = ease((f - 83) / 27);
                    return look(lerp(p1, p2, u), lerp(mid, t2, u));
                }
                if (f < 190) return look(p3, t2);
                if (f < 244) {
                    double u = ease((f - 190) / 54);
                    return look(lerp(p3, p4, u), lerp(t2, t4, u));
                }
                return look(p4, t4);
            }
            case SvRaidFx.NO_CATCH -> {
                if (f < 11) return composition(front, fwd, side, 2.0 * kb, 5, -15, 0.45);
                if (f < 98) {
                    double u = ease((f - 11) / 87);
                    return composition(front, fwd, side, (2.0 + 0.6 * u) * kb, 5 - 20 * u, -15 + 30 * u, 0.45 + 0.05 * u);
                }
                double u = ease(Math.min(1, (f - 98) / 62));
                return composition(front, fwd, side, (5.0 + 0.5 * u) * kb, -70 + 5 * u, 10, 0.4 + 0.1 * u);
            }
            case SvRaidFx.RESEND -> {
                if (f < 16) return null;
                Vec3 tHead = mc.player.getPosition(partial).add(0, mc.player.getEyeHeight() + 0.1, 0);
                Vec3 tf = fwd.scale(-1);
                Vec3 ts = side.scale(-1);
                Vec3 c0 = tHead.add(ts.scale(-1.5)).add(0, -0.6, 0).add(tf.scale(3.75));
                Vec3 l0 = tHead.add(ts.scale(0.45)).add(0, -0.75, 0);
                if (f < 65) return look(c0, l0);
                PokemonEntity mine = own();
                double kd = mine == null ? 1 : Math.max(0.6, Math.min(4, SvRaidIntroClient.drawnHeight(mine) / 1.2));
                Vec3 dFeet = mine != null ? mine.getPosition(partial) : mc.player.getPosition(partial).add(tf.scale(3.5));
                double dh = mine != null ? SvRaidIntroClient.drawnHeight(mine) : 1.0;
                Vec3 dc = dFeet.add(0, dh * 0.5, 0);
                Vec3 c1 = dc.add(ts.scale(-1.65 * kd)).add(0, 0.4 * kd, 0).add(tf.scale(3.0 * kd));
                Vec3 c2 = dc.add(ts.scale(-1.75 * kd)).add(0, 0.4 * kd, 0).add(tf.scale(3.3 * kd));
                Vec3 l1 = dc.add(0, 0.3 * kd, 0);
                Vec3 l2 = dc.add(0, 0.25 * kd, 0);
                if (f < 103) {
                    double u = ease((f - 65) / 38);
                    return look(lerp(c0, c1, u), lerp(l0, l1, u));
                }
                double u = ease(Math.min(1, (f - 103) / 43));
                double v = f < 123 ? 0 : ease(Math.min(1, (f - 123) / 23));
                return look(lerp(c1, c2, u), lerp(l1, l2, v));
            }
            case SvRaidFx.TERA -> {
                return teraShot(s, f, partial);
            }
            case SvRaidFx.GAME_OVER -> {
                if (f < 1) return composition(front, fwd, side, 10 * kb, -30, 0, 0.2);
                if (f < 40) {
                    double u = ease((f - 1) / 39);
                    return composition(front, fwd, side, (10 - 3.5 * u) * kb, -30 + 30 * u, 0, 0.2 + 0.3 * u);
                }
                double len = f < 90 ? 6.5 - 0.35 * ease((f - 40) / 50) : 6.15 - 0.7 * ease(Math.min(1, (f - 90) / 60));
                return composition(front, fwd, side, len * kb, 0, 0, 0.5);
            }
            case SvRaidFx.LOSE -> {
                Vec3 mouth = head.add(fwd.scale(s.width * 0.35));
                if (f < 140) {
                    double ry = f < 11 ? 70 : f < 82 ? 70 - 40 * ease((f - 11) / 71) : 30 + 5 * ease(Math.min(1, (f - 82) / 38));
                    double rx = f < 82 ? 0 : 3 * ease(Math.min(1, (f - 82) / 38));
                    double ratio = f < 82 ? 0.55 - 0.05 * ease(Math.max(0, (f - 11) / 71)) : 0.5 - 0.04 * ease(Math.min(1, (f - 82) / 38));
                    return composition(mouth, fwd, side, 3.8 * kb, rx, ry, ratio);
                }
                Vec3 eye = mc.player.getPosition(partial).add(0, mc.player.getEyeHeight(), 0);
                Vec3 cam = eye.add(fwd.scale(2.6)).add(side.scale(-0.9)).add(0, 0.5, 0);
                double amp = f < 255 ? 0.06 : 0.1;
                cam = cam.add(shake(f, amp));
                return look(cam, centre);
            }
            default -> {
                return null;
            }
        }
    }

    private static final double[][][] TERA_CAMS = {
            {{0, -0.04, 1.37, 1.26, 0.02, -0.17, -0.99}, {73, 0.02, 0.91, 1.99, -0.07, 0.23, -0.97},
                    {145, 0.02, 0.91, 1.99, -0.07, 0.23, -0.97}},
            {{0, -0.27, 1.37, 0.97, -0.03, 0.14, -0.99}, {74, -0.27, 1.37, 0.97, -0.03, 0.14, -0.99},
                    {147, -1.76, 1.0, 0.22, 0.96, 0.03, -0.27}},
            {{0, 0, 0.03, 1.22, 0, 0.39, -0.92}, {111, 0, 0.46, 4.49, 0, 0.22, -0.98}, {221, 0, 0.44, 4.31, 0, 0.25, -0.97}},
            {{0, -1.03, 0, 0.43, 0.41, -0.46, -0.79}, {205, -0.38, 1.06, 3.29, -0.11, -0.05, -0.99}, {409, 0, 0, 4, 0, -0.17, -0.99}}};
    private static final double[] TERA_CUT = {0, 146, 294, 516};
    private static final double[] TERA_LENS_FROM = {17.6, 19.8, 20.9, 14.9};
    private static final double[] TERA_LENS_TO = {29.7, 36.0, 46.6, 42.6};

    private static int teraCam(double f) {
        int c = 0;
        while (c < 3 && f >= TERA_CUT[c + 1]) {
            c++;
        }
        return c;
    }

    static double lens() {
        if (MaxCatchClient.playing()) return MaxCatchClient.lens();
        if (TeraCatchClient.playing()) return TeraCatchClient.lens();
        Scene s = scene;
        if (s == null || !s.kind.equals(SvRaidFx.TERA)) return LENS;
        double f = s.frame();
        int c = teraCam(f);
        double len = c < 3 ? TERA_CUT[c + 1] - TERA_CUT[c] : TERA_END - TERA_CUT[3];
        return TERA_LENS_FROM[c] + (TERA_LENS_TO[c] - TERA_LENS_FROM[c]) * Math.min(1, (f - TERA_CUT[c]) / len);
    }

    private static View teraShot(Scene s, double f, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        int c = teraCam(f);
        double local = f - TERA_CUT[c];
        double[][] cam = TERA_CAMS[c];
        int k = local < cam[1][0] ? 0 : 1;
        double u = ease(Math.min(1, (local - cam[k][0]) / Math.max(1, cam[k + 1][0] - cam[k][0])));
        double[] p = new double[6];
        for (int i = 0; i < 6; i++) {
            p[i] = cam[k][i + 1] + (cam[k + 1][i + 1] - cam[k][i + 1]) * u;
        }
        Vec3 front = s.fwd.scale(-1);
        Vec3 x = s.side.scale(-1);
        Vec3 origin;
        double scale = 1;
        if (c < 2) {
            origin = mc.player.getPosition(partial);
        } else {
            Entity mine = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(s.entity);
            origin = mine != null ? mine.getPosition(partial) : mc.player.getPosition(partial).add(front.scale(3.5));
            scale = Math.max(0.6, Math.min(4, s.height / 1.2));
        }
        Vec3 pos = origin.add(x.scale(p[0] * scale)).add(0, p[1] * scale, 0).add(front.scale(p[2] * scale));
        Vec3 dir = x.scale(p[3]).add(0, p[4], 0).add(front.scale(p[5]));
        return look(pos, pos.add(dir));
    }

    static View composition(Vec3 target, Vec3 fwd, Vec3 side, double length, double rotX, double rotY, double ratioY) {
        double yaw = Math.toRadians(rotY);
        double pitch = Math.toRadians(-rotX);
        Vec3 flat = fwd.scale(Math.cos(yaw)).add(side.scale(Math.sin(yaw)));
        Vec3 dir = flat.scale(Math.cos(pitch)).add(0, Math.sin(pitch), 0);
        Vec3 cam = target.add(dir.scale(length));
        double half = length * Math.tan(Math.toRadians(LENS) / 2);
        Vec3 aim = target.add(0, (ratioY - 0.5) * 2 * half, 0);
        return look(cam, aim);
    }

    static Vec3 shake(double f, double amp) {
        int step = (int) (f / 2) & 3;
        return switch (step) {
            case 0 -> new Vec3(amp, 0, 0);
            case 1 -> new Vec3(0, -amp, 0);
            case 2 -> new Vec3(-amp, 0, amp * 0.5);
            default -> new Vec3(0, amp, -amp * 0.5);
        };
    }

    static View look(Vec3 cam, Vec3 at) {
        Vec3 d = at.subtract(cam);
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.max(1e-6, flat)));
        return new View(cam, yaw, pitch);
    }

    static Vec3 lerp(Vec3 a, Vec3 b, double u) {
        return a.add(b.subtract(a).scale(u));
    }

    static double ease(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    static void drawOverlay(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth();
        int h = g.guiHeight();
        if (reviveUntil >= 0 && !SvRaidHudClient.lost()) {
            long left = (long) Math.ceil(Math.max(0, (reviveUntil - SceneClock.nanos()) / 1e9));
            if (left > 0) {
                String big = left + " s";
                Component small = Component.translatable("raid_den_plus.sv_raid.until_revival");
                float cx = w * 0.5f;
                int top = Math.round(h * 0.40f);
                int bottom = Math.round(h * 0.60f);
                int x0 = Math.round(w * 0.34f);
                int x1 = Math.round(w * 0.66f);
                int steps = 8;
                int[] alphas = {0x30, 0x60, 0x90, 0xB0, 0xB0, 0x90, 0x60, 0x30};
                for (int i = 0; i < steps; i++) {
                    int xa = x0 + (x1 - x0) * i / steps;
                    int xb = x0 + (x1 - x0) * (i + 1) / steps;
                    g.fill(xa, top, xb, bottom, alphas[i] << 24 | 0x0A0A18);
                }
                float bigScale = Math.max(1, Math.round(h * 0.061f / 7f));
                float smallScale = Math.max(1, Math.round(h * 0.025f / 7f));
                g.pose().pushPose();
                g.pose().translate(Math.round(cx - mc.font.width(big) * bigScale / 2f), Math.round(h * 0.47f - 3.5f * bigScale), 0);
                g.pose().scale(bigScale, bigScale, 1);
                g.drawString(mc.font, big, 0, 0, 0xFFFFD447, false);
                g.pose().popPose();
                int lineY = Math.round(h * 0.52f);
                g.fill(Math.round(w * 0.39f), lineY, Math.round(w * 0.61f), lineY + Math.max(1, Math.round(h * 0.004f)), 0xFFE8B83A);
                g.pose().pushPose();
                g.pose().translate(Math.round(cx - mc.font.width(small) * smallScale / 2f), Math.round(h * 0.553f - 3.5f * smallScale), 0);
                g.pose().scale(smallScale, smallScale, 1);
                g.drawString(mc.font, small, 0, 0, 0xFFFFFFFF, false);
                g.pose().popPose();
            }
        }
    }
}
