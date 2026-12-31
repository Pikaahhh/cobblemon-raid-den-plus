package dev.raiddenplus.megafight;

import com.mojang.blaze3d.platform.NativeImage;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidRender;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

import static dev.raiddenplus.maxmove.MaxMoveFx.*;

final class ZaFxClient {
    private static final int TYPE_COUNT = 18;
    private static final int STRONG_POWER = 70;
    private static final int BOSS_NUMBER_OFFSET = 2000;
    private static final int MAX_EFFECTS = 96;
    private static final int MAX_PIECES = 48;

    private static final double AURA_OVERLAP_SECONDS = 0.3;
    private static final double MAX_SECONDS = 12;
    private static final double BEAM_MERGE_SECONDS = 0.5;
    private static final double BEAM_MIN_LENGTH = 3;

    private static final Set<Integer> STREAM_MOVES = Set.of(60, 61, 62, 406, 430);
    private static final Set<Integer> PROTECT_MOVES = Set.of(182, 197, 588, 596, 661, 792, 852, 908);
    private static final List<RunningEffect> EFFECTS = new ArrayList<>();
    private static final List<EffectPiece> PIECES = new ArrayList<>();

    private static long nextSeed = 1;
    private static float partialTick;
    private static @Nullable RunningEffect aura;
    private static int lastPhase;

    private static final class RunningEffect {
        final String name;
        final List<ZaFxData.Emitter> emitters;
        final Entity entity;
        final double[] left;
        final double[] forward;
        final double scale;
        final double startedAt;
        final long seed = nextSeed++;
        final boolean isDash;
        double stopsAt;

        RunningEffect(String name, List<ZaFxData.Emitter> emitters, Entity entity, Vec3 toward, double startedAt, double stopsAt,
                boolean isDash) {
            this.name = name;
            this.emitters = emitters;
            this.entity = entity;
            this.startedAt = startedAt;
            this.stopsAt = stopsAt;
            this.isDash = isDash;
            Vec3 direction = toward.subtract(entity.position());
            double length = Math.hypot(direction.x, direction.z);
            double x;
            double z;
            if (length < 1.0E-6) {
                x = 0;
                z = 1;
            } else {
                x = direction.x / length;
                z = direction.z / length;
            }

            left = new double[]{z, 0, -x};
            forward = new double[]{x, 0, z};
            scale = getScale(entity);
        }

        double getDuration() {
            if (stopsAt < 0) return -1;
            return stopsAt - startedAt;
        }

        double getEndTime() {
            return startedAt + Math.min(MAX_SECONDS, ZaFxSim.getLengthSeconds(emitters, getDuration()));
        }

        void draw(double now, ZaFxSim.View view) {
            ZaFxSim.draw(emitters, new ZaFxSim.Anchor(getPosAtHeight(entity, isDash ? 0 : 0.5), left, forward, scale), now - startedAt,
                    getDuration(), seed, view);
        }
    }

    private abstract static class EffectPiece {
        final int ownerId;
        final double startedAt;
        final long seed = nextSeed++;
        double life;

        EffectPiece(int ownerId, double startedAt, double life) {
            this.ownerId = ownerId;
            this.startedAt = startedAt;
            this.life = life;
        }

        abstract void draw(double since, ZaFxSim.View view);
    }

    private static final class Beam extends EffectPiece {
        final int type;
        final int shotId;
        final double width;
        final double[] from;
        double[] to;

        Beam(MegaFightNet.Fx fx, int type, double startedAt, double life, double width, Vec3 from, Vec3 to) {
            super(fx.user(), startedAt, life);
            this.type = type;
            this.shotId = fx.target();
            this.width = width;
            this.from = toArray(from);
            this.to = toArray(to);
        }

        @Override void draw(double since, ZaFxSim.View view) {
            HitAndBeamFx.drawBeam(from, to, type, width, since, life, seed, view);
        }

        void cutOffAt(Vec3 pos) {
            double[] direction = sub(to, from);
            double length = lengthOf(direction);
            double along = dot(sub(toArray(pos), from), direction) / length;
            if (length >= 1e-6 && along > 0.5 && along < length) to = add(from, mul(direction, along / length));
        }
    }

    private static final class Bubble extends EffectPiece {
        final double size;

        Bubble(Entity entity, int ownerId, double startedAt, double life) {
            super(ownerId, startedAt, Math.max(1.2, life));
            size = Math.max(0.9, entity.getBbHeight() * 0.75);
        }

        @Override
        void draw(double since, ZaFxSim.View view) {
            HitAndBeamFx.drawBubble(getPosAtHeight(Minecraft.getInstance().level.getEntity(ownerId), 0.5), size, since, life, view);
        }
    }

    private ZaFxClient() {}

    static void register() {
        RaidRender.init();
        RaidRender.addCollector(false, ZaFxClient::submit);
        HandFxClient.register();
        RuinBeamClient.register();
        BossActsClient.register();
        ObstaclesClient.register();
    }

    static void clear() {
        EFFECTS.clear();
        PIECES.clear();
        aura = null;
        lastPhase = 0;
        ZaFxSim.clearTexels();
        HandFxClient.clear();
        ArenaSolids.setClientSolids(List.of());
        BossActsClient.clear();
        ObstaclesClient.clear();
    }

    static ZaFxSim.@Nullable Texels readTexels(String name) {
        var file = Minecraft.getInstance().getResourceManager().getResource(getTexture(name));
        if (file.isEmpty()) return null;
        try (InputStream in = file.get().open(); NativeImage img = NativeImage.read(in)) {
            return new ZaFxSim.Texels(img.getWidth(), img.getHeight(), img.makePixelArray());
        } catch (IOException | RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't read effect texture {}", name, e);
            return null;
        }
    }

    static void onState(MegaFightNet.State state) {
        HandFxClient.onState(state);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        double now = getSeconds();
        Entity boss = mc.level.getEntity(state.boss().entity());
        if (boss != null && state.boss().phase() > lastPhase) {
            startAngryEffect("heatup01_roar01", boss, now);
            startAngryEffect("heatup01_transition01", boss, now);
        }

        lastPhase = state.boss().phase();
        if (boss == null || state.boss().phase() <= 0) {
            if (aura != null) aura.stopsAt = now;
            aura = null;
        } else if (aura == null || !EFFECTS.contains(aura) || now >= aura.getEndTime() - AURA_OVERLAP_SECONDS) {
            RunningEffect nextAura = startAngryEffect("bousou_aura_heatup01", boss, now);
            if (nextAura != null) aura = nextAura;
        }
    }

    private static @Nullable RunningEffect startAngryEffect(String name, Entity boss, double now) {
        return startEffect(name, boss, boss.position().add(boss.getLookAngle()), now, -1, false);
    }

    static void handle(MegaFightNet.Fx fx) {
        switch (fx.kind()) {
            case MegaFightNet.FX_RUIN -> RuinBeamClient.handlePacket(fx);
            case MegaFightNet.FX_ACT -> BossActsClient.handle(fx);
            case MegaFightNet.FX_STAND -> ObstaclesClient.handle(fx);
            default -> {
                HandFxClient.handle(fx);
                if (Minecraft.getInstance().level != null) handleMove(fx, getSeconds());
            }
        }
    }

    private static void handleMove(MegaFightNet.Fx fx, double now) {
        if (hasFlag(fx, MegaFightNet.FX_ALONE)) {
            stopDash(fx.user(), now);
            return;
        }

        Entity user = findEntity(fx.user());
        Entity target = findEntity(fx.target());
        int type = Math.floorMod(fx.moveType(), TYPE_COUNT);
        Vec3 pos = new Vec3(fx.x(), fx.y(), fx.z());
        switch (fx.kind()) {
            case MegaFightNet.FX_CHARGE, MegaFightNet.FX_STOP -> stopDash(fx.user(), now);
            case MegaFightNet.FX_SHOT -> handleShot(fx, user, type, pos, now);
            case MegaFightNet.FX_HIT -> showHit(fx, target, type, toArray(pos), now);
            case MegaFightNet.FX_DASH -> {
                if (user == null) return;
                stopDash(fx.user(), now);
                String name = "cmn_attack_move_main" + (type == 10 || type == 12 || type == 15 ? "_tp" + type : "");
                startEffect(name, user, target == null ? pos : target.position(), now, now + fx.ticks() / 20.0, true);
            }
            case MegaFightNet.FX_SHOT_END -> {
                if (hasFlag(fx, MegaFightNet.FX_AREA)) return;
                for (EffectPiece bit : PIECES) if (bit instanceof Beam beam && beam.shotId == fx.target()) beam.cutOffAt(pos);
            }
            default -> {
            }
        }
    }

    private static void handleShot(MegaFightNet.Fx fx, @Nullable Entity user, int type, Vec3 from, double now) {
        Vec3 velocity = new Vec3(fx.dx(), fx.dy(), fx.dz());
        double life = Math.max(1, fx.ticks()) / 20.0;
        int moveNumber = fx.num() >= BOSS_NUMBER_OFFSET ? fx.num() - BOSS_NUMBER_OFFSET : fx.num();
        if (PROTECT_MOVES.contains(moveNumber) && user != null) {
            PIECES.removeIf(bit -> bit instanceof Bubble && bit.ownerId == fx.user());
            addPiece(new Bubble(user, fx.user(), now, life));
        }

        if (velocity.lengthSqr() <= 1.0E-6 || !hasFlag(fx, MegaFightNet.FX_FULL)) return;
        ZaMoves.Move move = ZaMoves.getByNumber(fx.num());
        if (move != null && FxScripts.getScript(FxScripts.getScriptedMove(move.id, fx.num()), fx.num()) != null) return;
        ZaMoves.Bullet beam = findBeamBullet(moveNumber);
        if (beam == null && !STREAM_MOVES.contains(moveNumber)) return;
        double reach = Math.max(velocity.length() * fx.ticks(), beam != null && beam.height() >= BEAM_MIN_LENGTH ? beam.height() : 0);
        Vec3 end = from.add(velocity.normalize().scale(Math.min(HitAndBeamFx.MAX_BEAM_LENGTH, reach)));
        Vec3 mouthOffset = BodyPoints.getMuzzleOffset(user, from, velocity);
        // Comes out of the mouth but it still has to go through whatever it's aimed at
        if (mouthOffset != null) {
            Entity target = HandFxClient.getTarget(fx.user());
            double ticksToTarget = -1;
            if (target != null) {
                ticksToTarget = BodyPoints.getSecondsUntilPassing(target.getX(), target.getZ(),
                        (double) fx.radius() + target.getBbWidth() / 2 + 1, from, velocity);
            }
            double length = end.distanceTo(from);
            Vec3 aimedThrough = null;
            if (ticksToTarget > 0 && ticksToTarget * velocity.length() < length) {
                aimedThrough = from.add(velocity.scale(ticksToTarget));
            }
            from = from.add(mouthOffset);
            if (aimedThrough != null) end = from.add(aimedThrough.subtract(from).normalize().scale(length));
        }

        Beam existing = null;
        for (EffectPiece bit : PIECES) {
            if (bit instanceof Beam old && bit.ownerId == fx.user() && now - bit.startedAt < BEAM_MERGE_SECONDS + bit.life) existing = old;
        }
        if (existing != null) existing.life = Math.max(existing.life, now - existing.startedAt + life);
        else addPiece(new Beam(fx, type, now, life, Math.max(0.5, Math.min(1.6, fx.radius() * 2.0 * 0.9)), from, end));
    }

    private static ZaMoves.@Nullable Bullet findBeamBullet(int moveNumber) {
        for (ZaMoves.Move move : ZaMoves.getAll().values()) {
            if (move.number != moveNumber) continue;
            for (ZaMoves.Attack attack : move.attacks) {
                for (ZaMoves.Bullet bullet : attack.bullets()) if (bullet.shape() == 1 && bullet.velocity() > 0) return bullet;
            }
        }
        return null;
    }

    private static void showHit(MegaFightNet.Fx fx, @Nullable Entity victim, int type, double[] hitPos, double now) {
        boolean isSoft = fx.ticks() == MegaFightNet.HIT_SOFT;
        boolean hitsTrainer = !isSoft && hasFlag(fx, MegaFightNet.FX_TRAINER);
        boolean isBig = !isSoft && (hasFlag(fx, MegaFightNet.FX_SUPER) || hasFlag(fx, MegaFightNet.FX_CRIT) || fx.radius() >= STRONG_POWER);
        double scale = 1;
        if (isSoft) scale = 0.12;
        else if (victim != null) scale = getScale(victim);
        double size = scale * (hitsTrainer ? 0.8 : 1);
        double surfaceDistance = victim == null ? 0.2 : victim.getBbWidth() / 2 + 0.2;
        addPiece(new EffectPiece(fx.target(), now, HitAndBeamFx.BURST_SECONDS) {
            @Override
            void draw(double since, ZaFxSim.View view) {
                // Closer to the camera or it would be inside of them
                double[] toEye = sub(view.eye(), hitPos);
                double[] front = add(hitPos, mul(normalise(toEye), Math.min(surfaceDistance, 0.3 * lengthOf(toEye))));
                HitAndBeamFx.drawBurst(front, hitsTrainer ? 0 : type, size, isBig, since, seed, view);
            }
        });
    }

    private static void addPiece(EffectPiece bit) {
        if (PIECES.size() >= MAX_PIECES) PIECES.removeFirst();
        PIECES.add(bit);
    }

    private static @Nullable RunningEffect startEffect(String name, Entity entity, Vec3 toward, double startedAt, double stopsAt,
            boolean isDash) {
        List<ZaFxData.Emitter> emitters = ZaFxData.getEmitters(name);
        if (emitters == null) return null;
        if (EFFECTS.size() >= MAX_EFFECTS) EFFECTS.removeFirst();
        RunningEffect effect = new RunningEffect(name, emitters, entity, toward, startedAt, stopsAt, isDash);
        EFFECTS.add(effect);
        return effect;
    }

    private static void stopDash(int ownerId, double now) {
        for (RunningEffect effect : EFFECTS) {
            if (effect.isDash && effect.entity.getId() == ownerId && effect.stopsAt > now) effect.stopsAt = Math.max(effect.startedAt, now);
        }
    }

    private static double getSeconds() { return MegaFightClock.getMillis() / 1000.0; }
    private static boolean hasFlag(MegaFightNet.Fx fx, int flag) { return (fx.flags() & flag) != 0; }

    private static @Nullable Entity findEntity(int id) {
        if (id < 0) return null;
        return Minecraft.getInstance().level.getEntity(id);
    }

    private static double getScale(Entity entity) {
        return Math.max(0.6, Math.min(2.2, entity.getBbHeight() / 1.2));
    }

    private static double[] toArray(Vec3 vector) { return new double[]{vector.x, vector.y, vector.z}; }
    private static double[] toArray(Vector3f vector) { return new double[]{vector.x, vector.y, vector.z}; }

    private static ResourceLocation getTexture(String name) {
        return RaidDenPlus.id("textures/za_fx/" + name + ".png");
    }

    private static double[] getPosAtHeight(Entity entity, double heightShare) {
        Vec3 pos = entity.getPosition(partialTick);
        return new double[]{pos.x, pos.y + entity.getBbHeight() * heightShare, pos.z};
    }

    static double[][] getCameraAxes(Camera camera) {
        Vector3f up = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(camera.getLookVector()).cross(up).normalize();
        return new double[][]{toArray(camera.getPosition()), toArray(right), toArray(up)};
    }

    private record Quad(float[] corners, float[] uv, int argb) {}

    private record Key(String texture, boolean isGlowing) {}

    private static void submit(WorldRenderContext context) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || EFFECTS.isEmpty() && PIECES.isEmpty()) return;

        double now = getSeconds();
        EFFECTS.removeIf(run -> now > run.getEndTime());
        PIECES.removeIf(bit -> now - bit.startedAt > bit.life + 1 || bit instanceof Bubble && level.getEntity(bit.ownerId) == null);
        partialTick = context.tickCounter().getGameTimeDeltaPartialTick(false);
        double[][] cameraAxes = getCameraAxes(context.camera());
        Map<Key, List<Quad>> quadsByTexture = new HashMap<>();
        ZaFxSim.View view = new ZaFxSim.View(cameraAxes[0], cameraAxes[1], cameraAxes[2], (texture, isGlowing, corners, uv, argb) -> {
            float[] relativeCorners = new float[12];
            for (int i = 0; i < 12; i++) relativeCorners[i] = (float) (corners[i] - cameraAxes[0][i % 3]);
            quadsByTexture.computeIfAbsent(new Key(texture, isGlowing), key -> new ArrayList<>()).add(new Quad(relativeCorners, uv, argb));
        });
        EFFECTS.removeIf(run -> !tryDraw(run.name, () -> run.draw(now, view)));
        PIECES.removeIf(bit -> !tryDraw("piece", () -> bit.draw(now - bit.startedAt, view)));
        quadsByTexture.forEach((key, quads) -> {
            String namePrefix = "b_";
            RaidRender.Blend blend = RaidRender.Blend.TRANSLUCENT;
            if (key.isGlowing) {
                namePrefix = "a_";
                blend = RaidRender.Blend.LIGHTNING;
            }
            RenderType type = RaidRender.getTexColorType("za_fx_" + namePrefix + key.texture, getTexture(key.texture), blend, false);
            RaidRender.submit(key.isGlowing ? 33 : 32, type, vertices -> {
                for (Quad quad : quads) {
                    for (int corner = 0; corner < 4; corner++) {
                        vertices.addVertex(quad.corners[corner * 3], quad.corners[corner * 3 + 1], quad.corners[corner * 3 + 2])
                                .setUv(quad.uv[corner * 2], quad.uv[corner * 2 + 1]).setColor(quad.argb);
                    }
                }
            });
        });
    }

    // If one breaks it gets dropped instead of being tried again every frame
    private static boolean tryDraw(String name, Runnable draw) {
        try {
            draw.run();
            return true;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.error("Mega fight: effect {} failed and was stopped", name, e);
            return false;
        }
    }
}
