package dev.raiddenplus.compat;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.sound.BattleMusicController;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battle.RaidMusic;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleBall;
import dev.raiddenplus.battleanim.RecallBeams;
import dev.raiddenplus.dialogue.TalkScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Plays the Tera Raid catch on this player's client (TeraCatch.Play). Camera, ball and timing come from TeraCatchPlan, the
 * effects from TeraCatchFx, the player's throw from battleanim.gestures.TeraCatchGesture and the ball from CatchBall.
 * <p>While it plays, the HUD, the music and every entity but the player and their copy of the boss are hidden, through the
 * raid scenes' hooks in SvRaidFxClient. The last shot is held until the rewards screen opens, for HOLD seconds at most.
 */
public final class TeraCatchClient {
    /** The longest the last shot is held while waiting for the rewards, in seconds. */
    private static final double HOLD = 8;
    /** The queue order of the first effect. */
    private static final int FIRST = 60;
    /**
     * Queue orders: the space's dark background comes after the den and its effects, then the ball, with a depth-only seal
     * after everything.
     */
    private static final int DARK_ORDER = 48, BALL_ORDER = 49, SEAL_ORDER = 1000;
    /** How much nearer the seal is than the dark background. */
    private static final double SEAL = 0.005;

    /** Something that happens once, at its frame. */
    private record Cue(double at, Runnable does) {
    }

    private static final class Run {
        final TeraCatch.Play p;
        final long start = SceneClock.nanos();
        final @Nullable ClientLevel level;
        final PokeBall ball;
        final int colour;
        final float yaw;
        final TeraCatchPlan plan;
        final Component name;
        final CatchBall thrown;
        final List<Cue> cues = new ArrayList<>();
        @Nullable TalkScreen words;
        boolean said;
        long endedAt = -1;

        Run(TeraCatch.Play p, ClientLevel level, PokeBall ball, int colour, float yaw, TeraCatchPlan plan, Component name) {
            this.p = p;
            this.level = level;
            this.ball = ball;
            this.colour = colour;
            this.yaw = yaw;
            this.plan = plan;
            this.name = name;
            this.thrown = new CatchBall(level, ball);
        }

        double frame() {
            return Math.min(plan.show.end() - 0.5, TeraCatchPlan.START + (SceneClock.nanos() - start) / 1e9 * TeraCatchPlan.FPS);
        }
    }

    private static @Nullable Run run;
    private static @Nullable CatchTracks tracks;
    private static boolean drawFailed;
    /** The ball's own buffer. It is drawn at once so its depth is there for the effects round it. */
    private static final MultiBufferSource.BufferSource BALL = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 14));

    private TeraCatchClient() {
    }

    static void init() {
        ClientPlayNetworking.registerGlobalReceiver(TeraCatch.Play.TYPE, (payload, context) -> start(payload));
        ClientTickEvents.END_CLIENT_TICK.register(TeraCatchClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> finish("disconnected"));
        RaidRender.collect(false, TeraCatchClient::submit);
    }

    private static CatchTracks tracks() {
        if (tracks == null) {
            try (InputStreamReader in = new InputStreamReader(Minecraft.getInstance().getResourceManager().open(RaidDenPlus.id("sv_raid/catch_cameras.json")), StandardCharsets.UTF_8)) {
                tracks = CatchTracks.read(in);
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't read the Tera catch's cameras", e);
                tracks = new CatchTracks();
            }
        }
        return tracks;
    }

    private static void start(TeraCatch.Play p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (run != null) finish("a new catch");
        Entity mon = mc.level.getEntity(p.entity());
        Vec3 player = mc.player.position(), look = mc.player.getLookAngle();
        Vec3 spot = mon != null ? mon.position() : SvRaidDensClient.bossSpot();
        Vec3 feet = spot != null ? spot : player.add(new Vec3(look.x, 0, look.z).normalize().scale(9));
        Vec3 to = feet.subtract(player).multiply(1, 0, 1);
        if (to.lengthSqr() < 0.04) to = look;
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        ResourceLocation id = ResourceLocation.tryParse(p.ball());
        PokeBall thrown = id == null ? null : PokeBalls.getPokeBall(id);
        PokeBall ball = thrown != null ? thrown : PokeBalls.INSTANCE.getPOKE_BALL();
        ThirdPerson.hold(mc);
        MaxCatchClient.face(mc, yaw);
        int me = mc.player.getId();
        double gesture = BattleAnims.teraCatch(me, ball);
        boolean posed = !Double.isNaN(gesture) && BattleAnims.ballInHandAt(me, gesture, 1f) != null;
        TeraCatchPlan plan = new TeraCatchPlan(tracks(), sight(mc), p.show(), feet, SvRaidIntroClient.drawnHeight(mon), SvRaidIntroClient.drawnWidth(mon), player, look,
                posed ? f -> {
                    Vec3 at = BattleAnims.ballInHandAt(me, gesture + (f - TeraCatchPlan.START) / TeraCatchPlan.FPS, 1f);
                    return at != null ? at : player.add(0, 1.25, 0);
                } : null, posed ? BattleAnims.handBallRadius(me) : 0.127);
        run = new Run(p, mc.level, ball, SvDenRenderer.teraColour(p.tera()), yaw, plan, mon == null ? Component.empty() : mon.getName());
        cues(run);
        facing(run);   // so it is never seen turning
        RaidMusic.stop();   // the game's scene has no music
        BattleMusicController.INSTANCE.endMusic();
        RaidDenPlus.LOGGER.debug("Tera catch starts{}: entity {}{}, {} high, {} wide, {}; Tera {}; throw shots at {}, den shots turned {}, lands at {}{}",
                p.preview() ? " (preview)" : "", p.entity(), mon == null ? " (NOT on this client)" : "", plan.height, plan.width, ball.getName(), p.tera(), plan.near, plan.turn,
                plan.ground(), posed ? "" : "; the player can't be posed, so the ball is drawn before their chest");
    }

    private static TeraCatchPlan.Sight sight(Minecraft mc) {
        return new TeraCatchPlan.Sight() {
            @Override
            public boolean clear(Vec3 cam, Vec3 to) {
                return MaxCatchClient.clear(mc, cam, to);
            }

            @Override
            public double ground(Vec3 at) {
                if (mc.level == null) return Double.NaN;
                for (BlockPos pos = BlockPos.containing(at.x, at.y + 0.6, at.z), low = pos.below(5); pos.getY() > low.getY(); pos = pos.below()) {
                    BlockState block = mc.level.getBlockState(pos);
                    VoxelShape shape = block.getCollisionShape(mc.level, pos);
                    if (!shape.isEmpty()) return pos.getY() + shape.max(Direction.Axis.Y);
                }
                return Double.NaN;
            }

            @Override
            public double aspect() {
                return MaxCatchClient.aspect();
            }
        };
    }

    /** The scene's timed events: its sounds, the ball's actions, Cobblemon's effects and the closing message. */
    private static void cues(Run r) {
        TeraCatchPlan.Show show = r.plan.show;
        CatchBall b = r.thrown;
        List<Cue> c = r.cues;
        c.add(new Cue(2, () -> SvRaidIntroClient.sfx("raid_catch_1")));
        c.add(new Cue(242, () -> SvRaidIntroClient.sfx("raid_catch_2")));
        c.add(new Cue(TeraCatchPlan.GALAXY, () -> SvRaidIntroClient.sfx("raid_catch_3")));
        c.add(new Cue(TeraCatchPlan.LIGHT, () -> SvRaidIntroClient.sfx("raid_catch_4")));
        c.add(new Cue(734, () -> SvRaidIntroClient.sfx("raid_catch_5")));
        c.add(new Cue(889, () -> SvRaidIntroClient.sfx("raid_catch_6")));
        // Cobblemon's own flash and sparks for this ball, then its recall beam
        c.add(new Cue(TeraCatchPlan.OPEN, () -> {
            b.open();
            b.effect("casual/sendflash");
            if (mon(r) instanceof PokemonEntity mon && mon.getDelegate() instanceof PokemonClientDelegate d) d.addFirstAnimation(Set.of("recoil"));
        }));
        sparks(r, TeraCatchPlan.OPEN);
        c.add(new Cue(TeraCatchPlan.BEAM, () -> {
            b.beam();
            beam(r, TAKE_IN);
        }));
        c.add(new Cue(TeraCatchPlan.IN, b::shut));
        c.add(new Cue(TeraCatchPlan.LAND, () -> b.land(show.critical())));
        if (show.rocks()) c.add(new Cue(TeraCatchPlan.ROCK, () -> b.shake(show.shakes())));
        if (show.caught()) {
            c.add(new Cue(show.click(), b::click));
            c.add(new Cue(show.words(), () -> SvRaidIntroClient.sfx("raid_catch_jingle")));
        } else {
            c.add(new Cue(show.click(), () -> {
                b.breakOpen();
                beam(r, LET_OUT);
            }));
            c.add(new Cue(show.click() + 6, () -> b.effect("casual/sendflash")));
            sparks(r, show.click() + 6);
        }
        c.sort(Comparator.comparingDouble(Cue::at));
    }

    /**
     * The sparks and sparkles Cobblemon sends after a ball's flash, with its own delays. They are centred on the Pokémon,
     * or on the ball's side of one so big it would hide them.
     */
    private static void sparks(Run r, double flash) {
        r.cues.add(new Cue(flash + 1, () -> {
            r.thrown.effect("casual/ballsparks");
            r.thrown.effect("casual/ballsendsparkle");
        }));
        r.cues.add(new Cue(flash + 25, () -> {
            Vec3 mid = r.plan.middle(), to = r.plan.ball(r.frame()).at().subtract(mid);
            double off = Math.max(0, Math.max(r.plan.height, r.plan.width) / 2 - 1);
            // Cobblemon's effect plays 1.5 blocks above its position
            r.thrown.effect("ballsparkle", mid.add(to.normalize().scale(Math.min(off, to.length()))).add(0, -1.5, 0));
        }));
    }

    private static @Nullable Entity mon(Run r) {
        return r.level == null ? null : r.level.getEntity(r.p.entity());
    }

    /** Cobblemon's beam modes: recalling, sending out and none. */
    private static final byte TAKE_IN = 3, LET_OUT = 2, NONE = 0;

    /** Sets the beam mode on the scene's copy of the Pokémon, on this client only. */
    private static void beam(Run r, byte mode) {
        if (!(mon(r) instanceof PokemonEntity mon) || !(mon.getDelegate() instanceof PokemonClientDelegate d)) return;
        d.setPhaseTarget(mode == TAKE_IN ? r.thrown.entity() : null);
        if (mode == LET_OUT) d.setBallDone(true);   // otherwise it is ignored as a repeat
        mon.getEntityData().set(PokemonEntity.getBEAM_MODE(), mode);
        if (mode == NONE) d.setActiveSendoutScale(1);
    }

    /** Shows "Gotcha!" and what was caught in the talk box. */
    private static void words(Run r, Minecraft mc) {
        r.said = true;
        r.words = TalkScreen.local(-1, Component.empty(), Component.translatable("raid_den_plus.sv_raid.gotcha", r.name), List.of(), row -> shut(r));
        mc.setScreen(r.words);
    }

    private static void shut(Run r) {
        Minecraft mc = Minecraft.getInstance();
        if (r.words != null && mc.screen == r.words) mc.setScreen(null);
        r.words = null;
    }

    /** Keeps the Pokémon facing the thrower. */
    private static void facing(Run r) {
        if (!(mon(r) instanceof LivingEntity mon)) return;
        float yaw = Mth.wrapDegrees(r.yaw + 180);
        mon.setYRot(yaw);
        mon.yRotO = yaw;
        mon.yBodyRot = mon.yBodyRotO = yaw;
        mon.yHeadRot = mon.yHeadRotO = yaw;
    }

    private static void tick(Minecraft mc) {
        Run r = run;
        if (r == null) return;
        if (mc.level == null || mc.player == null || mc.level != r.level) {
            finish("another level");
            return;
        }
        ThirdPerson.hold(mc);
        double f = r.frame();
        if (f < TeraCatchPlan.THROWN) MaxCatchClient.face(mc, r.yaw);
        facing(r);
        while (!r.cues.isEmpty() && f >= r.cues.getFirst().at) r.cues.removeFirst().does.run();
        if (f >= TeraCatchPlan.THROWN && !mc.isPaused()) r.thrown.tick();
        if (!r.said && r.plan.show.caught() && f >= r.plan.show.words() && mc.screen == null) words(r, mc);   // waits for any other screen to close
        if (f < r.plan.show.end() - 1) return;
        if (r.endedAt < 0) r.endedAt = SceneClock.nanos();
        if (r.p.preview()) finish("played to its end");
        else if ((SceneClock.nanos() - r.endedAt) / 1e9 > HOLD) finish("no rewards came in " + (int) HOLD + " s");
    }

    /** Called by SvRaidWinClient when the rewards arrive. Ends the held last shot. */
    static void rewards() {
        if (run != null && !run.p.preview()) finish("the rewards are up");
    }

    private static void finish(String why) {
        Run r = run;
        if (r == null) return;
        run = null;
        shut(r);
        beam(r, NONE);
        r.thrown.gone();
        ThirdPerson.release(Minecraft.getInstance());
        RaidDenPlus.LOGGER.debug("Tera catch over ({}) at frame {}", why, (int) r.frame());
    }

    static boolean playing() {
        return run != null;
    }

    static SvRaidFxClient.@Nullable View view() {
        Run r = run;
        if (r == null) return null;
        TeraCatchPlan.Cam c = r.plan.camera(r.frame());
        return SvRaidFxClient.look(c.at(), c.at().add(c.way().scale(10)));
    }

    static double lens() {
        Run r = run;
        return r == null ? 40 : r.plan.camera(r.frame()).lens();
    }

    /** Whether this is the catch's Pokémon. */
    public static boolean owns(Entity e) {
        return run != null && e.getId() == run.p.entity();
    }

    /** Whether to hide this entity. The player shows until the ball has left them, and the Pokémon until it is in the ball. */
    static boolean hides(Entity e) {
        Run r = run;
        if (r == null) return false;
        double f = r.frame();
        return owns(e) ? !r.plan.out(f) : e != Minecraft.getInstance().player || f >= TeraCatchPlan.CLOSED_IN;
    }

    /** Whether to draw this entity even when its box is out of view, as the Pokémon's beam is drawn with it. */
    public static boolean shows(Entity e) {
        return owns(e) && !hides(e);
    }

    /** Whether to hide the player's held items while they throw (mixin.CatchHandsMixin). */
    public static boolean hidesHands(Entity e) {
        return run != null && e == Minecraft.getInstance().player;
    }

    private static void submit(WorldRenderContext context) {
        Run r = run;
        if (r == null || drawFailed) return;
        try {
            double f = r.frame();
            TeraCatchPlan.Cam c = r.plan.camera(f);
            Vec3 cam = context.camera().getPosition();
            TeraCatchPlan.Ball b = r.plan.ball(f);
            float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
            boolean space = TeraCatchPlan.space(f);
            if (space) dark(r.plan, f, c, cam);
            if (f >= TeraCatchPlan.THROWN) {
                r.thrown.place(b);
                r.thrown.draw(space ? CatchBall.UNSEEN : BALL, cam, partial);
                if (space) r.thrown.submit(BALL_ORDER, cam);
                if (mon(r) instanceof PokemonEntity mon && !hides(mon)) RecallBeams.far(mon, r.thrown.lid(), BALL, cam, partial);
                BALL.endBatch();
                r.thrown.crystal(r.plan, f, r.p.tera(), r.colour, cam, FIRST - 10);
            } else if (b.shown()) {
                // the ball's button faces its own -z
                r.thrown.place(b);
                BattleBall.world(space ? r.thrown.kept(cam) : BALL, cam, r.ball, b.at().x, b.at().y, b.at().z, Math.toDegrees(Math.atan2(-b.front().x, -b.front().z)), 0, 0, b.r() / BattleBall.MIDDLE, partial, null, false);
                if (space) r.thrown.submit(BALL_ORDER, cam);
                BALL.endBatch();
            }
            TeraCatchQuads fx = new TeraCatchQuads(cam);
            TeraCatchFx.draw(r.plan, f, r.colour, c, fx);
            int[] order = {FIRST};
            fx.layers((texture, glow, quads) -> RaidRender.submit(order[0]++, RaidRender.texColor((glow ? "tera_catch_glow_" : "tera_catch_") + texture.substring(texture.indexOf('/') + 1),
                    texture(texture), glow ? RaidRender.Blend.ADDITIVE : RaidRender.Blend.TRANSLUCENT, !glow), out -> put(out, quads, cam)));
        } catch (RuntimeException e) {
            drawFailed = true;
            RaidDenPlus.LOGGER.warn("Couldn't draw the Tera catch's ball and effects", e);
        }
    }

    /** Always passes the depth test. */
    private static final RenderStateShard.TexturingStateShard OVER = new RenderStateShard.TexturingStateShard("raid_den_plus_over", () -> {
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
    }, () -> {
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.disableDepthTest();
    });
    private static @Nullable RenderType dark, seal;

    private static RenderType over(String name, RenderStateShard.WriteMaskStateShard writes, int stage) {
        return AfterPack.type(RenderType.create("raid_den_plus_tera_catch_" + name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
                RenderType.CompositeState.builder().setShaderState(RenderStateShard.POSITION_COLOR_SHADER).setTransparencyState(RenderStateShard.NO_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL).setDepthTestState(RenderStateShard.NO_DEPTH_TEST).setTexturingState(OVER).setWriteMaskState(writes)
                        .createCompositeState(false)), false, stage, false, null);
    }

    /**
     * Queues the space's dark background over the whole world, then its depth again close to the camera after everything
     * else, so particles drawn later don't show through it.
     */
    private static void dark(TeraCatchPlan plan, double f, TeraCatchPlan.Cam c, Vec3 cam) {
        if (dark == null) dark = over("dark", RenderStateShard.COLOR_DEPTH_WRITE, AfterPack.EARLY);
        if (seal == null) seal = over("seal", RenderStateShard.DEPTH_WRITE, AfterPack.LATE);
        RaidRender.submit(DARK_ORDER, dark, out -> TeraCatchFx.dark(plan, f, c, (p, q, s, t) -> plain(out, cam, 1, p, q, s, t)));
        RaidRender.submit(SEAL_ORDER, seal, out -> TeraCatchFx.dark(plan, f, c, (p, q, s, t) -> plain(out, cam, SEAL, p, q, s, t)));
    }

    /** One quad of the background, scaled towards the camera by near. */
    private static void plain(VertexConsumer out, Vec3 cam, double near, Vec3... corners) {
        for (Vec3 p : corners) out.addVertex((float) ((p.x - cam.x) * near), (float) ((p.y - cam.y) * near), (float) ((p.z - cam.z) * near)).setColor(TeraCatchFx.DARK);
    }

    /**
     * For SvDenRenderer: whether to leave out the den's lights, which would be drawn over the dark background. Without a
     * shader pack the background covers them while it comes and goes.
     */
    static boolean hidesLights(boolean pack) {
        Run r = run;
        if (r == null || drawFailed) return false;
        double f = r.frame();
        return TeraCatchPlan.closed(f) || pack && TeraCatchPlan.space(f);
    }

    static ResourceLocation texture(String name) {
        return name.startsWith("minecraft:") ? ResourceLocation.withDefaultNamespace("textures/" + name.substring(10) + ".png") : RaidDenPlus.id("textures/" + name + ".png");
    }

    private static void put(VertexConsumer out, List<TeraCatchQuads.Quad> quads, Vec3 cam) {
        for (TeraCatchQuads.Quad q : quads) {
            corner(out, q.a(), cam, q.u0(), q.v0(), q.argb());
            corner(out, q.b(), cam, q.u0(), q.v1(), q.argb());
            corner(out, q.c(), cam, q.u1(), q.v1(), q.argb());
            corner(out, q.d(), cam, q.u1(), q.v0(), q.argb());
        }
    }

    private static void corner(VertexConsumer out, Vec3 p, Vec3 cam, float u, float v, int argb) {
        out.addVertex((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).setUv(u, v).setColor(argb);
    }
}
