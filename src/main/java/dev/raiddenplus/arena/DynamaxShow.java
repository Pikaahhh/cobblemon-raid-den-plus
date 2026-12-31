package dev.raiddenplus.arena;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.battleanim.BattleAnims;
import dev.raiddenplus.battleanim.BattleBall;
import dev.raiddenplus.battleanim.gestures.DynamaxGesture;
import dev.raiddenplus.mega.DynamaxPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import static dev.raiddenplus.battleanim.ModelParts.smooth;

public final class DynamaxShow {
    private static @Nullable ActiveDynamax currentDynamax;

    private static final class ActiveDynamax {
        final TransformTiming.Show show;
        final int pokemon;
        final double originalScale;
        final double growth;
        final DynamaxPalette palette;
        boolean hasBurst;
        boolean aspectsHeld;
        boolean aspectsShown;
        Vec3 flightFrom, flightTo;
        double ballRadius;

        ActiveDynamax(TransformTiming.Show show) {
            this.show = show;
            pokemon = show.info.pokemon();
            originalScale = show.info.fromScale() > 0 ? show.info.fromScale() : 1;
            growth = show.info.toScale() > 0 ? show.info.toScale() / originalScale : 1;
            palette = DynamaxPalette.fromEntity(TransformTiming.getEntity(pokemon));
        }

        double getThrowTime() { return show.gestureStart + DynamaxGesture.RELEASE; }
        double getEmergeTime() { return show.getBurstTime() + DynamaxFx.EMERGE_SECONDS; }
    }

    @FunctionalInterface
    interface Ball {
        void draw(Vec3 pos, double roll, double yaw, double size);
    }

    static void start(TransformTiming.Show show) {
        clear();
        currentDynamax = new ActiveDynamax(show);
    }

    static void clear() {
        ActiveDynamax dynamax = currentDynamax;
        currentDynamax = null;
        if (dynamax != null) handOver(dynamax);
    }

    static boolean isActive() { return currentDynamax != null; }

    // How many times bigger a Pokemon gets when it Dynamaxes. Mega Showdown uses 4 by default
    static double getGrowth() {
        if (currentDynamax == null) return 4;
        return currentDynamax.growth;
    }

    public static boolean isInBall(Entity entity) {
        ActiveDynamax dynamax = currentDynamax;
        if (dynamax == null || entity.getId() != dynamax.pokemon || !(entity instanceof PokemonEntity)) return false;
        double now = TransformTiming.now();
        return now >= dynamax.show.gestureStart + DynamaxGesture.CAUGHT && now < dynamax.getEmergeTime();
    }

    public static boolean holdAspects(PokemonEntity entity) {
        if (!isHoldingAspects(entity)) return false;
        currentDynamax.aspectsHeld = true;
        return true;
    }

    public static boolean isHoldingAspects(Entity entity) {
        ActiveDynamax dynamax = currentDynamax;
        return dynamax != null && entity.getId() == dynamax.pokemon && !dynamax.aspectsShown
                && TransformTiming.now() < dynamax.getEmergeTime();
    }

    static void updateSize() {
        ActiveDynamax dynamax = currentDynamax;
        if (dynamax == null) return;
        if (Minecraft.getInstance().level == null) {
            currentDynamax = null;
            return;
        }

        double now = TransformTiming.now();
        PokemonEntity pokemon = null;
        if (TransformTiming.getEntity(dynamax.pokemon) instanceof PokemonEntity entity) pokemon = entity;
        if (dynamax.flightFrom == null && now >= dynamax.getThrowTime()) throwBall(dynamax, pokemon);
        if (!dynamax.hasBurst && now >= dynamax.show.getBurstTime()) {
            dynamax.hasBurst = true;
            if (pokemon != null) showAspects(dynamax, pokemon);
        }

        double sinceOut = now - dynamax.getEmergeTime();
        if (sinceOut >= DynamaxFx.SETTLED_AT) {
            clear();
        } else if (pokemon != null && pokemon.getDelegate() instanceof PokemonClientDelegate delegate) {
            double size;
            if (sinceOut >= 0) {
                size = DynamaxFx.getGrownSize(sinceOut, dynamax.growth);
            } else {
                size = 1 - smooth((now - dynamax.show.gestureStart - DynamaxGesture.BEAM_REACHES) / (DynamaxGesture.CAUGHT
                    - DynamaxGesture.BEAM_REACHES));
            }
            double currentScale = pokemon.getPokemon().getScaleModifier();
            delegate.setActiveSendoutScale(currentScale > 1e-4 ? (float) Math.max(0, dynamax.originalScale * size / currentScale) : 0f);
        }
    }

    private static void throwBall(ActiveDynamax dynamax, @Nullable PokemonEntity pokemon) {
        int trainer = dynamax.show.info.trainer();
        Vec3 heldPos = BattleAnims.getBigBallInWorld(trainer, dynamax.getThrowTime() - 1e-3, getPartialTick());
        Vec3 spot = heldPos;
        if (dynamax.show.info.behindTrainer() != null) spot = dynamax.show.info.behindTrainer();
        else if (pokemon != null) spot = pokemon.position();
        if (spot == null) {
            clear();
            return;
        }
        dynamax.ballRadius = BattleAnims.getBigBallRadius(trainer);
        dynamax.flightFrom = heldPos == null ? spot.add(0, 1, 0) : heldPos;
        dynamax.flightTo = spot.add(0, dynamax.ballRadius, 0);
    }

    private static void showAspects(ActiveDynamax dynamax, PokemonEntity pokemon) {
        if (!dynamax.aspectsHeld || dynamax.aspectsShown) return;
        dynamax.aspectsShown = true;
        BattleAnims.replayAspects(pokemon);
    }

    private static void handOver(ActiveDynamax dynamax) {
        if (!(TransformTiming.getEntity(dynamax.pokemon) instanceof PokemonEntity pokemon)
                || !(pokemon.getDelegate() instanceof PokemonClientDelegate delegate)) {
            return;
        }
        delegate.setActiveSendoutScale(1f);
        showAspects(dynamax, pokemon);
    }

    private static float getPartialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }

    static void draw(FxPen pen, Ball ball) {
        ActiveDynamax dynamax = currentDynamax;
        if (dynamax == null || Minecraft.getInstance().level == null) return;
        Entity entity = TransformTiming.getEntity(dynamax.pokemon);
        DynamaxPalette previousPalette = DynamaxPalette.use(entity != null ? DynamaxPalette.fromEntity(entity) : dynamax.palette);
        try {
            draw(dynamax, entity, pen, ball);
        } finally {
            DynamaxPalette.use(previousPalette);
        }
    }

    private static void draw(ActiveDynamax dynamax, @Nullable Entity entity, FxPen pen, Ball ball) {
        double now = TransformTiming.now();
        double height = 1;
        if (entity != null) height = Math.max(0.4, entity.getBbHeight() * getOwnSizeRatio(dynamax, entity));
        double sinceGesture = now - dynamax.show.gestureStart;
        double sinceCaught = sinceGesture - DynamaxGesture.CAUGHT;
        if (entity != null && sinceGesture >= DynamaxGesture.BEAM_START && sinceCaught < 0.25) {
            Vec3 handPos = BattleAnims.getBallInHand(dynamax.show.info.trainer(), getPartialTick());
            double targetSize = Math.min(height, 2.5);
            double sinceReached = sinceGesture - DynamaxGesture.BEAM_REACHES;
            double light;
            if (sinceReached < 0) light = 0;
            else if (sinceCaught < 0) light = sinceReached / (DynamaxGesture.CAUGHT - DynamaxGesture.BEAM_REACHES);
            else light = 1 - sinceCaught / 0.25;
            if (handPos != null) {
                DynamaxFx.drawBeam(pen, handPos, entity.getPosition(getPartialTick()).add(0, targetSize * 0.5, 0),
                        (sinceGesture - DynamaxGesture.BEAM_START) / (DynamaxGesture.BEAM_REACHES - DynamaxGesture.BEAM_START),
                        (sinceCaught + 0.05) / 0.25, light, targetSize, now);
            }
        }

        if (dynamax.flightFrom != null && now < dynamax.show.getBurstTime()) drawBall(dynamax, now, ball);
        if (!dynamax.hasBurst) return;
        Vec3 groundPos;
        if (entity != null) groundPos = entity.getPosition(getPartialTick());
        else groundPos = dynamax.flightTo.subtract(0, dynamax.ballRadius, 0);
        double giantSize = height * dynamax.growth;
        int token = dynamax.show.info.token();
        DynamaxFx.drawBurst(pen, groundPos, giantSize, now - dynamax.show.getBurstTime(), token);
        if (dynamax.growth <= DynamaxFx.FIRST_GROWTH) return;
        DynamaxFx.drawPulse(pen, groundPos, giantSize, now - (dynamax.getEmergeTime() + DynamaxFx.SECOND_GROWTH_AT), token + 1);
        DynamaxFx.drawPulse(pen, groundPos, giantSize, now - (dynamax.getEmergeTime() + DynamaxFx.THIRD_GROWTH_AT), token + 2);
    }

    private static void drawBall(ActiveDynamax dynamax, double now, Ball ball) {
        double flightProgress = Math.min(1, (now - dynamax.getThrowTime()) / DynamaxFx.FLIGHT_SECONDS);
        double yaw = Math.toDegrees(Math.atan2(dynamax.flightTo.x - dynamax.flightFrom.x, dynamax.flightTo.z - dynamax.flightFrom.z));
        double sitProgress = (now - (dynamax.getThrowTime() + DynamaxFx.FLIGHT_SECONDS)) / DynamaxFx.SIT_SECONDS;
        if (sitProgress <= 0) {
            ball.draw(DynamaxFx.getFlightPos(dynamax.flightFrom, dynamax.flightTo, flightProgress), 300 * flightProgress, yaw,
                    dynamax.ballRadius / BattleBall.CENTRE_HEIGHT);
            return;
        }

        double slowness = 1 - Math.min(1, sitProgress / 0.62);
        double rollProgress = 1 - slowness * slowness;
        Vec3 pos = ArenaCamera.getRelativePos(dynamax.flightTo,
                ArenaCamera.getHorizontalDirection(dynamax.flightFrom, dynamax.flightTo, 1e-6, new Vec3(0, 0, 1)),
                dynamax.ballRadius * 0.9 * rollProgress, dynamax.ballRadius * 0.07 * sitProgress * sitProgress * Math.sin(now * 47),
                dynamax.ballRadius * (0.55 * getHopHeight(sitProgress / 0.36) + 0.18 * getHopHeight((sitProgress - 0.36) / 0.2)));
        ball.draw(pos, 300 + 330 * rollProgress + 6 * sitProgress * sitProgress * Math.sin(now * 39), yaw,
                dynamax.ballRadius * (1 + 0.16 * sitProgress * sitProgress * sitProgress) / BattleBall.CENTRE_HEIGHT);
    }

    private static double getHopHeight(double x) {
        if (x <= 0 || x >= 1) return 0;
        return 4 * x * (1 - x);
    }

    // Mega Showdown's scale makes the hitbox bigger too and this cancels it out
    private static double getOwnSizeRatio(ActiveDynamax dynamax, Entity entity) {
        double currentScale;
        if (entity instanceof PokemonEntity pokemon) currentScale = pokemon.getPokemon().getScaleModifier();
        else currentScale = dynamax.originalScale;
        if (currentScale > 1e-4) return dynamax.originalScale / currentScale;
        return 1;
    }
}
