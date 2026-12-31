package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity.CaptureState;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battleanim.*;
import dev.raiddenplus.battleanim.gestures.Gestures;
import dev.raiddenplus.dialogue.DialogueScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.io.Reader;
import java.util.*;

import static dev.raiddenplus.compat.SvRaidIntroClient.playRaidSound;

public final class TeraCatchClient {
    private static final double MAX_END_SECONDS = 8;
    private static final double SEAL_DISTANCE = 0.005;
    private static final int EFFECTS_ORDER = 60;
    private static final int DARK_ORDER = 48;
    private static final int BALL_ORDER = 49;
    private static final int SEAL_ORDER = 1000;
    private static final byte BEAM_TAKE_IN = 3;
    private static final byte BEAM_LET_OUT = 2;
    private static final byte BEAM_NONE = 0;
    private static final MultiBufferSource.BufferSource BALL_BUFFERS = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 14));
    private static final RenderStateShard.TexturingStateShard IGNORES_DEPTH =
            new RenderStateShard.TexturingStateShard("raid_den_plus_over", () -> {
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
    }, () -> {
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableDepthTest();
    });

    private record Cue(double frame, Runnable action) {}

    private record RunningScene(TeraCatch.Play play, long startedAt, ClientLevel level, int colour, float yaw, TeraCatchPlan plan,
            Component name, CatchBall ball, List<Cue> cues) {
        double getFrame() {
            return Math.min(plan.result.getEndFrame() - 0.5,
                    TeraCatchPlan.SCENE_START + (SceneClock.nanos() - startedAt) / 1e9 * TeraCatchPlan.FPS);
        }

        @Nullable Entity getPokemon() { return level.getEntity(play.entityId()); }
        void addCue(double frame, Runnable action) { cues.add(new Cue(frame, action)); }
    }

    private static @Nullable RunningScene scene;
    private static @Nullable DialogueScreen gotchaScreen;
    private static boolean gotchaShown;
    private static long endedAt;
    private static @Nullable CatchTracks tracks;
    private static @Nullable RenderType darkType, sealType;
    private static boolean drawFailed;

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(TeraCatch.Play.TYPE, (payload, context) -> start(payload));
        ClientTickEvents.END_CLIENT_TICK.register(TeraCatchClient::tick);
        LeftWorld.onLeave(TeraCatchClient::finish);
        RaidRender.addCollector(false, TeraCatchClient::draw);
    }

    private static CatchTracks getTracks() {
        if (tracks != null) return tracks;
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(RaidDenPlus.id("sv_raid/catch_cameras.json"))) {
            tracks = CatchTracks.read(reader);
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Couldn't read the Tera catch's cameras", e);
            tracks = new CatchTracks();
        }
        return tracks;
    }

    private static void start(TeraCatch.Play play) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        finish();
        Entity pokemon = mc.level.getEntity(play.entityId());
        Vec3 player = mc.player.position();
        Vec3 look = mc.player.getLookAngle();
        Vec3 bossPos = pokemon == null ? SvRaidDensClient.getBossPos() : pokemon.position();
        Vec3 feet = bossPos;
        if (bossPos == null) feet = player.add(new Vec3(look.x, 0, look.z).normalize().scale(9));
        Vec3 toBoss = feet.subtract(player).multiply(1, 0, 1);
        if (toBoss.lengthSqr() < 0.04) toBoss = look;
        float yaw = (float) Math.toDegrees(Math.atan2(-toBoss.x, toBoss.z));
        ResourceLocation ballId = ResourceLocation.tryParse(play.ball());
        PokeBall thrownBall = ballId == null ? null : PokeBalls.getPokeBall(ballId);
        PokeBall ball = thrownBall == null ? PokeBalls.INSTANCE.getPOKE_BALL() : thrownBall;
        ThirdPerson.hold(mc);
        MaxCatchClient.turnPlayer(mc, yaw);
        int playerId = mc.player.getId();
        boolean hasPose = BattleAnims.startTeraCatch(playerId, ball) && BattleAnims.getCatchBallPosition(playerId, 0) != null;
        TeraCatchPlan plan = new TeraCatchPlan(getTracks(), createObstacles(mc), play.toShow(), feet,
                SvRaidIntroClient.getDrawnHeight(pokemon), SvRaidIntroClient.getDrawnWidth(pokemon), player, look, hasPose ? frame -> {
                    Vec3 pos = BattleAnims.getCatchBallPosition(playerId, (frame - TeraCatchPlan.SCENE_START) / TeraCatchPlan.FPS);
                    if (pos != null) return pos;
                    return player.add(0, 1.25, 0);
                } : null, hasPose ? BattleAnims.getHandBallRadius(playerId) : 0.127);
        drawFailed = false;
        scene = new RunningScene(play, SceneClock.nanos(), mc.level, SvDenRenderer.getTeraColour(play.tera()), yaw, plan,
                pokemon == null ? Component.empty() : pokemon.getName(), new CatchBall(mc.level, ball), new ArrayList<>());
        gotchaShown = false;
        endedAt = -1;
        addCues(scene);
        facePlayer(scene);
        RaidMusic.stop();
        BattleMusicController.INSTANCE.endMusic();
    }

    private static TeraCatchPlan.Obstacles createObstacles(Minecraft mc) {
        return new TeraCatchPlan.Obstacles() {
            @Override public boolean isClear(Vec3 cameraPos, Vec3 target) {
                return MaxCatchClient.isViewClear(mc, cameraPos, target);
            }

            @Override public double getAspectRatio() { return MaxCatchClient.getAspectRatio(); }

            @Override
            public double getGroundHeight(Vec3 start) {
                BlockPos top = BlockPos.containing(start.x, start.y + 0.6, start.z);
                for (int i = 0; i < 5; i++) {
                    BlockPos pos = top.below(i);
                    VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
                    if (!shape.isEmpty()) return pos.getY() + shape.max(Direction.Axis.Y);
                }
                return Double.NaN;
            }
        };
    }

    private static void addCues(RunningScene scene) {
        TeraCatchPlan.CatchResult result = scene.plan.result;
        CatchBall ball = scene.ball;
        scene.addCue(2, () -> playRaidSound("raid_catch_1"));
        scene.addCue(242, () -> playRaidSound("raid_catch_2"));
        scene.addCue(TeraCatchPlan.GALAXY_START, () -> playRaidSound("raid_catch_3"));
        scene.addCue(TeraCatchPlan.LIGHT_START, () -> playRaidSound("raid_catch_4"));
        scene.addCue(734, () -> playRaidSound("raid_catch_5"));
        scene.addCue(889, () -> playRaidSound("raid_catch_6"));
        scene.addCue(TeraCatchPlan.BALL_OPENS, () -> {
            ball.setPose("open");
            ball.playEffect("casual/sendflash");
            if (scene.getPokemon() instanceof PokemonEntity pokemon && pokemon.getDelegate() instanceof PokemonClientDelegate delegate) {
                delegate.addFirstAnimation(Set.of("recoil"));
            }
        });

        addSparkCues(scene, TeraCatchPlan.BALL_OPENS);
        scene.addCue(TeraCatchPlan.BEAM_START, () -> {
            ball.playBeamSound();
            setBeam(scene, BEAM_TAKE_IN);
        });
        scene.addCue(TeraCatchPlan.BALL_SHUTS, () -> ball.setPose("shut"));
        scene.addCue(TeraCatchPlan.BALL_LANDS, () -> ball.entity.setCaptureState(result.critical() ? CaptureState.CRITICAL
                : CaptureState.SHAKE));
        if (result.hasShakes()) scene.addCue(TeraCatchPlan.SHAKE_START, () -> ball.shake(result.shakes()));
        if (result.caught()) {
            scene.addCue(result.getResultFrame(), () -> ball.entity.setCaptureState(CaptureState.CAPTURED));
            scene.addCue(result.getGotchaFrame(), () -> playRaidSound("raid_catch_jingle"));
        } else {
            scene.addCue(result.getResultFrame(), () -> {
                ball.entity.setCaptureState(CaptureState.BROKEN_FREE);
                setBeam(scene, BEAM_LET_OUT);
            });
            scene.addCue(result.getResultFrame() + 6, () -> ball.playEffect("casual/sendflash"));
            addSparkCues(scene, result.getResultFrame() + 6);
        }
        scene.cues.sort(Comparator.comparingDouble(Cue::frame));
    }

    private static void addSparkCues(RunningScene scene, double flashFrame) {
        scene.addCue(flashFrame + 1, () -> {
            scene.ball.playEffect("casual/ballsparks");
            scene.ball.playEffect("casual/ballsendsparkle");
        });
        scene.addCue(flashFrame + 25, () -> {
            Vec3 middle = scene.plan.getMiddle();
            Vec3 toBall = scene.plan.getBall(scene.getFrame()).pos().subtract(middle);
            double distance = Math.max(0, Math.max(scene.plan.height, scene.plan.width) / 2 - 1);
            scene.ball.playEffect("ballsparkle", middle.add(toBall.normalize().scale(Math.min(distance, toBall.length()))).add(0, -1.5, 0));
        });
    }

    private static void setBeam(RunningScene scene, byte mode) {
        if (!(scene.getPokemon() instanceof PokemonEntity pokemon) || !(pokemon.getDelegate() instanceof PokemonClientDelegate delegate)) {
            return;
        }
        delegate.setPhaseTarget(mode == BEAM_TAKE_IN ? scene.ball.entity : null);
        if (mode == BEAM_LET_OUT) delegate.setBallDone(true);
        pokemon.getEntityData().set(PokemonEntity.getBEAM_MODE(), mode);
        if (mode == BEAM_NONE) delegate.setActiveSendoutScale(1);
    }

    private static void closeGotcha() {
        Minecraft mc = Minecraft.getInstance();
        if (gotchaScreen != null && mc.screen == gotchaScreen) mc.setScreen(null);
        gotchaScreen = null;
    }

    private static void facePlayer(RunningScene scene) {
        if (!(scene.getPokemon() instanceof LivingEntity pokemon)) return;
        float yaw = Mth.wrapDegrees(scene.yaw + 180);
        pokemon.setYRot(yaw);
        pokemon.yRotO = pokemon.yBodyRot = pokemon.yBodyRotO = pokemon.yHeadRot = pokemon.yHeadRotO = yaw;
    }

    private static void tick(Minecraft mc) {
        RunningScene current = scene;
        if (current == null) return;
        if (mc.level == null || mc.player == null || mc.level != current.level) {
            finish();
            return;
        }

        ThirdPerson.hold(mc);
        double frame = current.getFrame();
        if (frame < TeraCatchPlan.FLIGHT_START) MaxCatchClient.turnPlayer(mc, current.yaw);
        facePlayer(current);
        while (!current.cues.isEmpty() && frame >= current.cues.getFirst().frame) current.cues.removeFirst().action.run();
        if (frame >= TeraCatchPlan.FLIGHT_START && !mc.isPaused()) current.ball.tick();
        if (!gotchaShown && current.plan.result.caught() && frame >= current.plan.result.getGotchaFrame() && mc.screen == null) {
            gotchaShown = true;
            Component gotcha = Component.translatable("raid_den_plus.sv_raid.gotcha", current.name);
            gotchaScreen = DialogueScreen.create(-1, Component.empty(), gotcha, List.of(), row -> closeGotcha());
            mc.setScreen(gotchaScreen);
        }

        if (frame < current.plan.result.getEndFrame() - 1) return;
        if (endedAt < 0) endedAt = SceneClock.nanos();
        if (current.play.preview() || (SceneClock.nanos() - endedAt) / 1e9 > MAX_END_SECONDS) finish();
    }

    static void onRewards() { if (scene != null && !scene.play.preview()) finish(); }

    private static void finish() {
        RunningScene current = scene;
        if (current == null) return;
        scene = null;
        closeGotcha();
        setBeam(current, BEAM_NONE);
        current.ball.entity.discard();
        ThirdPerson.release(Minecraft.getInstance());
    }

    static boolean isPlaying() { return scene != null; }

    static SvRaidFxClient.@Nullable View getView() {
        if (scene == null) return null;
        TeraCatchPlan.Cam camera = scene.plan.getCamera(scene.getFrame());
        return RaidCamera.lookFrom(camera.pos(), camera.pos().add(camera.direction().scale(10)));
    }

    static double getFieldOfView() {
        if (scene == null) return 40;
        return scene.plan.getCamera(scene.getFrame()).fov();
    }

    public static boolean isTarget(Entity entity) {
        return scene != null && entity.getId() == scene.play.entityId();
    }

    static boolean isHidden(Entity entity) {
        if (scene == null) return false;
        double frame = scene.getFrame();
        if (isTarget(entity)) return !scene.plan.isPokemonOut(frame);
        return entity != Minecraft.getInstance().player || frame >= TeraCatchPlan.SPACE_CLOSED;
    }

    public static boolean isShown(Entity entity) { return isTarget(entity) && !isHidden(entity); }

    public static boolean hidesHands(Entity entity) {
        return scene != null && entity == Minecraft.getInstance().player;
    }

    private static void draw(WorldRenderContext context) {
        RunningScene current = scene;
        if (current == null || drawFailed) return;

        try {
            double frame = current.getFrame();
            Minecraft mc = Minecraft.getInstance();
            if (mc.isPaused()) {
                BattleAnims.holdGestureAt(mc.player.getId(), Gestures.TERA_CATCH, (frame - TeraCatchPlan.SCENE_START) / TeraCatchPlan.FPS);
            }
            TeraCatchPlan.Cam camera = current.plan.getCamera(frame);
            Vec3 cameraPos = context.camera().getPosition();
            TeraCatchPlan.Ball ball = current.plan.getBall(frame);
            float partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);

            boolean inSpace = TeraCatchPlan.isInSpace(frame);
            if (inSpace) drawDark(current.plan, frame, camera, cameraPos);
            if (frame >= TeraCatchPlan.FLIGHT_START) {
                current.ball.moveTo(ball);
                current.ball.draw(inSpace ? CatchBall.INVISIBLE_BUFFERS : BALL_BUFFERS, cameraPos, partialTick);
                if (inSpace) current.ball.submit(BALL_ORDER, cameraPos);
                if (current.getPokemon() instanceof PokemonEntity pokemon && !isHidden(pokemon)) {
                    RecallBeams.drawFarBeam(pokemon, current.ball.getLidPos(), BALL_BUFFERS, cameraPos, partialTick);
                }
                BALL_BUFFERS.endBatch();
                current.ball.submitCrystal(current.plan, frame, current.play.tera(), current.colour, cameraPos, EFFECTS_ORDER - 10);
            } else if (ball.isVisible()) {
                current.ball.moveTo(ball);
                BattleBall.drawInWorld(inSpace ? current.ball.recordQuads(cameraPos) : BALL_BUFFERS, cameraPos,
                        current.ball.entity.getPokeBall(), ball.pos().x, ball.pos().y, ball.pos().z,
                        Math.toDegrees(Math.atan2(-ball.front().x, -ball.front().z)), 0, 0, ball.radius() / BattleBall.CENTRE_HEIGHT,
                        partialTick, null, false);
                if (inSpace) current.ball.submit(BALL_ORDER, cameraPos);
                BALL_BUFFERS.endBatch();
            }
            TeraCatchQuads effects = new TeraCatchQuads(cameraPos);
            TeraCatchFx.draw(current.plan, frame, current.colour, camera, effects);
            int[] order = {EFFECTS_ORDER};
            effects.drawLayers((texture, isGlow, quads) -> {
                String name = (isGlow ? "tera_catch_glow_" : "tera_catch_") + texture.substring(texture.indexOf('/') + 1);
                RaidRender.Blend blend = isGlow ? RaidRender.Blend.ADDITIVE : RaidRender.Blend.TRANSLUCENT;
                RaidRender.submit(order[0]++, RaidRender.getTexColorType(name, getTexture(texture), blend, !isGlow), consumer -> {
                    for (TeraCatchQuads.Quad quad : quads) {
                        addCorner(consumer, quad.a(), cameraPos, quad.u0(), quad.v0(), quad.argb());
                        addCorner(consumer, quad.b(), cameraPos, quad.u0(), quad.v1(), quad.argb());
                        addCorner(consumer, quad.c(), cameraPos, quad.u1(), quad.v1(), quad.argb());
                        addCorner(consumer, quad.d(), cameraPos, quad.u1(), quad.v0(), quad.argb());
                    }
                });
            });
        } catch (RuntimeException e) {
            drawFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Tera catch's ball and effects", e);
        }
    }

    private static void addCorner(VertexConsumer consumer, Vec3 pos, Vec3 cameraPos, float u, float v, int argb) {
        consumer.addVertex((float) (pos.x - cameraPos.x), (float) (pos.y - cameraPos.y), (float) (pos.z - cameraPos.z)).setUv(u, v)
                .setColor(argb);
    }

    private static RenderType createDarkType(String name, RenderStateShard.WriteMaskStateShard writes, int stage) {
        return AfterPack.wrapType(RenderType.create("raid_den_plus_tera_catch_" + name, DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS, 1536, false, false, RenderType.CompositeState.builder()
                .setShaderState(RenderStateShard.POSITION_COLOR_SHADER).setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
                .setCullState(RenderStateShard.NO_CULL).setDepthTestState(RenderStateShard.NO_DEPTH_TEST).setTexturingState(IGNORES_DEPTH)
                .setWriteMaskState(writes).createCompositeState(false)), false, stage, false, null);
    }

    // Blacks out the den for the catch scene. It's drawn again as just depth to stop anything covering the scene later
    private static void drawDark(TeraCatchPlan plan, double frame, TeraCatchPlan.Cam camera, Vec3 cameraPos) {
        if (darkType == null) darkType = createDarkType("dark", RenderStateShard.COLOR_DEPTH_WRITE, AfterPack.EARLY);
        if (sealType == null) sealType = createDarkType("seal", RenderStateShard.DEPTH_WRITE, AfterPack.LATE);
        RaidRender.submit(DARK_ORDER, darkType, consumer -> TeraCatchFx.drawDark(plan, frame, camera,
                corners -> addDarkQuad(consumer, cameraPos, 1, corners)));
        RaidRender.submit(SEAL_ORDER, sealType, consumer -> TeraCatchFx.drawDark(plan, frame, camera,
                corners -> addDarkQuad(consumer, cameraPos, SEAL_DISTANCE, corners)));
    }

    private static void addDarkQuad(VertexConsumer consumer, Vec3 cameraPos, double distance, Vec3[] corners) {
        for (Vec3 corner : corners) {
            consumer.addVertex((float) ((corner.x - cameraPos.x) * distance), (float) ((corner.y - cameraPos.y) * distance),
                    (float) ((corner.z - cameraPos.z) * distance)).setColor(TeraCatchFx.DARK_COLOUR);
        }
    }

    static boolean hidesLights(boolean hasShaderPack) {
        if (scene == null || drawFailed) return false;
        double frame = scene.getFrame();
        return TeraCatchPlan.isSpaceClosed(frame) || hasShaderPack && TeraCatchPlan.isInSpace(frame);
    }

    static ResourceLocation getTexture(String name) {
        if (name.startsWith("minecraft:")) {
            return ResourceLocation.withDefaultNamespace("textures/" + name.substring(10) + ".png");
        }
        return RaidDenPlus.id("textures/" + name + ".png");
    }
}
