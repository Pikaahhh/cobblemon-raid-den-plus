package dev.raiddenplus.compat;

import dev.raiddenplus.mega.DynamaxPalette;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.look.CutsceneFov;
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

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Client half of the raid scenes (SvRaidFx), timed on Scarlet and Violet's own frames at 60 a second. Runs each scene's
 * camera (view), the Pokémon's white and glow (texture, glow), what is hidden (hides) and the revival count (drawOverlay).
 * SvRaidFxRenderer draws the den effects. The catch scenes (TeraCatchClient, MaxCatchClient) take priority over everything
 * here.
 * <p>The game places its cameras in metres from a Pokémon's nodes. Here the boss's offsets are scaled by its drawn height
 * over SIZE, with fwd running from the boss to the player (the game's +z) and side to the game's +x.
 */
public final class SvRaidFxClient {
    public record View(Vec3 position, float yaw, float pitch) {
    }

    /** A Pokémon's glow this frame: its texture's light copy, the light's colour, each copy's push out (blocks) and brightness. */
    public record Glow(ResourceLocation texture, int rgb, float[] push, float[] strength) {
    }

    /** One scene playing. */
    static final class Scene {
        final String kind;
        long start;
        final int entity;
        final Vec3 at;
        final String tera;
        final Component name;
        final int number;
        /** The boss's frame at the start (fwd: boss to player, flat), its drawn size, the player's feet then. */
        Vec3 fwd = new Vec3(0, 0, 1), side = new Vec3(1, 0, 0), bossFeet, playerFeet;
        double height = 1.6, width = 1.2;
        boolean done, sized;
        /** The level it began in: a scene never outlives it (a held time-out after the player was sent back, say). */
        @Nullable ClientLevel level = Minecraft.getInstance().level;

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

    /** The boss height (blocks) the game's scene offsets are for, and the scenes' vertical field of view in degrees
     *  (SetFovy 40 in ej_raid_resortie). */
    static final double SIZE = 1.6, LENS = 40;
    /** Each scene's length in frames. */
    static final double BEATEN_END = 334, NO_CATCH_END = 220, RESEND_END = 270, GAME_OVER_END = 190,
            LOSE_END = 340, TERA_END = 907;

    private static @Nullable Scene scene;
    /** The last shot of the beaten scene, held over the capture question (the game's battle view behind the trainer). */
    private static @Nullable View held;
    private static long heldSince;
    /** Where the last beaten boss stood (the throw faces it, faceForThrow). */
    private static @Nullable Vec3 lastBossFeet;
    /** When the revival count runs out (SceneClock), or -1. */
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
        // the game shows no HUD in these scenes: svwin.RaidFxHudMixin holds back the Gui's layers (hidesHud, hidesBars, hidesChat)
        // and svwin.RaidFxPartyMixin the party overlay
        CutsceneFov.register("sv raid fx", CutsceneFov.ORDER_OTHER - 7,
                game -> view(1f) != null ? lens() : CutsceneFov.OFF);
    }

    /** svwin.RaidFxHudMixin: the hotbar and the bars round it aren't drawn during a scene or a battle in our dens (the raid's ally
     *  tiles sit where the hearts and hunger are). Other battles keep them. */
    public static boolean hidesBars() {
        return hidesHud() || inRaidBattle();
    }

    /** In one of our dens with the battle on, its screen put away included, or between its battles while the player's Pokémon gets
     *  back up. */
    private static boolean inRaidBattle() {
        return inDen() && (CobblemonClient.INSTANCE.getBattle() != null || SvRaidHudClient.betweenBattles());
    }

    /** The player is in one of our dens (SvRaidDensClient found its gem blocks round them). */
    public static boolean inDen() {
        return SvRaidDensClient.type() != null;
    }

    // ------------------------------------------------------------------ starting and stopping

    /** Plays a scene the server asked for. */
    public static void play(SvRaidFx.Play payload) {
        Minecraft mc = Minecraft.getInstance();
        String kind = payload.kind();
        if (mc.level == null || mc.player == null) {
            RaidDenPlus.LOGGER.debug("Raid scene {} skipped: no level or player", kind);
            return;
        }
        Entity target = mc.level.getEntity(payload.entity());
        RaidDenPlus.LOGGER.debug("Raid scene {}: entity {} ({}) at {}, {}, Tera {}, number {}", kind, payload.entity(),
                target == null ? "not on this client" : target.getName().getString(), fmt(payload.at()), payload.name().getString(), payload.tera(),
                payload.number());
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
        // any other scene means the player is back up or the raid is over, won or lost: the revival count goes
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
        // the re-send's and the Tera's entity is the player's own Pokémon; "at" is the boss
        if (own) s.bossFeet = payload.at();
        if (kind.equals(SvRaidFx.BEATEN)) lastBossFeet = s.bossFeet;
        if ((kind.equals(SvRaidFx.BEATEN) || kind.equals(SvRaidFx.GAME_OVER) || kind.equals(SvRaidFx.LOSE)) && inDen()) endingStarts(kind);
        if (kind.equals(SvRaidFx.BEATEN) && inDen() && SvRaidDensClient.max()) {
            // Sword's eg_broken01: the theme stops and the beaten boss's music starts (Play_bgm_or_vs_vs02_get) for the catch
            RaidMusic.playScene(SvRaidIntroClient.MAX_GET_MUSIC);
            RaidDenPlus.LOGGER.debug("Max raid boss beaten, playing {}", SvRaidIntroClient.MAX_GET_MUSIC);
        }
        Vec3 f = s.playerFeet.subtract(s.bossFeet).multiply(1, 0, 1);
        s.fwd = f.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : f.normalize();
        s.side = new Vec3(0, 1, 0).cross(s.fwd).normalize();
        scene = s;
        if (own) RaidDenPlus.LOGGER.debug("Raid scene {}: their {} at ({}) is the scene's Pokémon (the boss's place only sets the facing)", kind,
                boss != null ? boss.getName().getString() : "Pokémon (not on this client: shots from the trainer)", boss != null ? fmt(boss.position()) : "-");
        RaidDenPlus.LOGGER.debug("Raid scene {} starts: boss at {}, {} high, {} wide, facing {}, player at {}, {} frames", kind, fmt(s.bossFeet),
                String.format(Locale.ROOT, "%.2f", s.height), String.format(Locale.ROOT, "%.2f", s.width), fmt(s.fwd), fmt(s.playerFeet), (int) end(kind));
        if (before == null && mc.options.getCameraType().isFirstPerson()) {
            before = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
    }

    /** SvRaidWinClient: the throw is on (Yes) or the rewards are up: the held shot lets go. */
    static void release() {
        held = null;
        if (scene == null) restoreCamera();
    }

    /** SvRaidWinClient's white at its whitest after Next, or the player gone home: every scene ends. */
    static void clearAll() {
        scene = null;
        held = null;
        lastBossFeet = null;
        reviveUntil = -1;
        restoreCamera();
        TEXTURES.clear();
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

    /**
     * Brings the raid theme back if it stops mid-raid, which can happen after a revival. Once it has played in this den, a
     * second of silence during a battle resumes it where its clock has got to.
     */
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
        SceneClock.nanos();   // notes a pause as it starts
        keepTheme(mc);
        endingTick(mc);
        if (scene == null) watchBoss(mc);
        holdBoss(mc);
        if (mc.level == null || mc.player == null) {
            if (scene != null) clearAll();
            return;
        }
        if (reviveUntil >= 0 && (!inDen() || SceneClock.nanos() > reviveUntil + 400_000_000L)) reviveUntil = -1;
        if (held != null && (SceneClock.nanos() - heldSince) / 1e9 > 120) release();
        // whatever set the view back to first person after the scene began (the battle's end, say), a shot is always seen in third
        // person, so the hand isn't drawn over it and the trainer's body shows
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
                // the game's battle view behind the trainer stays over the question (till Yes, No or the rewards)
                held = shot(s, f, 1f);
                heldSince = SceneClock.nanos();
            }
            RaidDenPlus.LOGGER.debug("Raid scene {} finished", s.kind);
            // the time-out's energy holds on the boss till its line is read (SvRaidHudClient asks for the blast)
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

    /** The game's sound events on their frames (the files in sounds/sv_raid, extracted from the game's banks). */
    private static void sounds(Scene s, double f) {
        switch (s.kind) {
            case SvRaidFx.BEATEN -> once(0, f, "raid_win_crystals_break");                   // PLAY_EJ_RAID_WIN01_01, frame 0
            case SvRaidFx.NO_CATCH -> once(11, f, "raid_no_catch");                          // PLAY_EJ_RAID_NO_HOKAKU01_01, frame 11
            case SvRaidFx.TERA -> once(19, f, "terastallize_sequence");                       // PLAY_EJ_TRANSFORM01_01..05 from frame 19
            case SvRaidFx.GAME_OVER -> once(12, f, "raid_lose_energy");                       // PLAY_EJ_RAID_GAMEOVER_01, frame 12
            case SvRaidFx.LOSE -> once(0, f, "raid_lose_blast");                               // PLAY_EJ_RAID_LOSE01_01, frame 0
            default -> {
            }
        }
    }

    private static void once(int frame, double f, String name) {
        if (f < frame || !SOUNDS.add(frame)) return;
        SvRaidIntroClient.sfx(name);
    }

    /** SvRaidHudClient's out of time: the boss gathering its energy (ej_raid_gameover) while the line is up. */
    public static void gameOver(int boss, Vec3 at, Component name) {
        play(new SvRaidFx.Play(SvRaidFx.GAME_OVER, boss, at, "normal", name, 0));
    }

    /** SvRaidHudClient: the line is read: the blast (ej_raid_lose01), white from its frame 260 to 310. */
    public static void lose() {
        Scene s = scene;
        Minecraft mc = Minecraft.getInstance();
        int boss = s != null ? s.entity : -1;
        Vec3 at = s != null ? s.bossFeet : mc.player != null ? mc.player.position() : Vec3.ZERO;
        play(new SvRaidFx.Play(SvRaidFx.LOSE, boss, at, "normal", s != null ? s.name : Component.empty(), 0));
    }

    /** The blast's white (0 to 1): the game's SetFadeOut to white over frames 260 to 310; -1 when the blast isn't playing. */
    public static double loseWhite() {
        Scene s = scene;
        if (s == null || !s.kind.equals(SvRaidFx.LOSE)) return -1;
        return ease((s.frame() - 260) / 50);
    }

    // ------------------------------------------------------------------ what the renderer and the mixins ask

    static @Nullable Scene scene() {
        return scene;
    }

    static boolean reviving() {
        return reviveUntil >= 0;
    }

    /** The scene's boss now: its entity, or the Pokémon standing where it stood (the copy that took its place at the swap). */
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

    /** The player's own Pokémon out now (the re-send's), nearest the player. */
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
        if (s.kind.equals(SvRaidFx.TERA)) return e.getId() == s.entity;   // the Tera's Pokémon is the player's own
        if (!(e instanceof PokemonEntity p) || p.getOwnerUUID() != null) return false;
        return e.getId() == s.entity || e.position().distanceToSqr(s.bossFeet) < 4;
    }

    /** Whether a catch scene holds the camera. */
    public static boolean catching() {
        return MaxCatchClient.playing() || TeraCatchClient.playing();
    }

    /**
     * Whether to hide the HUD (RaidFxHudMixin): while a scene holds the camera, and from the raid's end until the player is
     * home, except while they are about to throw the ball.
     */
    public static boolean hidesHud() {
        if (catching()) return true;
        Scene s = scene;
        return s != null && !s.kind.equals(SvRaidFx.RESEND) || held != null || ending && !SvRaidWinClient.throwing();
    }

    // ------------------------------------------------------------------ the raid's end: no HUD, toasts held

    /** From the raid's end in our den (the beaten scene or a time-out) until the player is home, the HUD stays hidden except for the
     *  throw and the catch (hidesHud), and toasts wait so they don't cover the catch, the rewards and the white. They follow one by one
     *  once home. */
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

    /** Home: out of the den, no scene or held shot, the white gone, for two seconds (or ten minutes at most): the HUD is back and the
     *  held toasts go to the game's queue, one every two seconds. */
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

    /** svwin.RaidFxParticlesMixin: world particles near the boss aren't drawn in the beaten scene or the time-out. Raid Dens' death
     *  poof and other bursts at the boss's place show as big blocky squares round a close camera, and the game shows only its own
     *  effects. The No scene and the battle's own scenes keep them. */
    public static boolean playing() {
        return scene != null;
    }

    public static boolean dropsParticle(Vec3 at) {
        if (TeraCatchClient.playing()) return false;   // the ball plays its own at the click
        Scene s = scene;
        if (s == null) {
            // the burst comes a frame before the scene, with the battle still on screen, so the den's boss place is kept clear for
            // two seconds after the boss's HP hits 0 or the battle ends
            Vec3 spot = bossDownAt >= 0 && (SceneClock.nanos() - bossDownAt) / 1e9 < 2.0 ? SvRaidDensClient.bossSpot() : null;
            return spot != null && at.distanceToSqr(spot) < 14 * 14;
        }
        boolean kind = s.kind.equals(SvRaidFx.BEATEN) || s.kind.equals(SvRaidFx.GAME_OVER) || s.kind.equals(SvRaidFx.LOSE);
        return kind && at.distanceToSqr(s.bossFeet) < 14 * 14;
    }

    /** When the den's boss went down (its HP at 0 on this client, or the battle's end in our den; SceneClock, -1 none). */
    private static long bossDownAt = -1;

    /** BattleTransition.battleEnded: a battle ended in our den. */
    public static void denBattleEnded() {
        bossDown("the battle's end");
    }

    private static void bossDown(String why) {
        if (bossDownAt < 0 || (SceneClock.nanos() - bossDownAt) / 1e9 > 2.0) {
            RaidDenPlus.LOGGER.debug("Den boss down ({})", why);
        }
        bossDownAt = SceneClock.nanos();
    }

    /** Each tick in our den: the boss at its place with no health left (Raid Dens' kill, a faint) counts as down. */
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

    private static float bossYaw;
    private static boolean bossSeen;

    /** Keeps the boss from turning once it's defeated: its last facing in the battle is held on it and on the copy that takes its
     *  place, body and head, until the player is home. */
    private static void holdBoss(Minecraft mc) {
        if (mc.level == null || !inDen()) {
            bossSeen = false;
            return;
        }
        Vec3 spot = lastBossFeet != null ? lastBossFeet : SvRaidDensClient.bossSpot();
        if (spot == null) return;
        PokemonEntity best = null;
        double near = 9;
        for (PokemonEntity p : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(spot, spot).inflate(3))) {
            double d = p.position().distanceToSqr(spot);
            if (p.getOwnerUUID() != null || d >= near) continue;
            near = d;
            best = p;
        }
        if (best == null) return;
        boolean down = ending || best.isDeadOrDying() || bossDownAt >= 0 && (SceneClock.nanos() - bossDownAt) / 1e9 < 5 && CobblemonClient.INSTANCE.getBattle() == null
                && !SvRaidHudClient.betweenBattles();
        if (!down || !bossSeen) {
            bossYaw = best.yBodyRot;
            bossSeen = true;
            if (!down) return;
        }
        best.setYRot(bossYaw);
        best.yRotO = bossYaw;
        best.setYHeadRot(bossYaw);
        best.yHeadRotO = bossYaw;
        best.setYBodyRot(bossYaw);
        best.yBodyRotO = bossYaw;
    }

    /** svwin.RaidFxPoofMixin: an unowned Pokémon's death poof isn't made in our den. Raid Dens kills the boss at the win, and its poof
     *  shows as big blocky squares round the beaten scene's first shot. */
    public static boolean dropsPoof(Entity entity) {
        return entity instanceof PokemonEntity p && p.getOwnerUUID() == null && inDen();
    }

    private static long lastGapLog;

    /** svwin.RaidMusicKeepMixin: whether a battle's end should leave the music playing. True while the raid theme plays and the raid
     *  goes on in our den (no win, catch, loss or leaving yet), since Raid Dens ends the battle at a faint and starts a new one after
     *  the revival. */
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

    /** svwin.RaidMusicPacketMixin: a battle's music packet in our den. Raid Dens' tier music is never played here; the raid theme carries
     *  on if it is playing, else it starts again (true: the packet is handled). */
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
            RaidMusic.resume(SvRaidIntroClient.music());   // a battle of the raid: no hold on its menu
            RaidDenPlus.LOGGER.debug("Restarting the raid theme instead of {}", music);
            return true;
        }
        return false;
    }

    /** svwin.RaidFxToastMixin: whether toasts are held. */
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

    /** A held toast of this class and token (ToastManager.getToast: a recipe toast adds to the one already waiting), or null. */
    public static @Nullable Toast heldToast(Class<?> type, Object token) {
        for (Toast t : HELD_TOASTS) {
            if (type.isInstance(t) && Objects.equals(t.getToken(), token)) return t;
        }
        return null;
    }

    /** The HUD's chat: hidden as the HUD is, and on through the throw and the catch in our dens (the battle's end lines would sit over it), except
     *  while the player has chat open (T) to type. The lines aren't lost: they show again after, as long as vanilla keeps them. */
    public static boolean hidesChat() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ChatScreen) return false;
        return hidesHud() || SvRaidWinClient.throwing();
    }

    /** How lit the scene's boss is now (white, or its rim light; 0 to 1): the halos round it (SvRaidFxRenderer.beaten). */
    static float bossLight(Scene s) {
        Entity e = boss(s);
        if (e == null) return 0;
        float white = whiteness(s, e);
        return s.kind.equals(SvRaidFx.BEATEN) ? Math.max(white, beatenRim(s.frame())) : white;
    }

    /** The beaten boss's rim: strong 34 to 60 (RimBlend intensity 2), then 83 to 228 fading as the rim power goes 1 to 4, gone by 288. */
    private static float beatenRim(double f) {
        if (f >= 34 && f < 83) return 1f;
        if (f >= 83 && f < 228) return (float) (1 - 0.75 * (f - 83) / 145);
        if (f >= 228 && f < 288) return (float) (0.25 * (1 - (f - 228) / 60));
        return 0;
    }

    /** SvRaidWinClient, Catch (the throw starts): turns the player to face their copy of the boss, since the held shot can
     *  leave them looking well off it. The server also steers the ball in (SvRaidWin.guide). */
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
        float pitch = (float) (-Math.toDegrees(Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)))) - 4f;   // a little up, for the arc
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
        mc.player.setYHeadRot(yaw);
        RaidDenPlus.LOGGER.debug("Facing {} {} blocks away for the throw (yaw {}, pitch {})", copy != null ? copy.getName().getString() : "the boss's place",
                String.format(Locale.ROOT, "%.1f", Math.sqrt(to.lengthSqr())), Math.round(yaw), Math.round(pitch));
    }

    /** RaidFxHideMixin: what isn't drawn: the boss once No has taken it (frame 100), and any Pokémon standing in a shot (blocks). */
    public static boolean hides(Entity entity) {
        if (MaxCatchClient.hides(entity) || TeraCatchClient.hides(entity)) return true;
        Scene s = scene;
        if (s == null) return false;
        if (blocks(s, entity)) return true;
        return s.kind.equals(SvRaidFx.NO_CATCH) && s.frame() >= 100 && isBoss(s, entity);
    }

    /** The camera's last place and what it looked at (view), for blocks. */
    private static @Nullable Vec3 lastCam, lastAim;

    /** A Pokémon that isn't the scene's own (the player's, a helper's) standing in the shot: round the camera or between it and what it
     *  looks at. The game's scenes show only their own Pokémon, and a big one here would fill the screen. */
    private static boolean blocks(Scene s, Entity entity) {
        if (!(entity instanceof PokemonEntity) || isBoss(s, entity)) return false;
        if (s.kind.equals(SvRaidFx.RESEND)) return false;
        if (s.kind.equals(SvRaidFx.BEATEN) && SvRaidDensClient.max()) return true;   // a Dynamaxed one's drawn far past its box: the shot began inside it
        Vec3 cam = lastCam, aim = lastAim;
        if (cam == null || aim == null) return false;
        AABB box = entity.getBoundingBox().inflate(0.4);
        return box.contains(cam) || box.clip(cam, aim).isPresent();
    }

    /** RaidFxWhiteMixin: the texture to draw a Pokémon with now (its white copy while a scene has it white), or null to leave it. */
    public static @Nullable ResourceLocation texture(Entity entity, ResourceLocation texture) {
        // the Max capture has MaxGlow's halo, and Cobblemon's beam tints the Tera catch
        if (MaxCatchClient.owns(entity) || TeraCatchClient.owns(entity)) return null;
        Scene s = scene;
        if (s == null) return null;
        TEXTURES.put(entity.getId(), texture);
        return whiteness(s, entity) > 0.4f ? SvRaidIntroClient.whiteTexture(texture) : null;
    }

    /** How white a Pokémon is in the scene now (the game's ObjectBlendColor towards white). */
    static float whiteness(Scene s, Entity entity) {
        if (!isBoss(s, entity)) return 0;
        double f = s.frame();
        switch (s.kind) {
            case SvRaidFx.BEATEN -> {
                // ej_raid_win01: a half white pulse (8 to 23), then to white (28 to 73, ease in), held till 87
                if (f >= 8 && f < 23) return (float) (0.5 * (f < 10 ? (f - 8) / 2 : 1 - (f - 10) / 13));
                if (f >= 28 && f < 73) return (float) ease((f - 28) / 45);
                // the timeline holds the white to 87, but its rim (white, intensity 2) keeps the body white on screen; in the game it
                // stays a clean white shape to about 130 and has its colours back by about 200
                if (f >= 73 && f < 130) return 1f;
                return f >= 130 && f < 200 ? (float) (1 - ease((f - 130) / 70)) : 0f;
            }
            case SvRaidFx.NO_CATCH -> {
                // ej_raid_no_hokaku01: to a blue white (1, 1.5, 2.5) over 0 to 101 (ease 7)
                return f < 101 ? (float) Math.pow(Math.min(1, f / 101), 1.6) : 0f;
            }
            case SvRaidFx.TERA -> {
                // ej_transform01_2p: ATK to white (8, 8, 8) over 323 to 356 (ease 4), held to 450
                if (f >= 323 && f < 356) return (float) ease((f - 323) / 33);
                return f >= 356 && f < 450 ? 1f : 0f;
            }
            default -> {
                return 0;
            }
        }
    }

    /** mixin.RaidCrownGlowMixin: how white the raid boss is drawn now, in the opening or the win, so its crown can match. */
    public static float crownWhite(Entity entity) {
        Scene s = scene;
        float white = SvRaidIntroClient.whiteness(entity);
        if (s == null || !(entity instanceof PokemonEntity p) || p.getOwnerUUID() != null || p.position().distanceToSqr(s.bossFeet) > 9) return white;
        // the real boss and the copy that takes its place stand on the same spot, and either may wear the crown
        Entity boss = boss(s);
        return boss == null ? white : Math.max(white, whiteness(s, boss));
    }

    /** RaidFxGlowMixin: a Pokémon's glow this frame, or null. */
    public static @Nullable Glow glow(Entity entity) {
        // not for the Max capture's giant: this glow pushes a copy of every face out along its normal, and a Pokémon model's many
        // overlapping faces pile up into a white mass; it gets MaxGlow's halo, drawn only behind the body
        if (MaxCatchClient.owns(entity) || TeraCatchClient.owns(entity)) return null;
        ResourceLocation texture = TEXTURES.get(entity.getId());
        Scene s = scene;
        if (s == null || !(entity instanceof PokemonEntity)) return null;
        if (texture == null || !isBoss(s, entity)) return null;
        double f = s.frame();
        float white = whiteness(s, entity), rim = 0;
        int rgb = 0xFFFFFF;
        if (s.kind.equals(SvRaidFx.BEATEN)) {
            rim = beatenRim(f);
            if (SvRaidDensClient.max()) rgb = DynamaxPalette.of(entity).map(0xFF8CC8);   // Sword's pink, or blue for Calyrex
        } else if (s.kind.equals(SvRaidFx.NO_CATCH)) {
            rgb = 0x8CC4FF;   // (1, 1.5, 2.5) over 2.5
            rim = white;
        } else if (s.kind.equals(SvRaidFx.TERA)) {
            // the Tera light on it as the crystal grows and bursts (358 to 520)
            rgb = SvDenRenderer.teraColour(s.tera);
            if (f >= 358 && f < 450) rim = 1f;
            else if (f >= 450 && f < 520) rim = (float) (1 - (f - 450) / 70);
        }
        return shells(entity, texture, rgb, white, rim);
    }

    /** The glow of a Pokémon drawn white (0 to 1) with a rim of colour rgb. */
    private static @Nullable Glow shells(Entity entity, ResourceLocation texture, int rgb, float white, float rim) {
        float a = Math.max(white, rim);
        if (a <= 0.02f) return null;
        double h = Math.max(0.5, SvRaidIntroClient.drawnHeight(entity));
        float unit = (float) (h * 0.03);
        // thin shells kept close round the white shape, as in the game; wider ones read as a blob
        return new Glow(SvRaidIntroClient.lightTexture(texture), rgb, new float[]{0, unit, 2.2f * unit, 3.8f * unit},
                new float[]{white, 0.4f * a, 0.2f * a, 0.08f * a});
    }

    // ------------------------------------------------------------------ the shots

    /** RaidFxCameraMixin: the camera this frame, or null. */
    public static @Nullable View view(float partial) {
        View catching = MaxCatchClient.view();   // the catch scenes take priority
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
        Vec3 head = feet.add(0, s.height * 0.85, 0), centre = feet.add(0, s.height * 0.5, 0);
        Vec3 front = feet.add(s.fwd.scale(s.width * 0.5)).add(0, s.height * 0.35, 0);
        Vec3 fwd = s.fwd, side = s.side;
        switch (s.kind) {
            case SvRaidFx.BEATEN -> {
                // ej_raid_win01's CAM_POS / CAM_TRG, with the close shots pulled back so the boss is about half the frame's height with
                // the den round it (the game's 3.5 and 3.0 on the head fill the frame here): at lens 40 a boss h high is half the frame
                // 2.75 h away, so from 2.75 h off its middle in to 2.4 h, a little above it
                Vec3 mid = feet.add(0, s.height * 0.55, 0);
                Vec3 p0 = mid.add(fwd.scale(2.75 * s.height)).add(0, 0.25 * s.height, 0), p1 = mid.add(fwd.scale(2.4 * s.height)).add(0, 0.2 * s.height, 0);
                Vec3 t2 = front.add(up.scale(0.5 * kb)), p2 = t2.add(fwd.scale(Math.max(4.0 * kb, 2.6 * s.height)));
                Vec3 p3 = front.add(side.scale(0.5 * kb)).add(up.scale(2.0 * kb)).add(fwd.scale(4.5 * kb));
                Vec3 waist = mc.player.getPosition(partial).add(0, 0.9, 0);
                // behind the trainer (the timeline's TR waist + (-1, 0.2, -3)), placed to match the game's framing: the trainer at
                // (0.34, 0.6) with their feet on the bottom edge, the boss at (0.5, 0.45)
                Vec3 p4 = waist.add(side.scale(1.2)).add(0, 0.6, 0).add(fwd.scale(3.5)), t4 = waist.add(fwd.scale(-6));
                if (SvRaidDensClient.max()) {   // a giant: from further back, the look up till its head's in the shot
                    p4 = waist.add(side.scale(1.9)).add(0, 0.3, 0).add(fwd.scale(5.5));
                    double away = Math.hypot(feet.x - p4.x, feet.z - p4.z), flat = Math.hypot(t4.x - p4.x, t4.z - p4.z);
                    double tilt = Math.atan2(feet.y + MaxGlow.highest(boss(s), s.height * 1.3) - p4.y, Math.max(1, away)) - Math.toRadians(16.5);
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
                // ej_raid_no_hokaku01's CompositionCamera on eff_front01: length, RotateX, RotateY, RatioY
                if (f < 11) return composition(front, fwd, side, 2.0 * kb, 5, -15, 0.45);
                if (f < 98) {
                    double u = ease((f - 11) / 87);
                    return composition(front, fwd, side, (2.0 + 0.6 * u) * kb, 5 - 20 * u, -15 + 30 * u, 0.45 + 0.05 * u);
                }
                double u = ease(Math.min(1, (f - 98) / 62));
                return composition(front, fwd, side, (5.0 + 0.5 * u) * kb, -70 + 5 * u, 10, 0.4 + 0.1 * u);
            }
            case SvRaidFx.RESEND -> {
                // ej_raid_resortie: the trainer's close-up (16-65), then to their Pokémon landing (65-146)
                if (f < 16) return null;
                Vec3 tHead = mc.player.getPosition(partial).add(0, mc.player.getEyeHeight() + 0.1, 0);
                Vec3 tf = fwd.scale(-1), ts = side.scale(-1);   // the trainer faces the boss
                // the timeline's TR head + (-1.0, -0.4, 2.5) looking at head + (0.3, -0.25, 0), here 1.5 times out and lower so the
                // whole trainer is in frame as in the game (head at 0.28, feet on the bottom edge)
                Vec3 c0 = tHead.add(ts.scale(-1.5)).add(0, -0.6, 0).add(tf.scale(3.75)), l0 = tHead.add(ts.scale(0.45)).add(0, -0.75, 0);
                if (f < 65) return look(c0, l0);
                PokemonEntity mine = own();
                double kd = mine == null ? 1 : Math.max(0.6, Math.min(4, SvRaidIntroClient.drawnHeight(mine) / 1.2));
                Vec3 dFeet = mine != null ? mine.getPosition(partial) : mc.player.getPosition(partial).add(tf.scale(3.5));
                double dh = mine != null ? SvRaidIntroClient.drawnHeight(mine) : 1.0;
                Vec3 dc = dFeet.add(0, dh * 0.5, 0);
                // DEF + (-1.65, ., 3.0) to (-1.75, ., 3.3), the Pokémon a little under the middle and seen from a little above
                Vec3 c1 = dc.add(ts.scale(-1.65 * kd)).add(0, 0.4 * kd, 0).add(tf.scale(3.0 * kd));
                Vec3 c2 = dc.add(ts.scale(-1.75 * kd)).add(0, 0.4 * kd, 0).add(tf.scale(3.3 * kd));
                Vec3 l1 = dc.add(0, 0.3 * kd, 0), l2 = dc.add(0, 0.25 * kd, 0);
                if (f < 103) {
                    double u = ease((f - 65) / 38);
                    return look(lerp(c0, c1, u), lerp(l0, l1, u));
                }
                double u = ease(Math.min(1, (f - 103) / 43)), v = f < 123 ? 0 : ease(Math.min(1, (f - 123) / 23));
                return look(lerp(c1, c2, u), lerp(l1, l2, v));
            }
            case SvRaidFx.TERA -> {
                return teraShot(s, f, partial);
            }
            case SvRaidFx.GAME_OVER -> {
                // ej_raid_gameover's CompositionCamera on eff_front01: from 10 sizes high (RotateX -30) in to 3.8, 3.6, 3.2; the end
                // lengths here are 1.7 times the game's so the whole boss stays in frame with its energy round it
                if (f < 1) return composition(front, fwd, side, 10 * kb, -30, 0, 0.2);
                if (f < 40) {
                    double u = ease((f - 1) / 39);
                    return composition(front, fwd, side, (10 - 3.5 * u) * kb, -30 + 30 * u, 0, 0.2 + 0.3 * u);
                }
                double len = f < 90 ? 6.5 - 0.35 * ease((f - 40) / 50) : 6.15 - 0.7 * ease(Math.min(1, (f - 90) / 60));
                return composition(front, fwd, side, len * kb, 0, 0, 0.5);
            }
            case SvRaidFx.LOSE -> {
                // ej_raid_lose01: on the boss's mouth (eff_rangeattack02) side on, RotateY 70 to 30 to 35, then (140) the battle's view
                // from behind the trainer while the blast comes, shaking
                Vec3 mouth = head.add(fwd.scale(s.width * 0.35));
                if (f < 140) {
                    double ry = f < 11 ? 70 : f < 82 ? 70 - 40 * ease((f - 11) / 71) : 30 + 5 * ease(Math.min(1, (f - 82) / 38));
                    double rx = f < 82 ? 0 : 3 * ease(Math.min(1, (f - 82) / 38));
                    double ratio = f < 82 ? 0.55 - 0.05 * ease(Math.max(0, (f - 11) / 71)) : 0.5 - 0.04 * ease(Math.min(1, (f - 82) / 38));
                    return composition(mouth, fwd, side, 3.8 * kb, rx, ry, ratio);   // 2.6 in the game, which fills the frame here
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

    /** ej_transform01's four cameras (ubercam1 of ej_transform01_cam_c001 to c004): three samples each (frame, place,
     *  the way it looks) in the trainer's frame (c001, c002) or the Pokémon's (c003, c004, by its size), and each one's lens. */
    private static final double[][][] TERA_CAMS = {
            {{0, -0.04, 1.37, 1.26, 0.02, -0.17, -0.99}, {73, 0.02, 0.91, 1.99, -0.07, 0.23, -0.97}, {145, 0.02, 0.91, 1.99, -0.07, 0.23, -0.97}},
            {{0, -0.27, 1.37, 0.97, -0.03, 0.14, -0.99}, {74, -0.27, 1.37, 0.97, -0.03, 0.14, -0.99}, {147, -1.76, 1.0, 0.22, 0.96, 0.03, -0.27}},
            {{0, 0, 0.03, 1.22, 0, 0.39, -0.92}, {111, 0, 0.46, 4.49, 0, 0.22, -0.98}, {221, 0, 0.44, 4.31, 0, 0.25, -0.97}},
            {{0, -1.03, 0, 0.43, 0.41, -0.46, -0.79}, {205, -0.38, 1.06, 3.29, -0.11, -0.05, -0.99}, {409, 0, 0, 4, 0, -0.17, -0.99}}};
    /** Each camera's start frame in the scene and its lens from and to (degrees, from the files' fov in radians). */
    private static final double[] TERA_CUT = {0, 146, 294, 516}, TERA_LENS_FROM = {17.6, 19.8, 20.9, 14.9}, TERA_LENS_TO = {29.7, 36.0, 46.6, 42.6};

    private static int teraCam(double f) {
        int c = 0;
        while (c < 3 && f >= TERA_CUT[c + 1]) c++;
        return c;
    }

    /** The scene's lens now (the Tera's own per camera; every other scene LENS). */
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
        for (int i = 0; i < 6; i++) p[i] = cam[k][i + 1] + (cam[k + 1][i + 1] - cam[k][i + 1]) * u;
        // both the trainer and their Pokémon face the boss: their front is -fwd, their +x (the game's) is -side
        Vec3 front = s.fwd.scale(-1), x = s.side.scale(-1);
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

    /** The game's CompositionCamera: the camera length (blocks) from the target, turned RotateY round it from the front and raised by
     *  -RotateX, the target RatioY down the screen. */
    static View composition(Vec3 target, Vec3 fwd, Vec3 side, double length, double rotX, double rotY, double ratioY) {
        double yaw = Math.toRadians(rotY), pitch = Math.toRadians(-rotX);
        Vec3 flat = fwd.scale(Math.cos(yaw)).add(side.scale(Math.sin(yaw)));
        Vec3 dir = flat.scale(Math.cos(pitch)).add(0, Math.sin(pitch), 0);
        Vec3 cam = target.add(dir.scale(length));
        double half = length * Math.tan(Math.toRadians(LENS) / 2);
        Vec3 aim = target.add(0, (ratioY - 0.5) * 2 * half, 0);
        return look(cam, aim);
    }

    /** The game's Shake: the look stepped every two frames by amp. */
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

    // ------------------------------------------------------------------ texts over the screen (svwin.RaidWinFlashMixin's spot)

    /** The revival count as the game's raid HUD shows it: "8 s" over a gold line and "UNTIL REVIVAL", on a dark band in the middle of
     *  the screen. Tera raids only; the server sends no count in a Max raid. */
    static void drawOverlay(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth(), h = g.guiHeight();
        if (reviveUntil >= 0 && !SvRaidHudClient.lost()) {
            long left = (long) Math.ceil(Math.max(0, (reviveUntil - SceneClock.nanos()) / 1e9));
            if (left > 0) {
                // placed and sized to match the game: the number's middle at (0.5, 0.47) of the screen, 0.061 of its height tall; the
                // gold line at 0.52 from 0.39 to 0.61 across; "UNTIL REVIVAL" at 0.553, 0.025 tall; the dark band 0.34 to 0.66 across,
                // 0.40 to 0.60 down, fading at its ends
                String big = left + " s";
                Component small = Component.translatable("raid_den_plus.sv_raid.until_revival");
                // kept pixel-crisp: the band fades in four flat steps each side on the GUI's pixel grid, the text at whole scales
                float cx = w * 0.5f;
                int top = Math.round(h * 0.40f), bottom = Math.round(h * 0.60f);
                int x0 = Math.round(w * 0.34f), x1 = Math.round(w * 0.66f), steps = 8;
                int[] alphas = {0x30, 0x60, 0x90, 0xB0, 0xB0, 0x90, 0x60, 0x30};
                for (int i = 0; i < steps; i++) {
                    int xa = x0 + (x1 - x0) * i / steps, xb = x0 + (x1 - x0) * (i + 1) / steps;
                    g.fill(xa, top, xb, bottom, alphas[i] << 24 | 0x0A0A18);
                }
                float bigScale = Math.max(1, Math.round(h * 0.061f / 7f)), smallScale = Math.max(1, Math.round(h * 0.025f / 7f));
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
