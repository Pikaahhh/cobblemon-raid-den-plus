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
import dev.raiddenplus.megafight.FormChangeFx;
import dev.raiddenplus.megafight.MegaDefeatClient;
import dev.raiddenplus.megafight.MegaDuelClient;
import dev.raiddenplus.megafight.MegaEntranceClient;
import dev.raiddenplus.megafight.MegaEvolveFx;
import dev.raiddenplus.megafight.RogueRim;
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

/** Client half of the Tera raid intro and the raid battle camera. */
public final class SvRaidIntroClient {
    public record View(Vec3 position, float yaw, float pitch) {
    }

    static final double EYE = 2;
    static final double FACE = 152;
    static final double ROAR = 332;
    static final double PULLED = 341;
    static final double DOLLY = 402;
    static final double POKES = 612;
    static final double FINAL = 722;
    static final double DROPPED = 740;
    static final double BOSS_BACK = 882;
    public static final int END_FRAME = 912;
    static final double END = END_FRAME;
    static final double SPEED_FROM = 852;
    static final double GO_FRAME = 500;
    static final double[] POKE_CUTS = {612, 640, 668, 694};
    private static final int[] POKE_ORDER = {3, 1, 0, 2};
    private static final int[][] DUEL_ORDER = {{0, 0, 0, 0}, {1, 1, 0, 0}, {1, 1, 0, 2}, POKE_ORDER};
    private static final double[][] DUEL_CUTS = {{612, 612, 612, 612}, {612, 612, 668, 668}, {612, 612, 648, 684}, POKE_CUTS};

    private static int[] order() {
        return MegaDuelClient.on() ? DUEL_ORDER[Math.min(MegaDuelClient.people(), 4) - 1] : POKE_ORDER;
    }

    private static double[] cuts() {
        return MegaDuelClient.on() ? DUEL_CUTS[Math.min(MegaDuelClient.people(), 4) - 1] : POKE_CUTS;
    }

    private static final double[] POKE_SIDE = {-1.0, -0.5, 0.5, 1.0};
    static final double EYE_DIST = 2.1;
    static final double POKE_DIST = 3.0;
    static final double LIFT = 1.0;
    static final double LINE_SCALE = 1.3;
    static final double LINE_RISE = 1.15;
    static final double LINE_NEAREST = 3.9;
    static final double SV_LINE = 12.0;
    static final double SIZE = 1.5;
    private static final double[] DOLLY_PATH = {2.488, 0.792, 10.031, -0.715, 0.076, 0.695, 2.487, 0.792, 10.028, -0.714, 0.076, 0.696,
            2.487, 0.792, 10.026, -0.713, 0.076, 0.697, 2.486, 0.792, 10.022, -0.712, 0.076, 0.698, 2.484, 0.792, 10.017, -0.711, 0.076,
            0.699, 2.483, 0.792, 10.012, -0.71, 0.076, 0.7, 2.481, 0.792, 10.006, -0.708, 0.076, 0.702, 2.479, 0.792, 9.999, -0.707, 0.076,
            0.704, 2.477, 0.792, 9.991, -0.705, 0.076, 0.705, 2.475, 0.792, 9.982, -0.703, 0.076, 0.707, 2.472, 0.792, 9.973, -0.701, 0.076,
            0.709, 2.469, 0.792, 9.962, -0.698, 0.076, 0.712, 2.465, 0.792, 9.95, -0.696, 0.076, 0.714, 2.462, 0.792, 9.938, -0.693, 0.076,
            0.717, 2.457, 0.792, 9.924, -0.69, 0.076, 0.72, 2.453, 0.792, 9.91, -0.687, 0.076, 0.723, 2.448, 0.792, 9.894, -0.684, 0.076,
            0.726, 2.442, 0.792, 9.877, -0.68, 0.076, 0.729, 2.436, 0.792, 9.859, -0.676, 0.076, 0.733, 2.429, 0.792, 9.84, -0.672, 0.076,
            0.736, 2.422, 0.792, 9.82, -0.668, 0.076, 0.74, 2.413, 0.792, 9.799, -0.663, 0.076, 0.744, 2.405, 0.792, 9.777, -0.658, 0.076,
            0.749, 2.395, 0.792, 9.753, -0.653, 0.076, 0.753, 2.385, 0.792, 9.728, -0.648, 0.076, 0.758, 2.373, 0.792, 9.702, -0.642, 0.076,
            0.763, 2.361, 0.792, 9.675, -0.636, 0.076, 0.768, 2.348, 0.792, 9.647, -0.629, 0.076, 0.773, 2.334, 0.792, 9.617, -0.623, 0.076,
            0.779, 2.318, 0.792, 9.586, -0.615, 0.076, 0.785, 2.259, 0.792, 9.491, -0.595, 0.076, 0.8, 2.114, 0.792, 9.273, -0.549, 0.076,
            0.832, 1.892, 0.792, 8.967, -0.482, 0.076, 0.873, 1.606, 0.792, 8.606, -0.4, 0.076, 0.913, 1.28, 0.792, 8.214, -0.313, 0.076,
            0.947, 0.954, 0.792, 7.802, -0.229, 0.076, 0.97, 0.693, 0.792, 7.364, -0.162, 0.076, 0.984, 0.504, 0.792, 6.834, -0.11, 0.076,
            0.991, 0.337, 0.792, 6.194, -0.068, 0.076, 0.995, 0.191, 0.792, 5.502, -0.036, 0.076, 0.996, 0.077, 0.792, 4.818, -0.014, 0.076,
            0.997, 0.011, 0.792, 4.201, -0.002, 0.076, 0.997, 0, 0.792, 3.697, 0, 0.076, 0.997};
    private static final double LOAD_WAIT = 14;
    private static final int SETTLE_TICKS = 10;

    private static @Nullable SvRaidIntro.Intro intro;
    private static long asked;
    private static long began = -1;
    private static int settled;
    private static final int DRAWN_CHUNKS = 5;
    private static final double DRAWN_WAIT = 8;
    private static long drawnFrom = -1;
    private static boolean drawnGaveUp;

    private static boolean drawn(Minecraft mc, Entity boss) {
        int cx = boss.getBlockX() >> 4;
        int cz = boss.getBlockZ() >> 4;
        for (int dx = -DRAWN_CHUNKS; dx <= DRAWN_CHUNKS; dx++) {
            for (int dz = -DRAWN_CHUNKS; dz <= DRAWN_CHUNKS; dz++) {
                if (dx * dx + dz * dz <= DRAWN_CHUNKS * DRAWN_CHUNKS && !mc.level.hasChunk(cx + dx, cz + dz)) return false;
            }
        }
        return mc.levelRenderer.hasRenderedAllSections();
    }

    private static boolean sentGo, sentBreak, sentLine, sentPokes, sentReady, done;
    private static @Nullable CameraType before;
    private static @Nullable Screen heldScreen;
    private static @Nullable Screen pendingScreen;
    private static int pendingTries;
    private static double lens = -1;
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
            RaidDenPlus.LOGGER.debug("Raid intro requested: boss {}, music {}, frames {} to {}{}", payload.boss(), payload.music(),
                    payload.from(), payload.to(), payload.preview() ? " (dev preview)" : "");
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
        CutsceneFov.register("sv raid intro", CutsceneFov.ORDER_OTHER - 5, game -> active() && lens > 0 ? lens : CutsceneFov.OFF);
        CutsceneFov.register("sv raid battle", CutsceneFov.ORDER_OTHER - 6,
                game -> battleLens && battleCamOn() ? battleLens() : CutsceneFov.OFF);
    }

    public static boolean active() {
        return intro != null && began >= 0 && !done;
    }

    static boolean covering() {
        return intro != null && began < 0 && !done && !intro.preview();
    }

    private static double frame() {
        SvRaidIntro.Intro in = intro;
        if (in == null || began < 0) return in == null ? 0 : in.from();
        double t = (SceneClock.nanos() - began) / 1e9 * 60;
        if (opening) return t < MaxRaidOpening.LENGTH ? DOLLY - 1 : DOLLY + t - MaxRaidOpening.LENGTH;
        return in.from() + t;
    }

    static double openFrame() {
        if (!opening || intro == null || began < 0 || done) return -1;
        double t = (SceneClock.nanos() - began) / 1e9 * 60;
        return t < MaxRaidOpening.LENGTH ? t : -1;
    }

    public static float roll() {
        return roll;
    }

    private static Vec3 firstTrainer(SvRaidIntro.Intro in) {
        Vec3 line = new Vec3(in.cx(), in.cy(), in.cz());
        Vec3 boss = new Vec3(in.bx(), in.by(), in.bz());
        Vec3 f = new Vec3(boss.x - line.x, 0, boss.z - line.z);
        return SvRaidIntro.trainerSpot(line, f.lengthSqr() < 1e-6 ? new Vec3(0, 0, -1) : f.normalize(), boss, 0);
    }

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

    public static boolean holdsBattleScreen(Screen battle) {
        if (!active() || intro.preview()) return false;
        heldScreen = battle;
        RaidDenPlus.LOGGER.debug("Raid intro: battle screen held until the intro ends (frame {})", (int) frame());
        return true;
    }

    private static final List<Integer> teamOrder = new ArrayList<>();
    private static int lastBoss = -1;

    static @Nullable SvRaidStageFx.Scene scene() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        SvRaidIntro.Intro in = intro;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        if (in != null && active() && lens > 0) {
            Entity boss = mc.level.getEntity(in.boss());
            Vec3 b = boss != null ? boss.getPosition(partial) : new Vec3(in.bx(), in.by(), in.bz());
            double h = Math.max(0.8, drawnHeight(boss));
            double w = Math.max(0.6, drawnWidth(boss));
            double fr = frame();
            List<SvRaidStageFx.Pop> pops = new ArrayList<>();
            if (fr >= POKES - 2) {
                int[] order = order();
                double[] cuts = cuts();
                for (int i = 0; i < order.length; i++) {
                    PokemonEntity e = i > 0 && cuts[i] == cuts[i - 1] ? null : teamMember(mc, order[i]);
                    if (e == null) continue;
                    double ph = Math.max(0.5, drawnHeight(e));
                    Vec3 p = e.getPosition(partial).add(0, ph * 0.5 + lift(fr, cuts[i]) * k(in), 0);
                    pops.add(new SvRaidStageFx.Pop(p, Math.max(0.7, ph), cuts[i], ballColour(e)));
                }
            }
            return new SvRaidStageFx.Scene(fr, mc.player.getEyePosition(partial), b, h, w, teraRgb(boss), pops, lens, openFrame());
        }
        return null;
    }

    static final double FACE_TURN = 25;
    static final double FACE_NEAR = 3;
    static final double FACE_FAR = 64;
    private static final Set<Integer> TURNED = new HashSet<>();

    private static void faceCamera(Minecraft mc) {
        if (mc.level == null || !battleCamOn()) return;
        PokemonEntity boss = battleBoss(mc);
        if (boss == null) return;
        Vec3 b = boss.position();
        Vec3 cam = lastRig != null ? lastRig.cam : mc.gameRenderer.getMainCamera().getPosition();
        for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, boss.getBoundingBox().inflate(FACE_FAR, 16, FACE_FAR))) {
            if (e == boss || e.isRemoved()) continue;
            double d = Math.hypot(e.getX() - b.x, e.getZ() - b.z);
            if (d < FACE_NEAR || d > FACE_FAR) continue;
            float toBoss = SvRaidIntro.faceYaw(e.position(), b);
            float toCam = SvRaidIntro.faceYaw(e.position(), cam);
            float off = Mth.wrapDegrees(toCam - toBoss);
            double turn = SvRaidDensClient.max() ? 0 : FACE_TURN;
            float yaw = toBoss + (float) Math.copySign(Math.min(turn, Math.abs(off)), off);
            Vec3 shot = ArenaCamera.raidFacing(e.getId());
            if (shot != null) yaw = SvRaidIntro.faceYaw(e.position(), e.position().add(shot));
            e.setYRot(yaw);
            e.yRotO = yaw;
            e.setYHeadRot(yaw);
            e.yHeadRotO = yaw;
            e.setYBodyRot(yaw);
            e.yBodyRotO = yaw;
            if (TURNED.add(e.getId())) {
                RaidDenPlus.LOGGER.debug("Raid battle: {} faces the boss, turned {} degrees towards the camera",
                        e.getPokemon().getSpecies().getName(), Math.round(Math.copySign(Math.min(turn, Math.abs(off)), off)));
            }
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

    private static double k(SvRaidIntro.Intro in) {
        double gap = Math.sqrt((in.bx() - in.cx()) * (in.bx() - in.cx()) + (in.bz() - in.cz()) * (in.bz() - in.cz()));
        return Math.max(0.5, SvRaidIntro.scale(gap));
    }

    private static double lift(double fr, double cut) {
        if (fr < cut) return 0;
        if (fr < FINAL) return LIFT;
        double u = Math.min(1, (fr - FINAL) / (DROPPED - FINAL));
        return LIFT * (1 - u * u);
    }

    static int ballColour(PokemonEntity e) {
        String ball = e.getPokemon().getCaughtBall().getName().getPath();
        if (ball.contains("ultra") || ball.contains("quick") || ball.contains("fast") || ball.contains("level") || ball.contains("sport"))
            return 0xFFE060;
        if (ball.contains("dusk") || ball.contains("moon") || ball.contains("dream") || ball.contains("master") || ball.contains("beast"))
            return 0xC07CFF;
        if (ball.contains("love") || ball.contains("heal") || ball.contains("cherish") || ball.contains("luxury")) return 0xFF8CC8;
        if (ball.contains("friend") || ball.contains("nest") || ball.contains("safari") || ball.contains("park")) return 0x7CFF96;
        if (ball.contains("poke") || ball.contains("premier") || ball.contains("heavy")) return 0xFFF0B4;
        return 0x5CDCFF;
    }

    private static @Nullable PokemonEntity teamMember(Minecraft mc, int order) {
        SvRaidIntro.Intro in = intro;
        if (in == null) return null;
        double fr = frame();
        boolean missing = teamOrder.size() == 4 && teamOrder.get(order) < 0 && fr < cutFor(order) + 4 && fr - lastScan > 6;
        if (teamOrder.isEmpty() || missing) {
            lastScan = fr;
            if (teamOrder.isEmpty()) {
                for (int i = 0; i < 4; i++) {
                    teamOrder.add(-1);
                }
            }
            Vec3 boss = new Vec3(in.bx(), in.by(), in.bz());
            Vec3 line = new Vec3(in.cx(), in.cy(), in.cz());
            Vec3 f = new Vec3(boss.x - line.x, 0, boss.z - line.z);
            double gap = f.length();
            if (gap < 1e-6) return null;
            f = f.scale(1 / gap);
            Vec3 r = new Vec3(-f.z, 0, f.x);
            double reach = SvRaidIntro.ARC_R * SvRaidIntro.scale(gap) + SvRaidIntro.apart(gap);
            double[] best = {1e9, 1e9, 1e9, 1e9};
            for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class,
                    new AABB(boss, boss).inflate(reach * 2, 6, reach * 2))) {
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

    private static double cutFor(int order) {
        for (int i = 0; i < order().length; i++) {
            if (order()[i] == order) return cuts()[i];
        }
        return POKE_CUTS[POKE_CUTS.length - 1];
    }

    private static double cutOf(int id) {
        for (int i = 0; i < order().length; i++) {
            int o = order()[i];
            if (o < teamOrder.size() && teamOrder.get(o) == id) return cuts()[i];
        }
        return -1;
    }

    public static boolean hides(Entity entity) {
        if (RaidClearView.hides(entity)) return true;
        if (MegaEntranceClient.hides(entity) || MegaDefeatClient.hides(entity) || MegaEvolveFx.hides(entity)) return true;
        SvRaidIntro.Intro in = intro;
        if (in == null || !active()) return false;
        double fr = frame();
        if (entity.getId() == in.boss()) return fr >= 712 && fr < BOSS_BACK;
        if (fr < DOLLY && openFrame() < 0
                && (entity instanceof Player && entity != Minecraft.getInstance().player || entity instanceof HelperNpc))
            return true;
        return false;
    }

    public static float @Nullable [] popTransform(Entity entity) {
        float[] mega = MegaEntranceClient.pop(entity);
        if (mega != null) return mega;
        SvRaidIntro.Intro in = intro;
        if (in == null || !active() || !(entity instanceof PokemonEntity)) return null;
        double cut = cutOf(entity.getId());
        if (cut < 0) return null;
        double fr = frame();
        if (fr < cut || fr >= DROPPED + 2) return null;
        return new float[]{1f, (float) (lift(fr, cut) * k(in))};
    }

    private static float megaLight(Entity entity) {
        return Math.max(Math.max(MegaEvolveFx.light(entity), FormChangeFx.light(entity)),
                Math.max(MegaEntranceClient.light(entity), MegaDefeatClient.light(entity)));
    }

    private static float megaEdge(Entity entity) {
        return Math.max(MegaEvolveFx.edge(entity), MegaDefeatClient.edge(entity));
    }

    public static float whiteness(Entity entity) {
        float mega = megaLight(entity);
        if (mega > 0) return mega;
        SvRaidIntro.Intro in = intro;
        if (in == null || !active() || !(entity instanceof PokemonEntity)) return 0;
        double fr = frame();
        if (entity.getId() == in.boss()) return fr >= 142 && fr < PULLED ? 1f : 0f;
        return 0f;
    }

    public record Glow(ResourceLocation texture, int rgb, float[] push, float[] strength) {
    }

    private static final Map<Integer, ResourceLocation> TEXTURES = new HashMap<>();

    public static void sawTexture(Entity entity, ResourceLocation texture) {
        if (intro != null || megaLight(entity) > 0 || megaEdge(entity) > 0) TEXTURES.put(entity.getId(), texture);
        MaxGlow.saw(entity, texture);
        RogueRim.saw(entity, texture);
    }

    public static @Nullable Glow glow(Entity entity) {
        if (!(entity instanceof PokemonEntity mon)) return null;
        float mega = megaLight(entity);
        float pink = megaEdge(entity);
        if (mega > 0 || pink > 0) {
            ResourceLocation own = TEXTURES.get(entity.getId());
            float edge = entity.getBbHeight() * 0.014f;
            float body = MegaDefeatClient.light(entity) > 0 || MegaEvolveFx.light(entity) > 0 || FormChangeFx.light(entity) > 0
                    ? Math.min(0.9f, 2.2f * mega)
                    : 0.8f * mega;
            float rim = Math.max(mega, pink);
            return own == null ? null
                    : new Glow(lightTexture(own), pink > mega ? 0xFF5AF0 : 0xF6B4FF, new float[]{0, edge, 2.2f * edge},
                            new float[]{Math.max(body, 0.12f * pink), 0.45f * rim, 0.2f * rim});
        }
        SvRaidIntro.Intro in = intro;
        if (in == null || !active()) return null;
        ResourceLocation texture = TEXTURES.get(entity.getId());
        if (texture == null) return null;
        double h = Math.max(0.5, drawnHeight(entity));
        float unit = (float) (h * 0.014);
        double fr = frame();
        float white = whiteness(entity);
        if (white > 0) {
            return new Glow(lightTexture(texture), 0xFFFFFF, new float[]{0, unit, 2.2f * unit, 3.8f * unit},
                    new float[]{white, 0.45f * white, 0.22f * white, 0.1f * white});
        }
        if (entity.getId() == in.boss() && fr >= PULLED && fr < PULLED + 28) {
            float s = (float) (1 - (fr - PULLED) / 28);
            return new Glow(lightTexture(texture), teraRgb(mon), new float[]{0, unit}, new float[]{0.22f * s, 0.12f * s});
        }
        return null;
    }

    private static int teraRgb(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity mon)) {
            String t = SvRaidDensClient.type();
            return SvDenRenderer.teraColour(t == null || t.equals("stellar") ? "normal" : t);
        }
        String type = mon.getPokemon()
                .getAspects()
                .stream()
                .filter(a -> a.startsWith("msd:tera_"))
                .map(a -> a.substring(9))
                .findFirst()
                .orElse(mon.getPokemon().getTeraType().showdownId());
        return SvDenRenderer.teraColour(type);
    }

    private static final Map<ResourceLocation, ResourceLocation> WHITE = new HashMap<>();
    private static final Map<ResourceLocation, ResourceLocation> LIGHT = new HashMap<>();

    public static ResourceLocation whiteTexture(ResourceLocation id) {
        return WHITE.computeIfAbsent(id, k -> copy(k, "raid_white/", false));
    }

    public static ResourceLocation lightTexture(ResourceLocation id) {
        return LIGHT.computeIfAbsent(id, k -> copy(k, "raid_light/", true));
    }

    private static void forgetTextures(Minecraft mc) {
        for (ResourceLocation made : WHITE.values()) {
            mc.getTextureManager().release(made);
        }
        for (ResourceLocation made : LIGHT.values()) {
            mc.getTextureManager().release(made);
        }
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
                    int c = image.getPixelRGBA(x, y);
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
                    && mc.level.isLoaded(BlockPos.containing(boss.position())) && mc.getConnection() != null;
            if (loaded && !drawn(mc, boss)) {
                if (drawnFrom < 0) drawnFrom = System.nanoTime();
                if ((System.nanoTime() - drawnFrom) / 1e9 < DRAWN_WAIT) {
                    loaded = false;
                } else if (!drawnGaveUp) {
                    drawnGaveUp = true;
                    RaidDenPlus.LOGGER.debug("Raid den not fully drawn after {} s, starting the intro anyway", DRAWN_WAIT);
                }
            }
            settled = loaded ? settled + 1 : 0;
            boolean whiteReady = in.preview() && in.from() > 0 || SvRaidHandoff.white();
            if (settled < SETTLE_TICKS || !whiteReady) {
                if ((System.nanoTime() - asked) / 1e9 > LOAD_WAIT) {
                    RaidDenPlus.LOGGER.warn("Raid den or boss didn't load within {} s, starting the battle without the intro", LOAD_WAIT);
                    if (!in.preview()) PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.GO));
                    stop("not loaded");
                }
                return;
            }
            if (drawnFrom >= 0) {
                RaidDenPlus.LOGGER.debug("Raid intro waited {} s for the den to be drawn",
                        String.format(Locale.ROOT, "%.2f", (System.nanoTime() - drawnFrom) / 1e9));
            }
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
                RaidMusic.playScene(music());
                RaidMusic.battleAt(END / 60 + (opening ? SvRaidIntro.MAX_LATER : 0));
                if (!SvRaidDensClient.max()) sfx("raid_intro_sequence");
            }
            RaidDenPlus.LOGGER.debug("Raid intro started at frame {}{}", in.from(), opening ? ", with Sword's Max Raid opening" : "");
        }
        double o = openFrame();
        double fr = frame();
        if (fr < FACE || o >= 0) faceBoss(mc, in);
        if (o >= 0) {
            if (!sentReady) {
                sentReady = true;
                PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.LINE));
            }
            MaxRaidOpening.tick(o, in.boss());
        }
        if (!in.preview()) {
            if (!sentBreak) {
                sentBreak = true;
                PacketDistributor.sendToServer(new SvRaidIntro.Step(SvRaidIntro.BREAK));
                if (SvRaidDensClient.max() && !opening) {
                    mc.getSoundManager()
                            .play(SimpleSoundInstance.forUI(SoundEvent
                                    .createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("mega_showdown", "dynamaxing")), 1f));
                }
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

    private static void faceBoss(Minecraft mc, SvRaidIntro.Intro in) {
        double dx = in.bx() - mc.player.getX();
        double dz = in.bz() - mc.player.getZ();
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

    public static void leave() {
        if (intro != null) stop("the battle is over");
        pendingScreen = null;
        lastBoss = -1;
        giveBack(Minecraft.getInstance());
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

    private static boolean replaceable(@Nullable Screen screen) {
        return screen == null || screen instanceof ClickHandler;
    }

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
            RaidDenPlus.LOGGER.debug("Held battle screen opened (try {}{}): {}", pendingTries,
                    up == null ? "" : ", over " + up.getClass().getSimpleName(),
                    mc.screen instanceof BattleGUI ? "up" : "NOT up, now " + mc.screen);
        } else if (pendingTries == 1 || pendingTries % 40 == 0) {
            RaidDenPlus.LOGGER.debug("Held battle screen waiting (try {}): {} is up", pendingTries, up.getClass().getName());
        }
    }

    private static int lastShot = -1;
    private static double lastLog = -100;
    private static final int NONE = 0;
    private static final int CLEAR = 1;
    private static final int SOLID = 2;
    static final double REVEAL_FROM = 2.9;
    static final double REVEAL_TO = 3.3;
    static final double REVEAL_LOOK = 1.0;
    static final double PULL_TO = 3.9;
    static final double PULL_LOOK = 1.02;
    static final float RAID_CROWN = 0.6f;

    public static float raidCrownScale(@Nullable Entity entity) {
        if (!(entity instanceof PokemonEntity mon) || mon.getOwnerUUID() != null || SvRaidDensClient.type() == null) return 1f;
        return RAID_CROWN;
    }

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
                    return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath() + " at " + at.getX() + " " + at.getY() + " "
                            + at.getZ();
                }
            }
        }
        return null;
    }

    private static Vec3 outOfBlocks(Minecraft mc, Vec3 cam, Vec3 look) {
        for (int i = 0; i < 24 && solidAt(mc, cam) != null; i++) {
            BlockPos at = BlockPos.containing(cam.x, cam.y - 0.12, cam.z);
            VoxelShape shape = mc.level.getBlockState(at).getCollisionShape(mc.level, at);
            double top = shape.isEmpty() ? Double.NaN : at.getY() + shape.max(Direction.Axis.Y);
            if (!Double.isNaN(top) && top - cam.y < 0.6) {
                cam = new Vec3(cam.x, top + 0.25, cam.z);
            } else {
                cam = cam.lerp(look, 0.12);
            }
        }
        return cam;
    }

    private static final Map<Integer, Double> reaches = new HashMap<>();

    private static double reach(Minecraft mc, Vec3 boss, Vec3 dir, double floorY) {
        int sector = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dir.z, dir.x)) / 15), 24);
        Double known = reaches.get(sector);
        if (known != null) return known;
        double a = Math.toRadians(sector * 15.0);
        double out = 0;
        for (double d = 0; d <= 14; d += 0.25) {
            double x = boss.x + Math.cos(a) * d;
            double z = boss.z + Math.sin(a) * d;
            for (double y = floorY + 0.1; y < floorY + 4; y += 0.45) {
                BlockPos at = BlockPos.containing(x, y, z);
                VoxelShape shape = mc.level.getBlockState(at).getCollisionShape(mc.level, at);
                if (!shape.isEmpty() && at.getY() + shape.max(Direction.Axis.Y) > floorY + 0.2) {
                    out = d;
                    break;
                }
            }
            if (d - out > 3) break;
        }
        reaches.put(sector, out);
        return out;
    }

    private static boolean allSeen(Minecraft mc, Vec3 at, List<Vec3[]> four) {
        for (Vec3[] m : four) {
            for (Vec3 pt : m) {
                BlockHitResult hit = mc.level.clip(new ClipContext(at, pt, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
                if (hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceTo(pt) > 0.3) return false;
            }
        }
        return true;
    }

    private record FinalRig(Vec3 cam, Vec3 look, double lens, boolean creep) {
    }

    private static @Nullable FinalRig finalRig;
    static final double FINAL_LOW = 0.45;
    static final double FINAL_HIGH = 3.2;
    static final double FINAL_HEIGHT_STEP = 0.15;
    static final double FINAL_CLEAR = 1.3;
    static final double FINAL_FORWARD = 4;
    static final double FINAL_EDGE = 0.06;
    static final double FINAL_WIDEST = 80;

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
            Vec3 r = new Vec3(-f.z, 0, f.x);
            for (double deg : SvRaidIntro.ARC_DEG) {
                double a = Math.toRadians(deg);
                double rr = SvRaidIntro.ARC_R * k + apart;
                Vec3 p = new Vec3(boss.x, line.y, boss.z).add(f.scale(-rr * Math.cos(a))).add(r.scale(rr * Math.sin(a)));
                four.add(new Vec3[]{p.add(0, 0.25, 0), p.add(0, 0.9, 0)});
            }
        }
        Vec3 cam = null;
        int tries = 0;
        double plinth = reach(mc, boss, f.scale(-1), line.y);
        search: for (double c = FINAL_LOW; c <= FINAL_HIGH + 1e-6; c += FINAL_HEIGHT_STEP) {
            for (double ahead = plinth + FINAL_CLEAR; ahead <= plinth + FINAL_CLEAR + FINAL_FORWARD + 1e-6; ahead += 0.5) {
                tries++;
                Vec3 at = new Vec3(boss.x, line.y + c, boss.z).add(f.scale(-ahead - apart));
                if (solidAt(mc, at) != null || solidAt(mc, at.add(f.scale(0.6 * k))) != null || !allSeen(mc, at, four)) continue;
                cam = at;
                break search;
            }
        }
        boolean found = cam != null;
        if (cam == null) {
            cam = new Vec3(boss.x, line.y + 1.5, boss.z).add(f.scale(-(plinth + FINAL_CLEAR + apart)));
        }
        Vec3 mid = Vec3.ZERO;
        for (Vec3[] m : four) {
            mid = mid.add(m[0]);
        }
        mid = mid.scale(1.0 / four.size());
        Vec3 dir = new Vec3(mid.x - cam.x, 0, mid.z - cam.z);
        dir = dir.lengthSqr() < 1e-6 ? f.scale(-1) : dir.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        double maxTan = 0;
        double depthSum = 0;
        double dropSum = 0;
        double tall = 0;
        for (Vec3[] m : four) {
            Vec3 d = m[0].subtract(cam);
            double depth = Math.max(0.5, d.x * dir.x + d.z * dir.z);
            if (MegaDuelClient.on()) tall = Math.max(tall, (m[1].y - m[0].y) / depth);
            maxTan = Math.max(maxTan, Math.abs(d.x * side.x + d.z * side.z) / depth);
            depthSum += depth;
            dropSum += cam.y - (m[0].y - 0.25);
        }
        Minecraft game = Minecraft.getInstance();
        double aspect = Math.max(1.0, (double) game.getWindow().getWidth() / Math.max(1, game.getWindow().getHeight()));
        double tanHalf = Math.max(Math.tan(Math.toRadians(9)),
                Math.min(Math.tan(Math.toRadians(FINAL_WIDEST / 2)), maxTan / ((1 - 2 * FINAL_EDGE) * aspect)));
        tanHalf = Math.max(tanHalf, Math.min(Math.tan(Math.toRadians(FINAL_WIDEST / 2)), 1.4 * tall));
        double lensDeg = Math.toDegrees(2 * Math.atan(tanHalf));
        double drop = Math.atan(dropSum / four.size() / (depthSum / four.size())) - Math.atan(0.24 * tanHalf);
        Vec3 look = cam.add(dir.scale(10 * Math.cos(drop))).add(0, -10 * Math.sin(drop), 0);
        double back = (cam.x - boss.x) * f.x + (cam.z - boss.z) * f.z;
        RaidDenPlus.LOGGER.debug(
                "Raid intro last shot: camera {} ({} behind the boss, - in front; {} over the floor; plinth reaching {}), lens {}, the four {} ({} places tried), in a block: {}",
                fmt(cam), String.format(Locale.ROOT, "%.1f", back), String.format(Locale.ROOT, "%.2f", cam.y - line.y),
                String.format(Locale.ROOT, "%.1f", plinth), String.format(Locale.ROOT, "%.1f", lensDeg),
                found ? "all in sight" : "NOT all in sight (fallback over the boss)", tries, solidAt(mc, cam) == null ? "no" : "YES");
        boolean creep = solidAt(mc, cam.add(f.scale(0.5 * k))) == null;
        finalRig = new FinalRig(cam, look, lensDeg, creep);
        return finalRig;
    }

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
        double o = openFrame();
        double fr = frame();
        roll = 0;

        Vec3 cam, look;
        double fov;
        int shot;
        int keep = CLEAR;
        if (o >= 0) {
            shot = 10;
            MaxRaidOpening.Shot s = MaxRaidOpening.shot(o, boss, h, line.y, firstTrainer(in), f);
            cam = s.cam();
            look = s.look();
            fov = s.lens();
            roll = s.roll();
            keep = SOLID;
        } else if (fr < FACE) {
            shot = 0;
            Vec3 eye = mc.player.getEyePosition(partial);
            Vec3 dir = r.scale(0.53).add(f.scale(0.53)).normalize();
            cam = eye.add(dir.scale(EYE_DIST));
            Vec3 view = eye.subtract(cam).normalize();
            Vec3 screenRight = view.cross(new Vec3(0, 1, 0)).normalize();
            fov = Mth.lerp(unit((fr - EYE) / 150), 10.37, 10.75);
            double width = 2 * EYE_DIST * Math.tan(Math.toRadians(fov) / 2) * 16 / 9.0;
            look = eye.add(f.scale(0.234)).add(screenRight.scale(0.02 * width));
            keep = NONE;
        } else if (fr < ROAR) {
            shot = 1;
            double u = ease((fr - FACE) / 120);
            cam = head.add(f.scale(-Mth.lerp(u, REVEAL_FROM, REVEAL_TO) * sb));
            look = boss.add(0, h * REVEAL_LOOK, 0);
            fov = 40;
        } else if (fr < DOLLY) {
            shot = 2;
            double u = ease((fr - ROAR) / (PULLED - ROAR));
            cam = head.add(f.scale(-Mth.lerp(u, REVEAL_TO, PULL_TO) * sb));
            Vec3 chest = boss.add(0, h * REVEAL_LOOK, 0);
            look = chest.lerp(boss.add(0, h * PULL_LOOK, 0), u).add(shake(fr, ROAR, 400, 0.012 * sb, r));
            fov = Mth.lerp(unit((fr - 333) / 8), 40, 42.1);
        } else if (fr < POKES) {
            shot = 3;
            double i = Math.min(210, Math.max(0, fr - DOLLY)) / 5;
            int a = Math.min((int) Math.floor(i), DOLLY_PATH.length / 6 - 1);
            int b = Math.min(a + 1, DOLLY_PATH.length / 6 - 1);
            double v = i - a;
            double[] s = new double[6];
            for (int j = 0; j < 6; j++) {
                s[j] = Mth.lerp(v, DOLLY_PATH[a * 6 + j], DOLLY_PATH[b * 6 + j]);
            }
            Vec3 floor = new Vec3(boss.x, line.y, boss.z);
            double nearest = Math.max(LINE_NEAREST, (reach(mc, boss, f.scale(-1), line.y) + 1.5) / k);
            double z = Math.max(nearest, SV_LINE + (s[2] - SV_LINE) * LINE_SCALE);
            cam = floor.add(r.scale(s[0] * LINE_SCALE * k)).add(f.scale(-z * k - apart)).add(0, s[1] * LINE_RISE * k, 0);
            Vec3 dir = r.scale(s[3]).add(f.scale(-s[5])).add(0, s[4], 0);
            look = cam.add(dir.scale(8));
            fov = 28.5;
            keep = SOLID;
        } else if (fr < FINAL) {
            int j = 0;
            while (j + 1 < cuts().length && fr >= cuts()[j + 1]) {
                j++;
            }
            shot = 4 + j;
            PokemonEntity e = teamMember(mc, order()[j]);
            if (e == null) {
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
                double up = lift(fr, cuts()[j]) * k;
                Vec3 middle = p.add(0, ph * 0.5 + up, 0);
                Vec3 headAt = p.add(0, ph * 0.85 + up, 0);
                double toBoss = Math.sqrt((boss.x - p.x) * (boss.x - p.x) + (boss.z - p.z) * (boss.z - p.z));
                double plinth = Math.max(drawnWidth(bossEntity) * 0.5, reach(mc, boss, pf.scale(-1), line.y));
                double d = Math.max(1.5, Math.min(POKE_DIST * size, toBoss - plinth - 1.2));
                cam = headAt.add(pf.scale(d)).add(pr.scale(-POKE_SIDE[j] * d * 0.5)).add(0, -0.05 * d, 0);
                look = middle;
                fov = 40;
            }
        } else {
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
            String inside = solidAt(mc, cam);
            String wantedIn = solidAt(mc, wanted);
            RaidDenPlus.LOGGER.debug(
                    "Raid intro {} {} at frame {}: camera {} (wanted {}{}), looking at {}, lens {}, in a block: {}; boss {} high, line {}, player {}",
                    cut ? "shot" : "  still shot", shot, Math.round(at), fmt(cam), fmt(wanted), wantedIn != null ? ", in " + wantedIn : "",
                    fmt(look), String.format(Locale.ROOT, "%.1f", fov), inside == null ? "no" : "YES (" + inside + ")",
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

    static Vec3 shake(double fr, double from, double to, double amp, Vec3 r) {
        if (fr < from || fr >= to || amp <= 0) return Vec3.ZERO;
        int step = (int) ((fr - from) / 2) % 4;
        double x = step == 0 ? -1 : step == 2 ? 1 : 0;
        double y = step == 1 ? -1 : step == 3 ? 1 : 0;
        return r.scale(x * amp).add(0, y * amp, 0);
    }

    private static double unit(double u) {
        return Math.max(0, Math.min(1, u));
    }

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

    public static boolean battleCamOn() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || SvRaidDensClient.type() == null && !MegaDuelClient.on() || active()) return false;
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        if (battle == null ? !SvRaidHudClient.betweenBattles()
                : battle.getSpectating() || battle.getParticipatingActor(mc.player.getUUID()) == null)
            return false;
        return CutsceneHud.film() == null;
    }

    public static final ResourceLocation MUSIC = RaidDenPlus.id("battle.sv_raid");
    public static final ResourceLocation MAX_MUSIC = RaidDenPlus.id("battle.max_raid");
    public static final ResourceLocation RESULT_MUSIC = RaidDenPlus.id("battle.sv_raid_result");
    public static final ResourceLocation MAX_GET_MUSIC = RaidDenPlus.id("battle.max_raid_get");
    public static final ResourceLocation MAX_WIN_MUSIC = RaidDenPlus.id("battle.max_raid_win");

    public static ResourceLocation music() {
        return SvRaidDensClient.max() ? MAX_MUSIC : MUSIC;
    }

    public static void maxSfx(String name) {
        Minecraft.getInstance()
                .getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(RaidDenPlus.id("max_raid." + name)), 1f));
    }

    public static void sfx(String name) {
        Minecraft.getInstance()
                .getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(RaidDenPlus.id("sv_raid." + name)), 1f));
    }

    public static boolean keepsTheme() {
        return MegaDuelClient.keepsTheme() || SvRaidDensClient.type() != null && (RaidMusic.keeps(MUSIC) || RaidMusic.keeps(MAX_MUSIC));
    }

    private static String ownLog = "";

    static @Nullable PokemonEntity ownPokemon(Minecraft mc) {
        PokemonEntity best = null;
        for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, mc.player.getBoundingBox().inflate(20, 6, 20))) {
            if (!mc.player.getUUID().equals(e.getOwnerUUID()) || !e.isBattling() || e.isRemoved()) continue;
            if (best == null || e.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) best = e;
        }
        String key = best == null ? "none" : best.getStringUUID();
        if (!key.equals(ownLog)) {
            ownLog = key;
            RaidDenPlus.LOGGER.debug("Raid battle camera: own Pokémon {}",
                    best == null ? "none" : best.getPokemon().getSpecies().getName());
        }
        return best;
    }

    static final double BATTLE_LENS = 40;
    private static final double MAX_LENS = 50;

    private static double battleLens() {
        if (RaidCamClient.lens() > 0) return RaidCamClient.lens();
        if (SvRaidDensClient.max() && MaxWaitCams.lens() > 0) return MaxWaitCams.lens();
        return SvRaidDensClient.max() ? MAX_LENS : BATTLE_LENS;
    }

    static final double BOSS_U = 0.72;
    static final double FEET_U = 0.27;
    static final double FEET_V = 0.845;
    static final double CAM_LOW = 1.2;
    static final double HEAD_WEIGHT = 0.6;
    static final double PITCH_UP = Math.toRadians(-3);
    static final double PITCH_DOWN = Math.toRadians(8);

    static void limit(double[] q) {
        q[1] = Math.max(CAM_LOW, q[1]);
        q[4] = Math.max(PITCH_UP, Math.min(PITCH_DOWN, q[4]));
    }

    static double bossV(double rise) {
        return Math.max(0.6, Math.min(0.8, 0.75 - 0.09 * (rise - 1)));
    }

    static double headV(double ph) {
        double m = ph / 1.167;
        return FEET_V - Math.max(0.15, Math.min(OWN_MAX_H - 0.02, 0.22 + 0.145 * (m - 0.6)));
    }

    private static double[] solved;
    private static String solvedFor = "";
    private static boolean battleLens;

    private static String solveKey(double ph, double gap, double rise, double aspect, double[][] allies, double bossTop, double bossW) {
        StringBuilder key = new StringBuilder(Math.round(ph * 20) + "/" + Math.round(gap * 4) + "/" + Math.round(rise * 10) + "/"
                + Math.round(aspect * 20) + "/" + Math.round(bossTop * 4) + "/" + Math.round(bossW * 4));
        for (double[] a : allies) {
            key.append('/').append(Math.round(a[0] * 2)).append(',').append(Math.round(a[1] * 2)).append(',').append(Math.round(a[2] * 4));
        }
        return key.toString();
    }

    static double[] battleSolve(double ph, double gap, double rise, double aspect, double[][] allies, double bossTop, double bossW) {
        String key = solveKey(ph, gap, rise, aspect, allies, bossTop, bossW);
        if (key.equals(solvedFor) && solved != null) return solved;
        double[] q = {0.6 + 0.3 * ph, Math.max(CAM_LOW, 0.4 + 0.3 * ph), 3 + 2 * ph, 0, 0};
        limit(q);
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
                for (int i = 0; i < 5; i++) {
                    jac[i][j] = (r1[i] - r0[i]) / h;
                }
            }
            double[] step = solve5(jac, r0);
            if (step == null) break;
            double scale = 1;
            double[] next = null;
            for (int tries = 0; tries < 10; tries++, scale *= 0.5) {
                double[] cand = q.clone();
                for (int j = 0; j < 5; j++) {
                    cand[j] -= step[j] * scale;
                }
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
        double[] start = best;
        double[] framedBest = null;
        double[] outBest = null;
        double framedErr = Double.MAX_VALUE;
        double outErr = Double.MAX_VALUE;
        int tried = 0;
        int bossOut = 0;
        for (double swing : START_SWINGS) {
            for (double back : START_BACKS) {
                double c = Math.cos(swing);
                double sn = Math.sin(swing);
                double[] st = {(start[0] * c - start[2] * sn) * back, start[1] * back, (start[0] * sn + start[2] * c) * back,
                        start[3] + swing, start[4]};
                limit(st);
                double[] cand = keepInFrame(st, ph, gap, rise, aspect, allies, bossTop, bossW);
                if (Math.abs(cand[4]) > MAX_PITCH) continue;
                tried++;
                double ce = err(framed(cand, ph, gap, rise, aspect, allies, bossTop, bossW))
                        + (err(ownWalls(cand, ph, aspect)) > 1e-5 ? 1e6 : 0);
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
        if (bossOut > 0) {
            RaidDenPlus.LOGGER.debug("Raid battle camera: {} of {} starts left the boss out of the frame ({}): not used", bossOut, tried,
                    framedBest != null ? "another has it" : "none has it");
        }
        if (framedBest == null) framedBest = outBest;
        best = framedBest != null ? framedBest : keepInFrame(best, ph, gap, rise, aspect, allies, bossTop, bossW);
        if (!bossInFrame(best, ph, gap, rise, bossTop, aspect)) {
            double was = project(best, 0, rise + (bossTop - rise) * 0.3, -gap, aspect)[0];
            best = aimAtBoss(best, gap, aspect);
            RaidDenPlus.LOGGER.debug(
                    "Raid battle camera: no solution had the boss in the frame (its middle {} across, {} ahead), turned onto it: look {} degrees",
                    String.format(Locale.ROOT, "%.2f", was), String.format(Locale.ROOT, "%.1f", depth(best, 0, rise, -gap)),
                    String.format(Locale.ROOT, "%.1f", Math.toDegrees(best[3])));
        }
        solved = best;
        solvedFor = key;
        return best;
    }

    static double[] keepInFrame(double[] q, double ph, double gap, double rise, double aspect, double[][] allies, double bossTop,
            double bossW) {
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
                for (int i = 0; i < n; i++) {
                    jac[i][j] = (r1[i] - r0[i]) / 1e-5;
                }
            }
            double[][] a = new double[5][5];
            double[] g = new double[5];
            for (int x = 0; x < 5; x++) {
                for (int y = 0; y < 5; y++) {
                    for (int i = 0; i < n; i++) {
                        a[x][y] += jac[i][x] * jac[i][y];
                    }
                }
                for (int i = 0; i < n; i++) {
                    g[x] += jac[i][x] * r0[i];
                }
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
                for (int j = 0; j < 5; j++) {
                    cand[j] -= step[j];
                }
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

    static boolean bossInFrame(double[] q, double ph, double gap, double rise, double bossTop, double aspect) {
        double mid = rise + (bossTop - rise) * 0.3;
        double d = depth(q, 0, mid, -gap);
        if (d < BOSS_NEAR || depth(q, 0, ph * 0.5, 0) > OWN_NEARER * d) return false;
        double u = project(q, 0, mid, -gap, aspect)[0];
        return u >= FRAME_EDGE && u <= 1 - FRAME_EDGE;
    }

    static final double BOSS_NEAR = 1.0;
    static final double OWN_NEARER = 0.8;

    static double[] aimAtBoss(double[] q, double gap, double aspect) {
        double[] a = q.clone();
        double t = Math.tan(Math.toRadians(BATTLE_LENS) / 2);
        a[3] = Math.atan2(-q[0], gap + q[2]) - Math.atan((BOSS_U - 0.5) * 2 * t * aspect);
        return a;
    }

    static final double FRAME_EDGE = 0.07;
    static final double FRAME_TOP = 0.06;
    static final double FRAME_WEIGHT = 1.5;
    static final double OWN_TRAINER_W = 0.8;
    static final double OWN_TRAINER_MARGIN = 0.03;
    static final double OWN_TRAINER_WEIGHT = 5;
    static final double BOSS_SHARE_WEIGHT = 1.6;
    static final double HEAD_SOFT = 0.7;
    static final double CROWN_TOP = 1.6;

    static double bossShare(double total) {
        return Math.max(0.24, Math.min(0.48, 0.35 * Math.sqrt(total / 5.0)));
    }

    static final double OCCLUDE_WEIGHT = 6;
    static final double ALLY_CAP = 0.6;
    static final double ALLY_MAX_H = 0.3;
    static final double ALLY_CAP_WEIGHT = 2;
    static final double ALLY_FAR_WEIGHT = 2;
    static final double[] START_SWINGS = {0, 0.35, -0.35, 0.7, -0.7};
    static final double[] START_BACKS = {0.7, 1, 1.4};
    static final double MAX_PITCH = 0.35;

    static final double OWN_MARK_WEIGHT = 2.5;
    static final double OWN_IN_WEIGHT = 10;
    static final double BOSS_BAND_WEIGHT = 8;
    static final double OWN_MAX_H = 0.5;
    static final double[] OWN_BAND = {0.18, 0.29};
    static final double[] BOSS_BAND = {0.62, 0.78};

    static double[] ownWalls(double[] q, double ph, double aspect) {
        double d = Math.max(0.3, depth(q, 0, ph * 0.5, 0));
        double t2 = 2 * Math.tan(Math.toRadians(BATTLE_LENS) / 2) * aspect;
        double half = 0.5 * Math.max(0.8, ph * 0.8) / d / t2;
        double u = project(q, 0, ph * 0.5, 0, aspect)[0];
        double top = project(q, 0, ph, 0, aspect)[1];
        double foot = project(q, 0, 0, 0, aspect)[1];
        if (depth(q, 0, ph * 0.5, 0) < 0.3) return new double[]{1, 1, 1, 1, 1, 1};
        return new double[]{Math.min(0, u - half - 0.02), Math.max(0, u + half - 0.98), Math.min(0, top - 0.05), Math.max(0, foot - 0.97),
                Math.min(0, u - OWN_BAND[0]) + Math.max(0, u - OWN_BAND[1]), Math.max(0, (foot - top) - OWN_MAX_H)};
    }

    private static double[] framed(double[] q, double ph, double gap, double rise, double aspect, double[][] allies, double bossTop,
            double bossW) {
        double[] marks = residuals(q, ph, gap, rise, aspect);
        marks[4] *= HEAD_SOFT;
        for (int m = 2; m <= 4; m++) {
            marks[m] *= OWN_MARK_WEIGHT;
        }
        double[] walls = ownWalls(q, ph, aspect);
        int per = 6;
        int extra = walls.length + 1;
        int base0 = marks.length + 2 + extra;
        double[] out = Arrays.copyOf(marks, base0 + per * allies.length);
        for (int w = 0; w < walls.length; w++) {
            out[marks.length + 2 + w] = OWN_IN_WEIGHT * walls[w];
        }
        double bossTopV = project(q, 0, bossTop, -gap, aspect)[1];
        double bossFootV = project(q, 0, 0, -gap, aspect)[1];
        out[marks.length] = FRAME_WEIGHT * Math.min(0, bossTopV - FRAME_TOP);
        out[marks.length + 1] = BOSS_SHARE_WEIGHT * ((bossFootV - bossTopV) - bossShare(bossTop));
        double ownU = project(q, 0, ph * 0.5, 0, aspect)[0];
        double ownDepth = depth(q, 0, ph * 0.5, 0);
        double ownH = project(q, 0, 0, 0, aspect)[1] - project(q, 0, ph, 0, aspect)[1];
        double bossMid = rise + (bossTop - rise) * 0.3;
        double bossDepth = depth(q, 0, bossMid, -gap);
        double bossU = project(q, 0, bossMid, -gap, aspect)[0];
        double t2 = 2 * Math.tan(Math.toRadians(BATTLE_LENS) / 2) * aspect;
        double bossHalf = 0.5 * bossW / Math.max(0.3, bossDepth) / t2;
        out[marks.length + 2 + walls.length] = BOSS_BAND_WEIGHT * (Math.min(0, bossU - BOSS_BAND[0]) + Math.max(0, bossU - BOSS_BAND[1]));
        for (int i = 0; i < allies.length; i++) {
            int base = base0 + per * i;
            double x = allies[i][0];
            double z = allies[i][1];
            double h = allies[i][2];
            double kind = allies[i].length > 3 ? allies[i][3] : 0;
            double[] at = project(q, x, h * 0.5, z, aspect);
            double d = depth(q, x, h * 0.5, z);
            double w = allies[i].length > 4 ? allies[i][4] : kind > 0 ? 0.7 : Math.max(0.8, h * 0.8);
            double half = 0.5 * w / Math.max(0.3, d) / t2;
            double footV = project(q, x, 0, z, aspect)[1];
            double topV = project(q, x, h, z, aspect)[1];
            if (kind > 1.5) {
                if (d > 0.3) {
                    double th = 0.5 * OWN_TRAINER_W / d / t2;
                    double inLeft = at[0] + th + OWN_TRAINER_MARGIN;
                    double inRight = 1 + OWN_TRAINER_MARGIN - (at[0] - th);
                    if (inLeft > 0 && inRight > 0) out[base + 2] = OWN_TRAINER_WEIGHT * Math.min(inLeft, inRight);
                }
                continue;
            }
            if (d > 0.3 && d < bossDepth) {
                double ou = Math.min(at[0] + half, bossU + bossHalf) - Math.max(at[0] - half, bossU - bossHalf);
                double ov = Math.min(footV, bossFootV) - Math.max(topV, bossTopV);
                if (ou > 0 && ov > 0) out[base + 2] = OCCLUDE_WEIGHT * (Math.min(ou, ov) + 0.02);
            }
            if (kind > 0) continue;
            out[base] = FRAME_WEIGHT * (Math.min(0, at[0] - FRAME_EDGE) + Math.max(0, at[0] - (1 - FRAME_EDGE)));
            out[base + 1] = FRAME_WEIGHT * (Math.min(0, at[1] - FRAME_EDGE) + Math.max(0, at[1] - (1 - FRAME_EDGE)));
            if (d > ownDepth) {
                double need = 0.5 * Math.max(0.8, ph * 0.8) / ownDepth / t2 + half;
                out[base + 3] = 0.6 * FRAME_WEIGHT * Math.max(0, need - Math.abs(at[0] - ownU));
            }
            if (d > 0.3) {
                out[base + 4] = ALLY_CAP_WEIGHT * Math.max(0, (footV - topV) - Math.max(ALLY_CAP * ownH, ALLY_MAX_H));
            } else {
                out[base + 4] = ALLY_CAP_WEIGHT * 1.0;
            }
            out[base + 5] = ALLY_FAR_WEIGHT * Math.max(0, ownDepth - d) / Math.max(0.5, ownDepth);
        }
        return out;
    }

    private static double err(double[] r) {
        double s = 0;
        for (double v : r) {
            s += v * v;
        }
        return s;
    }

    static double[] residuals(double[] q, double ph, double gap, double rise, double aspect) {
        double[] boss = project(q, 0, rise, -gap, aspect);
        double[] feet = project(q, 0, 0, 0, aspect);
        double[] head = project(q, 0, ph, 0, aspect);
        return new double[]{boss[0] - BOSS_U, boss[1] - bossV(rise), feet[0] - FEET_U, feet[1] - FEET_V,
                HEAD_WEIGHT * (head[1] - headV(ph))};
    }

    static double depth(double[] q, double x, double y, double z) {
        double yaw = q[3];
        double pitch = q[4];
        return (x - q[0]) * Math.sin(yaw) * Math.cos(pitch) - (y - q[1]) * Math.sin(pitch) - (z - q[2]) * Math.cos(yaw) * Math.cos(pitch);
    }

    static double[] project(double[] q, double x, double y, double z, double aspect) {
        double yaw = q[3];
        double pitch = q[4];
        double fx = Math.sin(yaw) * Math.cos(pitch);
        double fy = -Math.sin(pitch);
        double fz = -Math.cos(yaw) * Math.cos(pitch);
        double rx = Math.cos(yaw);
        double rz = Math.sin(yaw);
        double ux = -rz * fy;
        double uy = rz * fx - rx * fz;
        double uz = rx * fy;
        double dx = x - q[0];
        double dy = y - q[1];
        double dz = z - q[2];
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
            for (int i = c + 1; i < n; i++) {
                if (Math.abs(m[i][c]) > Math.abs(m[piv][c])) piv = i;
            }
            if (Math.abs(m[piv][c]) < 1e-12) return null;
            double[] tmp = m[c];
            m[c] = m[piv];
            m[piv] = tmp;
            for (int i = 0; i < n; i++) {
                if (i == c) continue;
                double kk = m[i][c] / m[c][c];
                for (int j = c; j <= n; j++) {
                    m[i][j] -= kk * m[c][j];
                }
            }
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = m[i][n] / m[i][i];
        }
        return x;
    }

    private record Rig(Vec3 cam, Vec3 look) {
    }

    private static @Nullable Rig lastRig;
    private static Vec3 arcForward = new Vec3(0, 0, -1);
    private static double arcK = 14 / 12.0;
    private static double apart;
    private static String rigLogged = "";

    private static final double MOVED = 0.75;
    private static final double STAY = 1;
    private static final double EASE = 0.8;
    private static final double SETTLE = 1.5;
    private static @Nullable Vec3 ownSpot, bossSpot;
    private static int ownId;
    private static long rigAt, ownSince, awaySince, changeAt, easeAt;
    private static double @Nullable [] row;
    private static String rowKey = "";
    private static String changeKey = "";
    private static @Nullable Rig easeFrom;

    private record Ally(Vec3 at, double h, double w) {
    }

    private static final Ally[] ALLIES = new Ally[SvRaidIntro.ARC_DEG.length];

    private static @Nullable Rig battleRig(Minecraft mc, float partial) {
        Vec3 spot = MegaDuelClient.on() ? MegaDuelClient.spot() : SvRaidDensClient.bossSpot();
        if (spot == null) return null;
        PokemonEntity boss = battleBoss(mc);
        if (boss != null) spot = boss.getPosition(partial);
        long clock = System.nanoTime();
        boolean cut = clock - rigAt > 1_000_000_000L;
        rigAt = clock;
        if (cut) {
            ownSpot = null;
            row = null;
            easeFrom = null;
            Arrays.fill(ALLIES, null);
            MaxWaitCams.reset();
        }
        PokemonEntity own = ownPokemon(mc);
        if (own == null) {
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
        if (SvRaidDensClient.max()) {
            Vec3[] sword = MaxWaitCams.rig(mc, spot, arcForward != null && arcForward.lengthSqr() > 0.5 ? arcForward : f, boss, own);
            if (sword != null) {
                lastRig = new Rig(sword[0], sword[1]);
                return lastRig;
            }
        }
        Vec3 r = new Vec3(-f.z, 0, f.x);
        double aspect = Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
        List<double[]> others = new ArrayList<>();
        Vec3 toLine = arcForward.scale(-1);
        Vec3 right = new Vec3(-arcForward.z, 0, arcForward.x);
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
            double ah = 1.2;
            double aw = 1.0;
            double near = Double.MAX_VALUE;
            Vec3 at = places[o];
            for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(places[o], places[o]).inflate(6, 4, 6))) {
                double dd = e.position().distanceToSqr(places[o]);
                if (e != own && !e.isRemoved() && (boss == null || e.getId() != boss.getId()) && dd < near) {
                    near = dd;
                    double[] drawn = MegaDuelClient.on() ? MegaDuelClient.drawn(e) : null;
                    ah = drawn != null ? drawn[0] : Math.max(0.5, drawnHeight(e));
                    aw = drawn != null ? drawn[1] : Math.max(0.6, drawnWidth(e));
                    at = e.position();
                }
            }
            if (near < Double.MAX_VALUE) {
                ALLIES[o] = new Ally(at, ah, aw);
            } else if (ALLIES[o] != null) {
                at = ALLIES[o].at;
                ah = ALLIES[o].h;
                aw = ALLIES[o].w;
            } else if (MegaDuelClient.on()) {
                continue;
            }
            Vec3 d = at.subtract(p);
            others.add(
                    new double[]{Math.round((d.x * r.x + d.z * r.z) * 2) / 2.0, Math.round(-(d.x * f.x + d.z * f.z) * 2) / 2.0, ah, 0, aw});
        }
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
        if (SvRaidDensClient.max()) {
            top = spot.y - p.y + Math.ceil((MaxGlow.highest(boss, bossH * 1.25) + bossH * 0.25) * 2) / 2;
            giant = ph < MAX_GIANT ? ph : Math.ceil((MaxGlow.highest(own, ph * 1.25) + ph * 0.15) / 2) * 2;
        }
        String key = (MegaDuelClient.on()
                ? Arrays.toString(MegaDuelClient.drawn(own)) + (boss == null ? "" : Arrays.toString(MegaDuelClient.drawn(boss)))
                : "") + solveKey(giant > 0 ? giant : ph, gap, spot.y - p.y, aspect, about, top, bossW);
        if (!key.equals(changeKey)) {
            changeKey = key;
            changeAt = clock;
        }
        if (row == null || again || !key.equals(rowKey) && (settling || clock - changeAt > STAY * 1e9)) {
            easeFrom = row == null ? null : lastRig;
            easeAt = clock;
            row = MegaDuelClient.on()
                    ? duelRow(MegaDuelClient.drawn(own), gap, spot.y - p.y, aspect, about,
                            boss == null ? new double[]{bossH, bossW} : MegaDuelClient.drawn(boss))
                    : SvRaidDensClient.max() ? maxRow(giant, gap, top, aspect, people(mc, p, f, r))
                            : battleSolve(ph, gap, spot.y - p.y, aspect, about, top, bossW);
            rowKey = key;
        }
        double sway = 0.02 * Math.sin(t * 0.17);
        double rise = 0.02 * Math.sin(t * 0.23 + 0.7);
        Vec3 cam = p.add(r.scale(row[0] * (1 + sway))).add(0, row[1] * (1 + rise), 0).add(f.scale(-row[2] * (1 - sway)));
        double yaw = row[3];
        double pitch = row[4];
        Vec3 look = cam.add(r.scale(Math.sin(yaw) * Math.cos(pitch))
                .add(f.scale(Math.cos(yaw) * Math.cos(pitch)))
                .add(0, -Math.sin(pitch), 0)
                .scale(10));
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
            RaidDenPlus.LOGGER.debug("Raid battle camera at {} (wanted {}), looking at {}, lens {}, in a block: {}", fmt(cam), fmt(wanted),
                    fmt(look), SvRaidDensClient.max() ? MAX_LENS : BATTLE_LENS, inside == null ? "no" : "YES (" + inside + ")");
        }
        boolean max = SvRaidDensClient.max();
        RaidClearView.look(mc, List.of(new RaidClearView.Spot(cam, look.subtract(cam).normalize(), max ? MAX_LENS : BATTLE_LENS, !max)),
                false, spot, bossH, boss, own);
        lastRig = new Rig(cam, look);
        return lastRig;
    }

    private static double[] maxRow(double ph, double gap, double top, double aspect, List<double[]> people) {
        double tan = Math.tan(Math.toRadians(MAX_LENS / 2));
        double up = 1.6;
        double w = 2 * tan * aspect;
        double far = Math.max(15, top / (MAX_BOSS * 2 * tan));
        double near = Math.max(7, ph / (MAX_OWN * 2 * tan));
        double right = 8;
        double back = 5;
        double yaw = 0;
        double away = far;
        double best = Double.MAX_VALUE;
        boolean giant = ph > MAX_GIANT;
        for (double d = far; d < far + (giant ? 22 : 10); d += 0.5) {
            for (double bk = -6; bk < Math.min(16, d - gap - 0.5); bk += 0.25) {
                double rt = Math.sqrt(d * d - (gap + bk) * (gap + bk));
                double turn = Math.atan2(rt, gap + bk) + Math.atan(((ph > MAX_GIANT ? 0.7 : MAX_BOSS_U) - 0.5) * w);
                double ownU = across(0, 0, rt, bk, turn, w);
                double nearest = Math.hypot(rt, bk);
                double bad = Math.abs(ownU - (giant ? 0.27 : MAX_OWN_U)) + (d - far) * (giant ? 0.01 : 0.03)
                        + Math.max(0, near - nearest) * 0.4;
                for (int i = 0; i < people.size(); i++) {
                    double[] q = people.get(i);
                    double u = across(q[0], q[1], rt, bk, turn, w);
                    double off = Math.hypot(q[0] - rt, q[1] - bk);
                    if (i == 0) {
                        bad += giant ? 0 : u > -0.06 && u < 1.06 ? 1 + u : 0;
                    } else if (off < 5 && u > -0.1 && u < 1.1) {
                        bad += 0.2 * (6 - off);
                    } else if (off < nearest && Math.abs(u - ownU) < 0.07) {
                        bad += 0.3 - Math.abs(u - ownU);
                    }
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
        double pitch = Math.min(Math.atan(MAX_TOP * tan) - Math.atan2(top - up, away),
                Math.atan(MAX_OWN_TOP * tan) - Math.atan2(ph - up, Math.hypot(right, back)));
        pitch = Mth.clamp(pitch, Math.toRadians(-16), Math.toRadians(4));
        solvedFor = "max " + ph + " " + top + " " + gap;
        RaidDenPlus.LOGGER.debug(
                "Raid battle camera for a Max raid: own {} high, boss {} with its clouds, {} ahead: {} right, {} up, {} back ({} from the boss), look {} / {} degrees",
                String.format(Locale.ROOT, "%.1f", ph), String.format(Locale.ROOT, "%.1f", top), String.format(Locale.ROOT, "%.1f", gap),
                String.format(Locale.ROOT, "%.2f", right), up, String.format(Locale.ROOT, "%.2f", back),
                String.format(Locale.ROOT, "%.1f", away), Math.round(Math.toDegrees(yaw)), Math.round(Math.toDegrees(pitch)));
        return new double[]{right, up, back, yaw, pitch};
    }

    private static double[] duelRow(double[] mine, double gap, double bossY, double aspect, double[][] about, double[] its) {
        double ph = mine[0];
        double pw = mine[1];
        double bossH = its[0];
        double bossW = its[1];
        double tan = Math.tan(Math.toRadians(BATTLE_LENS / 2));
        double halfAcross = Math.atan(tan * aspect);
        double[] best = {4, 2, 5, 0, 0};
        double least = Double.MAX_VALUE;
        for (double up = 1.4; up <= 3.8; up += 0.6) {
            for (double side = -20; side <= 20; side += 0.5) {
                double s = Math.signum(side);
                for (double back = 0; back <= 16; back += 0.5) {
                    double own = Math.hypot(side, back);
                    double far = Math.hypot(side, back + gap);
                    if (own < pw / 2 + 2.5 || far < bossW / 2 + 3) continue;
                    double a = Math.atan2(-side, back);
                    double aw = Math.asin(Math.min(0.99, pw / 2 / own));
                    double b = Math.atan2(-side, back + gap);
                    double bw = Math.asin(Math.min(0.99, bossW / 2 / far));
                    double from = Math.min(a - aw, b - bw);
                    double to = Math.max(a + aw, b + bw);
                    double yaw = (from + to) / 2;
                    double apart = (b - a) * s - aw - bw;
                    double bad = far * 0.02 + own * 0.01 + (s < 0 ? 0.25 : 0) + up * 0.02;
                    bad += Math.max(0, 0.03 - apart) * 12 + Math.max(0, (to - from) / 2 - halfAcross * 0.86) * 12;
                    double high = Math.max(Math.atan2(ph - up, own), Math.atan2(bossY + bossH - up, far));
                    double low = Math.min(Math.atan2(-up, own), Math.atan2(bossY - up, far));
                    double lens = Math.toRadians(BATTLE_LENS);
                    bad += Math.max(0, high - low - lens * 0.72) * 12;
                    for (double[] q : about) {
                        double off = Math.hypot(q[0] - side, q[1] - back);
                        double at = Math.atan2(q[0] - side, back - q[1]);
                        double w = Math.asin(Math.min(0.99, (q.length > 4 ? q[4] : 0.9) / 2 / Math.max(0.5, off)));
                        if (off < 2) bad += 2;
                        if (q[3] == 2 && Math.abs(at - yaw) < halfAcross + w) bad += 0.3;
                        if (off < far && Math.abs(at - b) < bw + w) bad += 0.8;
                        if (off < own && Math.abs(at - a) < aw + w) bad += 0.4;
                    }
                    if (bad >= least) continue;
                    least = bad;
                    best = new double[]{side, up, back, yaw, -(high + low) / 2 + lens * 0.05};
                }
            }
        }
        solvedFor = "duel " + ph + " " + pw + " " + gap + " " + bossH + " " + bossW;
        RaidDenPlus.LOGGER.debug("Battle camera for a Mega raid: own {} x {}, boss {} x {}, {} ahead: {} right, {} up, {} back ({})",
                fmt1(ph), fmt1(pw), fmt1(bossH), fmt1(bossW), fmt1(gap), fmt1(best[0]), fmt1(best[1]), fmt1(best[2]), fmt1(least));
        return best;
    }

    private static String fmt1(double x) {
        return String.format(Locale.ROOT, "%.1f", x);
    }

    private static double across(double x, double z, double right, double back, double turn, double w) {
        double off = Math.atan2(right - x, back - z) - turn;
        while (off > Math.PI) {
            off -= 2 * Math.PI;
        }
        while (off < -Math.PI) {
            off += 2 * Math.PI;
        }
        return Math.abs(off) > 1.5 ? -9 : 0.5 - Math.tan(off) / w;
    }

    private static List<double[]> people(Minecraft mc, Vec3 p, Vec3 f, Vec3 r) {
        List<double[]> out = new ArrayList<>();
        out.add(null);
        for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(24, 6, 24))) {
            if (e instanceof PokemonEntity || e instanceof ArmorStand) continue;
            Vec3 d = e.position().subtract(p);
            double[] at = {d.dot(r), -d.dot(f)};
            if (e == mc.player) {
                out.set(0, at);
            } else {
                out.add(at);
            }
        }
        if (out.get(0) == null) {
            out.set(0, new double[]{mc.player.position().subtract(p).dot(r), -mc.player.position().subtract(p).dot(f)});
        }
        return out;
    }

    private static final double MAX_BOSS = 0.5;
    private static final double MAX_OWN = 0.62;
    private static final double MAX_TOP = 0.56;
    private static final double MAX_OWN_TOP = 0.8;
    private static final double MAX_BOSS_U = 0.59;
    private static final double MAX_OWN_U = 0.34;
    private static final double MAX_GIANT = 5;

    public static @Nullable View battleView(float partial) {
        if (!battleCamOn()) {
            ArenaCamera.raidBack("the battle's over, or something else has the camera");
            RaidCamClient.reset("the battle's over, or something else has the camera");
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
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
        if (shown) faceCamera(mc);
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
