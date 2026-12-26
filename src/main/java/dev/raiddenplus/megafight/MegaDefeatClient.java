package dev.raiddenplus.megafight;

import com.bedrockk.molang.runtime.value.DoubleValue;
import com.cobblemon.mod.common.api.snowstorm.BedrockParticleOptions;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.client.particle.ParticleStorm;
import com.cobblemon.mod.common.client.render.SnowstormParticle;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleMotions;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.compat.SvRaidFxClient;
import dev.raiddenplus.compat.SvRaidIntroClient;
import dev.raiddenplus.compat.SvRaidWinClient;
import dev.raiddenplus.look.CutsceneFov;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The end of a Mega den's fight on this client. */
public final class MegaDefeatClient {
    private static final double HOME_WAIT = 20;
    private static final double DRAWN_WAIT = 6;
    private static final int SETTLE = 3;
    private static final int CHUNKS = 2;
    private static final double REWARDS_WAIT = 300;
    private static final double READ_EVERY = 1.4;
    private static final double CLOSE = 0.62;

    private enum Stage {
        NONE, ARENA, CATCH, FADE, BLACK, OUTSIDE, BACK
    }

    private static Stage stage = Stage.NONE;
    private static MegaWin.@Nullable Scene scene;
    private static DefeatScene.@Nullable Spot spot;
    private static @Nullable ClientLevel level;
    private static long began, last;
    private static double heard;
    private static boolean plain;
    private static int copy = -1;
    private static double[] stand = {0, 0};
    private static DefeatScene.@Nullable Body mega, normal, megaNow, normalNow;
    private static double read, eased;
    private static boolean lies;
    private static MegaWin.@Nullable Outside out;
    private static DefeatScene.@Nullable Stage place;
    private static ItemStack stone = ItemStack.EMPTY;
    private static boolean taken;
    private static @Nullable DefeatActor actor;
    private static @Nullable Cue cue;
    private static int drawn;
    private static boolean told, rewarded;
    private static int way;
    private static @Nullable CameraType before;
    private static @Nullable Vec3 eye;
    private static final Map<String, ParticleStorm> PARTS = new HashMap<>();
    private static final DefeatFx FX = new DefeatFx();
    private static final ResourceLocation[] TEXTURES = Arrays.stream(DefeatFx.TEXTURES)
            .map(ResourceLocation::parse)
            .toArray(ResourceLocation[]::new);

    private MegaDefeatClient() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MegaWin.Scene.TYPE,
                (payload, context) -> context.client().execute(() -> begin(payload)));
        ClientPlayNetworking.registerGlobalReceiver(MegaWin.Leave.TYPE,
                (payload, context) -> context.client().execute(MegaDefeatClient::leave));
        ClientPlayNetworking.registerGlobalReceiver(MegaWin.Outside.TYPE,
                (payload, context) -> context.client().execute(() -> home(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(MegaDefeatClient::drop));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> guard("tick", () -> tick(mc)));
        WorldRenderEvents.AFTER_ENTITIES.register(ctx -> guard("stone", () -> stone(ctx)));
        WorldRenderEvents.LAST.register(ctx -> guard("light", () -> light(ctx)));
        CutsceneFov.register("mega defeat", CutsceneFov.ORDER_OTHER - 9, game -> {
            double[] lens = {CutsceneFov.OFF};
            guard("lens", () -> {
                double[] v = camera();
                if (v != null) lens[0] = v[5];
            });
            return lens[0];
        });
    }

    private static void guard(String what, Runnable job) {
        if (stage == Stage.NONE) return;
        try {
            job.run();
        } catch (RuntimeException | LinkageError e) {
            RaidDenPlus.LOGGER.warn("The Mega raid's defeat scene failed ({}), going on without it", what, e);
            plain = true;
            switch (stage) {
                case ARENA -> asked(null);
                case FADE -> goesBlack();
                case CATCH -> {
                }
                default -> finish();
            }
        }
    }

    private static void begin(MegaWin.Scene word) {
        Minecraft mc = Minecraft.getInstance();
        drop();
        if (word.boss() < 0) {
            SvRaidFxClient.clearAll();
            return;
        }
        if (mc.level == null || mc.player == null) return;
        scene = word;
        level = mc.level;
        stage = Stage.ARENA;
        start(0);
        guard("start", () -> {
            Vec3 at = word.at();
            Vec3 to = word.stand().subtract(at);
            double[] f = DefeatScene.facing(to.x, to.z);
            stand = new double[]{Math.hypot(to.x, to.z), to.y};
            spot = new DefeatScene.Spot(at.x, at.y, at.z, f[0], f[1]);
            SvRaidFxClient.outsideWon(at, new Vec3(f[0], 0, f[1]));
            keepView();
            play(MegaFightSounds.BOSS_DOWN);
            PokemonEntity boss = entity(word.boss());
            if (boss != null) {
                MegaFightFreeze.clear();
                RaidDenPlus.LOGGER.debug(
                        "Mega defeat: {} begins it with {} HP, dead for {}, invisible {}, beam {}, hidden by a shot {}, by a scene {}",
                        boss.getPokemon().getSpecies().getName(), boss.getHealth(), boss.deathTime, boss.isInvisible(),
                        boss.getEntityData().get(PokemonEntity.getBEAM_MODE()), SvRaidIntroClient.hides(boss), SvRaidFxClient.hides(boss));
                if (boss.getHealth() <= 0) boss.setHealth(1);
                boss.deathTime = 0;
                boss.setInvisible(false);
                boss.getEntityData().set(PokemonEntity.getMOVING(), false);
                boss.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.STAND);
                stand(boss);
                mega = megaNow = body(boss, boss.yBodyRot);
                lies = MegaFightAnims.beaten(boss);
            }
            if (mega == null) mega = megaNow = new DefeatScene.Body(1.5, 1.5, 1.5, 1.5, 3);
        });
    }

    private static void start(double frame) {
        parts++;
        last = System.nanoTime();
        began = last - (long) (frame / DefeatScene.FPS * 1e9);
        heard = frame - 1;
        read = eased = frame;
    }

    private static void asked(double @Nullable [] v) {
        stopParts(false);
        MegaFightMusic.won();
        CameraType was = before;
        before = null;
        stage = Stage.CATCH;
        SvRaidFxClient.holdOutside(v == null ? null : new SvRaidIntroClient.View(new Vec3(v[0], v[1], v[2]), (float) v[3], (float) v[4]),
                was);
        say(MegaWin.IS_ASKED);
    }

    private static void leave() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || stage == Stage.FADE || stage == Stage.BLACK) return;
        CameraType was = before;
        if (stage != Stage.CATCH) drop();
        before = was;
        level = mc.level;
        stage = Stage.FADE;
        start(0);
    }

    private static void goesBlack() {
        stage = Stage.BLACK;
        start(0);
        SvRaidFxClient.clearAll();
        keepView();
        say(MegaWin.IS_BLACK);
    }

    private static void say(int what) {
        if (ClientPlayNetworking.canSend(MegaWin.Step.TYPE)) ClientPlayNetworking.send(new MegaWin.Step(what));
    }

    private static void home(MegaWin.Outside word) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (stage != Stage.BLACK) {
            drop();
            SvRaidFxClient.clearAll();
            plain = true;
            stage = Stage.BLACK;
            keepView();
        }
        start(0);
        out = word;
        level = mc.level;
        copy = -1;
        drawn = 0;
        guard("home", () -> {
            ResourceLocation item = word.stone().isEmpty() ? null : ResourceLocation.tryParse(word.stone());
            stone = item == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(item));
        });
    }

    private static float yaw(double x, double z) {
        return (float) Math.toDegrees(Math.atan2(-x, z));
    }

    private static void turn(LocalPlayer p, float yaw) {
        p.setYRot(yaw);
        p.yRotO = yaw;
        p.setXRot(0);
        p.xRotO = 0;
        p.setYHeadRot(yaw);
        p.yHeadRotO = yaw;
        p.setYBodyRot(yaw);
        p.yBodyRotO = yaw;
    }

    private static void look(Minecraft mc) {
        Vec3 feet = mc.player.position();
        Vec3 den = out.den();
        boolean right = mc.player.getMainArm() == HumanoidArm.RIGHT;
        place = DefeatPlace.stage(new DefeatAround(mc.level), new double[]{feet.x, feet.y, feet.z},
                den == null ? null : new double[]{den.x, den.y, den.z}, right);
        if (stone.isEmpty() || plain) {
            place = new DefeatScene.Stage(place.feet(), place.fx(), place.fz(), null, null, 0, 0, 0, 0);
        } else {
            turn(mc.player, yaw(place.fx(), place.fz()));
        }
        actor = new DefeatActor(mc.player.getSkin().model() == PlayerSkin.Model.SLIM, right);
        FX.height = place.fall();
        RaidDenPlus.LOGGER.debug("Mega defeat: by the den, the light {}, the trainer from {} blocks and {} degrees",
                place.point() == null ? "left out" : "in the air", place.close(), place.side());
    }

    private static void drop() {
        stage = Stage.NONE;
        MegaFightMusic.stop();
        scene = null;
        spot = null;
        level = null;
        copy = -1;
        plain = lies = told = taken = rewarded = false;
        way = 0;
        stand = new double[]{0, 0};
        mega = normal = megaNow = normalNow = null;
        out = null;
        place = null;
        stone = ItemStack.EMPTY;
        eye = null;
        endAct();
        actor = null;
        stopParts(false);
        if (before != null) Minecraft.getInstance().options.setCameraType(before);
        before = null;
    }

    private static void endAct() {
        if (cue != null && Minecraft.getInstance().player != null) BattleAnims.endAct(Minecraft.getInstance().player.getId());
        cue = null;
    }

    private static void stopParts(boolean atOnce) {
        for (ParticleStorm storm : PARTS.values()) {
            storm.setStopped(true);
            if (atOnce) {
                for (SnowstormParticle p : List.copyOf(storm.getParticles())) {
                    p.remove();
                }
            }
        }
        PARTS.clear();
    }

    private static void finish() {
        say(MegaWin.IS_BLACK);
        say(MegaWin.IS_OVER);
        drop();
    }

    private static int parts;

    public static double stoneTune() {
        return stage == Stage.OUTSIDE && !stone.isEmpty() ? MegaFightMusic.STONE_TUNE : 0;
    }

    private static double frame() {
        long now = System.nanoTime();
        if (Minecraft.getInstance().isPaused()) began += now - last;
        last = now;
        return (now - began) / 1e9 * DefeatScene.FPS;
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.level != level && (stage != Stage.BLACK || out != null)) {
            drop();
            return;
        }
        keepView();
        double f = frame();
        int part = parts;
        switch (stage) {
            case ARENA -> {
                arena(mc, f);
                if (f >= DefeatScene.ASKED) asked(spot == null || mega == null ? null : DefeatScene.asked(spot, normal(), stand));
            }
            case CATCH -> lying(mc);
            case FADE -> {
                lying(mc);
                if (f >= DefeatScene.BLACK) goesBlack();
            }
            case BLACK -> black(mc, f / DefeatScene.FPS);
            case OUTSIDE -> outside(mc, f);
            case BACK -> {
                if (f >= (way == 0 ? 2 * DefeatScene.DIP : DefeatScene.BACK)) finish();
            }
            default -> {
            }
        }
        if (part == parts) heard = f;
    }

    private static void arena(Minecraft mc, double f) {
        PokemonEntity boss = entity(scene.boss());
        if (boss != null && lies) {
            MegaFightAnims.hold(boss);
        } else if (boss != null && f >= 30) {
            MegaFightAnims.asleep(boss);
        }
        if (f > DefeatScene.LIT - 20) lying(mc);
        if (crossed(f, DefeatScene.CHANGE - DefeatScene.SWELL)) play(MegaFightSounds.BOSS_DEFEAT);
        if (crossed(f, DefeatScene.TUNE)) MegaFightMusic.won();
        for (DefeatScene.Part part : DefeatScene.PARTS) {
            ParticleStorm storm = PARTS.get(part.name());
            if (storm == null && f >= part.from() && f < Math.max(part.to(), part.from() + 5)) {
                start(mc, part.name(), f);
            } else if (storm != null && f >= part.to()) {
                storm.setStopped(true);
            }
        }
    }

    private static void lying(Minecraft mc) {
        if (plain || scene == null) return;
        if (entity(copy) == null) find(mc);
        PokemonEntity e = entity(copy);
        if (e != null) MegaFightAnims.asleep(e);
    }

    private static void black(Minecraft mc, double seconds) {
        if (out == null) {
            if (seconds > HOME_WAIT) finish();
            return;
        }
        if (place == null) {
            boolean here = true;
            for (int x = -CHUNKS; x <= CHUNKS && here; x++) {
                for (int z = -CHUNKS; z <= CHUNKS; z++) {
                    here &= mc.level.hasChunk((mc.player.getBlockX() >> 4) + x, (mc.player.getBlockZ() >> 4) + z);
                }
            }
            if (here || seconds > DRAWN_WAIT) look(mc);
            return;
        }
        drawn = mc.levelRenderer.hasRenderedAllSections() ? drawn + 1 : 0;
        if (drawn < SETTLE && seconds < DRAWN_WAIT) return;
        stage = Stage.OUTSIDE;
        start(place.start());
    }

    private static void outside(Minecraft mc, double g) {
        if (g >= DefeatScene.EASED) endAct();
        if (!stone.isEmpty()) {
            if (place.point() != null) {
                if (crossed(g, Math.max(0, place.start()))) {
                    play(MegaFightSounds.STONE_LIGHT);
                    MegaFightMusic.stoneForms();
                }
                if (crossed(g, DefeatScene.FLASH - 1)) play(MegaFightSounds.STONE_FORMS);
            }
            if (place.close() > 0 && crossed(g, DefeatScene.TRAINER - 9)) play(MegaFightSounds.STONE_COMES);
            if (crossed(g, Math.min(DefeatScene.HELD, place.over()))) MegaFightMusic.stone();
        }
        if (!taken && !stone.isEmpty() && g >= Math.min(DefeatScene.FIST, place.over())) {
            taken = true;
            say(MegaWin.IS_TAKEN);
        }
        if (g < place.over()) return;
        if (!told) {
            told = true;
            say(MegaWin.IS_OVER);
        }
        if (SvRaidWinClient.showing()) {
            rewarded = true;
        } else if (rewarded || g > place.over() + REWARDS_WAIT) {
            endAct();
            double[] own = own(mc);
            way = own == null ? 0 : DefeatPlace.home(new DefeatAround(mc.level), place, own);
            stage = Stage.BACK;
            start(0);
            if (DefeatScene.outside(g, place) == null) finish();
        }
    }

    private static double @Nullable [] own(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (before == CameraType.THIRD_PERSON_FRONT) return null;
        Vec3 at = p.getEyePosition();
        if (before == null || before == CameraType.THIRD_PERSON_BACK) {
            Vec3 back = at.subtract(p.getViewVector(1).scale(4 * p.getScale()));
            double far = new DefeatAround(mc.level).way(new double[]{at.x, at.y, at.z}, new double[]{back.x, back.y, back.z});
            at = at.lerp(back, far < 1 ? Math.max(0, far - 0.03) : 1);
        }
        return new double[]{at.x, at.y, at.z, p.getYRot(), p.getXRot(), mc.options.fov().get()};
    }

    private static boolean crossed(double f, double at) {
        return heard < at && f >= at;
    }

    private static void play(SoundEvent sound) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1f, 1f));
    }

    private static @Nullable PokemonEntity entity(int id) {
        ClientLevel now = Minecraft.getInstance().level;
        return now != null && id >= 0 && now.getEntity(id) instanceof PokemonEntity e ? e : null;
    }

    private static void find(Minecraft mc) {
        for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, new AABB(scene.at(), scene.at()).inflate(2.5))) {
            if (e.getId() == scene.boss() || e.getOwnerUUID() != null || e.isRemoved()) continue;
            copy = e.getId();
            return;
        }
    }

    private static DefeatScene.@Nullable Body body(PokemonEntity e, float yaw) {
        double[] most = MegaEntranceClient.extents(e, yaw);
        if (most == null) return null;
        double h = Math.max(0.3, e.getBbHeight());
        double w = Math.max(0.3, e.getBbWidth());
        double far = 5 * h + w;
        return new DefeatScene.Body(Mth.clamp(most[0], 0.1, far), Mth.clamp(most[1], 0.1, far), Mth.clamp(most[4], 0.1, far),
                Mth.clamp(most[5], 0.1, far), Mth.clamp(most[3], 0.2, 5 * h));
    }

    private static void follow(double f) {
        boolean first = DefeatScene.megaShows(f);
        PokemonEntity e = entity(first ? scene.boss() : copy);
        if (e != null && f - read >= READ_EVERY) {
            read = f;
            DefeatScene.Body b = body(e, yaw(spot.fx(), spot.fz()));
            if (b != null && first) {
                megaNow = b;
            } else if (b != null) {
                if (normal == null || f < DefeatScene.CHANGE + 4) normal = b;
                normalNow = b;
            }
        }
        double on = f - eased;
        eased = f;
        mega = mega.to(megaNow, on);
        if (normal != null) normal = normal.to(normalNow, on);
    }

    private static DefeatScene.Body normal() {
        return normal == null ? mega : normal;
    }

    private static void stand(@Nullable PokemonEntity e) {
        if (e == null) return;
        e.setPos(spot.x(), spot.y(), spot.z());
        e.xo = e.xOld = spot.x();
        e.yo = e.yOld = spot.y();
        e.zo = e.zOld = spot.z();
        float yaw = yaw(spot.fx(), spot.fz());
        e.setYRot(yaw);
        e.yRotO = yaw;
        e.setXRot(0);
        e.xRotO = 0;
        e.setYHeadRot(yaw);
        e.yHeadRotO = yaw;
        e.setYBodyRot(yaw);
        e.yBodyRotO = yaw;
    }

    public static boolean active() {
        return stage != Stage.NONE && stage != Stage.CATCH;
    }

    public static boolean covering() {
        return stage == Stage.BLACK;
    }

    public static double black() {
        return switch (stage) {
            case NONE, ARENA, CATCH -> 0;
            case FADE -> DefeatScene.black(frame());
            case BLACK -> 1;
            case OUTSIDE -> DefeatScene.lifting(frame() - place.start());
            case BACK -> way != 0 ? 0 : 1 - DefeatScene.ease(Math.abs(frame() - DefeatScene.DIP), 0.5, DefeatScene.DIP);
        };
    }

    public static void bar(GuiGraphics graphics) {
        if (stage != Stage.ARENA) return;
        double f = frame();
        if (f < DefeatScene.BAR) {
            guard("bar", () -> MegaFightHud.bossOnly(graphics, DefeatScene.ease(f, DefeatScene.BAR - 6, DefeatScene.BAR)));
        }
    }

    public static float dark() {
        return stage == Stage.ARENA ? (float) DefeatScene.dark(frame()) : 0;
    }

    static void keepView() {
        if (stage == Stage.NONE || stage == Stage.CATCH || stage == Stage.FADE || stage == Stage.BACK && camera() == null) return;
        Minecraft mc = Minecraft.getInstance();
        CameraType now = mc.options.getCameraType();
        if (now == CameraType.THIRD_PERSON_BACK) return;
        if (before == null) before = now;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    private static double @Nullable [] camera() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != level) return null;
        switch (stage) {
            case ARENA -> {
                if (spot == null || mega == null) return null;
                double aspect = mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight());
                return DefeatScene.camera(frame(), spot, mega, normal(), stand, aspect);
            }
            case BLACK, OUTSIDE -> {
                return place == null ? null : DefeatScene.outside(stage == Stage.OUTSIDE ? frame() : place.start(), place);
            }
            case BACK -> {
                double f = frame();
                double[] own = way == 0 ? null : own(mc);
                if (own != null) return DefeatScene.home(Math.min(1, f / DefeatScene.BACK), place, own, way);
                return f < DefeatScene.DIP ? DefeatScene.outside(DefeatScene.HELD, place) : null;
            }
            default -> {
                return null;
            }
        }
    }

    public static SvRaidIntroClient.@Nullable View view() {
        if (stage == Stage.NONE) return null;
        SvRaidIntroClient.View[] now = new SvRaidIntroClient.View[1];
        guard("camera", () -> {
            boolean arena = stage == Stage.ARENA && Minecraft.getInstance().level == level && spot != null && mega != null;
            if (arena) {
                stand(entity(scene.boss()));
                stand(entity(copy));
                follow(frame());
            }
            double[] v = camera();
            eye = v == null ? null : new Vec3(v[0], v[1], v[2]);
            if (arena && eye != null) parts(eye);
            if (stage == Stage.OUTSIDE) acts(frame());
            if (stage == Stage.BACK && v == null && before != null) {
                Minecraft.getInstance().options.setCameraType(before);
                before = null;
            }
            if (v != null) now[0] = new SvRaidIntroClient.View(eye, (float) v[3], (float) v[4]);
        });
        return now[0];
    }

    public static boolean hides(Entity e) {
        if (stage == Stage.NONE || MegaEntranceClient.measuring()) return false;
        if (out == null) {
            if (scene == null) return false;
            double f = stage == Stage.ARENA ? frame() : DefeatScene.ASKED;
            if (e.getId() == scene.boss()) return !DefeatScene.megaShows(f);
            if (stage != Stage.ARENA) return false;
            if (e.getId() == copy) return DefeatScene.megaShows(f);
            return e instanceof PokemonEntity || e instanceof Player && f < DefeatScene.TURNS;
        }
        if (place == null || eye == null) return false;
        boolean own = e == Minecraft.getInstance().player;
        if (stage == Stage.BACK && own) return eye.distanceToSqr(e.getEyePosition()) < CLOSE * CLOSE;
        boolean air = place
                .shown(stage == Stage.OUTSIDE ? frame() : stage == Stage.BACK ? DefeatScene.HELD : place.start()) < DefeatScene.TRAINER
                && place.point() != null;
        if (own) return air;
        double[] to = air ? place.point() : new double[]{place.feet()[0], place.feet()[1] + 1.2, place.feet()[2]};
        Vec3 way = new Vec3(to[0], to[1], to[2]).subtract(eye);
        Vec3 at = e.position().add(0, e.getBbHeight() / 2, 0).subtract(eye);
        double k = Mth.clamp(at.dot(way) / Math.max(1e-6, way.lengthSqr()), 0, 1);
        return at.subtract(way.scale(k)).length() < 0.5 + 0.6 * Math.max(e.getBbWidth(), e.getBbHeight());
    }

    private static boolean ours(Entity e) {
        return stage == Stage.ARENA && !MegaEntranceClient.measuring() && scene != null && (e.getId() == scene.boss() || e.getId() == copy);
    }

    public static float light(Entity e) {
        return ours(e) ? (float) DefeatScene.light(frame()) : 0;
    }

    public static float edge(Entity e) {
        return ours(e) ? (float) DefeatScene.edge(frame()) : 0;
    }

    static @Nullable Entity hazed() {
        if (stage != Stage.ARENA || scene == null) return null;
        PokemonEntity e = entity(scene.boss());
        return e != null ? e : entity(copy);
    }

    static double haze() {
        return stage == Stage.ARENA ? DefeatScene.haze(frame()) : 0;
    }

    private static final class Cue implements BattleAnims.Act {
        final DefeatActor who;
        double at, yaw, pitch;
        long given;
        float facing;

        Cue(DefeatActor who) {
            this.who = who;
        }

        private double now() {
            return at + Math.min(1, (System.nanoTime() - given) / 1e9) * DefeatScene.FPS;
        }

        @Override
        public BattleMotions.Body body() {
            return who.body(now(), yaw, pitch);
        }

        @Override
        public float facing() {
            return facing;
        }

        @Override
        public double[] cape() {
            return who.cape(now());
        }
    }

    private static void acts(double g) {
        Minecraft mc = Minecraft.getInstance();
        if (actor == null || mc.player == null || place.close() <= 0 || g < DefeatScene.TRAINER - 8 || g >= DefeatScene.EASED) return;
        if (cue == null) cue = new Cue(actor);
        double[] s = stoneAt(g);
        double[] p = place.feet();
        double x = s[0] - p[0];
        double y = s[1] - p[1] - DefeatScene.HEAD;
        double z = s[2] - p[2];
        double ahead = x * place.fx() + z * place.fz();
        double right = z * place.fx() - x * place.fz();
        cue.at = Math.max(DefeatScene.TRAINER, g);
        cue.given = System.nanoTime();
        cue.yaw = Math.toDegrees(Math.atan2(right, Math.max(0.1, ahead)));
        cue.pitch = -Math.toDegrees(Math.atan2(y, Math.max(0.1, Math.hypot(ahead, right))));
        cue.facing = yaw(place.fx(), place.fz());
        turn(mc.player, cue.facing);
        BattleAnims.act(mc.player.getId(), cue);
    }

    private static double[] palm(double g) {
        double[] p = actor.palm(Math.max(DefeatScene.TRAINER, g));
        return place.at(p[2], p[0], p[1]);
    }

    private static double[] stoneAt(double g) {
        double[] palm = palm(g);
        return DefeatFx.stoneAt(g, place.point() == null ? palm : place.point(), palm, place.fall());
    }

    private static boolean stoneShot(double g) {
        return stage == Stage.OUTSIDE && actor != null && !stone.isEmpty()
                && (g < DefeatScene.TRAINER ? place.point() != null : place.close() > 0);
    }

    private static void stone(WorldRenderContext ctx) {
        if (stage != Stage.OUTSIDE || ctx.consumers() == null || ctx.matrixStack() == null) return;
        Minecraft mc = Minecraft.getInstance();
        double g = place.shown(frame());
        if (!stoneShot(g) || g >= DefeatScene.EASED || mc.player == null || inHand(mc.player)) return;
        double[] s = stoneAt(g);
        if (s[4] <= 0) return;
        Vec3 cam = ctx.camera().getPosition();
        double[][] a = actor.item(g, place, s, new double[]{cam.x, cam.y, cam.z});
        BlockPos on = BlockPos.containing(mc.player.getEyePosition());
        float dim = (float) DefeatScene.ease(g, DefeatScene.FIST - 6, DefeatScene.FIST);
        int light = LightTexture.pack(Math.round(Mth.lerp(dim, 15, mc.level.getBrightness(LightLayer.BLOCK, on))),
                Math.round(Mth.lerp(dim, 15, mc.level.getBrightness(LightLayer.SKY, on))));
        PoseStack pose = ctx.matrixStack();
        pose.pushPose();
        pose.translate(s[0] - cam.x, s[1] - cam.y, s[2] - cam.z);
        pose.mulPose(new Quaternionf().setFromNormalized(new Matrix3f((float) a[0][0], (float) a[0][1], (float) a[0][2], (float) a[1][0],
                (float) a[1][1], (float) a[1][2], (float) a[2][0], (float) a[2][1], (float) a[2][2])));
        pose.scale((float) s[3], (float) s[3], (float) s[3]);
        mc.getItemRenderer()
                .renderStatic(stone, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, ctx.consumers(), mc.level, 0);
        pose.popPose();
    }

    public static boolean emptyHanded(Entity e) {
        return stage == Stage.OUTSIDE && !stone.isEmpty() && e == Minecraft.getInstance().player && !inHand(e);
    }

    public static boolean inHand(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return (stage == Stage.OUTSIDE || stage == Stage.BACK) && taken && !stone.isEmpty() && e == mc.player
                && mc.player.getMainHandItem().is(stone.getItem());
    }

    private static void corners(EntranceFx.Batch b, double left, VertexConsumer to) {
        for (int k = 0; k < b.n; k++) {
            to.addVertex(b.at[k * 5], b.at[k * 5 + 1], b.at[k * 5 + 2])
                    .setUv(b.at[k * 5 + 3], b.at[k * 5 + 4])
                    .setColor((int) ((b.colour[k] >>> 24) * left) << 24 | b.colour[k] & 0xFFFFFF);
        }
    }

    private static void light(WorldRenderContext ctx) {
        if (stage != Stage.ARENA && stage != Stage.OUTSIDE) return;
        Vec3 cam = ctx.camera().getPosition();
        double[] from = {cam.x, cam.y, cam.z};
        double f = frame();
        if (stage == Stage.ARENA) {
            if (spot == null || mega == null || f < DefeatFx.CHARGE) return;
            FX.arena(f, DefeatScene.lit(spot, mega, normal()), from);
        } else {
            f = place.shown(f);
            if (!stoneShot(f)) return;
            double[] palm = palm(f);
            FX.stone(f, place.point() == null ? palm : place.point(), palm, place.fx(), place.fz(), from);
        }
        double left = stage == Stage.ARENA ? DefeatScene.left(f) : 1;
        for (int i = 0; i < DefeatFx.BATCHES; i++) {
            EntranceFx.Batch b = FX.batches[i];
            if (b.n > 0) {
                RaidRender.over(
                        RaidRender.texColor("mega_defeat_light", TEXTURES[i],
                                DefeatFx.ADDED[i] ? RaidRender.Blend.LIGHTNING : RaidRender.Blend.TRANSLUCENT, false),
                        to -> corners(b, left, to));
            }
        }
    }

    private static Vec3 at(String part) {
        double[] at = DefeatScene.partAt(part, spot, mega);
        return new Vec3(at[0], at[1], at[2]);
    }

    private static void start(Minecraft mc, String part, double f) {
        ResourceLocation id = MegaEvolveFx.id(part);
        BedrockParticleOptions effect = BedrockParticleOptionsRepository.INSTANCE.getEffect(id);
        if (effect == null) {
            RaidDenPlus.LOGGER.debug("Mega defeat: Mega Showdown's {} isn't loaded", id);
            return;
        }
        ParticleStorm storm = ParticleStorm.Companion.createAtPosition(mc.level, effect, at(part));
        double size = DefeatScene.partSize(mega);
        storm.getRuntime().getEnvironment().query.addFunction("entity_size", params -> new DoubleValue(size));
        storm.getEmitterSpaceMatrix().updateMatrix(new Matrix4f());
        PARTS.put(part, storm);
        storm.getEmitterSpaceMatrix().updatePosition(at(part));
        storm.spawn();
    }

    private static void parts(Vec3 from) {
        for (Map.Entry<String, ParticleStorm> e : PARTS.entrySet()) {
            e.getValue().getEmitterSpaceMatrix().updatePosition(at(e.getKey()));
            for (SnowstormParticle p : List.copyOf(e.getValue().getParticles())) {
                if (from.distanceToSqr(p.getX(), p.getY(), p.getZ()) < DefeatScene.CLOSE * DefeatScene.CLOSE) p.remove();
            }
        }
    }
}
