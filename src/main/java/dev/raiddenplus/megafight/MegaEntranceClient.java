package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleMotions;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.look.CutsceneFov;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Client side of the scene before a Mega den's fight. */
public final class MegaEntranceClient {
    private static final ResourceLocation[] TEXTURES = Arrays.stream(EntranceFx.TEXTURES)
            .map(ResourceLocation::parse)
            .toArray(ResourceLocation[]::new);
    private static final SoundEvent SHOWDOWN = SoundEvent
            .createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("mega_showdown", "mega"));
    private static final float SHOWDOWN_VOLUME = 1f;
    private static final float SHOWDOWN_PITCH = 0.55f;
    private static final int SETTLE = 10;
    private static final int DRAWN_WAIT = 120;
    private static final int CHUNKS = 3;
    private static final double GIVE_UP = 25;
    private static final double STATE_WAIT = 5;

    private enum Stage {
        NONE, LOADING, SCENE
    }

    private static Stage stage = Stage.NONE;
    private static @Nullable MegaEntrance.Scene scene;
    private static final EntranceFx FX = new EntranceFx();
    private static long began, last, asked;
    private static double heard;
    private static int loaded, waited;
    private static boolean told, started;
    private static double cleared = -1;
    private static double plainHigh, plainWide, high, wide;
    private static double plainBox, box;
    private static @Nullable MegaShowdownEffect effect;
    private static boolean tried;
    private static double size;
    private static boolean sized, measuring;
    private static Vec3 stood = Vec3.ZERO;
    private static @Nullable CameraType before;
    private static double lens = -1;
    private static @Nullable Vec3 eye;
    private static final Map<Integer, Cue> CUES = new HashMap<>();
    private static int cues;

    private MegaEntranceClient() {
    }

    static void register() {
        RaidRender.init();
        Packets.onClient(MegaEntrance.Scene.TYPE, payload -> Minecraft.getInstance().execute(() -> receive(payload)));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Minecraft.getInstance().execute(() -> stop("disconnected", false)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> guard("tick", () -> tick(Minecraft.getInstance())));
        RenderStages.last(ctx -> guard("draw", () -> draw(ctx)));
        CutsceneFov.register("mega entrance", CutsceneFov.ORDER_OTHER - 8, game -> shows() && lens > 0 ? lens : CutsceneFov.OFF);
    }

    private static void guard(String what, Runnable job) {
        if (stage == Stage.NONE) return;
        try {
            job.run();
        } catch (RuntimeException | LinkageError e) {
            failed(what, e);
        }
    }

    static void failed(String what, Throwable e) {
        RaidDenPlus.LOGGER.warn("The Mega entrance failed ({}), ending it here", what, e);
        stop("failed", false);
    }

    private static void receive(MegaEntrance.Scene word) {
        Minecraft mc = Minecraft.getInstance();
        switch (word.kind()) {
            case MegaEntrance.OPEN -> {
                stop("another begins", false);
                scene = word;
                stage = Stage.LOADING;
                asked = System.nanoTime();
                RaidDenPlus.LOGGER.debug("Mega entrance: loading {}'s arena", word.name().getString());
            }
            case MegaEntrance.BEGIN -> {
                if (stage == Stage.LOADING) begin(word, word.ticks() / 20.0 * EntranceScene.FPS);
            }
            default -> {
                stop("called off", true);
            }
        }
        if (mc.player == null) stop("no player", false);
    }

    private static void begin(MegaEntrance.Scene word, double frame) {
        scene = word;
        stage = Stage.SCENE;
        last = System.nanoTime();
        began = last - (long) (frame / EntranceScene.FPS * 1e9);
        heard = frame - 1;
        cleared = -1;
        started = tried = false;
        eye = null;
        endActs();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) stood = mc.player.position();
    }

    private static void stop(String why, boolean off) {
        if (stage == Stage.NONE) return;
        RaidDenPlus.LOGGER.debug("Mega entrance over ({})", why);
        stage = Stage.NONE;
        scene = null;
        if (effect != null) effect.stop(off);
        effect = null;
        sized = told = false;
        loaded = waited = 0;
        lens = -1;
        eye = null;
        endActs();
        giveCamera();
        if (off && !MegaFightClient.active()) MegaFightMusic.stop();
    }

    static void fightOn() {
        endActs();
        if (stage == Stage.LOADING) stop("the fight came first", false);
        giveCamera();
    }

    private static final class Cue implements BattleAnims.Act {
        final EntranceActor actor;
        double at, yaw, pitch;
        long given;
        float facing;

        Cue(EntranceActor actor) {
            this.actor = actor;
        }

        private double now() {
            return at + Math.min(1, (System.nanoTime() - given) / 1e9) * EntranceScene.FPS;
        }

        @Override
        public BattleMotions.Body body() {
            return actor.body(now(), yaw, pitch);
        }

        @Override
        public float facing() {
            return facing;
        }

        @Override
        public double[] cape() {
            return actor.cape(now());
        }
    }

    private static void acts(double f, EntranceScene.Cast c) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 boss = new Vec3(c.x(), c.y(), c.z());
        for (Entity p : mc.level.entitiesForRendering()) {
            if (!(p instanceof Player) || p.isSpectator() || p.position().distanceToSqr(boss) > 40 * 40) continue;
            Cue cue = CUES.get(p.getId());
            if (cue == null) CUES.put(p.getId(), cue = new Cue(new EntranceActor(p == mc.player ? 0 : ++cues)));
            double[] seen = EntranceScene.seen(f, new EntranceScene.Cast(c.x(), c.y(), c.z(), c.fx(), c.fz(), c.plainHigh(), c.plainWide(),
                    c.high(), c.wide(), c.plainBox(), c.box(), p.getX(), p.getY(), p.getZ()));
            cue.at = f;
            cue.given = System.nanoTime();
            cue.yaw = seen[0];
            cue.pitch = seen[1];
            cue.facing = scene.yaw() + 180;
            BattleAnims.act(p.getId(), cue);
        }
    }

    private static void endActs() {
        for (int id : CUES.keySet()) {
            BattleAnims.endAct(id);
        }
        CUES.clear();
        cues = 0;
    }

    private static void giveCamera() {
        if (before != null) Minecraft.getInstance().options.setCameraType(before);
        before = null;
    }

    private static double frame() {
        long now = System.nanoTime();
        if (Minecraft.getInstance().isPaused()) began += now - last;
        last = now;
        return (now - began) / 1e9 * EntranceScene.FPS;
    }

    private static @Nullable PokemonEntity entity(int id) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getEntity(id) instanceof PokemonEntity e ? e : null;
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || scene == null) {
            stop("no world", true);
            return;
        }
        if (stage == Stage.LOADING) {
            loading(mc);
            return;
        }
        double f = frame();
        if (!MegaArena.in(mc.level)) {
            stop("left the arena", true);
            return;
        }
        if (!started) {
            started = true;
            MegaFightMusic.start();
        }
        effect(mc, f);
        if (EntranceLayers.on(EntranceLayers.SOUND) && crossed(f, EntranceScene.CRACK_1)) play(MegaFightSounds.ENTRANCE, 1, 0.8f);
        heard = f;
        if (cleared < 0 && (MegaFightClient.active() || SvRaidIntroClient.active())) cleared = Math.max(f, EntranceScene.CLEARING);
        if (cleared >= 0 && f > cleared + EntranceScene.END - EntranceScene.CLEARING) {
            stop("the fight is on", false);
        } else if (f > EntranceScene.FIGHT + STATE_WAIT * EntranceScene.FPS && !MegaDuelClient.on()) {
            stop("no fight came", true);
        }
    }

    private static boolean crossed(double f, int at) {
        return heard < at && f >= at && f < at + 10;
    }

    private static void play(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private static void effect(Minecraft mc, double f) {
        EntranceScene.Cast c = cast(f);
        if (mc.isPaused() || f < EntranceScene.EFFECT || c == null) return;
        size = EntranceScene.size(f, c);
        double since = (f - EntranceScene.EFFECT) / EntranceScene.FPS;
        if (!tried) {
            PokemonEntity boss = entity(scene.boss());
            if (boss == null || f > EntranceScene.ICON) return;
            tried = true;
            effect = MegaShowdownEffect.start(boss, () -> size);
            if (effect == null) {
                RaidDenPlus.LOGGER.warn("Mega entrance: Mega Showdown's Mega Evolution didn't start on {}", scene.name().getString());
            }
            if (crossed(f, EntranceScene.EFFECT)) play(SHOWDOWN, SHOWDOWN_PITCH, SHOWDOWN_VOLUME);
            return;
        }
        if (effect == null) return;
        effect.tick(since);
        PokemonEntity boss = entity(scene.boss());
        if (eye != null && boss != null) {
            effect.clear(eye, EntranceScene.clear(Math.hypot(eye.x - boss.getX(), eye.z - boss.getZ())));
        }
    }

    private static void loading(Minecraft mc) {
        if ((System.nanoTime() - asked) / 1e9 > GIVE_UP) {
            stop("never began", true);
            return;
        }
        PokemonEntity boss = entity(scene.boss());
        if (told || boss == null || !MegaArena.in(mc.level)) return;
        waited++;
        boolean drawn = mc.levelRenderer.hasRenderedAllSections();
        for (int x = -CHUNKS; x <= CHUNKS && drawn; x++) {
            for (int z = -CHUNKS; z <= CHUNKS; z++) {
                drawn &= mc.level.hasChunk((boss.getBlockX() >> 4) + x, (boss.getBlockZ() >> 4) + z);
            }
        }
        loaded = drawn ? loaded + 1 : 0;
        if (loaded < SETTLE && waited < DRAWN_WAIT) return;
        measure(boss, entity(scene.plain()));
        told = true;
        PacketDistributor.sendToServer(new MegaEntrance.Ready((float) high, (float) wide));
    }

    public static boolean active() {
        return stage == Stage.SCENE && !MegaFightClient.active() || stage == Stage.LOADING;
    }

    public static boolean covering() {
        return stage == Stage.LOADING;
    }

    private static boolean shows() {
        if (scene == null || Minecraft.getInstance().level == null) return false;
        return stage == Stage.SCENE && !MegaFightClient.active() && frame() < EntranceScene.FIGHT && entity(scene.boss()) != null;
    }

    public static double white() {
        if (stage == Stage.LOADING) return 1;
        if (stage != Stage.SCENE || scene == null) return 0;
        double f = frame();
        if (f >= EntranceScene.COVERED)
            return cleared < 0 ? 1 : 1 - EntranceScene.ease(f, cleared, cleared + EntranceScene.END - EntranceScene.CLEARING);
        return entity(scene.boss()) == null ? 1 : EntranceScene.white(f);
    }

    private static @Nullable EntranceScene.Cast cast(double f) {
        PokemonEntity boss = scene == null ? null : entity(scene.boss());
        Minecraft mc = Minecraft.getInstance();
        if (boss == null || mc.player == null) return null;
        if (!sized) measure(boss, entity(scene.plain()));
        Vec3 at = boss.position();
        Vec3 facing = Vec3.directionFromRotation(0, scene.yaw());
        return new EntranceScene.Cast(at.x, at.y, at.z, facing.x, facing.z, plainHigh, plainWide, high, wide, plainBox, box, stood.x,
                stood.y, stood.z);
    }

    public static @Nullable SvRaidIntroClient.View view() {
        if (stage == Stage.NONE || stage == Stage.LOADING) return null;
        SvRaidIntroClient.View[] out = new SvRaidIntroClient.View[1];
        guard("camera", () -> {
            if (!shows()) {
                eye = null;
                return;
            }
            double f = frame();
            EntranceScene.Cast c = cast(f);
            if (c == null) return;
            Minecraft mc = Minecraft.getInstance();
            if (before == null) {
                before = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            acts(f, c);
            size = EntranceScene.size(f, c);
            double[] v = EntranceScene.camera(f, c);
            lens = v[5];
            eye = new Vec3(v[0], v[1], v[2]);
            out[0] = new SvRaidIntroClient.View(eye, (float) v[3], (float) v[4]);
        });
        return out[0];
    }

    public static boolean hides(Entity e) {
        if (stage == Stage.NONE || scene == null || measuring) return false;
        if (stage == Stage.LOADING) return e.getId() == scene.boss() || e.getId() == scene.plain();
        double f = frame();
        if (e.getId() == scene.boss()) return !EntranceScene.megaShows(f);
        if (e.getId() == scene.plain()) return !EntranceScene.plainShows(f);
        if (!(e instanceof Player) || eye == null) return false;
        if (shows() && EntranceScene.inTheWay(f, Math.hypot(e.getX() - eye.x, e.getZ() - eye.z))) return true;
        if (e == Minecraft.getInstance().player) return false;
        PokemonEntity boss = entity(scene.boss());
        Vec3 to = f < EntranceScene.CUT ? stood : boss == null ? null : boss.position();
        if (to == null) return false;
        double x = to.x - eye.x;
        double z = to.z - eye.z;
        double px = e.getX() - eye.x;
        double pz = e.getZ() - eye.z;
        double long2 = x * x + z * z;
        double k = Mth.clamp((px * x + pz * z) / Math.max(1e-6, long2), 0, 1);
        double half = f < EntranceScene.CUT ? 1 : 1 + k * 0.5 * wide;
        return Math.hypot(px, pz) < 1.6 || Math.hypot(px - x * k, pz - z * k) < half;
    }

    public static float @Nullable [] pop(Entity e) {
        if (stage != Stage.SCENE || scene == null || measuring || e.getId() != scene.boss()) return null;
        double f = frame();
        EntranceScene.Cast c = cast(f);
        double s = c == null ? 1 : EntranceScene.megaScale(f, c);
        return s >= 1 ? null : new float[]{(float) s, (float) (-e.getBbHeight() / 2 * (1 - s))};
    }

    public static float light(Entity e) {
        if (scene == null || measuring || stage == Stage.NONE || stage == Stage.LOADING) return 0;
        double f = frame();
        return e.getId() == scene.boss() ? (float) EntranceScene.megaLight(f)
                : e.getId() == scene.plain() ? (float) EntranceScene.plainLight(f) : 0;
    }

    static @Nullable Entity boss() {
        return stage == Stage.SCENE && scene != null ? entity(scene.boss()) : null;
    }

    static double haze() {
        return stage == Stage.SCENE ? EntranceScene.haze(frame()) : 0;
    }

    private static void measure(@Nullable PokemonEntity mega, @Nullable PokemonEntity plain) {
        sized = true;
        double[] a = plain == null ? new double[]{2.5, 1.5} : drawn(plain);
        double[] b = mega == null ? a : drawn(mega);
        plainHigh = a[0];
        plainWide = a[1];
        high = b[0];
        wide = b[1];
        box = mega == null ? Math.max(high, wide) : Math.max(mega.getBbHeight(), mega.getBbWidth());
        plainBox = plain == null ? box : Math.max(plain.getBbHeight(), plain.getBbWidth());
        RaidDenPlus.LOGGER.debug("Mega entrance: the plain form is drawn {} by {} blocks, the Mega form {} by {}", round(plainHigh),
                round(plainWide), round(high), round(wide));
    }

    private static String round(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static double[] drawn(PokemonEntity e) {
        double h = Math.max(0.5, e.getBbHeight());
        double w = Math.max(0.5, e.getBbWidth());
        double[] most = extents(e, scene.yaw());
        if (most == null) return new double[]{h, w};
        return new double[]{Mth.clamp(most[3], h, h * 5), Mth.clamp(most[2] * 2, w, w * 6)};
    }

    static boolean measuring() {
        return measuring;
    }

    static double @Nullable [] extents(PokemonEntity e, float yaw) {
        Vec3 ahead = Vec3.directionFromRotation(0, yaw);
        double[] most = new double[6];
        VertexConsumer reads = new Reader((x, y, z) -> {
            double on = x * ahead.x + z * ahead.z;
            double right = x * -ahead.z + z * ahead.x;
            most[0] = Math.max(most[0], on);
            most[1] = Math.max(most[1], -on);
            most[2] = Math.max(most[2], Math.abs(right));
            most[3] = Math.max(most[3], y);
            most[4] = Math.max(most[4], -right);
            most[5] = Math.max(most[5], right);
        });
        return draw(e, 1, reads) ? most : null;
    }

    static boolean draw(PokemonEntity e, float partial, VertexConsumer reads) {
        VertexConsumer not = new Reader((x, y, z) -> {
        });
        MultiBufferSource into = type -> type.format() == DefaultVertexFormat.NEW_ENTITY && type.mode() == VertexFormat.Mode.QUADS ? reads
                : not;
        measuring = true;
        RaidRender.aside = into;
        try {
            Minecraft.getInstance()
                    .getEntityRenderDispatcher()
                    .render(e, 0, 0, 0, e.getViewYRot(partial), partial, new PoseStack(), into, LightTexture.FULL_BRIGHT);
        } catch (RuntimeException x) {
            RaidDenPlus.LOGGER.warn("Couldn't measure {}, taking its hitbox", e.getName().getString(), x);
            return false;
        } finally {
            RaidRender.aside = null;
            measuring = false;
        }
        return true;
    }

    private interface Corner {
        void at(float x, float y, float z);
    }

    private record Reader(Corner corner) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            corner.at(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    private static void draw(RenderLevelStageEvent ctx) {
        if (stage != Stage.SCENE || !shows()) return;
        double f = frame();
        EntranceScene.Cast c = cast(f);
        if (c == null) return;
        Vec3 cam = ctx.getCamera().getPosition();
        FX.scene(f, c, new double[]{cam.x, cam.y, cam.z});
        for (int i = 0; i < EntranceFx.BATCHES; i++) {
            EntranceFx.Batch b = FX.batches[i];
            if (b.n > 0) {
                RaidRender.over(RaidRender.texColor("mega_entrance_light", TEXTURES[i], RaidRender.Blend.LIGHTNING, false), out -> {
                    for (int k = 0; k < b.n; k++) {
                        out.addVertex(b.at[k * 5], b.at[k * 5 + 1], b.at[k * 5 + 2])
                                .setUv(b.at[k * 5 + 3], b.at[k * 5 + 4])
                                .setColor(b.colour[k]);
                    }
                });
            }
        }
    }

    private static final String SMALL = "\u1D00\u0299\u1D04\u1D05\u1D07\uA730\u0262\u029C\u026A\u1D0A\u1D0B\u029F\u1D0D\u0274\u1D0F\u1D18\uA7AF\u0280\uA731\u1D1B\u1D1C\u1D20\u1D21x\u028F\u1D22";

    private static final double BLUE = 3.5;
    private static final double PINK = 7.5;
    private static final double TORN = 12.5;
    private static final double STILL = 16.5;
    private static final double[][] FLARES = {{46.5, 49}, {60, 81.5}, {99, 105.5}};
    private static final int SLIPS = 2;

    public static void title(GuiGraphics g) {
        if (stage != Stage.SCENE || scene == null) return;
        guard("title", () -> {
            double f = frame();
            if (f < EntranceScene.TITLE || f >= EntranceScene.FIGHT || MegaFightClient.active()) return;
            Minecraft mc = Minecraft.getInstance();
            int w = mc.getWindow().getWidth();
            int h = mc.getWindow().getHeight();
            double age = f - EntranceScene.TITLE;
            Component name = capitals(scene.name().getString());
            int unit = Math.max(1, h / 270);
            int wide = mc.font.width(name);
            int s = 5 * unit;
            while (s > 1 && wide * s > w * 0.86) {
                s--;
            }
            int size = s;
            int x = (w - wide * s) / 2;
            int y = (int) (h * 0.81) + 28 * unit - 7 * s;
            int tone = age < BLUE ? 0x18D8D8 : age < PINK ? 0xE010D0 : 0xFFFFFF;
            double gui = mc.getWindow().getGuiScale();
            boolean torn = age < TORN;
            boolean flares = false;
            boolean slips = false;
            for (double[] flare : FLARES) {
                if (age >= flare[0] && age < flare[1]) {
                    flares = true;
                    slips = age < flare[0] + SLIPS;
                }
            }
            int jump = age < STILL ? noise((int) (age * 1.5), 0, 5) * unit : 0;
            int across = age < STILL ? noise((int) (age * 1.5), 1, 3) * unit : 0;
            int edge = (torn || flares ? 2 : 1) * unit;
            int top = y + jump;
            int left = x + across;
            g.drawManaged(() -> {
                haze(g, left, top, size, gui, wide, name.getString().chars().anyMatch(q -> SMALL.indexOf(q) >= 0) ? 5.1 : 4.1,
                        age < PINK ? 0.5 : 1);
                if (!torn) {
                    for (int ring = 0; ring < 2; ring++) {
                        int far = ring == 0 ? size : Math.max(1, size * 3 / 5);
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dy = -1; dy <= 1; dy++) {
                                if (dx != 0 || dy != 0) {
                                    line(g, name, left + dx * far, top + dy * far, size, gui,
                                            (ring == 0 ? 0x1A000000 : 0x21000000) | 0xEC34F0);
                                }
                            }
                        }
                    }
                }
            });
            if (!torn && !slips) {
                edged(g, name, left, top, size, gui, edge, tone);
                return;
            }
            int high = Math.max(1, size / 2);
            int rows = (9 * size + high - 1) / high;
            for (int row = 0; row < rows; row++) {
                int slip = torn ? noise((int) (age * 2), row + 2, 7) : noise((int) age, row + 2, 9) / 4;
                g.flush();
                RenderSystem.enableScissor(0, h - top - (row + 1) * high, w, high);
                try {
                    edged(g, name, left + slip * unit, top, size, gui, edge, tone);
                    g.flush();
                } finally {
                    RenderSystem.disableScissor();
                }
            }
        });
    }

    private static int noise(int at, int of, int most) {
        int n = at * 374761393 + of * 668265263;
        n = (n ^ n >>> 13) * 1274126177;
        return Math.floorMod(n ^ n >>> 16, most) - most / 2;
    }

    private static void edged(GuiGraphics g, Component name, int x, int y, int s, double gui, int edge, int tone) {
        line(g, name, x - edge, y, s, gui, 0xD846E1FF);
        line(g, name, x + edge, y, s, gui, 0xD8FF3C5A);
        line(g, name, x, y, s, gui, 0xFF000000 | tone);
    }

    private static void haze(GuiGraphics g, int x, int y, int s, double gui, int wide, double middle, double strength) {
        int half = Math.max(1, s / 2);
        int end = (int) (HAZE_ENDS * 2.2 * 2);
        int first = 6;
        int last = wide * 2 - 8;
        g.pose().pushPose();
        g.pose().translate(x / gui, y / gui, 900);
        g.pose().scale((float) (half / gui), (float) (half / gui), 1);
        for (int j = (int) (2 * (middle - HAZE_HIGH * 2)); j < 2 * (middle + HAZE_HIGH * 2); j++) {
            double up = ((j + 0.5) / 2 - middle) / HAZE_HIGH;
            double on = HAZE * strength * Math.exp(-up * up);
            hazed(g, first, last, j, on);
            int from = 0;
            int was = steps(on, 0);
            for (int i = 1; i <= end; i++) {
                int now = i == end ? -1 : steps(on, i);
                if (now == was) continue;
                hazed(g, last + from, last + i, j, was / HAZE_STEPS);
                hazed(g, first - i, first - from, j, was / HAZE_STEPS);
                from = i;
                was = now;
            }
        }
        g.pose().popPose();
    }

    private static final double HAZE = 0.5;
    private static final double HAZE_HIGH = 5;
    private static final double HAZE_ENDS = 7;
    private static final double HAZE_STEPS = 24;

    private static int steps(double on, int out) {
        double k = (out + 0.5) / 2 / HAZE_ENDS;
        return (int) Math.round(on * Math.exp(-k * k) * HAZE_STEPS);
    }

    private static void hazed(GuiGraphics g, int from, int to, int row, double alpha) {
        int a = (int) (Math.round(alpha * HAZE_STEPS) / HAZE_STEPS * 255);
        if (a > 0 && to > from) g.fill(from, row, to, row + 1, a << 24 | 0xBE14EB);
    }

    static Component capitals(String name) {
        String large = name.toUpperCase(Locale.ROOT);
        StringBuilder small = new StringBuilder();
        for (char c : large.toCharArray()) {
            if (c >= 'A' && c <= 'Z') {
                small.append(SMALL.charAt(c - 'A'));
            } else if (Character.isLetter(c)) {
                return Component.literal(large);
            } else {
                small.append(c);
            }
        }
        return Component.literal(small.toString());
    }

    private static void line(GuiGraphics g, Component name, int x, int y, int s, double gui, int argb) {
        g.pose().pushPose();
        g.pose().translate(x / gui, y / gui, 900);
        g.pose().scale((float) (s / gui), (float) (s / gui), 1);
        g.drawString(Minecraft.getInstance().font, name, 0, 0, argb, false);
        g.pose().popPose();
    }
}
