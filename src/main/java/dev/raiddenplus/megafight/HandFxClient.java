package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.compat.RaidRender;
import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.maxmove.MaxMoveFx.Body;
import dev.raiddenplus.maxmove.MaxMoveReach;
import dev.raiddenplus.mega.DynamaxCloud;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class HandFxClient {

    private static final int MAX_USES = 48;
    private static final double BIG_FIELD_GROW_SECONDS = MegaFight.BIG_SPREAD_TICKS / 20.0;
    private static final double EARLY_LUNGE_SECONDS = 0.3;
    private static final double MIN_CHARGE_RADIUS = 1.4;
    private static final List<String> TRAINER_HIT_PARTICLES = List.of("closecombat_targetimpact", "closecombat_targetsparks",
            "bulletpunch_target", "dragonclaw_target", "drainpunch_target", "firefang_target", "firefang_targetspark",
            "firefang_targetburst", "icefang_target", "icefang_targetspark", "icefang_targetburst", "thunderfang_target",
            "thunderfang_targetspark", "thunderfang_targetimpact", "firepunch_target", "icepunch_target", "thunderpunch_target",
            "leechlife_target", "shadowclaw_target", "bodyslam_impactfloor");

    private static final HandFx.Effect CHARGE_ONLY = new HandFx.Effect() {
        @Override void draw(HandFx.Use use, double effectTime, MaxMoveFx.Painter painter) {
            HandFx.drawCharging(use, effectTime, painter);
        }
    };

    static final HandFx.Effect NOTHING = new HandFx.Effect() {
        @Override void draw(HandFx.Use use, double effectTime, MaxMoveFx.Painter painter) {}
    };

    record PlayingUse(HandFx.Use use, int userId, int targetId, FxClock clock) {}

    interface Extra {
        boolean isActive();

        void draw(double now, MaxMoveFx.Painter painter);
    }
    static final List<PlayingUse> PLAYING = new ArrayList<>();
    static final Map<Integer, PlayingUse> LATEST_BY_USER = new HashMap<>();
    private static final Map<Integer, Double> REAL_CHARGE_BY_USER = new HashMap<>();
    private static long nextSeed = 1;
    static float partialTick;

    private HandFxClient() {}

    static void register() {
        RaidRender.init();
        RaidRender.addCollector(false, HandFxRenderer::submit);
        LastingFx.register();
    }

    static void clear() {
        PLAYING.clear();
        LATEST_BY_USER.clear();
        REAL_CHARGE_BY_USER.clear();
        LastingFx.clear();
        HandFxRenderer.bossId = -1;
        HandFxRenderer.stunStart = HandFxRenderer.stunEnd = -1;
        FxModels.clear();
    }

    static float getPartialTick() { return partialTick; }
    static double now() { return MegaFightClock.getMillis() / 1000.0; }
    static boolean hasPendingCharge(int userId) { return REAL_CHARGE_BY_USER.containsKey(userId); }

    static boolean isPaced(int userId) {
        return hasPendingCharge(userId) || getWindUpLeft(userId) > 0 && getClock(userId).isStretched();
    }

    static ResourceLocation getSheetTexture(String atlas) {
        if (atlas.indexOf(':') < 0) return RaidDenPlus.id("textures/mega_fx/" + atlas + ".png");
        return ResourceLocation.parse(atlas).withPath(path -> "textures/" + path + ".png");
    }

    static FxClock getClock(int userId) {
        if (LATEST_BY_USER.get(userId) instanceof PlayingUse live) return live.clock;
        return new FxClock(now());
    }

    static HandFx.@Nullable Use getLatestUse(int userId) {
        if (LATEST_BY_USER.get(userId) instanceof PlayingUse live) return live.use;
        return null;
    }

    static @Nullable Entity getTarget(int userId) {
        PlayingUse latest = LATEST_BY_USER.get(userId);
        Level level = Minecraft.getInstance().level;
        if (latest == null || latest.targetId < 0 || level == null) return null;
        return level.getEntity(latest.targetId);
    }

    static boolean isUsingMove(int userId) {
        HandFx.Use use = getLatestUse(userId);
        if (use == null || use.stopTime >= 0) return false;
        double effectTime = getClock(userId).effectTime(now());
        if (use.releaseTime < 0) return effectTime < use.chargeSeconds + 3;
        return effectTime < use.releaseTime + Math.max(0.6, use.loopSeconds)
                || !use.shots.isEmpty() && effectTime < use.shots.getLast().startTime + 0.6;
    }

    static double getWindUpLeft(int userId) {
        HandFx.Use use = getLatestUse(userId);
        FxClock clock = getClock(userId);
        if (use == null || use.releaseTime >= 0 || use.stopTime >= 0) return 0;
        return Math.max(0, clock.realTime(use.chargeSeconds) - (now() - clock.start()));
    }

    private static void add(HandFx.Use use, int userId, int targetId, double startTime) {
        if (use.effect instanceof FxScript effect) effect.loadSheets();
        Double realCharge = REAL_CHARGE_BY_USER.remove(userId);
        if (LATEST_BY_USER.get(userId) instanceof PlayingUse previous && previous.use.releaseTime < 0) PLAYING.remove(previous);
        if (PLAYING.size() >= MAX_USES) PLAYING.removeFirst();
        PlayingUse live = new PlayingUse(use, userId, targetId,
                realCharge == null ? new FxClock(startTime) : new FxClock(startTime, realCharge, use.chargeSeconds));
        PLAYING.add(live);
        LATEST_BY_USER.put(userId, live);
        Level level = Minecraft.getInstance().level;
        if (use.move.equals("teleport") && level != null && level.getEntity(userId) instanceof Entity user) {
            MaxMoveReach.startMeasuring(user, 1, 0, user.getBbHeight());
        }
    }

    static void playStaged(BattleStage stage, HandFx.Effect effect, Entity user, @Nullable Entity target) {
        HandFx.Use use = EffectFloors.findShotFloors(stage.createUse(effect, nextSeed++ * 7919L));
        add(use, user.getId(), target == null || target == user ? -1 : target.getId(), now() - stage.leadSeconds);
        MoveScreenshots.onMoveUsed(stage.move.id, stage.move.moveNumber, false);
    }

    static void aimAgain(HandFx.Use use, BattleStage stage) {
        HandFx.Use newUse = EffectFloors.findShotFloors(stage.createUse(use.effect, use.seed));
        use.targetPos = newUse.targetPos;
        use.radius = newUse.radius;
        use.shots.clear();
        use.shots.addAll(newUse.shots);
        if (use.hits.isEmpty()) return;
        use.hits.clear();
        use.hits.addAll(newUse.hits);
    }

    static void setMovePart(int userId, int movePart, double gatherSeconds, double leadSeconds, boolean isSplitMove) {
        PlayingUse live = LATEST_BY_USER.get(userId);
        if (live == null) return;
        HandFx.Use use = live.use;
        use.movePart = movePart;
        use.leadSeconds = leadSeconds;
        use.isSplitMove = isSplitMove;
        if (gatherSeconds > 0) use.settle(gatherSeconds);
        if (leadSeconds <= 0) return;
        use.chargeSeconds += leadSeconds;
        PlayingUse earlier = new PlayingUse(use, live.userId, live.targetId, new FxClock(live.clock.start() - leadSeconds));
        PLAYING.replaceAll(other -> other == live ? earlier : other);
        LATEST_BY_USER.put(userId, earlier);
    }

    static void settle(int userId) {
        HandFx.Use use = getLatestUse(userId);
        if (use != null && use.isSettling) use.stopTime = Math.min(use.stopTime, getClock(userId).effectTime(now()));
    }

    static void onState(MegaFightNet.State state) {
        HandFxRenderer.bossId = state.boss().entity();
        if (state.boss().stunned()) {
            if (HandFxRenderer.stunStart < 0 || HandFxRenderer.stunEnd >= 0) HandFxRenderer.stunStart = now();
            HandFxRenderer.stunEnd = -1;
        } else if (HandFxRenderer.stunStart >= 0 && HandFxRenderer.stunEnd < 0) HandFxRenderer.stunEnd = now();
    }

    static void handle(MegaFightNet.Fx fx) {
        double now = now();
        HandFx.Use use = getLatestUse(fx.user());
        double effectTime = 0;
        if (use != null) effectTime = getClock(fx.user()).effectTime(now);
        switch (fx.kind()) {
            case MegaFightNet.FX_PACE -> REAL_CHARGE_BY_USER.put(fx.user(), Math.max(1, fx.ticks()) / 20.0);
            case MegaFightNet.FX_LAST -> LastingFx.handle(fx, use, effectTime);
            case MegaFightNet.FX_CHARGE -> startUse(fx, now);
            case MegaFightNet.FX_SHOT_END -> {
                for (PlayingUse live : PLAYING) {
                    for (HandFx.Shot shot : live.use.shots) {
                        if (shot.id == fx.target() && shot.hitTime < 0) shot.hitTime = live.clock.effectTime(now);
                    }
                }
            }
            case MegaFightNet.FX_GUST -> MegaFightClient.startGust(fx);
            case MegaFightNet.FX_MEGA -> {
                if (fx.ticks() == MegaFightTags.OLD_MEGA_REVEAL_TICKS) OldMegaEvolveFx.play(fx.user());
                else MegaEvolveFx.play(fx.user());
            }
            default -> {
                if (use != null) handle(fx, use, effectTime, now);
            }
        }
    }

    private static boolean dropStrikes(HandFx.Use use, double effectTime) {
        double firstHitTime = Math.max(use.releaseTime + 0.2, use.dashStart + use.dashSeconds);
        if (effectTime >= firstHitTime) return use.shots.removeIf(shot -> shot.startTime > effectTime);
        use.releaseTime = use.dashStart = -1;
        use.shots.clear();
        use.hits.clear();
        return true;
    }

    private static void handle(MegaFightNet.Fx fx, HandFx.Use use, double effectTime, double now) {
        double seconds = fx.ticks() / 20.0;
        switch (fx.kind()) {
            case MegaFightNet.FX_RELEASE -> {
                use.releaseTime = effectTime;
                use.loopSeconds = seconds;
            }
            case MegaFightNet.FX_SHOT -> addShot(fx, use, effectTime);
            case MegaFightNet.FX_HIT -> {
                if (fx.ticks() != MegaFightNet.HIT_SOFT) {
                    use.hits.add(createHit(fx, effectTime));
                    if (!use.isMegaFight) playReaction(fx, use, now);
                }
                if (use.isBoss && use.effect == CHARGE_ONLY && (fx.flags() & MegaFightNet.FX_TRAINER) != 0) {
                    for (String effect : TRAINER_HIT_PARTICLES) {
                        if (effect.startsWith(use.move + "_")) AreaFx.playCobblemon(effect, new Vec3(fx.x(), fx.y(), fx.z()));
                    }
                }
            }
            case MegaFightNet.FX_DASH -> {
                if (use.releaseTime >= 0 || effectTime < use.chargeSeconds - EARLY_LUNGE_SECONDS) return;
                use.dashStart = effectTime;
                use.dashSeconds = seconds;
                use.dashFrom = use.user == null ? null : use.user.feet();
                use.dashTo = new double[]{fx.x(), fx.y(), fx.z()};
                if (use.isBoss) UserMoves.moveLunge(fx.user(), use, effectTime + use.dashSeconds);
                if (use.isBoss && use.effect == CHARGE_ONLY) AreaFx.delayCharge(fx.user(), use.dashSeconds);
            }
            case MegaFightNet.FX_STOP -> {
                if (use.isMegaFight && use.stopTime < 0 && dropStrikes(use, effectTime)) {
                    use.stopTime = effectTime;
                    UserMoves.bringBack(fx.user());
                    if (Minecraft.getInstance().level.getEntity(fx.user()) instanceof Entity user) BodyActs.stopMove(user);
                } else if (use.releaseTime < 0) {
                    use.stopTime = effectTime;
                    AreaFx.stopCharge(fx.user());
                    UserMoves.onStopped(fx.user());
                }
            }
            case MegaFightNet.FX_TURN -> use.turns.add(new double[]{effectTime, Math.max(1, fx.ticks()) / 20.0, Math.toRadians(fx.dx()),
                    fx.x(), fx.z()});
            case MegaFightNet.FX_LEG -> {
                for (HandFx.Shot shot : use.shots) {
                    if (shot.id == fx.target() && shot.isRay) shot.beamTurns.add(new double[]{fx.dx(), fx.dy(), fx.x(), fx.y(), fx.z()});
                }
            }
            default -> {
            }
        }
    }

    private static void addShot(MegaFightNet.Fx fx, HandFx.Use use, double effectTime) {
        if (use.releaseTime < 0) use.releaseTime = effectTime;
        double[] from = {fx.x(), fx.y(), fx.z()};
        double[] velocity = {fx.dx() * 20, fx.dy() * 20, fx.dz() * 20};
        boolean isMoving = Math.abs(velocity[0]) + Math.abs(velocity[1]) + Math.abs(velocity[2]) > 1e-3;
        boolean isFalling = EffectFloors.fallsStraightDown(velocity);
        boolean isArea = (fx.flags() & MegaFightNet.FX_AREA) != 0 || !isMoving && fx.radius() >= MegaFight.AREA_RADIUS || use.coversField;
        double life = Math.max(1, fx.ticks()) / 20.0;
        double floorY;
        if (isMoving && !isFalling && velocity[1] * life < -2.5) {
            floorY = EffectFloors.findLandingFloor(from, velocity, life);
        } else {
            double[] searchFrom = from;
            if (isFalling) searchFrom = new double[]{from[0], from[1] + velocity[1] * life + 1, from[2]};
            int halfBlocks = isMoving ? 6 : 32;
            floorY = EffectFloors.findFloor(searchFrom, halfBlocks);
        }

        HandFx.Shot shot = new HandFx.Shot(fx.target(), effectTime, from, velocity, fx.radius(), life,
                use.coversField ? BIG_FIELD_GROW_SECONDS : fx.grow(), floorY, isArea);
        shot.isRay = (fx.flags() & MegaFightNet.FX_RAY) != 0;
        Level level = Minecraft.getInstance().level;
        if (isMoving && use.shoots) EffectBodies.startAtMuzzle(use, level == null ? null : level.getEntity(fx.user()), shot);
        use.shots.add(shot);
        if (use.effect == CHARGE_ONLY && !isMoving && playsAreaParticles(use)) {
            AreaFx.play(use.move, use.isBoss ? use.moveNumber : 0, fx.user(), new Vec3(from[0], floorY + 0.03, from[2]), fx.radius(), life,
                    fx.grow());
        }
    }

    private static void startUse(MegaFightNet.Fx fx, double now) {
        int moveNumber = fx.num();
        int flags = fx.flags();
        ZaMoves.Move move = moveNumber > 0 ? ZaMoves.getByNumber(moveNumber) : null;
        boolean isBoss = moveNumber >= HandFx.FIRST_BOSS_MOVE_NUMBER || fx.user() == HandFxRenderer.bossId;
        boolean isAlone = (flags & MegaFightNet.FX_ALONE) != 0;
        boolean coversField = (flags & MegaFightNet.FX_BIG) != 0;
        boolean isArea = move != null && AreaMoves.isAreaMove(move);
        String id = move != null ? move.id : "";
        ZaBosses.Stage stage = ZaBosses.getStage(moveNumber);
        HandFx.Effect effect = CHARGE_ONLY;
        if (isAlone) effect = NOTHING;
        else if ((flags & MegaFightNet.FX_FULL) != 0 && move != null && !(isBoss && hasNumberedParts(id, moveNumber))) {
            effect = HandFx.getEffect(FxScripts.getScriptedMove(id, moveNumber), moveNumber, coversField, isArea,
                    (flags & MegaFightNet.FX_SECOND) != 0);
        }

        HandFx.Use use = new HandFx.Use(id, moveNumber, Math.floorMod(fx.moveType(), 18), isBoss, coversField, isArea,
                nextSeed++ * 7919L, effect);
        use.isOrdinaryBattle = !MegaFightClient.isActive();
        use.chargeSeconds = fx.ticks() / 20.0;
        use.targetPos = new double[]{fx.x(), fx.y(), fx.z()};
        use.radius = fx.radius();
        use.isPhysical = move != null && move.isPhysical();
        if (move != null && !MoveShape.isFalling(move) && !RollingWave.MOVES.contains(id)) {
            MoveAction.Placement placement = MoveShape.getPlacement(isBoss, move);
            use.isBeam = placement == MoveAction.Placement.LINE;
            use.shoots = use.isBeam || placement == MoveAction.Placement.FLYING || stage != null;
        }

        add(use, fx.user(), fx.target(), now);
        MoveScreenshots.onMoveUsed(id, moveNumber, isBoss);
        Level level = Minecraft.getInstance().level;
        boolean canMove = !isBoss || (flags & MegaFightNet.FX_GOES) != 0 && stage == null;
        if (canMove && !isAlone && !use.isOrdinaryBattle && level != null && level.getEntity(fx.user()) instanceof Entity entity) {
            Entity target = null;
            if (fx.target() >= 0) target = level.getEntity(fx.target());
            float lunge = isBoss ? fx.dx() / 20 : 0;
            UserMoves.startZaMove(entity, use, target, lunge);
        }

        if (effect != CHARGE_ONLY || !playsAreaParticles(use)) return;
        double life = MoveShape.getBullets(move).filter(bullet -> bullet.velocity() <= 0).mapToDouble(ZaMoves.Bullet::getLifeSeconds)
                .reduce(0, Math::max);
        if (isBoss && hasNumberedParts(id, moveNumber)) life = Math.max(life, 0.5);
        double hitTime = getClock(fx.user()).realTime(use.chargeSeconds)
                + (stage == null || stage.shots().isEmpty() ? 0 : stage.shots().getFirst().frame() / 30.0);
        if (life > 0) {
            AreaFx.playCharge(id, isBoss ? moveNumber : 0, fx.user(),
                    new Vec3(use.targetPos[0], EffectFloors.findFloor(use.targetPos, 32) + 0.03, use.targetPos[2]),
                    Math.max(MIN_CHARGE_RADIUS, use.radius), life, hitTime);
        }
    }

    private static boolean playsAreaParticles(HandFx.Use use) {
        return use.isArea || KeptAnims.get(use.move).timed() || use.isBoss && hasNumberedParts(use.move, use.moveNumber);
    }

    private static boolean hasNumberedParts(String move, int moveNumber) {
        return !KeptAnims.get(move + "_" + moveNumber).parts().isEmpty();
    }

    private static double[] createHit(MegaFightNet.Fx fx, double effectTime) {
        Level level = Minecraft.getInstance().level;
        Entity entity;
        if (level == null || fx.target() < 0) entity = null;
        else entity = level.getEntity(fx.target());
        if (entity == null) return new double[]{effectTime, fx.x(), fx.y(), fx.z()};
        Body body = EffectBodies.getBody(entity, 1);
        return new double[]{effectTime, fx.x(), fx.y(), fx.z(), body.x(),
                EffectFloors.findFloor(new double[]{body.x(), body.y() + 0.25, body.z()}, 8), body.z(), body.height(), body.width()};
    }

    private static void playReaction(MegaFightNet.Fx fx, HandFx.Use use, double now) {
        TargetMoves.Reaction reaction = TargetMoves.getReaction(use.move);
        Level level = Minecraft.getInstance().level;
        if (reaction == null || level == null || !(level.getEntity(fx.target()) instanceof PokemonEntity entity)) return;
        if (!UserMoves.isAtItsSpot(entity) || isUsingMove(entity.getId()) || DynamaxCloud.isDynamaxed(entity)) return;
        Body body = EffectBodies.getBody(entity, 1);
        UserMoves.start(entity, TargetMoves.createPath(reaction, use.user == null ? body : use.user, body, 0), -1, false, now);
    }

    // Everything the effects draw in a frame, reused each time. A quad is 12 numbers for the corners then 8 for the uvs
    static final class Quads {
        float[] vertices = new float[20 * 512];
        int[] colours = new int[512];
        // For sorting the quads by distance. The other half of the number is which quad it is
        long[] sortKeys = new long[512];
        int count;

        void add(double[] corners, float[] uv, int colour, Vec3 cameraPos) {
            if (count == colours.length) {
                vertices = Arrays.copyOf(vertices, vertices.length * 2);
                colours = Arrays.copyOf(colours, count * 2);
                sortKeys = Arrays.copyOf(sortKeys, count * 2);
            }

            int start = count * 20;
            float sumX = 0, sumY = 0, sumZ = 0;
            for (int k = 0; k < 12; k += 3) {
                sumX += vertices[start + k] = (float) (corners[k] - cameraPos.x);
                sumY += vertices[start + k + 1] = (float) (corners[k + 1] - cameraPos.y);
                sumZ += vertices[start + k + 2] = (float) (corners[k + 2] - cameraPos.z);
            }

            System.arraycopy(uv, 0, vertices, start + 12, 8);
            colours[count] = colour;
            sortKeys[count] = (long) (Integer.MAX_VALUE - Float.floatToIntBits(sumX * sumX + sumY * sumY + sumZ * sumZ)) << 32 | count;
            count++;
        }

        Quads nearestFirst() {
            for (int i = 0; i < count; i++) sortKeys[i] = (Integer.MAX_VALUE - (sortKeys[i] >> 32)) << 32 | i;
            return this;
        }

        void submit(String atlas, String suffix, RaidRender.Blend blend, boolean writesDepth, int order, boolean isSorted) {
            if (count == 0) return;
            ResourceLocation texture = getSheetTexture(atlas);
            if (!RaidRender.loadTexture(texture).isDone()) return;
            if (isSorted) Arrays.sort(sortKeys, 0, count);
            RaidRender.submit(order, RaidRender.getTexColorType("mega_" + atlas + suffix, texture, blend, writesDepth), out -> {
                for (int i = 0; i < count; i++) {
                    int quadIndex = (int) sortKeys[i];
                    int start = quadIndex * 20;
                    for (int corner = 0; corner < 4; corner++) {
                        int vertexStart = start + corner * 3;
                        int uvStart = start + 12 + corner * 2;
                        out.addVertex(vertices[vertexStart], vertices[vertexStart + 1], vertices[vertexStart + 2])
                                .setUv(vertices[uvStart], vertices[uvStart + 1]).setColor(colours[quadIndex]);
                    }
                }
            });
        }
    }

    record Sheet(String atlas, Quads blend, Quads glow, Quads firm, Quads thin) {
        Sheet(String atlas) { this(atlas, new Quads(), new Quads(), new Quads(), new Quads()); }
        void clear() { blend.count = glow.count = firm.count = thin.count = 0; }
    }
}
