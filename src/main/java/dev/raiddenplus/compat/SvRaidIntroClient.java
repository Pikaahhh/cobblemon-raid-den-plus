package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.client.gui.battle.BattleGUI;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.mojang.blaze3d.platform.NativeImage;
import com.necro.raid.dens.common.client.gui.screens.ClickHandler;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.arena.ArenaCamera;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.look.CutsceneFov;
import dev.raiddenplus.look.CutsceneHud;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Client half of the Tera raid intro and the raid battle camera (SvRaidIntro). The intro is Scarlet and Violet's raid start scene,
 * shot by shot on the game's own frames (the ee326 timeline, 60 a second). Places are the game's metres with the boss at the origin
 * and the line 12 m from it, scaled by the den's k (the line's distance over 12). The effects are SvRaidStageFx's and the white
 * before the scene is SvRaidHandoff's.
 * <ol>
 * <li>EYE (frames 2-152): the game's ee326_c01 camera, 45 degrees to the front right of the player's face at eye height, EYE_DIST
 *     from the eyes, a 10.4 to 10.75 degree lens. The white clears over frames 8-57 (the game's SetFadeIn).</li>
 * <li>REVEAL (152-332): the boss's face, eased from REVEAL_FROM to REVEAL_TO of its size in front of it, looking down at its chest,
 *     31.5 degrees. The boss is drawn white from 142 to 341 (the game's ObjectBlendColor 3,3,3) and roars at 302 (the server sends
 *     the cry).</li>
 * <li>PULL (332-402): the white flash and the crystal shards, pulled back to PULL_TO by 341 with the look raised to frame the boss
 *     and Mega Showdown's crown (PULL_LOOK), the lens to 42.1, shaking every two frames until 400.</li>
 * <li>LINE (402-612): the game's ee326_c03 path (DOLLY_PATH), stretched by LINE_SCALE and LINE_RISE for Minecraft's trainers,
 *     28.5 degrees. The trainers take their battle stance at 402 (battleanim.BattleAnims.introStance) and the battle is asked for
 *     at GO_FRAME, so the balls leave the hand around the game's 576-582.</li>
 * <li>POKES (612, 640, 668, 694): a cut to each Pokémon in the game's order (DEF_4, DEF_2, DEF_1, DEF_3: raid orders 3, 1, 0, 2),
 *     the camera POKE_DIST of its size in front of it and half that to the side, 40 degrees, the Pokémon lifted LIFT (the game's
 *     1 m). The trainers step to their battle places here.</li>
 * <li>FINAL (722-852, held to 912): from behind the boss (hidden 712-882) with the four in a row across the frame, the camera
 *     placed from the den's blocks (finalRig) and its lens fitted to the four. They drop over 722-740 and cry at 761. From 852 the
 *     camera eases into the battle camera and the battle screen opens.</li>
 * </ol>
 * In a Max den Sword's opening (MaxRaidOpening, openFrame) replaces everything before LINE. The HUD is hidden, the player can't
 * walk (the battle hold), and the camera is kept out of blocks (outOfBlocks) and from looking across the boss's
 * plinth (reach).
 */
public final class SvRaidIntroClient {
    public record View(Vec3 position, float yaw, float pitch) {
    }

    /** Frames of the game's timeline (60 a second). */
    static final double EYE = 2, FACE = 152, ROAR = 332, PULLED = 341, DOLLY = 402, POKES = 612, FINAL = 722, DROPPED = 740, BOSS_BACK = 882;
    public static final int END_FRAME = 912;
    static final double END = END_FRAME, SPEED_FROM = 852;
    /** The frame the battle is asked for. The throws leave the hand about 0.2 s (the server and the send-out) plus the throw style's
     *  wind-up later, so from 500 an overhand throw lets go around 560-575 and the balls open during the swoop, as in the game
     *  (576-582 out of the hand, 596-602 open). */
    static final double GO_FRAME = 500;
    /** The Pokémon cuts (frames) in the game's order and the raid order each shows (DEF_4, DEF_2, DEF_1, DEF_3), and each camera's side
     *  (the game's x: towards the middle). */
    static final double[] POKE_CUTS = {612, 640, 668, 694};
    private static final int[] POKE_ORDER = {3, 1, 0, 2};
    private static final double[] POKE_SIDE = {-1.0, -0.5, 0.5, 1.0};
    /** Blocks: the eye shot's distance; the pop-out cameras' distance in Pokémon sizes; the Pokémon's lift in the pop-outs (m). */
    static final double EYE_DIST = 2.1, POKE_DIST = 3.0, LIFT = 1.0;
    /** The line shot: the game's path stretched about the line's middle (across and towards the boss) and raised for Minecraft's wider,
     *  taller trainers, so the four sit where the game's do; never nearer the boss than LINE_NEAREST m (its plinth). */
    static final double LINE_SCALE = 1.3, LINE_RISE = 1.15, LINE_NEAREST = 3.9;
    static final double SV_LINE = 12.0, SIZE = 1.5;
    /** Camera ee326_c03 every fifth frame from 0 to 210: position (m, +x the line's right, +z from the boss to the line) and the way it
     *  looks, six numbers a sample. */
    private static final double[] DOLLY_PATH = {
            2.488, 0.792, 10.031, -0.715, 0.076, 0.695, 2.487, 0.792, 10.028, -0.714, 0.076, 0.696,
            2.487, 0.792, 10.026, -0.713, 0.076, 0.697, 2.486, 0.792, 10.022, -0.712, 0.076, 0.698,
            2.484, 0.792, 10.017, -0.711, 0.076, 0.699, 2.483, 0.792, 10.012, -0.71, 0.076, 0.7,
            2.481, 0.792, 10.006, -0.708, 0.076, 0.702, 2.479, 0.792, 9.999, -0.707, 0.076, 0.704,
            2.477, 0.792, 9.991, -0.705, 0.076, 0.705, 2.475, 0.792, 9.982, -0.703, 0.076, 0.707,
            2.472, 0.792, 9.973, -0.701, 0.076, 0.709, 2.469, 0.792, 9.962, -0.698, 0.076, 0.712,
            2.465, 0.792, 9.95, -0.696, 0.076, 0.714, 2.462, 0.792, 9.938, -0.693, 0.076, 0.717,
            2.457, 0.792, 9.924, -0.69, 0.076, 0.72, 2.453, 0.792, 9.91, -0.687, 0.076, 0.723,
            2.448, 0.792, 9.894, -0.684, 0.076, 0.726, 2.442, 0.792, 9.877, -0.68, 0.076, 0.729,
            2.436, 0.792, 9.859, -0.676, 0.076, 0.733, 2.429, 0.792, 9.84, -0.672, 0.076, 0.736,
            2.422, 0.792, 9.82, -0.668, 0.076, 0.74, 2.413, 0.792, 9.799, -0.663, 0.076, 0.744,
            2.405, 0.792, 9.777, -0.658, 0.076, 0.749, 2.395, 0.792, 9.753, -0.653, 0.076, 0.753,
            2.385, 0.792, 9.728, -0.648, 0.076, 0.758, 2.373, 0.792, 9.702, -0.642, 0.076, 0.763,
            2.361, 0.792, 9.675, -0.636, 0.076, 0.768, 2.348, 0.792, 9.647, -0.629, 0.076, 0.773,
            2.334, 0.792, 9.617, -0.623, 0.076, 0.779, 2.318, 0.792, 9.586, -0.615, 0.076, 0.785,
            2.259, 0.792, 9.491, -0.595, 0.076, 0.8, 2.114, 0.792, 9.273, -0.549, 0.076, 0.832,
            1.892, 0.792, 8.967, -0.482, 0.076, 0.873, 1.606, 0.792, 8.606, -0.4, 0.076, 0.913,
            1.28, 0.792, 8.214, -0.313, 0.076, 0.947, 0.954, 0.792, 7.802, -0.229, 0.076, 0.97,
            0.693, 0.792, 7.364, -0.162, 0.076, 0.984, 0.504, 0.792, 6.834, -0.11, 0.076, 0.991,
            0.337, 0.792, 6.194, -0.068, 0.076, 0.995, 0.191, 0.792, 5.502, -0.036, 0.076, 0.996,
            0.077, 0.792, 4.818, -0.014, 0.076, 0.997, 0.011, 0.792, 4.201, -0.002, 0.076, 0.997,
            0, 0.792, 3.697, 0, 0.076, 0.997
    };
    /** The most the intro waits for the den and the boss after the server's word (seconds). */
    private static final double LOAD_WAIT = 14;
    /** Ticks the den must have been there before the intro begins (its chunks drawn). */
    private static final int SETTLE_TICKS = 10;

    private static @Nullable SvRaidIntro.Intro intro;
    private static long asked, began = -1;
    private static int settled;
    /** The den's chunks within this of the boss must be in and drawn before the white clears, waited for at most DRAWN_WAIT s. */
    private static final int DRAWN_CHUNKS = 5;
    private static final double DRAWN_WAIT = 8;
    private static long drawnFrom = -1;
    private static boolean drawnGaveUp;

    private static boolean drawn(Minecraft mc, Entity boss) {
        int cx = boss.getBlockX() >> 4, cz = boss.getBlockZ() >> 4;
        for (int dx = -DRAWN_CHUNKS; dx <= DRAWN_CHUNKS; dx++)
            for (int dz = -DRAWN_CHUNKS; dz <= DRAWN_CHUNKS; dz++)
                if (dx * dx + dz * dz <= DRAWN_CHUNKS * DRAWN_CHUNKS && !mc.level.hasChunk(cx + dx, cz + dz)) return false;
        return mc.levelRenderer.hasRenderedAllSections();
    }
    private static boolean sentGo, sentBreak, sentLine, sentPokes, sentReady, done;
    private static @Nullable CameraType before;
    private static @Nullable Screen heldScreen;
    /** A held battle screen that couldn't open when the intro ended: tried each tick until it opens, a BattleGUI is up anyway, or the
     *  battle ends. */
    private static @Nullable Screen pendingScreen;
    private static int pendingTries;
    private static double lens = -1;
    /** A Max raid: Sword's opening plays before the line shot; the camera's roll in it (radians). */
    private static boolean opening;
    private static float roll;

    public static void register() {
        Packets.onClient(SvRaidIntro.Intro.TYPE, payload -> {
            intro = payload;
            asked = System.nanoTime();
            began = -1;
            settled = 0;
            drawnFrom = -1;
            drawnGaveUp = false;
            opening = false;
            sentGo = sentBreak = sentLine = sentPokes = sentReady = false;
            done = false;
            teamOrder.clear();
            if (!payload.preview() || payload.from() == 0) SvRaidHandoff.coverNow();
            RaidDenPlus.LOGGER.debug("Raid intro requested: boss {}, music {}, frames {} to {}{}", payload.boss(), payload.music(), payload.from(), payload.to(),
                    payload.preview() ? " (dev preview)" : "");
        });
        Packets.onClient(SvRaidIntro.Line.TYPE, payload -> {
            SvRaidIntro.Intro in = intro;
            if (in != null && openFrame() >= 0) {
                MaxRaidOpening.line(payload.ids(), firstTrainer(in));
                return;
            }
            BattleAnims.introStance(payload.ids());
            RaidDenPlus.LOGGER.debug("Raid intro: the line's {} trainers stand ready", payload.ids().size());
        });
        SvRaidCheerShow.register();
        MaxSignalShow.register();
        RaidTurnsClient.register();
        RaidCamClient.register();
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        RaidRender.collect(false, context -> SvRaidStageFx.submit(context, scene()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> forgetTextures(Minecraft.getInstance()));
        CutsceneFov.register("sv raid intro", CutsceneFov.ORDER_OTHER - 5,
                game -> active() && lens > 0 ? lens : CutsceneFov.OFF);
        CutsceneFov.register("sv raid battle", CutsceneFov.ORDER_OTHER - 6,
                game -> battleLens && battleCamOn() ? battleLens() : CutsceneFov.OFF);
    }

    /** The intro is playing (look.CutsceneHud's scene; the movement keys do nothing). */
    public static boolean active() {
        return intro != null && began >= 0 && !done;
    }

    /** The intro is waiting under the white for the den (SvRaidHandoff keeps the loading screen away meanwhile). */
    static boolean covering() {
        return intro != null && began < 0 && !done && !intro.preview();
    }

    /** The current frame of the game's timeline. */
    private static double frame() {
        SvRaidIntro.Intro in = intro;
        if (in == null || began < 0) return in == null ? 0 : in.from();
        double t = (SceneClock.nanos() - began) / 1e9 * 60;
        if (opening) return t < MaxRaidOpening.LENGTH ? DOLLY - 1 : DOLLY + t - MaxRaidOpening.LENGTH;
        return in.from() + t;
    }

    /** The current frame of a Max raid's opening (Sword's, 60 a second), or -1 when it isn't playing; frame() holds just before the
     *  line shot meanwhile. */
    static double openFrame() {
        if (!opening || intro == null || began < 0 || done) return -1;
        double t = (SceneClock.nanos() - began) / 1e9 * 60;
        return t < MaxRaidOpening.LENGTH ? t : -1;
    }

    /** The camera's roll (look.mixin.RaidCameraMixin; radians). */
    public static float roll() {
        return roll;
    }

    /** The first trainer's place in the line. */
    private static Vec3 firstTrainer(SvRaidIntro.Intro in) {
        Vec3 line = new Vec3(in.cx(), in.cy(), in.cz()), boss = new Vec3(in.bx(), in.by(), in.bz());
        Vec3 f = new Vec3(boss.x - line.x, 0, boss.z - line.z);
        return SvRaidIntro.trainerSpot(line, f.lengthSqr() < 1e-6 ? new Vec3(0, 0, -1) : f.normalize(), boss, 0);
    }

    /** How white the screen is from the intro (SvRaidHandoff draws it): full while it waits for the den, then the game's fade in over
     *  frames 8-57. */
    static double introWhite() {
        SvRaidIntro.Intro in = intro;
        if (in == null || done || in.from() > 0) return 0;
        if (began < 0) return in.preview() ? 0 : 1;
        double o = openFrame();
        if (o >= 0) return 1 - ease(o / MaxRaidOpening.FADE);
        double fr = frame();
        if (fr < 8) return 1;
        double u = Math.min(1, (fr - 8) / 49);
        return 1 - u * u * (3 - 2 * u);
    }

    /** battle.BattleTransition.battleScreen: the raid's battle screen, come during the intro, opens when it ends (true: held). */
    public static boolean holdsBattleScreen(Screen battle) {
        if (!active() || intro.preview()) return false;
        heldScreen = battle;
        RaidDenPlus.LOGGER.debug("Raid intro: battle screen held until the intro ends (frame {})", (int) frame());
        return true;
    }

    // ---- what is drawn ----

    /** The line's Pokémon by raid order (their entity ids; -1 none), found at the first cut. */
    private static final List<Integer> teamOrder = new ArrayList<>();
    private static int lastBoss = -1;

    /** What SvRaidStageFx draws this frame: the intro's, or the battle's crown. */
    static @Nullable SvRaidStageFx.Scene scene() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        SvRaidIntro.Intro in = intro;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        if (in != null && active() && lens > 0) {
            Entity boss = mc.level.getEntity(in.boss());
            Vec3 b = boss != null ? boss.getPosition(partial) : new Vec3(in.bx(), in.by(), in.bz());
            double h = Math.max(0.8, drawnHeight(boss)), w = Math.max(0.6, drawnWidth(boss));
            double fr = frame();
            List<SvRaidStageFx.Pop> pops = new ArrayList<>();
            if (fr >= POKES - 2) {
                for (int i = 0; i < POKE_ORDER.length; i++) {
                    PokemonEntity e = teamMember(mc, POKE_ORDER[i]);
                    if (e == null) continue;
                    double ph = Math.max(0.5, drawnHeight(e));
                    Vec3 p = e.getPosition(partial).add(0, ph * 0.5 + lift(fr, POKE_CUTS[i]) * k(in), 0);
                    pops.add(new SvRaidStageFx.Pop(p, Math.max(0.7, ph), POKE_CUTS[i], ballColour(e)));
                }
            }
            return new SvRaidStageFx.Scene(fr, mc.player.getEyePosition(partial), b, h, w, teraRgb(boss), pops, lens, openFrame());
        }
        // in battle nothing extra is drawn on the boss: the game shows the crown and the crystal body as they are
        return null;
    }

    /** How far an arc Pokémon turns from the boss towards this player's battle camera (degrees): three-quarters on, so the camera
     *  doesn't see their backs. Tera dens only; in a Max den they face the boss square on. */
    static final double FACE_TURN = 25;
    /** Blocks from the boss of the Pokémon kept facing it: the den's whole floor (the raiders' arc, the helpers' line, the Dynamaxed
     *  Pokémon standing behind their trainers). */
    static final double FACE_NEAR = 3, FACE_FAR = 64;
    private static final Set<Integer> TURNED = new HashSet<>();

    /** Under the raid battle camera, on this client only (each player has their own camera): every Pokémon on the arc (not the boss,
     *  FACE_NEAR to FACE_FAR blocks from it) faces the boss (the server keeps that: SvRaidIntro.faceBoss), turned FACE_TURN towards
     *  the camera. Set after each tick, the previous frame's rotation too, so nothing turns it back in between. */
    private static void faceCamera(Minecraft mc) {
        if (mc.level == null || !battleCamOn()) return;
        PokemonEntity boss = battleBoss(mc);
        if (boss == null) return;
        // the battle camera's place, not a transformation shot's
        Vec3 b = boss.position(), cam = lastRig != null ? lastRig.cam : mc.gameRenderer.getMainCamera().getPosition();
        for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, boss.getBoundingBox().inflate(FACE_FAR, 16, FACE_FAR))) {
            if (e == boss || e.isRemoved()) continue;
            double d = Math.hypot(e.getX() - b.x, e.getZ() - b.z);
            if (d < FACE_NEAR || d > FACE_FAR) continue;
            float toBoss = SvRaidIntro.faceYaw(e.position(), b), toCam = SvRaidIntro.faceYaw(e.position(), cam);
            float off = Mth.wrapDegrees(toCam - toBoss);
            // a Max den faces the boss square on: its cameras swing round the whole den, and a turn towards each one would leave the
            // Pokémon looking off past the boss
            double turn = SvRaidDensClient.max() ? 0 : FACE_TURN;
            float yaw = toBoss + (float) Math.copySign(Math.min(turn, Math.abs(off)), off);
            // the one transforming faces its effect shot's camera instead
            Vec3 shot = ArenaCamera.raidFacing(e.getId());
            if (shot != null) yaw = SvRaidIntro.faceYaw(e.position(), e.position().add(shot));
            e.setYRot(yaw);
            e.yRotO = yaw;
            e.setYHeadRot(yaw);
            e.yHeadRotO = yaw;
            e.setYBodyRot(yaw);
            e.yBodyRotO = yaw;
            if (TURNED.add(e.getId())) RaidDenPlus.LOGGER.debug("Raid battle: {} faces the boss, turned {} degrees towards the camera", e.getPokemon().getSpecies().getName(),
                    Math.round(Math.copySign(Math.min(turn, Math.abs(off)), off)));
            if (TURNED.size() > 512) TURNED.clear();
        }
    }

    private static @Nullable PokemonEntity battleBoss(Minecraft mc) {
        if (mc.level.getEntity(lastBoss) instanceof PokemonEntity p && !p.isRemoved() && p.getOwnerUUID() == null) return p;
        Vec3 spot = SvRaidDensClient.bossSpot();
        if (spot == null) return null;
        PokemonEntity boss = null;
        for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(spot, spot).inflate(6, 4, 6))) {
            if (e.getOwnerUUID() != null) continue;
            if (boss == null || e.getPokemon().getAspects().stream().anyMatch(a -> a.startsWith("msd:tera_"))) boss = e;
        }
        if (boss != null) lastBoss = boss.getId();
        return boss;
    }

    /** The den's scale: blocks a game metre (the line's distance over the game's 12 m). */
    private static double k(SvRaidIntro.Intro in) {
        double gap = Math.sqrt((in.bx() - in.cx()) * (in.bx() - in.cx()) + (in.bz() - in.cz()) * (in.bz() - in.cz()));
        return Math.max(0.5, SvRaidIntro.scale(gap));
    }

    /** A Pokémon's lift (m): the game's metre from its cut, dropped over 722-740. */
    private static double lift(double fr, double cut) {
        if (fr < cut) return 0;
        if (fr < FINAL) return LIFT;
        double u = Math.min(1, (fr - FINAL) / (DROPPED - FINAL));
        return LIFT * (1 - u * u);
    }

    /** The colour of a Pokémon's ball for its pop-out burst (the game's bursts differ by ball: cyan, white-gold, violet). */
    static int ballColour(PokemonEntity e) {
        String ball = e.getPokemon().getCaughtBall().getName().getPath();
        if (ball.contains("ultra") || ball.contains("quick") || ball.contains("fast") || ball.contains("level") || ball.contains("sport")) return 0xFFE060;
        if (ball.contains("dusk") || ball.contains("moon") || ball.contains("dream") || ball.contains("master") || ball.contains("beast")) return 0xC07CFF;
        if (ball.contains("love") || ball.contains("heal") || ball.contains("cherish") || ball.contains("luxury")) return 0xFF8CC8;
        if (ball.contains("friend") || ball.contains("nest") || ball.contains("safari") || ball.contains("park")) return 0x7CFF96;
        if (ball.contains("poke") || ball.contains("premier") || ball.contains("heavy")) return 0xFFF0B4;
        return 0x5CDCFF;
    }

    /** The raid order's Pokémon in battle (by its place on the arc), or null. */
    private static @Nullable PokemonEntity teamMember(Minecraft mc, int order) {
        SvRaidIntro.Intro in = intro;
        if (in == null) return null;
        double fr = frame();
        // found at the first cut; a place still empty is looked for again (a Pokémon late out of its ball) till its own cut
        boolean missing = teamOrder.size() == 4 && teamOrder.get(order) < 0 && fr < cutFor(order) + 4 && fr - lastScan > 6;
        if (teamOrder.isEmpty() || missing) {
            lastScan = fr;
            if (teamOrder.isEmpty()) for (int i = 0; i < 4; i++) teamOrder.add(-1);
            Vec3 boss = new Vec3(in.bx(), in.by(), in.bz()), line = new Vec3(in.cx(), in.cy(), in.cz());
            Vec3 f = new Vec3(boss.x - line.x, 0, boss.z - line.z);
            double gap = f.length();
            if (gap < 1e-6) return null;
            f = f.scale(1 / gap);
            Vec3 r = new Vec3(-f.z, 0, f.x);
            double reach = SvRaidIntro.ARC_R * SvRaidIntro.scale(gap) + SvRaidIntro.apart(gap);
            double[] best = {1e9, 1e9, 1e9, 1e9};
            for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(boss, boss).inflate(reach * 2, 6, reach * 2))) {
                if (e.getId() == in.boss() || e.isRemoved()) continue;
                Vec3 d = new Vec3(e.getX() - boss.x, 0, e.getZ() - boss.z);
                double dist = d.length();
                if (dist < reach * 0.4 || dist > reach * 1.8) continue;
                double deg = Math.toDegrees(Math.atan2(d.dot(r), -d.dot(f)));
                for (int o = 0; o < 4; o++) {
                    if (missing && teamOrder.get(o) >= 0 && teamOrder.get(o) != e.getId()) continue;
                    double miss = Math.abs(deg - SvRaidIntro.ARC_DEG[o]);
                    if (miss < 13 && miss < best[o]) {
                        best[o] = miss;
                        teamOrder.set(o, e.getId());
                    }
                }
            }
            RaidDenPlus.LOGGER.debug("Raid intro: line Pokémon by raid order {}", teamOrder);
        }
        int id = order < teamOrder.size() ? teamOrder.get(order) : -1;
        return id >= 0 && mc.level.getEntity(id) instanceof PokemonEntity p ? p : null;
    }

    private static double lastScan = -100;

    /** The cut (frame) the raid order's Pokémon pops out at. */
    private static double cutFor(int order) {
        for (int i = 0; i < POKE_ORDER.length; i++) if (POKE_ORDER[i] == order) return POKE_CUTS[i];
        return POKE_CUTS[POKE_CUTS.length - 1];
    }

    /** The cut a Pokémon (entity id) pops out at, or -1 (not one of the line's). */
    private static double cutOf(int id) {
        for (int i = 0; i < POKE_ORDER.length; i++) {
            int o = POKE_ORDER[i];
            if (o < teamOrder.size() && teamOrder.get(o) == id) return POKE_CUTS[i];
        }
        return -1;
    }

    /** mixin.RaidHideTrainersMixin: what the game doesn't draw. The other trainers till the line shot (its TR_2 to TR_4 are hidden from
     *  frame 2 to 402); the line's Pokémon till their own cut; the boss from 712 to 882. */
    public static boolean hides(Entity entity) {
        if (RaidClearView.hides(entity)) return true;
        SvRaidIntro.Intro in = intro;
        if (in == null || !active()) return false;
        double fr = frame();
        if (entity.getId() == in.boss()) return fr >= 712 && fr < BOSS_BACK;
        if (fr < DOLLY && openFrame() < 0 && (entity instanceof Player && entity != Minecraft.getInstance().player
                || entity instanceof HelperNpc)) return true;
        // the line's Pokémon show from their ball's opening with Cobblemon's own send-out; hidden until their cut, its flash would
        // open on empty air
        return false;
    }

    /** mixin.RaidGlowDrawMixin: a line Pokémon's pop-out (scale, lift in blocks), or null: whole, since Cobblemon's send-out has
     *  already grown it, and lifted the game's metre from its cut until it drops at 722-740. */
    public static float @Nullable [] popTransform(Entity entity) {
        SvRaidIntro.Intro in = intro;
        if (in == null || !active() || !(entity instanceof PokemonEntity)) return null;
        double cut = cutOf(entity.getId());
        if (cut < 0) return null;
        double fr = frame();
        if (fr < cut || fr >= DROPPED + 2) return null;
        return new float[]{1f, (float) (lift(fr, cut) * k(in))};
    }

    /** How white an entity is drawn this frame (mixin.RaidWhiteGlowMixin; 0 none): the boss from frame 142 until it breaks out at
     *  341. */
    public static float whiteness(Entity entity) {
        SvRaidIntro.Intro in = intro;
        if (in == null || !active() || !(entity instanceof PokemonEntity)) return 0;
        double fr = frame();
        if (entity.getId() == in.boss()) return fr >= 142 && fr < PULLED ? 1f : 0f;
        return 0f;   // the line's Pokémon use Cobblemon's own send-out
    }

    /** How a Pokémon glows this frame (mixin.RaidGlowDrawMixin): its texture's light copy, the light's colour, and each copy's push
     *  out along the faces (blocks) and brightness. Only in the intro: the white boss's bloom and the light fading off it as it breaks
     *  out. In battle the boss shows its Tera crystal look with no aura, as in the game. */
    public record Glow(ResourceLocation texture, int rgb, float[] push, float[] strength) {
    }

    private static final Map<Integer, ResourceLocation> TEXTURES = new HashMap<>();

    public static void sawTexture(Entity entity, ResourceLocation texture) {
        if (intro != null) TEXTURES.put(entity.getId(), texture);
        MaxGlow.saw(entity, texture);
    }

    public static @Nullable Glow glow(Entity entity) {
        if (!(entity instanceof PokemonEntity mon)) return null;
        SvRaidIntro.Intro in = intro;
        if (in == null || !active()) return null;
        ResourceLocation texture = TEXTURES.get(entity.getId());
        if (texture == null) return null;
        double h = Math.max(0.5, drawnHeight(entity));
        // a tight halo so the white silhouette keeps its shape against the rays
        float unit = (float) (h * 0.014);
        double fr = frame();
        float white = whiteness(entity);
        if (white > 0) {
            return new Glow(lightTexture(texture), 0xFFFFFF, new float[]{0, unit, 2.2f * unit, 3.8f * unit},
                    new float[]{white, 0.45f * white, 0.22f * white, 0.1f * white});
        }
        // the Tera light going off the body as it breaks out, faint and short so the crystal body shows under its crown
        if (entity.getId() == in.boss() && fr >= PULLED && fr < PULLED + 28) {
            float s = (float) (1 - (fr - PULLED) / 28);
            return new Glow(lightTexture(texture), teraRgb(mon), new float[]{0, unit},
                    new float[]{0.22f * s, 0.12f * s});
        }
        return null;
    }

    private static int teraRgb(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity mon)) {
            String t = SvRaidDensClient.type();
            return SvDenRenderer.teraColour(t == null || t.equals("stellar") ? "normal" : t);
        }
        String type = mon.getPokemon().getAspects().stream().filter(a -> a.startsWith("msd:tera_")).map(a -> a.substring(9)).findFirst()
                .orElse(mon.getPokemon().getTeraType().showdownId());
        return SvDenRenderer.teraColour(type);
    }

    private static final Map<ResourceLocation, ResourceLocation> WHITE = new HashMap<>(), LIGHT = new HashMap<>();

    /** A white copy of a texture, keeping its alpha (made once per texture; the texture itself when it can't be read). */
    public static ResourceLocation whiteTexture(ResourceLocation id) {
        return WHITE.computeIfAbsent(id, k -> copy(k, "raid_white/", false));
    }

    /** The glow's copy: white where the texture is solid and black where it's clear, so adding it adds light only on the body. */
    public static ResourceLocation lightTexture(ResourceLocation id) {
        return LIGHT.computeIfAbsent(id, k -> copy(k, "raid_light/", true));
    }

    /** Leaving the server: the white and light copies are let go (made again when next asked for), and the remembered entity textures
     *  go with the entity ids. */
    private static void forgetTextures(Minecraft mc) {
        for (ResourceLocation made : WHITE.values()) mc.getTextureManager().release(made);
        for (ResourceLocation made : LIGHT.values()) mc.getTextureManager().release(made);
        WHITE.clear();
        LIGHT.clear();
        TEXTURES.clear();
        TURNED.clear();
    }

    private static ResourceLocation copy(ResourceLocation k, String folder, boolean light) {
        Minecraft mc = Minecraft.getInstance();
        try (InputStream stream = mc.getResourceManager().open(k)) {
            NativeImage image = NativeImage.read(stream);
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int c = image.getPixelRGBA(x, y);   // ABGR, but only the alpha and pure white or black are used
                    int a = c >>> 24;
                    image.setPixelRGBA(x, y, light ? (a > 25 ? 0xFFFFFFFF : 0xFF000000) : c & 0xFF000000 | 0xFFFFFF);
                }
            }
            ResourceLocation made = RaidDenPlus.id(folder + k.getNamespace() + "/" + k.getPath());
            mc.getTextureManager().register(made, new DynamicTexture(image));
            return made;
        } catch (IOException e) {
            RaidDenPlus.LOGGER.warn("Couldn't make a glow copy of texture {}: {}", k, e.toString());
            return k;
        }
    }

    // ---- the clock ----

    private static void tick(Minecraft mc) {
        giveBack(mc);
        openPending(mc);
        if (!battleCamOn()) ArenaCamera.raidBack("the battle's over, or something else has the camera");
        faceCamera(mc);
        SvRaidIntro.Intro in = intro;
        if (in == null) return;
        if (mc.level == null || mc.player == null) {
            stop("left");
            return;
        }
        if (began < 0) {
            Entity boss = mc.level.getEntity(in.boss());
            boolean loaded = boss != null && !(mc.screen instanceof LevelLoadingScreen) && !(mc.screen instanceof ReceivingLevelScreen)
                    && mc.level.isLoaded(BlockPos.containing(boss.position()))
                    && mc.getConnection() != null;   // ReceivingLevelScreen stays up until the level is in
            // and the den round it loaded and drawn so it doesn't pop in during the opening: every chunk within DRAWN_CHUNKS of the
            // boss arrived and every section built, waited for at most DRAWN_WAIT seconds past the rest
            if (loaded && !drawn(mc, boss)) {
                if (drawnFrom < 0) drawnFrom = System.nanoTime();
                if ((System.nanoTime() - drawnFrom) / 1e9 < DRAWN_WAIT) loaded = false;
                else if (!drawnGaveUp) {
                    drawnGaveUp = true;
                    RaidDenPlus.LOGGER.debug("Raid den not fully drawn after {} s, starting the intro anyway", DRAWN_WAIT);
                }
            }
            settled = loaded ? settled + 1 : 0;
            // and the screen fully white (a preview of a later beat needs none)
            boolean whiteReady = in.preview() && in.from() > 0 || SvRaidHandoff.white();
            if (settled < SETTLE_TICKS || !whiteReady) {
                if ((System.nanoTime() - asked) / 1e9 > LOAD_WAIT) {
                    RaidDenPlus.LOGGER.warn("Raid den or boss didn't load within {} s, starting the battle without the intro", LOAD_WAIT);
                    if (!in.preview()) PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.GO));
                    stop("not loaded");
                }
                return;
            }
            if (drawnFrom >= 0) RaidDenPlus.LOGGER.debug("Raid intro waited {} s for the den to be drawn", String.format(Locale.ROOT, "%.2f", (System.nanoTime() - drawnFrom) / 1e9));
            drawnFrom = -1;
            drawnGaveUp = false;
            began = SceneClock.nanos();
            lastBoss = in.boss();
            lastShot = -1;
            teamOrder.clear();
            lastScan = -100;
            finalRig = null;
            reaches.clear();
            SvRaidHandoff.handedOver();
            SvRaidDensClient.now(mc);
            opening = in.from() < DOLLY && SvRaidDensClient.max() && MaxRaidOpening.ready();
            MaxRaidOpening.begin();
            if (!in.preview()) PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.BEGAN));
            if (in.from() == 0) {
                // Scarlet and Violet's raid theme in place of Raid Dens' music, and the scene's sounds (ee326's, on the same frames)
                RaidMusic.playScene(music());
                // the theme holds the battle's actions until the intro ends (battle.mixin.BattleHoldMixin)
                RaidMusic.battleAt(END / 60 + (opening ? SvRaidIntro.MAX_LATER : 0));
                if (!SvRaidDensClient.max()) sfx("raid_intro_sequence");
            }
            RaidDenPlus.LOGGER.debug("Raid intro started at frame {}{}", in.from(), opening ? ", with Sword's Max Raid opening" : "");
        }
        double o = openFrame(), fr = frame();
        if (fr < FACE || o >= 0) faceBoss(mc, in);
        if (o >= 0) {
            if (!sentReady) {
                // who stands in the line (answered with Line), and again at the line shot for anyone not there yet
                sentReady = true;
                PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.LINE));
            }
            MaxRaidOpening.tick(o, in.boss());
        }
        if (!in.preview()) {
            // the boss has its crown from the start, under the eye shot, long before the reveal
            if (!sentBreak) {
                sentBreak = true;
                PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.BREAK));
                if (SvRaidDensClient.max() && !opening) mc.getSoundManager().play(SimpleSoundInstance.forUI(
                        SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("mega_showdown", "dynamaxing")), 1f));
            }
            if (!sentGo && fr >= GO_FRAME) {
                sentGo = true;
                PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.GO));
                RaidDenPlus.LOGGER.debug("Raid intro: battle requested at frame {}", (int) fr);
            }
            if (!sentPokes && fr >= POKES) {
                sentPokes = true;
                PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.POKES));
            }
        }
        if (!sentLine && fr >= DOLLY) {
            sentLine = true;
            PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.LINE));
            RaidDenPlus.LOGGER.debug("Raid intro: line shot at frame {}", (int) fr);
            if (opening) RaidDenPlus.LOGGER.debug("Max raid opening over, into the line shot and the throws");
        }
        if (fr >= in.to() && o < 0 && !done) stop("over");
    }

    /** The eye shot: the player looks straight at the boss, level, so the eyes sit a little over the middle of the frame as in the
     *  game. */
    private static void faceBoss(Minecraft mc, SvRaidIntro.Intro in) {
        double dx = in.bx() - mc.player.getX(), dz = in.bz() - mc.player.getZ();
        if (dx * dx + dz * dz < 1e-6) return;
        float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        mc.player.setXRot(0);
        mc.player.xRotO = 0;
        mc.player.setYRot(yaw);
        mc.player.yRotO = yaw;
        mc.player.setYHeadRot(yaw);
        mc.player.yHeadRotO = yaw;
        mc.player.yBodyRot = yaw;
        mc.player.yBodyRotO = yaw;
    }

    private static void giveBack(Minecraft mc) {
        if (before != null && intro == null && !battleCamOn()) {
            mc.options.setCameraType(before);
            before = null;
        }
    }

    private static void stop(String why) {
        if (intro != null) RaidDenPlus.LOGGER.debug("Raid intro over ({}) at frame {}", why, (int) frame());
        intro = null;
        done = true;
        began = -1;
        lens = -1;
        roll = 0;
        opening = false;
        Minecraft mc = Minecraft.getInstance();
        Screen held = heldScreen;
        heldScreen = null;
        if (held != null) {
            pendingScreen = held;
            pendingTries = 0;
            openPending(mc);
        }
        giveBack(mc);
    }

    /** No screen, or one the battle screen may simply replace: Raid Dens' ClickHandler, an empty see-through screen it opens to free
     *  the mouse over its overlay's buttons while its mouse key is down (RaidDenKeybinds.handleKeyInput) and leaves up until something
     *  closes it. It holds nothing; Raid Dens opens it again on its key. */
    private static boolean replaceable(@Nullable Screen screen) {
        return screen == null || screen instanceof ClickHandler;
    }

    /** Opens the held battle screen once nothing else is up. */
    private static void openPending(Minecraft mc) {
        Screen held = pendingScreen;
        if (held == null) return;
        pendingTries++;
        ClientBattle battle = mc.level == null ? null : CobblemonClient.INSTANCE.getBattle();
        Screen up = mc.screen;
        if (battle == null) {
            pendingScreen = null;
            RaidDenPlus.LOGGER.debug("Held battle screen dropped at try {}: the battle has ended", pendingTries);
        } else if (up instanceof BattleGUI) {
            pendingScreen = null;
            RaidDenPlus.LOGGER.debug("Held battle screen already up at try {}", pendingTries);
        } else if (replaceable(up)) {
            pendingScreen = null;
            battle.setMinimised(false);
            mc.setScreen(held);
            RaidDenPlus.LOGGER.debug("Held battle screen opened (try {}{}): {}", pendingTries, up == null ? "" : ", over " + up.getClass().getSimpleName(),
                    mc.screen instanceof BattleGUI ? "up" : "NOT up, now " + mc.screen);
        } else if (pendingTries == 1 || pendingTries % 40 == 0) {
            RaidDenPlus.LOGGER.debug("Held battle screen waiting (try {}): {} is up", pendingTries, up.getClass().getName());
        }
    }

    // ---- the shots ----

    private static int lastShot = -1;
    private static double lastLog = -100;
    private static final int NONE = 0, CLEAR = 1, SOLID = 2;
    /** The reveal's distance in boss sizes (eased from, to) and the pull-back's, and the height (in boss heights) the pull-back ends
     *  looking at: the middle of the boss and Mega Showdown's crown over it, so both show (the game's 41.3-42.3 s). */
    static final double REVEAL_FROM = 2.9, REVEAL_TO = 3.3, REVEAL_LOOK = 1.0, PULL_TO = 3.9, PULL_LOOK = 1.02;
    /** Mega Showdown's Tera crown on a raid boss in our dens, at this share of its own size (mega.mixin.TeraCrownMixin). Its own crown
     *  stands about as tall again as the head, hiding the body; the game's crowns are about half that. */
    static final float RAID_CROWN = 0.6f;

    /** mega.mixin.TeraCrownMixin: the crown's scale for this Pokémon (1 but for a raid boss in one of our dens). */
    public static float raidCrownScale(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity mon) || mon.getOwnerUUID() != null || SvRaidDensClient.type() == null) return 1f;
        return RAID_CROWN;
    }

    /** The block (its id and place) a camera at p would show the inside of (within a near-plane margin), or null. */
    static @Nullable String solidAt(Minecraft mc, Vec3 p) {
        double m = 0.12;
        double[][] offsets = {{0, 0, 0}, {m, 0, 0}, {-m, 0, 0}, {0, m, 0}, {0, -m, 0}, {0, 0, m}, {0, 0, -m}};
        for (double[] o : offsets) {
            Vec3 q = p.add(o[0], o[1], o[2]);
            BlockPos at = BlockPos.containing(q);
            BlockState state = mc.level.getBlockState(at);
            VoxelShape shape = state.getCollisionShape(mc.level, at);
            if (shape.isEmpty()) continue;
            for (AABB box : shape.toAabbs()) {
                if (box.move(at).contains(q)) {
                    return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath() + " at " + at.getX() + " " + at.getY() + " " + at.getZ();
                }
            }
        }
        return null;
    }

    /** The camera out of any block: lifted over a block it sits low in (the floor, a plinth's top), else moved towards what it looks at
     *  till clear. */
    private static Vec3 outOfBlocks(Minecraft mc, Vec3 cam, Vec3 look) {
        for (int i = 0; i < 24 && solidAt(mc, cam) != null; i++) {
            BlockPos at = BlockPos.containing(cam.x, cam.y - 0.12, cam.z);
            VoxelShape shape = mc.level.getBlockState(at).getCollisionShape(mc.level, at);
            double top = shape.isEmpty() ? Double.NaN : at.getY() + shape.max(Direction.Axis.Y);
            if (!Double.isNaN(top) && top - cam.y < 0.6) cam = new Vec3(cam.x, top + 0.25, cam.z);
            else cam = cam.lerp(look, 0.12);
        }
        return cam;
    }

    /** How far from the boss's middle the den stands raised over the floor (its plinth) along dir (blocks, 0 none): read from the
     *  blocks once per 15 degree sector, since plinths differ in size and height from den to den. */
    private static final Map<Integer, Double> reaches = new HashMap<>();

    private static double reach(Minecraft mc, Vec3 boss, Vec3 dir, double floorY) {
        int sector = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dir.z, dir.x)) / 15), 24);
        Double known = reaches.get(sector);
        if (known != null) return known;
        double a = Math.toRadians(sector * 15.0);
        double out = 0;
        for (double d = 0; d <= 14; d += 0.25) {
            double x = boss.x + Math.cos(a) * d, z = boss.z + Math.sin(a) * d;
            for (double y = floorY + 0.1; y < floorY + 4; y += 0.45) {
                BlockPos at = BlockPos.containing(x, y, z);
                VoxelShape shape = mc.level.getBlockState(at).getCollisionShape(mc.level, at);
                if (!shape.isEmpty() && at.getY() + shape.max(Direction.Axis.Y) > floorY + 0.2) {
                    out = d;
                    break;
                }
            }
            if (d - out > 3) break;   // three clear blocks of floor: past the plinth
        }
        reaches.put(sector, out);
        return out;
    }

    /** Every one of the points is in sight from at (no block between, short of the point itself). */
    private static boolean allSeen(Minecraft mc, Vec3 at, List<Vec3[]> four) {
        for (Vec3[] m : four) {
            for (Vec3 pt : m) {
                BlockHitResult hit = mc.level.clip(new ClipContext(at, pt, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
                if (hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceTo(pt) > 0.3) return false;
            }
        }
        return true;
    }

    /** The last shot's camera: its place, look and lens, and whether it creeps back (the game's half metre). */
    private record FinalRig(Vec3 cam, Vec3 look, double lens, boolean creep) {
    }

    private static @Nullable FinalRig finalRig;
    /** The last shot's camera: heights tried (blocks over the floor, lowest first, FINAL_HEIGHT_STEP apart), its gap in front of the
     *  boss's plinth (FINAL_CLEAR, then further towards the four up to FINAL_FORWARD more), the outer two's place across (FINAL_EDGE
     *  from the sides) and the widest lens (degrees). */
    static final double FINAL_LOW = 0.45, FINAL_HIGH = 3.2, FINAL_HEIGHT_STEP = 0.15, FINAL_CLEAR = 1.3, FINAL_FORWARD = 4, FINAL_EDGE = 0.06,
            FINAL_WIDEST = 80;

    /**
     * The last shot (722-852), worked out once from the den's blocks. Scarlet and Violet's camera is behind the boss at floor level
     * with the four in a row across the frame (0.07, 0.36, 0.63, 0.92: TR3, TR1, TR2, TR4) on a long lens. Our dens have no room
     * behind the boss, and a camera high enough to see over the plinth fills the lower half of the frame with it, so the camera goes
     * in front of the boss's plinth (reach), between it and the four, as low as keeps every one's feet and middle in sight and never
     * in a block. The lens then puts the outer two FINAL_EDGE from the sides (wider than the game's 24 degrees, being nearer) and their
     * feet a little under the middle (0.61 down). The boss, hidden 712-882, and its plinth are behind the camera.
     */
    private static FinalRig finalRig(Minecraft mc, Vec3 boss, Vec3 line, Vec3 f, double k) {
        if (finalRig != null) return finalRig;
        List<Vec3[]> four = new ArrayList<>();
        for (int o = 0; o < 4; o++) {
            PokemonEntity e = teamMember(mc, o);
            if (e == null) continue;
            double ph = Math.max(0.5, drawnHeight(e));
            Vec3 p = e.position();
            four.add(new Vec3[]{new Vec3(p.x, line.y + 0.25, p.z), new Vec3(p.x, line.y + ph * 0.6, p.z)});
        }
        if (four.isEmpty()) {
            // nobody found: the arc's places
            Vec3 r = new Vec3(-f.z, 0, f.x);
            for (double deg : SvRaidIntro.ARC_DEG) {
                double a = Math.toRadians(deg), rr = SvRaidIntro.ARC_R * k + apart;
                Vec3 p = new Vec3(boss.x, line.y, boss.z).add(f.scale(-rr * Math.cos(a))).add(r.scale(rr * Math.sin(a)));
                four.add(new Vec3[]{p.add(0, 0.25, 0), p.add(0, 0.9, 0)});
            }
        }
        Vec3 cam = null;
        int tries = 0;
        double plinth = reach(mc, boss, f.scale(-1), line.y);
        search:
        for (double c = FINAL_LOW; c <= FINAL_HIGH + 1e-6; c += FINAL_HEIGHT_STEP) {
            for (double ahead = plinth + FINAL_CLEAR; ahead <= plinth + FINAL_CLEAR + FINAL_FORWARD + 1e-6; ahead += 0.5) {
                tries++;
                Vec3 at = new Vec3(boss.x, line.y + c, boss.z).add(f.scale(-ahead - apart));
                if (solidAt(mc, at) != null || solidAt(mc, at.add(f.scale(0.6 * k))) != null || !allSeen(mc, at, four)) continue;
                cam = at;
                break search;
            }
        }
        boolean found = cam != null;
        if (cam == null) cam = new Vec3(boss.x, line.y + 1.5, boss.z).add(f.scale(-(plinth + FINAL_CLEAR + apart)));
        // the look: level towards the four's middle, the lens fitting the outer two at 0.08 and 0.92
        Vec3 mid = Vec3.ZERO;
        for (Vec3[] m : four) mid = mid.add(m[0]);
        mid = mid.scale(1.0 / four.size());
        Vec3 dir = new Vec3(mid.x - cam.x, 0, mid.z - cam.z);
        dir = dir.lengthSqr() < 1e-6 ? f.scale(-1) : dir.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        double maxTan = 0, depthSum = 0, dropSum = 0;
        for (Vec3[] m : four) {
            Vec3 d = m[0].subtract(cam);
            double depth = Math.max(0.5, d.x * dir.x + d.z * dir.z);
            maxTan = Math.max(maxTan, Math.abs(d.x * side.x + d.z * side.z) / depth);
            depthSum += depth;
            dropSum += cam.y - (m[0].y - 0.25);
        }
        Minecraft game = Minecraft.getInstance();
        double aspect = Math.max(1.0, (double) game.getWindow().getWidth() / Math.max(1, game.getWindow().getHeight()));
        double tanHalf = Math.max(Math.tan(Math.toRadians(9)), Math.min(Math.tan(Math.toRadians(FINAL_WIDEST / 2)), maxTan / ((1 - 2 * FINAL_EDGE) * aspect)));
        double lensDeg = Math.toDegrees(2 * Math.atan(tanHalf));
        // feet 0.62 down the frame: the look dropped by the feet's drop less 0.12 of the frame
        double drop = Math.atan(dropSum / four.size() / (depthSum / four.size())) - Math.atan(0.24 * tanHalf);
        Vec3 look = cam.add(dir.scale(10 * Math.cos(drop))).add(0, -10 * Math.sin(drop), 0);
        double back = (cam.x - boss.x) * f.x + (cam.z - boss.z) * f.z;
        RaidDenPlus.LOGGER.debug("Raid intro last shot: camera {} ({} behind the boss, - in front; {} over the floor; plinth reaching {}), lens {}, the four {} ({} places tried), in a block: {}",
                fmt(cam), String.format(Locale.ROOT, "%.1f", back), String.format(Locale.ROOT, "%.2f", cam.y - line.y),
                String.format(Locale.ROOT, "%.1f", plinth),
                String.format(Locale.ROOT, "%.1f", lensDeg), found ? "all in sight" : "NOT all in sight (fallback over the boss)", tries,
                solidAt(mc, cam) == null ? "no" : "YES");
        // creeping back only where there's room for it
        boolean creep = solidAt(mc, cam.add(f.scale(0.5 * k))) == null;
        finalRig = new FinalRig(cam, look, lensDeg, creep);
        return finalRig;
    }

    /** The camera this frame (look.mixin.RaidCameraMixin), or null. */
    public static @Nullable View view(float partial) {
        SvRaidIntro.Intro in = intro;
        Minecraft mc = Minecraft.getInstance();
        if (in == null || began < 0 || done || mc.level == null || mc.player == null) return null;
        Entity bossEntity = mc.level.getEntity(in.boss());
        Vec3 boss = bossEntity != null ? bossEntity.getPosition(partial) : new Vec3(in.bx(), in.by(), in.bz());
        double h = Math.max(0.8, drawnHeight(bossEntity));
        Vec3 line = new Vec3(in.cx(), in.cy(), in.cz());
        Vec3 f = new Vec3(boss.x - line.x, 0, boss.z - line.z);
        double gap = f.length();
        f = gap < 1e-6 ? new Vec3(0, 0, -1) : f.scale(1 / gap);
        Vec3 r = new Vec3(-f.z, 0, f.x);
        double k = Math.max(0.5, SvRaidIntro.scale(gap));
        apart = SvRaidIntro.apart(gap);
        arcForward = f;
        arcK = k;
        double sb = Math.max(0.6, h / SIZE);
        Vec3 head = boss.add(0, h * 0.8, 0);
        double o = openFrame(), fr = frame();
        roll = 0;

        Vec3 cam, look;
        double fov;
        int shot;
        // CLEAR: pulled in front of any block between what it looks at and it; SOLID: only kept out of blocks (its place is already
        // chosen clear of them); NONE: the eye shot (on the player's face, nothing between)
        int keep = CLEAR;
        if (o >= 0) {
            // a Max raid: Sword's opening
            shot = 10;
            MaxRaidOpening.Shot s = MaxRaidOpening.shot(o, boss, h, line.y, firstTrainer(in), f);
            cam = s.cam();
            look = s.look();
            fov = s.lens();
            roll = s.roll();
            keep = SOLID;
        } else if (fr < FACE) {
            // EYE: the game's ee326_c01, 45 degrees to the front right of the face at eye height
            shot = 0;
            Vec3 eye = mc.player.getEyePosition(partial);
            Vec3 dir = r.scale(0.53).add(f.scale(0.53)).normalize();
            cam = eye.add(dir.scale(EYE_DIST));
            Vec3 view = eye.subtract(cam).normalize();
            Vec3 screenRight = view.cross(new Vec3(0, 1, 0)).normalize();
            fov = Mth.lerp(unit((fr - EYE) / 150), 10.37, 10.75);
            double width = 2 * EYE_DIST * Math.tan(Math.toRadians(fov) / 2) * 16 / 9.0;
            // the eyes' middle (on the face, a quarter block in front of the eye point) at 0.48 across, as in the game
            look = eye.add(f.scale(0.234)).add(screenRight.scale(0.02 * width));
            keep = NONE;
        } else if (fr < ROAR) {
            // REVEAL: in front of its face at head height, REVEAL_FROM eased to REVEAL_TO sizes, looking down at its chest, so the white
            // silhouette (head and shoulders, the torso about half the width at the bottom) sits in the middle of the rays
            shot = 1;
            double u = ease((fr - FACE) / 120);
            cam = head.add(f.scale(-Mth.lerp(u, REVEAL_FROM, REVEAL_TO) * sb));
            look = boss.add(0, h * REVEAL_LOOK, 0);   // its face and its crown
            fov = 40;
        } else if (fr < DOLLY) {
            // PULL: back to PULL_TO sizes by 341, the look up to the crowned boss's middle, shaking. Mega Showdown's crown stands about
            // as tall again over the head, so the frame holds both
            shot = 2;
            double u = ease((fr - ROAR) / (PULLED - ROAR));
            cam = head.add(f.scale(-Mth.lerp(u, REVEAL_TO, PULL_TO) * sb));
            Vec3 chest = boss.add(0, h * REVEAL_LOOK, 0);
            look = chest.lerp(boss.add(0, h * PULL_LOOK, 0), u).add(shake(fr, ROAR, 400, 0.012 * sb, r));
            fov = Mth.lerp(unit((fr - 333) / 8), 40, 42.1);
        } else if (fr < POKES) {
            // LINE: the game's ee326_c03 path and look, kept from looking across the boss's plinth at the swoop's end
            shot = 3;
            double i = Math.min(210, Math.max(0, fr - DOLLY)) / 5;
            int a = Math.min((int) Math.floor(i), DOLLY_PATH.length / 6 - 1), b = Math.min(a + 1, DOLLY_PATH.length / 6 - 1);
            double v = i - a;
            double[] s = new double[6];
            for (int j = 0; j < 6; j++) s[j] = Mth.lerp(v, DOLLY_PATH[a * 6 + j], DOLLY_PATH[b * 6 + j]);
            Vec3 floor = new Vec3(boss.x, line.y, boss.z);
            double nearest = Math.max(LINE_NEAREST, (reach(mc, boss, f.scale(-1), line.y) + 1.5) / k);
            double z = Math.max(nearest, SV_LINE + (s[2] - SV_LINE) * LINE_SCALE);
            cam = floor.add(r.scale(s[0] * LINE_SCALE * k)).add(f.scale(-z * k - apart)).add(0, s[1] * LINE_RISE * k, 0);
            Vec3 dir = r.scale(s[3]).add(f.scale(-s[5])).add(0, s[4], 0);
            look = cam.add(dir.scale(8));
            fov = 28.5;
            keep = SOLID;
        } else if (fr < FINAL) {
            // POKES: each Pokémon's close-up in the game's order
            int j = 0;
            while (j + 1 < POKE_CUTS.length && fr >= POKE_CUTS[j + 1]) j++;
            shot = 4 + j;
            PokemonEntity e = teamMember(mc, POKE_ORDER[j]);
            if (e == null) {
                // nobody there: the game's line seen from the boss's side, past its plinth
                double back = Math.max(3.7 * k, reach(mc, boss, f.scale(-1), line.y) + 1.5);
                cam = new Vec3(boss.x, line.y, boss.z).add(f.scale(-back - apart)).add(0, 0.79 * k, 0);
                look = line.add(0, 1.2, 0);
                fov = 28.5;
            } else {
                Vec3 p = e.getPosition(partial);
                double ph = Math.max(0.5, drawnHeight(e));
                double size = Math.max(0.95, ph / k) * k;
                Vec3 pf = new Vec3(boss.x - p.x, 0, boss.z - p.z);
                pf = pf.lengthSqr() < 1e-6 ? f : pf.normalize();
                Vec3 pr = new Vec3(-pf.z, 0, pf.x);
                double up = lift(fr, POKE_CUTS[j]) * k;
                Vec3 middle = p.add(0, ph * 0.5 + up, 0);
                Vec3 headAt = p.add(0, ph * 0.85 + up, 0);
                // never past the boss's plinth (it would stand between, or the camera look across its lit top)
                double toBoss = Math.sqrt((boss.x - p.x) * (boss.x - p.x) + (boss.z - p.z) * (boss.z - p.z));
                double plinth = Math.max(drawnWidth(bossEntity) * 0.5, reach(mc, boss, pf.scale(-1), line.y));
                double d = Math.max(1.5, Math.min(POKE_DIST * size, toBoss - plinth - 1.2));
                cam = headAt.add(pf.scale(d)).add(pr.scale(-POKE_SIDE[j] * d * 0.5)).add(0, -0.05 * d, 0);
                look = middle;
                fov = 40;
            }
        } else {
            // FINAL: the four all in sight (finalRig), then easing into the battle camera
            shot = 8;
            FinalRig rig = finalRig(mc, boss, line, f, k);
            double u = unit((fr - FINAL - 1) / (SPEED_FROM - FINAL - 1));
            Vec3 creep = rig.creep() ? f.scale(0.5 * k * u) : Vec3.ZERO;
            cam = rig.cam().add(creep);
            double amp = fr < 737 ? 0 : fr < 747 ? 0.05 : fr < 755 ? 0.025 : fr >= 794 && fr < 851 ? 0.01 : 0;
            look = rig.look().add(creep).add(shake(fr, 737, SPEED_FROM, amp * k, r));
            fov = rig.lens();
            keep = SOLID;
            if (fr >= SPEED_FROM && !in.preview()) {
                Rig battle = battleRig(mc, partial);
                if (battle != null) {
                    double w = ease((fr - SPEED_FROM) / (END - SPEED_FROM));
                    cam = cam.lerp(battle.cam, w);
                    look = look.lerp(battle.look, w);
                    fov = Mth.lerp(w, fov, battleLens());
                    shot = 9;
                }
            }
        }
        Vec3 wanted = cam;
        if (keep == CLEAR) cam = clear(mc, look, cam);
        if (keep != NONE) cam = outOfBlocks(mc, cam, look);
        lens = fov;
        double at = o >= 0 ? o : fr;
        if (shot != lastShot || at - lastLog >= 60) {
            boolean cut = shot != lastShot;
            lastShot = shot;
            lastLog = at;
            String inside = solidAt(mc, cam), wantedIn = solidAt(mc, wanted);
            RaidDenPlus.LOGGER.debug("Raid intro {} {} at frame {}: camera {} (wanted {}{}), looking at {}, lens {}, in a block: {}; boss {} high, line {}, player {}",
                    cut ? "shot" : "  still shot", shot, Math.round(at), fmt(cam), fmt(wanted), wantedIn != null ? ", in " + wantedIn : "", fmt(look),
                    String.format(Locale.ROOT, "%.1f", fov), inside == null ? "no" : "YES (" + inside + ")",
                    String.format(Locale.ROOT, "%.2f", h), fmt(line), fmt(mc.player.position()));
        }
        if (before == null && mc.options.getCameraType().isFirstPerson()) {
            before = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        return toView(cam, look);
    }

    static View toView(Vec3 cam, Vec3 look) {
        Vec3 d = look.subtract(cam);
        float yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
        return new View(cam, yaw, pitch);
    }

    /** The game's camera shake: the look stepped every two frames left, down, right, up by amp (blocks). */
    static Vec3 shake(double fr, double from, double to, double amp, Vec3 r) {
        if (fr < from || fr >= to || amp <= 0) return Vec3.ZERO;
        int step = (int) ((fr - from) / 2) % 4;
        double x = step == 0 ? -1 : step == 2 ? 1 : 0, y = step == 1 ? -1 : step == 3 ? 1 : 0;
        return r.scale(x * amp).add(0, y * amp, 0);
    }

    private static double unit(double u) {
        return Math.max(0, Math.min(1, u));
    }

    /** The Pokémon as drawn: its form's hitbox at its scale (Raid Dens blows the entity's own box up for clicking). */
    public static double drawnHeight(@Nullable Entity e) {
        if (!(e instanceof PokemonEntity p)) return e == null ? 2 : e.getBbHeight();
        Pokemon mon = p.getPokemon();
        return mon.getForm().getHitbox().height() * mon.getForm().getBaseScale() * mon.getScaleModifier();
    }

    static double drawnWidth(@Nullable Entity e) {
        if (!(e instanceof PokemonEntity p)) return e == null ? 1.5 : e.getBbWidth();
        Pokemon mon = p.getPokemon();
        return mon.getForm().getHitbox().width() * mon.getForm().getBaseScale() * mon.getScaleModifier();
    }

    private static String fmt(Vec3 v) {
        return String.format(Locale.ROOT, "(%.1f %.1f %.1f)", v.x, v.y, v.z);
    }

    /** The camera pulled in front of the first block between what it looks at and it. */
    private static Vec3 clear(Minecraft mc, Vec3 look, Vec3 cam) {
        BlockHitResult hit = mc.level.clip(new ClipContext(look, cam, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return cam;
        Vec3 back = cam.subtract(look);
        double len = back.length();
        double keep = Math.max(0.8, hit.getLocation().distanceTo(look) - 0.35);
        return len < 1e-6 ? cam : look.add(back.scale(keep / len));
    }

    private static double ease(double u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * (3 - 2 * u);
    }

    // ---- the battle's camera ----

    /**
     * Whether the raid battle camera is on: this client's own battle in one of our dens, with nothing else holding the camera (the
     * intro, a film). The camera is Scarlet and Violet's raid camera: wide and low, the player's own Pokémon nearest at the left (its
     * feet FEET_U across and FEET_V down, its height on screen from headV), the boss two thirds across on its plinth (BOSS_U, bossV),
     * the horizon about three quarters down, the player's trainer out of shot and the allies small at the left and one right of the
     * boss (their places: SvRaidIntro.pokemonSpot). It is solved each time the inputs change (battleSolve) and drifts slowly as the
     * game's does; the look is held meanwhile (look.mixin.LookLockMixin).
     */
    public static boolean battleCamOn() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || SvRaidDensClient.type() == null || active()) return false;
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        // knocked out and waiting to get back up: the camera stays as it was (no battle of Cobblemon's is on just then)
        if (battle == null ? !SvRaidHudClient.betweenBattles() : battle.getSpectating() || battle.getParticipatingActor(mc.player.getUUID()) == null) return false;
        return CutsceneHud.film() == null;
    }

    /** Scarlet and Violet's Tera Raid Battle theme and the rewards screen's music (battle.RaidMusic loops them). */
    public static final ResourceLocation MUSIC = RaidDenPlus.id("battle.sv_raid"), MAX_MUSIC = RaidDenPlus.id("battle.max_raid"), RESULT_MUSIC = RaidDenPlus.id("battle.sv_raid_result");
    /** Sword's music after a Max Raid: the boss beaten (Play_bgm_or_vs_vs02_get, for the catch) and caught (Play_bgm_or_wn_win01_get),
     *  each an intro then a loop. */
    public static final ResourceLocation MAX_GET_MUSIC = RaidDenPlus.id("battle.max_raid_get"), MAX_WIN_MUSIC = RaidDenPlus.id("battle.max_raid_win");

    /** The theme of the raid in the den the player's in: Scarlet's Tera Raid Battle, or Sword's Max Raid Battle. */
    public static ResourceLocation music() {
        return SvRaidDensClient.max() ? MAX_MUSIC : MUSIC;
    }

    /** A Max raid's own sound from Sword (sounds/max_raid), for this player. */
    public static void maxSfx(String name) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                SoundEvent.createVariableRangeEvent(RaidDenPlus.id("max_raid." + name)), 1f));
    }

    /** One of the raid's own sounds from the game (sounds/sv_raid), for this player. */
    public static void sfx(String name) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                SoundEvent.createVariableRangeEvent(RaidDenPlus.id("sv_raid." + name)), 1f));
    }

    /** battle.mixin.BattleMusicKeepMixin: the raid's battle keeps the raid theme the intro started (Raid Dens asks for its own). */
    public static boolean keepsTheme() {
        return SvRaidDensClient.type() != null && (RaidMusic.keeps(MUSIC) || RaidMusic.keeps(MAX_MUSIC));
    }

    private static String ownLog = "";

    /** This player's own Pokémon out in the raid battle (theirs, battling, nearest), or null (fainted, getting back up). */
    static @Nullable PokemonEntity ownPokemon(Minecraft mc) {
        PokemonEntity best = null;
        for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, mc.player.getBoundingBox().inflate(20, 6, 20))) {
            if (!mc.player.getUUID().equals(e.getOwnerUUID()) || !e.isBattling() || e.isRemoved()) continue;
            if (best == null || e.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) best = e;
        }
        String key = best == null ? "none" : best.getStringUUID();
        if (!key.equals(ownLog)) {
            ownLog = key;
            RaidDenPlus.LOGGER.debug("Raid battle camera: own Pokémon {}", best == null ? "none" : best.getPokemon().getSpecies().getName());
        }
        return best;
    }

    /** The battle camera's lens (degrees), from the game's raid frames: a 2 m Tyranitar is 0.23 of the screen from about 12 m. */
    static final double BATTLE_LENS = 40;
    /** A Max raid's: wider, for giants (maxRow). */
    private static final double MAX_LENS = 50;

    private static double battleLens() {
        if (RaidCamClient.lens() > 0) return RaidCamClient.lens();
        if (SvRaidDensClient.max() && MaxWaitCams.lens() > 0) return MaxWaitCams.lens();
        return SvRaidDensClient.max() ? MAX_LENS : BATTLE_LENS;
    }
    /** The game's screen marks (fractions across and down): the boss's feet, the own Pokémon's feet. */
    static final double BOSS_U = 0.72, FEET_U = 0.27, FEET_V = 0.845;
    /** The camera stays this far over the own Pokémon's feet (blocks); the head mark's weight (the layout matters more than the size). */
    static final double CAM_LOW = 1.2, HEAD_WEIGHT = 0.6;
    /** Hard limits on the battle camera: at least CAM_LOW over the floor (the game's raid camera stands about the trainers' chest
     *  height), looking between PITCH_UP up and PITCH_DOWN down (radians; + is down). Clamped on every step so no term can trade them
     *  away; a big own Pokémon moves the camera back or sideways instead. */
    static final double PITCH_UP = Math.toRadians(-3), PITCH_DOWN = Math.toRadians(8);

    static void limit(double[] q) {
        q[1] = Math.max(CAM_LOW, q[1]);
        q[4] = Math.max(PITCH_UP, Math.min(PITCH_DOWN, q[4]));
    }

    /** The boss's feet down the screen for its plinth's height over the own Pokémon's feet (blocks): the game's 0.79 for its 0.8 m
     *  plinth, higher up the screen for a taller one so the camera needn't go under the floor. */
    static double bossV(double rise) {
        return Math.max(0.6, Math.min(0.8, 0.75 - 0.09 * (rise - 1)));
    }

    /** The own Pokémon's head down the screen for its drawn height (blocks): its height on screen from the game's raids. */
    static double headV(double ph) {
        double m = ph / 1.167;
        // a big one at most OWN_MAX_H of the height, so it doesn't wall off the left of the screen
        return FEET_V - Math.max(0.15, Math.min(OWN_MAX_H - 0.02, 0.22 + 0.145 * (m - 0.6)));
    }

    private static double[] solved;
    private static String solvedFor = "";
    private static boolean battleLens;

    /** What battleSolve's answer depends on, rounded: the same key, the same camera. */
    private static String solveKey(double ph, double gap, double rise, double aspect, double[][] allies, double bossTop, double bossW) {
        StringBuilder key = new StringBuilder(Math.round(ph * 20) + "/" + Math.round(gap * 4) + "/" + Math.round(rise * 10) + "/" + Math.round(aspect * 20)
                + "/" + Math.round(bossTop * 4) + "/" + Math.round(bossW * 4));
        for (double[] a : allies) key.append('/').append(Math.round(a[0] * 2)).append(',').append(Math.round(a[1] * 2)).append(',').append(Math.round(a[2] * 4));
        return key.toString();
    }

    /** The camera (blocks right of, above and behind the Pokémon's feet, and the look's turn and drop in radians) that puts the marks
     *  where they are, for this Pokémon height ph, the boss gap blocks ahead and rise blocks higher, at BATTLE_LENS: Gauss-Newton from a
     *  start behind it, kept while nothing changes. */
    static double[] battleSolve(double ph, double gap, double rise, double aspect, double[][] allies, double bossTop, double bossW) {
        String key = solveKey(ph, gap, rise, aspect, allies, bossTop, bossW);
        if (key.equals(solvedFor) && solved != null) return solved;
        double[] q = {0.6 + 0.3 * ph, Math.max(CAM_LOW, 0.4 + 0.3 * ph), 3 + 2 * ph, 0, 0};
        limit(q);
        // looking at a point between the Pokémon and the boss
        q[3] = Math.atan2(-q[0] * 0.5, -(-gap * 0.5 - q[2]));
        double[] best = q.clone();
        double bestErr = err(residuals(q, ph, gap, rise, aspect));
        for (int it = 0; it < 60 && bestErr > 1e-12; it++) {
            double[] r0 = residuals(q, ph, gap, rise, aspect);
            double[][] jac = new double[5][5];
            for (int j = 0; j < 5; j++) {
                double[] dq = q.clone();
                double h = 1e-5;
                dq[j] += h;
                double[] r1 = residuals(dq, ph, gap, rise, aspect);
                for (int i = 0; i < 5; i++) jac[i][j] = (r1[i] - r0[i]) / h;
            }
            double[] step = solve5(jac, r0);
            if (step == null) break;
            double scale = 1;
            double[] next = null;
            for (int tries = 0; tries < 10; tries++, scale *= 0.5) {
                double[] cand = q.clone();
                for (int j = 0; j < 5; j++) cand[j] -= step[j] * scale;
                limit(cand);
                if (err(residuals(cand, ph, gap, rise, aspect)) < err(r0)) {
                    next = cand;
                    break;
                }
            }
            if (next == null) break;
            q = next;
            double e = err(residuals(q, ph, gap, rise, aspect));
            if (e < bestErr) {
                bestErr = e;
                best = q.clone();
            }
        }
        // from the marks' camera and from cameras swung round the own Pokémon and pulled back (one start can get stuck with a helper's
        // Pokémon by the lens), the lowest error kept, never looking steeply down or up, and never one that leaves the boss out of the
        // frame while another has it (bossInFrame)
        double[] start = best, framedBest = null, outBest = null;
        double framedErr = Double.MAX_VALUE, outErr = Double.MAX_VALUE;
        int tried = 0, bossOut = 0;
        for (double swing : START_SWINGS) {
            for (double back : START_BACKS) {
                double c = Math.cos(swing), sn = Math.sin(swing);
                double[] st = {(start[0] * c - start[2] * sn) * back, start[1] * back, (start[0] * sn + start[2] * c) * back, start[3] + swing, start[4]};
                limit(st);
                double[] cand = keepInFrame(st, ph, gap, rise, aspect, allies, bossTop, bossW);
                if (Math.abs(cand[4]) > MAX_PITCH) continue;
                tried++;
                // the own Pokémon framed first: a start leaving it cut by the frame only wins when none frames it
                double ce = err(framed(cand, ph, gap, rise, aspect, allies, bossTop, bossW)) + (err(ownWalls(cand, ph, aspect)) > 1e-5 ? 1e6 : 0);
                if (!bossInFrame(cand, ph, gap, rise, bossTop, aspect)) {
                    bossOut++;
                    if (ce < outErr - 1e-9) {
                        outErr = ce;
                        outBest = cand;
                    }
                    continue;
                }
                if (ce < framedErr - 1e-9) {
                    framedErr = ce;
                    framedBest = cand;
                }
            }
        }
        if (bossOut > 0) RaidDenPlus.LOGGER.debug("Raid battle camera: {} of {} starts left the boss out of the frame ({}): not used",
                bossOut, tried, framedBest != null ? "another has it" : "none has it");
        if (framedBest == null) framedBest = outBest;
        best = framedBest != null ? framedBest : keepInFrame(best, ph, gap, rise, aspect, allies, bossTop, bossW);
        if (!bossInFrame(best, ph, gap, rise, bossTop, aspect)) {
            // the last resort: where it stands, turned onto the boss (BOSS_U across)
            double was = project(best, 0, rise + (bossTop - rise) * 0.3, -gap, aspect)[0];
            best = aimAtBoss(best, gap, aspect);
            RaidDenPlus.LOGGER.debug("Raid battle camera: no solution had the boss in the frame (its middle {} across, {} ahead), turned onto it: look {} degrees",
                    String.format(Locale.ROOT, "%.2f", was), String.format(Locale.ROOT, "%.1f", depth(best, 0, rise, -gap)),
                    String.format(Locale.ROOT, "%.1f", Math.toDegrees(best[3])));
        }
        solved = best;
        solvedFor = key;
        return best;
    }

    /** The allies' Pokémon kept in the frame (0.07 to 0.93 across and down) and the boss's crowned top under the frame's top, as in
     *  the game (the allies small at the left and one right of the boss, the boss whole): Levenberg-Marquardt from the marks' camera,
     *  the marks still weighed in, the frame's edges only where crossed. allies: x right, z back of the own Pokémon's feet, height
     *  (blocks). */
    static double[] keepInFrame(double[] q, double ph, double gap, double rise, double aspect, double[][] allies, double bossTop, double bossW) {
        double lam = 1e-3;
        double e = err(framed(q, ph, gap, rise, aspect, allies, bossTop, bossW));
        for (int it = 0; it < 120 && e > 1e-12; it++) {
            double[] r0 = framed(q, ph, gap, rise, aspect, allies, bossTop, bossW);
            int n = r0.length;
            double[][] jac = new double[n][5];
            for (int j = 0; j < 5; j++) {
                double[] dq = q.clone();
                dq[j] += 1e-5;
                double[] r1 = framed(dq, ph, gap, rise, aspect, allies, bossTop, bossW);
                for (int i = 0; i < n; i++) jac[i][j] = (r1[i] - r0[i]) / 1e-5;
            }
            double[][] a = new double[5][5];
            double[] g = new double[5];
            for (int x = 0; x < 5; x++) {
                for (int y = 0; y < 5; y++) for (int i = 0; i < n; i++) a[x][y] += jac[i][x] * jac[i][y];
                for (int i = 0; i < n; i++) g[x] += jac[i][x] * r0[i];
            }
            boolean better = false;
            for (int tries = 0; tries < 12; tries++, lam *= 10) {
                double[][] m = new double[5][5];
                for (int x = 0; x < 5; x++) {
                    System.arraycopy(a[x], 0, m[x], 0, 5);
                    m[x][x] += lam * Math.max(1e-9, a[x][x]);
                }
                double[] step = solve5(m, g);
                if (step == null) continue;
                double[] cand = q.clone();
                for (int j = 0; j < 5; j++) cand[j] -= step[j];
                limit(cand);
                double ce = err(framed(cand, ph, gap, rise, aspect, allies, bossTop, bossW));
                if (ce < e) {
                    q = cand;
                    e = ce;
                    lam *= 0.3;
                    better = true;
                    break;
                }
            }
            if (!better) break;
        }
        return q;
    }

    /**
     * Whether camera q has the boss in its frame, looking over the own Pokémon (ph high) at it: the boss's middle (30% up from its feet
     * to its crowned top) at least BOSS_NEAR ahead, between FRAME_EDGE and 1 - FRAME_EDGE across, and the own Pokémon's middle no
     * further off than OWN_NEARER of the boss's (not a side-on view of the two, nor one from between them). battleSolve never keeps a
     * camera without it while another has it. A raider on the left of the arc (orders 1 and 3) has the next raider's Pokémon to the
     * right of their own, where this camera stands, and a start swung the other way can end up in front of their Pokémon looking back
     * at the allies: it meets the own Pokémon's walls (ownWalls), whose weight outweighs the boss's band, so without this test it wins.
     * When no start has the boss, battleSolve turns the least bad one onto it (aimAtBoss).
     */
    static boolean bossInFrame(double[] q, double ph, double gap, double rise, double bossTop, double aspect) {
        double mid = rise + (bossTop - rise) * 0.3, d = depth(q, 0, mid, -gap);
        if (d < BOSS_NEAR || depth(q, 0, ph * 0.5, 0) > OWN_NEARER * d) return false;
        double u = project(q, 0, mid, -gap, aspect)[0];
        return u >= FRAME_EDGE && u <= 1 - FRAME_EDGE;
    }

    /** The boss at least this far in front of the camera (blocks) to count as in its frame; the own Pokémon at most this share of the
     *  boss's distance from it (0.4 to 0.7 in the game's shots). */
    static final double BOSS_NEAR = 1.0, OWN_NEARER = 0.8;

    /** Camera q turned where it stands so the boss is BOSS_U across (its pitch kept). */
    static double[] aimAtBoss(double[] q, double gap, double aspect) {
        double[] a = q.clone();
        double t = Math.tan(Math.toRadians(BATTLE_LENS) / 2);
        // the boss (0, -gap) seen from (q[0], q[2]): the turn that faces it, less the turn that puts it BOSS_U across
        a[3] = Math.atan2(-q[0], gap + q[2]) - Math.atan((BOSS_U - 0.5) * 2 * t * aspect);
        return a;
    }

    static final double FRAME_EDGE = 0.07, FRAME_TOP = 0.06, FRAME_WEIGHT = 1.5;
    /** The player's own trainer's width (blocks) and how far past the frame's side it is kept (fractions of the width). */
    static final double OWN_TRAINER_W = 0.8, OWN_TRAINER_MARGIN = 0.03, OWN_TRAINER_WEIGHT = 5;
    /** The boss's share of the frame's height (floor to crown top) and its weight, the own Pokémon's height mark softened against
     *  it, and the crowned top over the boss's feet in its heights (with the crown at RAID_CROWN). Solved for the marks alone, the
     *  crowned boss fills most of the height; the game's is 0.30-0.40 of it with its plinth, the den all round it. */
    static final double BOSS_SHARE_WEIGHT = 1.6, HEAD_SOFT = 0.7, CROWN_TOP = 1.6;

    /** The boss's share of the frame's height for its height on screen in blocks (floor to crowned top): 0.35 for 5 blocks (a 2.5
     *  block boss on a 1 block plinth), less for a small one, more for a big one. */
    static double bossShare(double total) {
        return Math.max(0.24, Math.min(0.48, 0.35 * Math.sqrt(total / 5.0)));
    }

    /** Weights: an ally's screen box over the boss's (nearer than it), and an ally's height on screen past ALLY_CAP of the own
     *  Pokémon's, so a helper's Pokémon by the camera can't fill the frame and hide the boss. */
    static final double OCCLUDE_WEIGHT = 6, ALLY_CAP = 0.6, ALLY_MAX_H = 0.3, ALLY_CAP_WEIGHT = 2, ALLY_FAR_WEIGHT = 2;
    /** keepInFrame's starts: swung round the own Pokémon (radians) and pulled back; a result looking down or up past MAX_PITCH is dropped. */
    static final double[] START_SWINGS = {0, 0.35, -0.35, 0.7, -0.7}, START_BACKS = {0.7, 1, 1.4};
    static final double MAX_PITCH = 0.35;

    /** The solver's priorities: the own Pokémon whole and big at the left first (OWN_MARK_WEIGHT on its marks, OWN_IN_WEIGHT walls:
     *  its box inside the frame, its middle OWN_BAND across), the boss BOSS_BAND across next, then the boss unblocked, the own trainer
     *  out of shot, the allies' size. */
    static final double OWN_MARK_WEIGHT = 2.5, OWN_IN_WEIGHT = 10, BOSS_BAND_WEIGHT = 8, OWN_MAX_H = 0.5;
    /** The own Pokémon's middle stays left of the battle log, which starts a third of the way across. */
    static final double[] OWN_BAND = {0.18, 0.29}, BOSS_BAND = {0.62, 0.78};

    /** The own Pokémon's box past the frame (left, right, top, bottom) and its middle outside OWN_BAND across: 0 each when framed. */
    static double[] ownWalls(double[] q, double ph, double aspect) {
        double d = Math.max(0.3, depth(q, 0, ph * 0.5, 0)), t2 = 2 * Math.tan(Math.toRadians(BATTLE_LENS) / 2) * aspect;
        double half = 0.5 * Math.max(0.8, ph * 0.8) / d / t2, u = project(q, 0, ph * 0.5, 0, aspect)[0];
        double top = project(q, 0, ph, 0, aspect)[1], foot = project(q, 0, 0, 0, aspect)[1];
        if (depth(q, 0, ph * 0.5, 0) < 0.3) return new double[]{1, 1, 1, 1, 1, 1};
        return new double[]{Math.min(0, u - half - 0.02), Math.max(0, u + half - 0.98), Math.min(0, top - 0.05), Math.max(0, foot - 0.97),
                Math.min(0, u - OWN_BAND[0]) + Math.max(0, u - OWN_BAND[1]), Math.max(0, (foot - top) - OWN_MAX_H)};
    }

    private static double[] framed(double[] q, double ph, double gap, double rise, double aspect, double[][] allies, double bossTop, double bossW) {
        double[] marks = residuals(q, ph, gap, rise, aspect);
        marks[4] *= HEAD_SOFT;
        for (int m = 2; m <= 4; m++) marks[m] *= OWN_MARK_WEIGHT;
        double[] walls = ownWalls(q, ph, aspect);
        int per = 6, extra = walls.length + 1, base0 = marks.length + 2 + extra;
        double[] out = Arrays.copyOf(marks, base0 + per * allies.length);
        for (int w = 0; w < walls.length; w++) out[marks.length + 2 + w] = OWN_IN_WEIGHT * walls[w];
        double bossTopV = project(q, 0, bossTop, -gap, aspect)[1], bossFootV = project(q, 0, 0, -gap, aspect)[1];
        out[marks.length] = FRAME_WEIGHT * Math.min(0, bossTopV - FRAME_TOP);
        out[marks.length + 1] = BOSS_SHARE_WEIGHT * ((bossFootV - bossTopV) - bossShare(bossTop));
        double ownU = project(q, 0, ph * 0.5, 0, aspect)[0], ownDepth = depth(q, 0, ph * 0.5, 0);
        double ownH = project(q, 0, 0, 0, aspect)[1] - project(q, 0, ph, 0, aspect)[1];
        double bossMid = rise + (bossTop - rise) * 0.3, bossDepth = depth(q, 0, bossMid, -gap);
        double bossU = project(q, 0, bossMid, -gap, aspect)[0], t2 = 2 * Math.tan(Math.toRadians(BATTLE_LENS) / 2) * aspect;
        double bossHalf = 0.5 * bossW / Math.max(0.3, bossDepth) / t2;
        out[marks.length + 2 + walls.length] = BOSS_BAND_WEIGHT * (Math.min(0, bossU - BOSS_BAND[0]) + Math.max(0, bossU - BOSS_BAND[1]));
        for (int i = 0; i < allies.length; i++) {
            int base = base0 + per * i;
            double x = allies[i][0], z = allies[i][1], h = allies[i][2];
            double kind = allies[i].length > 3 ? allies[i][3] : 0;
            double[] at = project(q, x, h * 0.5, z, aspect);
            double d = depth(q, x, h * 0.5, z);
            double w = allies[i].length > 4 ? allies[i][4] : kind > 0 ? 0.7 : Math.max(0.8, h * 0.8);
            double half = 0.5 * w / Math.max(0.3, d) / t2;
            double footV = project(q, x, 0, z, aspect)[1], topV = project(q, x, h, z, aspect)[1];
            if (kind > 1.5) {
                // the player's own trainer: behind the camera, or past the frame's side with a margin
                if (d > 0.3) {
                    double th = 0.5 * OWN_TRAINER_W / d / t2;
                    double inLeft = at[0] + th + OWN_TRAINER_MARGIN, inRight = 1 + OWN_TRAINER_MARGIN - (at[0] - th);
                    if (inLeft > 0 && inRight > 0) out[base + 2] = OWN_TRAINER_WEIGHT * Math.min(inLeft, inRight);
                }
                continue;
            }
            // never over the boss: its screen box (width and height at its distance) against the boss's, when nearer
            if (d > 0.3 && d < bossDepth) {
                double ou = Math.min(at[0] + half, bossU + bossHalf) - Math.max(at[0] - half, bossU - bossHalf);
                double ov = Math.min(footV, bossFootV) - Math.max(topV, bossTopV);
                if (ou > 0 && ov > 0) out[base + 2] = OCCLUDE_WEIGHT * (Math.min(ou, ov) + 0.02);
            }
            if (kind > 0) continue;   // other trainers: only that
            out[base] = FRAME_WEIGHT * (Math.min(0, at[0] - FRAME_EDGE) + Math.max(0, at[0] - (1 - FRAME_EDGE)));
            out[base + 1] = FRAME_WEIGHT * (Math.min(0, at[1] - FRAME_EDGE) + Math.max(0, at[1] - (1 - FRAME_EDGE)));
            // nor hidden behind the own Pokémon
            if (d > ownDepth) {
                double need = 0.5 * Math.max(0.8, ph * 0.8) / ownDepth / t2 + half;
                out[base + 3] = 0.6 * FRAME_WEIGHT * Math.max(0, need - Math.abs(at[0] - ownU));
            }
            // and never big: on screen at most the larger of ALLY_CAP of the own Pokémon's height and ALLY_MAX_H of the frame's
            // (nothing by the camera dominating), and further off than the own Pokémon
            if (d > 0.3) out[base + 4] = ALLY_CAP_WEIGHT * Math.max(0, (footV - topV) - Math.max(ALLY_CAP * ownH, ALLY_MAX_H));
            else out[base + 4] = ALLY_CAP_WEIGHT * 1.0;
            out[base + 5] = ALLY_FAR_WEIGHT * Math.max(0, ownDepth - d) / Math.max(0.5, ownDepth);
        }
        return out;
    }

    private static double err(double[] r) {
        double s = 0;
        for (double v : r) s += v * v;
        return s;
    }

    /** The marks' misses for camera q (in the Pokémon's frame: x right, y up, z back from the boss). */
    static double[] residuals(double[] q, double ph, double gap, double rise, double aspect) {
        double[] boss = project(q, 0, rise, -gap, aspect), feet = project(q, 0, 0, 0, aspect), head = project(q, 0, ph, 0, aspect);
        return new double[]{boss[0] - BOSS_U, boss[1] - bossV(rise), feet[0] - FEET_U, feet[1] - FEET_V, HEAD_WEIGHT * (head[1] - headV(ph))};
    }

    /** How far in front of camera q a point is (along its look). */
    static double depth(double[] q, double x, double y, double z) {
        double yaw = q[3], pitch = q[4];
        return (x - q[0]) * Math.sin(yaw) * Math.cos(pitch) - (y - q[1]) * Math.sin(pitch) - (z - q[2]) * Math.cos(yaw) * Math.cos(pitch);
    }

    static double[] project(double[] q, double x, double y, double z, double aspect) {
        double yaw = q[3], pitch = q[4];
        double fx = Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = -Math.cos(yaw) * Math.cos(pitch);
        double rx = Math.cos(yaw), rz = Math.sin(yaw);
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        double dx = x - q[0], dy = y - q[1], dz = z - q[2];
        double depth = Math.max(1e-3, dx * fx + dy * fy + dz * fz);
        double t = Math.tan(Math.toRadians(BATTLE_LENS) / 2);
        return new double[]{0.5 + (dx * rx + dz * rz) / depth / (2 * t * aspect), 0.5 - (dx * ux + dy * uy + dz * uz) / depth / (2 * t)};
    }

    private static double @Nullable [] solve5(double[][] a, double[] b) {
        int n = 5;
        double[][] m = new double[n][n + 1];
        for (int i = 0; i < n; i++) {
            System.arraycopy(a[i], 0, m[i], 0, n);
            m[i][n] = b[i];
        }
        for (int c = 0; c < n; c++) {
            int piv = c;
            for (int i = c + 1; i < n; i++) if (Math.abs(m[i][c]) > Math.abs(m[piv][c])) piv = i;
            if (Math.abs(m[piv][c]) < 1e-12) return null;
            double[] tmp = m[c];
            m[c] = m[piv];
            m[piv] = tmp;
            for (int i = 0; i < n; i++) {
                if (i == c) continue;
                double kk = m[i][c] / m[c][c];
                for (int j = c; j <= n; j++) m[i][j] -= kk * m[c][j];
            }
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) x[i] = m[i][n] / m[i][i];
        return x;
    }

    /** The battle camera's place and look (world), or null with no boss. */
    private record Rig(Vec3 cam, Vec3 look) {
    }

    private static @Nullable Rig lastRig;
    /** The last intro's direction from the line to the boss and its scale (the battle's arc: SvRaidIntro.pokemonSpot); our dens face
     *  the players north to the boss. */
    private static Vec3 arcForward = new Vec3(0, 0, -1);
    private static double arcK = 14 / 12.0;
    /** How much further out the line and the arc are (SvRaidIntro.apart: a Max den's). */
    private static double apart;
    private static String rigLogged = "";

    /** The battle camera is set once and stays, so a Pokémon or trainer walking about doesn't make it cut. It keeps to the spots the own
     *  Pokémon and the boss stood on until one has been MOVED blocks away for STAY, or anything else has changed and stayed so for
     *  STAY, then eases there over EASE. It follows freely for the first SETTLE of a new Pokémon of the player's (it's still being put
     *  in place). Seconds. */
    private static final double MOVED = 0.75, STAY = 1, EASE = 0.8, SETTLE = 1.5;
    private static @Nullable Vec3 ownSpot, bossSpot;
    private static int ownId;
    private static long rigAt, ownSince, awaySince, changeAt, easeAt;
    private static double @Nullable [] row;
    private static String rowKey = "", changeKey = "";
    private static @Nullable Rig easeFrom;

    /** An ally's Pokémon as last seen: its position, height and width. */
    private record Ally(Vec3 at, double h, double w) {
    }

    private static final Ally[] ALLIES = new Ally[SvRaidIntro.ARC_DEG.length];

    private static @Nullable Rig battleRig(Minecraft mc, float partial) {
        Vec3 spot = SvRaidDensClient.bossSpot();
        if (spot == null) return null;
        PokemonEntity boss = battleBoss(mc);
        if (boss != null) spot = boss.getPosition(partial);
        long clock = System.nanoTime();
        boolean cut = clock - rigAt > 1_000_000_000L;   // another battle, or back from another scene's camera
        rigAt = clock;
        if (cut) {
            ownSpot = null;
            row = null;
            easeFrom = null;
            Arrays.fill(ALLIES, null);
            MaxWaitCams.reset();
        }
        PokemonEntity own = ownPokemon(mc);
        if (own == null) {   // fainted or getting back up: leave the camera where it was
            RaidClearView.stay();
            return lastRig;
        }
        double t = (clock / 1e9) % 10_000;
        Vec3 p = own.getPosition(partial);
        boolean again = false;
        if (ownSpot == null || ownId != own.getId()) {
            again = true;
            ownId = own.getId();
            ownSince = clock;
        }
        boolean settling = clock - ownSince < SETTLE * 1e9;
        if (!again) {
            double far = settling ? 0.2 : MOVED;
            if (p.distanceTo(ownSpot) <= far && spot.distanceTo(bossSpot) <= far) awaySince = clock;
            again = settling ? awaySince != clock : clock - awaySince > STAY * 1e9;
        }
        if (again) {
            ownSpot = p;
            bossSpot = spot;
            awaySince = clock;
        }
        p = ownSpot;
        spot = bossSpot;
        double ph = Math.max(0.5, drawnHeight(own));
        Vec3 f = new Vec3(spot.x - p.x, 0, spot.z - p.z);
        double gap = f.length();
        f = gap < 1e-6 ? new Vec3(0, 0, -1) : f.scale(1 / gap);
        if (SvRaidDensClient.max()) {   // Sword's own raid cameras (MaxWaitCams); its shot below when none can be used
            Vec3[] sword = MaxWaitCams.rig(mc, spot, arcForward != null && arcForward.lengthSqr() > 0.5 ? arcForward : f, boss, own);
            if (sword != null) {
                lastRig = new Rig(sword[0], sword[1]);
                return lastRig;
            }
        }
        Vec3 r = new Vec3(-f.z, 0, f.x);
        double aspect = Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
        // the allies' Pokémon in the own one's frame (x right, z back, height), and the boss's top with Mega Showdown's crown (about
        // as tall again over the head). The allies may not be out yet, so the arc's other three places are used
        // (SvRaidIntro.pokemonSpot), each with the Pokémon standing there when there is one
        List<double[]> others = new ArrayList<>();
        Vec3 toLine = arcForward.scale(-1), right = new Vec3(-arcForward.z, 0, arcForward.x);
        double arcR = SvRaidIntro.ARC_R * arcK + apart;
        Vec3[] places = new Vec3[SvRaidIntro.ARC_DEG.length];
        int mine = 0;
        for (int o = 0; o < places.length; o++) {
            double a = Math.toRadians(SvRaidIntro.ARC_DEG[o]);
            places[o] = new Vec3(spot.x, p.y, spot.z).add(toLine.scale(arcR * Math.cos(a))).add(right.scale(arcR * Math.sin(a)));
            if (places[o].distanceToSqr(p.x, p.y, p.z) < places[mine].distanceToSqr(p.x, p.y, p.z)) mine = o;
        }
        for (int o = 0; o < places.length; o++) {
            if (o == mine) continue;
            double ah = 1.2, aw = 1.0, near = Double.MAX_VALUE;
            Vec3 at = places[o];
            // the nearest Pokémon to the base place (SvRaidIntro.pokemonSpot spreads big ones further round the arc)
            for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(places[o], places[o]).inflate(6, 4, 6))) {
                double dd = e.position().distanceToSqr(places[o]);
                if (e != own && !e.isRemoved() && (boss == null || e.getId() != boss.getId()) && dd < near) {
                    near = dd;
                    ah = Math.max(0.5, drawnHeight(e));
                    aw = Math.max(0.6, drawnWidth(e));
                    at = e.position();
                }
            }
            // a fainted one keeps its place until it is back, so the camera doesn't swing about
            if (near < Double.MAX_VALUE) ALLIES[o] = new Ally(at, ah, aw);
            else if (ALLIES[o] != null) {
                at = ALLIES[o].at;
                ah = ALLIES[o].h;
                aw = ALLIES[o].w;
            }
            Vec3 d = at.subtract(p);
            others.add(new double[]{Math.round((d.x * r.x + d.z * r.z) * 2) / 2.0, Math.round(-(d.x * f.x + d.z * f.z) * 2) / 2.0, ah, 0, aw});
        }
        // the trainers: the others (players, helpers) only kept off the boss (kind 1); the player's own framed out of the shot rather
        // than hidden (kind 2)
        for (Entity e : mc.level.getEntities((Entity) null, new AABB(spot, spot).inflate(24, 6, 24),
                e -> e instanceof Player || e instanceof HelperNpc)) {
            Vec3 d = e.position().subtract(p);
            others.add(new double[]{Math.round((d.x * r.x + d.z * r.z) * 2) / 2.0, Math.round(-(d.x * f.x + d.z * f.z) * 2) / 2.0, 1.8,
                    e == mc.player ? 2 : 1});
        }
        double bossH = boss != null ? Math.max(0.8, drawnHeight(boss)) : 2;
        double bossW = boss != null ? Math.max(1.0, drawnWidth(boss)) : 1.5;
        double[][] about = others.toArray(new double[0][]);
        double top = spot.y - p.y + bossH * CROWN_TOP;
        double giant = 0;
        if (SvRaidDensClient.max()) {   // the giants as they're drawn, with the clouds over them, in half blocks so it isn't solved over and over
            top = spot.y - p.y + Math.ceil((MaxGlow.highest(boss, bossH * 1.25) + bossH * 0.25) * 2) / 2;
            giant = ph < MAX_GIANT ? ph : Math.ceil((MaxGlow.highest(own, ph * 1.25) + ph * 0.15) / 2) * 2;
        }
        String key = solveKey(giant > 0 ? giant : ph, gap, spot.y - p.y, aspect, about, top, bossW);
        if (!key.equals(changeKey)) {
            changeKey = key;
            changeAt = clock;
        }
        if (row == null || again || !key.equals(rowKey) && (settling || clock - changeAt > STAY * 1e9)) {
            easeFrom = row == null ? null : lastRig;
            easeAt = clock;
            row = SvRaidDensClient.max() ? maxRow(giant, gap, top, aspect, people(mc, p, f, r)) : battleSolve(ph, gap, spot.y - p.y, aspect, about, top, bossW);
            rowKey = key;
        }
        // the game's idle drift: a slow sway and rise of a couple of percent, out of step
        double sway = 0.02 * Math.sin(t * 0.17), rise = 0.02 * Math.sin(t * 0.23 + 0.7);
        Vec3 cam = p.add(r.scale(row[0] * (1 + sway))).add(0, row[1] * (1 + rise), 0).add(f.scale(-row[2] * (1 - sway)));
        double yaw = row[3], pitch = row[4];
        Vec3 look = cam.add(r.scale(Math.sin(yaw) * Math.cos(pitch)).add(f.scale(Math.cos(yaw) * Math.cos(pitch))).add(0, -Math.sin(pitch), 0).scale(10));
        Vec3 wanted = cam;
        cam = outOfBlocks(mc, clear(mc, p.add(0, ph * 0.6, 0), cam), look);
        double in = (clock - easeAt) / 1e9 / EASE;
        if (easeFrom != null && in < 1) {
            cam = easeFrom.cam.lerp(cam, ease(in));
            look = easeFrom.look.lerp(look, ease(in));
        }
        if (!solvedFor.equals(rigLogged)) {
            rigLogged = solvedFor;
            String inside = solidAt(mc, cam);
            RaidDenPlus.LOGGER.debug("Raid battle camera at {} (wanted {}), looking at {}, lens {}, in a block: {}", fmt(cam), fmt(wanted), fmt(look),
                    SvRaidDensClient.max() ? MAX_LENS : BATTLE_LENS, inside == null ? "no" : "YES (" + inside + ")");
        }
        boolean max = SvRaidDensClient.max();
        RaidClearView.look(mc, List.of(new RaidClearView.Spot(cam, look.subtract(cam).normalize(), max ? MAX_LENS : BATTLE_LENS, !max)), false, spot, bossH, boss, own);
        lastRig = new Rig(cam, look);
        return lastRig;
    }

    /** A Max raid's battle shot, after Sword's: low, behind and to the right of the player's Pokémon, which stands at the left, the giant
     *  whole by the middle with the clouds over its head under the HP bar, and a Dynamaxed Pokémon of the player's whole too. The
     *  distance follows the boss's height so its head and clouds aren't cut by the frame, and the camera is far enough to the right
     *  that the player's trainer (some 7 blocks behind their Pokémon) isn't in the shot. ph: the own one's height, top: the boss's with
     *  the clouds. Returns right, up, back, yaw, pitch, as battleSolve. */
    private static double[] maxRow(double ph, double gap, double top, double aspect, List<double[]> people) {
        double tan = Math.tan(Math.toRadians(MAX_LENS / 2)), up = 1.6, w = 2 * tan * aspect;
        // as far from the boss as makes it and its clouds MAX_BOSS of the screen's height, and from the own one, MAX_OWN at most
        double far = Math.max(15, top / (MAX_BOSS * 2 * tan)), near = Math.max(7, ph / (MAX_OWN * 2 * tan));
        double right = 8, back = 5, yaw = 0, away = far, best = Double.MAX_VALUE;
        // a giant of the player's, behind them (arena.DynamaxBehind): both giants in the shot, theirs nearer, from further off
        boolean giant = ph > MAX_GIANT;
        for (double d = far; d < far + (giant ? 22 : 10); d += 0.5) {
            for (double bk = -6; bk < Math.min(16, d - gap - 0.5); bk += 0.25) {
                double rt = Math.sqrt(d * d - (gap + bk) * (gap + bk));
                double turn = Math.atan2(rt, gap + bk) + Math.atan(((ph > MAX_GIANT ? 0.7 : MAX_BOSS_U) - 0.5) * w);   // the boss a little right of the middle
                double ownU = across(0, 0, rt, bk, turn, w), nearest = Math.hypot(rt, bk);
                double bad = Math.abs(ownU - (giant ? 0.27 : MAX_OWN_U)) + (d - far) * (giant ? 0.01 : 0.03) + Math.max(0, near - nearest) * 0.4;
                for (int i = 0; i < people.size(); i++) {
                    double[] q = people.get(i);
                    double u = across(q[0], q[1], rt, bk, turn, w), off = Math.hypot(q[0] - rt, q[1] - bk);
                    // the player's own trainer out of the shot (its arms too); nobody else in front of the own Pokémon, or near the lens
                    // (a giant of the player's stands behind them: they're in front of it)
                    if (i == 0) bad += giant ? 0 : u > -0.06 && u < 1.06 ? 1 + u : 0;
                    else if (off < 5 && u > -0.1 && u < 1.1) bad += 0.2 * (6 - off);
                    else if (off < nearest && Math.abs(u - ownU) < 0.07) bad += 0.3 - Math.abs(u - ownU);
                }
                if (bad < best) {
                    best = bad;
                    right = rt;
                    back = bk;
                    yaw = -turn;
                    away = d;
                }
            }
        }
        double pitch = Math.min(Math.atan(MAX_TOP * tan) - Math.atan2(top - up, away), Math.atan(MAX_OWN_TOP * tan) - Math.atan2(ph - up, Math.hypot(right, back)));
        pitch = Mth.clamp(pitch, Math.toRadians(-16), Math.toRadians(4));
        solvedFor = "max " + ph + " " + top + " " + gap;
        RaidDenPlus.LOGGER.debug("Raid battle camera for a Max raid: own {} high, boss {} with its clouds, {} ahead: {} right, {} up, {} back ({} from the boss), look {} / {} degrees",
                String.format(Locale.ROOT, "%.1f", ph), String.format(Locale.ROOT, "%.1f", top), String.format(Locale.ROOT, "%.1f", gap),
                String.format(Locale.ROOT, "%.2f", right), up, String.format(Locale.ROOT, "%.2f", back), String.format(Locale.ROOT, "%.1f", away),
                Math.round(Math.toDegrees(yaw)), Math.round(Math.toDegrees(pitch)));
        return new double[]{right, up, back, yaw, pitch};
    }

    /** Where x right and z back of the own Pokémon is across maxRow's screen (w: its width a block off), far off it when behind. */
    private static double across(double x, double z, double right, double back, double turn, double w) {
        double off = Math.atan2(right - x, back - z) - turn;
        while (off > Math.PI) off -= 2 * Math.PI;
        while (off < -Math.PI) off += 2 * Math.PI;
        return Math.abs(off) > 1.5 ? -9 : 0.5 - Math.tan(off) / w;
    }

    /** The trainers in the raid, right and back of the own Pokémon at p (f to the boss, r right): this player first. */
    private static List<double[]> people(Minecraft mc, Vec3 p, Vec3 f, Vec3 r) {
        List<double[]> out = new ArrayList<>();
        out.add(null);
        for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(24, 6, 24))) {
            if (e instanceof PokemonEntity || e instanceof ArmorStand) continue;
            Vec3 d = e.position().subtract(p);
            double[] at = {d.dot(r), -d.dot(f)};
            if (e == mc.player) out.set(0, at);
            else out.add(at);
        }
        if (out.get(0) == null) out.set(0, new double[]{mc.player.position().subtract(p).dot(r), -mc.player.position().subtract(p).dot(f)});
        return out;
    }

    /** maxRow's: the boss's share of the screen's height, the own Pokémon's at most; how far up the half over the middle their tops are
     *  (0.58 is 0.21 down the screen); the boss's and the own Pokémon's places across. */
    private static final double MAX_BOSS = 0.5, MAX_OWN = 0.62, MAX_TOP = 0.56, MAX_OWN_TOP = 0.8, MAX_BOSS_U = 0.59, MAX_OWN_U = 0.34;
    private static final double MAX_GIANT = 5;

    public static @Nullable View battleView(float partial) {
        if (!battleCamOn()) {
            ArenaCamera.raidBack("the battle's over, or something else has the camera");
            RaidCamClient.reset("the battle's over, or something else has the camera");
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        // a transformation's own shots for its length (Terastallization, Mega Evolution), then back here
        boolean shown = ArenaCamera.raidOn();
        ArenaCamera.View transform = ArenaCamera.raidView(battleBoss(mc));
        if (transform != null) {
            RaidCamClient.yieldTo("a transformation");
            battleLens = false;
            if (before == null && mc.options.getCameraType().isFirstPerson()) {
                before = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            return new View(transform.position(), transform.yaw(), transform.pitch());
        }
        if (shown) faceCamera(mc);   // the cut back: its Pokémon turned for the battle camera at once
        // whoever is acting in a Max raid, on every raider's client, as in Sword (RaidCamClient), until this player's move menu is up
        View act = RaidCamClient.view(mc, battleBoss(mc));
        if (act != null) {
            battleLens = true;
            if (before == null && mc.options.getCameraType().isFirstPerson()) {
                before = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            return act;
        }
        Rig rig = battleRig(mc, partial);
        if (rig == null) {
            battleLens = false;
            return null;
        }
        battleLens = true;
        if (before == null && mc.options.getCameraType().isFirstPerson()) {
            before = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        return toView(rig.cam, rig.look);
    }
}
