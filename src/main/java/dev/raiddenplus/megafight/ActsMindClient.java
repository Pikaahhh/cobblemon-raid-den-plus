package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static dev.raiddenplus.maxmove.MaxMoveFx.clamp01;
import static dev.raiddenplus.maxmove.MaxMoveFx.smooth;

public final class ActsMindClient {
    private static final ActsPainter PAINTER = new ActsPainter(true);
    private static final Detect DETECT = new Detect();
    private static final Lift LIFT = new Lift();

    private ActsMindClient() {}

    static void register() {
        PAINTER.addView("bulkup", new Raise(true));
        PAINTER.addView("calmmind", new Raise(false));
        PAINTER.addView("detect", DETECT);
        PAINTER.addView("teleport", new Teleport());
        PAINTER.addView("wish", new Wish());
        PAINTER.addView("charm", new Charm());
        PAINTER.addView("confuseray", new Confuse());
        PAINTER.addView("willowisp", new Wisps());
        PAINTER.addView("hypnosis", new Gaze());
        PAINTER.addView("dazzlinggleam", new Gleam());
        PAINTER.addView("psychic", LIFT);
        PAINTER.addView("freezedry", new Freeze());
        RaidRender.addCollector(false, context -> PAINTER.draw(context, false));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> {
            if (Minecraft.getInstance().player != null && MegaFightClient.isActive()) LIFT.movePlayer(Minecraft.getInstance().player);
        });
    }

    public static float getDodgeOffset(PokemonEntity entity) {
        return (float) DETECT.getDodgeOffset(entity.getId());
    }

    private static boolean isLocalPlayer(MegaFightNet.Fx fx) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == (int) fx.grow();
    }

    private abstract static class MindView extends ActView {
        record PlayerEffect(int step, int targetId, Vec3 pos, double startedAt, double endsAt) {}

        final List<PlayerEffect> playerEffects = new ArrayList<>();

        final void addPlayerEffect(MegaFightNet.Fx fx, int step, Vec3 pos, double now) {
            removePlayerEffect(step, (int) fx.grow());
            playerEffects.add(new PlayerEffect(step, (int) fx.grow(), pos, now, now + fx.ticks() / 20.0));
        }

        final void removePlayerEffect(int step, int targetId) {
            playerEffects.removeIf(effect -> effect.step == step && effect.targetId == targetId);
        }

        final double getBossWidth() {
            return getEntity(userId) instanceof Entity entity ? entity.getBbWidth() : 1.5;
        }

        final double getBossHeight() {
            if (getEntity(userId) instanceof Entity entity) return getHeight(entity);
            return BossMaker.MIN_BOSS_METRES;
        }

        private static double getHeight(Entity entity) {
            boolean isBoss = entity.getId() == MegaFightClient.getState().boss().entity();
            if (isBoss) return Math.max(BossMaker.MIN_BOSS_METRES * BossMaker.BLOCKS_PER_METRE, entity.getBbHeight());
            return entity.getBbHeight();
        }

        final Vec3 getMouthPos(double distance) {
            if (!(getEntity(userId) instanceof Entity entity)) return pos;
            Vec3 mouth = BodyPoints.findMuzzle(entity);
            Vec3 direction = Vec3.directionFromRotation(0, entity.getYRot());
            if (mouth == null) {
                mouth = entity.getPosition(partialTick).add(direction.scale(entity.getBbWidth() / 2)).add(0, getHeight(entity) * 0.7, 0);
            }
            return mouth.add(direction.scale(distance));
        }

        void drawOnBoss(GuardPen pen, Vec3 bossPos, double now) {}

        @Override
        void draw(GuardPen pen, double now) {
            for (Iterator<PlayerEffect> iterator = playerEffects.iterator(); iterator.hasNext();) {
                PlayerEffect effect = iterator.next();
                Entity entity = getEntity(effect.targetId);
                if (now >= effect.endsAt || entity == null || MegaFightRoll.isDown(entity)) iterator.remove();
                else if (!entity.isSpectator()) {
                    drawOnPlayer(pen, effect, entity.getPosition(partialTick), entity.getBbWidth(), entity.getBbHeight(),
                            clamp01((effect.endsAt - now) / 0.6), now);
                }
            }
            if (getEntity(userId) instanceof Entity entity) drawOnBoss(pen, entity.getPosition(partialTick), now);
        }

        void drawOnPlayer(GuardPen pen, PlayerEffect effect, Vec3 pos, double width, double height, double strength, double now) {}

        @Override
        public void clear() {
            super.clear();
            playerEffects.clear();
        }
    }

    private abstract static class Drifting extends MindView {
        private static final class Drifter {
            Vec3 from, to;
            Vec3 velocity;
            double updatedAt;
            double goneAt = -1;
            double endsAt;
            boolean hitPlayer;

            Vec3 getPos(double now) {
                double elapsed = Math.min(now - updatedAt, 3 * UPDATE_SECONDS);
                return from.lerp(to, clamp01(elapsed / UPDATE_SECONDS)).add(velocity.scale(elapsed));
            }

            void stop(Vec3 pos, double now) {
                from = to = pos;
                goneAt = now;
            }
        }

        private static final double UPDATE_SECONDS = 0.1;
        private static final double FADE_SECONDS = 0.5;
        private static final double GONE_SECONDS = 0.8;
        private final Map<Integer, Drifter> drifters = new HashMap<>();
        private final int formStep;
        private final double mouthDistance;
        private final Set<Integer> playerSteps;
        double radius;

        Drifting(int formStep, double mouthDistance, Integer... playerSteps) {
            this.formStep = formStep;
            this.mouthDistance = mouthDistance;
            this.playerSteps = Set.of(playerSteps);
        }

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            Drifter drifter = drifters.get(fx.flags());
            if (nextStep == MindDrifts.DRIFT_MOVED) {
                Vec3 from = pos;
                if (drifter == null || drifter.goneAt >= 0) drifters.put(fx.flags(), drifter = new Drifter());
                else from = drifter.getPos(now);
                drifter.from = from;
                drifter.to = pos;
                drifter.velocity = direction.scale(20);
                drifter.updatedAt = now;
                drifter.endsAt = now + fx.ticks() / 20.0;
                radius = fx.radius();
            } else if (nextStep == MindDrifts.DRIFT_GONE) {
                if (drifter == null) return;
                drifter.stop(pos, now);
                drifter.hitPlayer = direction.y > 0;
            } else if (playerSteps.contains(nextStep)) {
                addPlayerEffect(fx, nextStep, pos, now);
            } else {
                startStep(nextStep, fx, pos, direction, now);
                if (nextStep != GuardAct.OFF) return;
                for (Drifter other : drifters.values()) if (other.goneAt < 0) other.stop(other.getPos(now), now);
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            super.draw(pen, now);
            drifters.values().removeIf(drifter -> drifter.goneAt >= 0 && now - drifter.goneAt > GONE_SECONDS);
            for (Drifter drifter : drifters.values()) {
                if (drifter.goneAt >= 0) drawGone(pen, drifter.from, drifter.hitPlayer, now - drifter.goneAt);
                else drawDrifting(pen, drifter.getPos(now), drifter.velocity,
                        Math.max(0.1, Math.min(1, (drifter.endsAt - now) / FADE_SECONDS)), now);
            }
            if (step == formStep && now - startedAt <= duration) drawForming(pen, getMouthPos(mouthDistance), getProgress(now), now);
        }

        abstract void drawForming(GuardPen pen, Vec3 mouth, double progress, double now);

        abstract void drawDrifting(GuardPen pen, Vec3 pos, Vec3 direction, double strength, double now);

        abstract void drawGone(GuardPen pen, Vec3 pos, boolean hitPlayer, double age);

        @Override
        public void clear() {
            super.clear();
            drifters.clear();
        }
    }

    private static final class Raise extends MindView {
        private final boolean isBulkUp;

        Raise(boolean isBulkUp) { this.isBulkUp = isBulkUp; }

        @Override
        void drawOnBoss(GuardPen pen, Vec3 bossPos, double now) {
            if (step == GuardAct.OFF) return;
            boolean isRaised = step == RaiseAct.RAISED;
            double age = isRaised ? now - startedAt : 99;
            double strength = isRaised ? 1 : 1 - getProgress(now);
            if (isBulkUp) MindFx.drawBulkUp(pen, bossPos, getBossWidth(), getBossHeight(), age, strength, now);
            else MindFx.drawCalmMind(pen, bossPos, getBossWidth(), getBossHeight(), age, strength, now);
        }
    }

    private static final class Detect extends MindView {
        private int dodgesLeft;
        private double dodgedAt = -99;
        private double dodgeDistance;
        private double dodgeSide;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            dodgesLeft = fx.flags();
            if (nextStep == DetectAct.SIDESTEP) {
                dodgedAt = now;
                dodgeDistance = fx.radius();
                dodgeSide = fx.grow();
            } else {
                startStep(nextStep, fx, pos, direction, now);
            }
        }

        double getDodgeOffset(int id) {
            double age = (HandFxClient.now() - dodgedAt) * 20 / DetectAct.SIDESTEP_TICKS;
            if (id != userId || age < 0 || age >= 1) return 0;
            double leanShare;
            if (age < 0.22) leanShare = age / 0.22;
            else if (age < 0.5) leanShare = 1;
            else leanShare = 2 - age * 2;
            return dodgeSide * dodgeDistance * smooth(leanShare);
        }

        @Override
        void drawOnBoss(GuardPen pen, Vec3 bossPos, double now) {
            if (step == DetectAct.WATCH) MindFx.drawDetect(pen, bossPos, getBossWidth(), getBossHeight(), dodgesLeft, now - startedAt, now);
            if (now - dodgedAt >= 0.5) return;
            Entity entity = getEntity(userId);
            float yaw = Mth.DEG_TO_RAD * (entity instanceof PokemonEntity pokemon
                    ? Mth.rotLerp(partialTick, pokemon.yBodyRotO, pokemon.yBodyRot) : entity.getYRot());
            MindFx.drawDetectDodge(pen, bossPos, getBossWidth(), getBossHeight(), Mth.cos(yaw) * dodgeSide, Mth.sin(yaw) * dodgeSide,
                    dodgeDistance, now - dodgedAt);
        }

        @Override
        public void clear() {
            super.clear();
            dodgedAt = -99;
        }
    }

    private static final class Teleport extends MindView {
        private record Slit(Vec3 pos, double height, boolean isArriving, double startedAt) {}

        private final List<Slit> slits = new ArrayList<>();

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            boolean isArriving = nextStep == TeleportAct.REAPPEAR;
            if (isArriving || nextStep == TeleportAct.VANISH) {
                slits.add(new Slit(pos, Math.max(BossMaker.MIN_BOSS_METRES, fx.radius()), isArriving, now));
            }
            startStep(isArriving ? TeleportAct.RESTING : nextStep, fx, pos, direction, now);
        }

        @Override
        void draw(GuardPen pen, double now) {
            slits.removeIf(slit -> now - slit.startedAt > 0.5);
            for (Slit slit : slits) {
                Vec3 pos = slit.isArriving && getEntity(userId) instanceof Entity boss ? boss.getPosition(partialTick) : slit.pos;
                MindFx.drawTeleportSlit(pen, pos, slit.height, slit.isArriving, now - slit.startedAt);
            }
            super.draw(pen, now);
        }

        @Override
        void drawOnBoss(GuardPen pen, Vec3 bossPos, double now) {
            if (step == TeleportAct.READY) MindFx.drawTeleportReady(pen, bossPos, getBossWidth(), getBossHeight(), now - startedAt, now);
            else if (step == TeleportAct.RESTING) MindFx.drawTeleportRest(pen, bossPos, getBossWidth(), getProgress(now));
        }

        @Override
        public void clear() {
            super.clear();
            slits.clear();
        }
    }

    private static final class Wish extends MindView {
        private static final double HEIGHT_ABOVE_BOSS = 0.95;
        private static final double STAR_SIZE = 1.3;
        private static final double DROP_START = 0.35;

        @Override
        void drawOnBoss(GuardPen pen, Vec3 bossPos, double now) {
            double bossHeight = getBossHeight();
            double starHeight = bossHeight + HEIGHT_ABOVE_BOSS + 0.08 * Math.sin(now * 1.7);
            double progress = getProgress(now);
            double dropProgress = (progress - DROP_START) / (1 - DROP_START);
            switch (step) {
                case GuardAct.OFF -> {
                }
                case WishAct.WISH -> MindFx.drawWishStar(pen, getMouthPos(0.3).lerp(bossPos.add(0, starHeight, 0), smooth(progress)),
                        STAR_SIZE * (0.3 + 0.7 * progress), now);
                case WishAct.WAIT -> MindFx.drawWishStar(pen, bossPos.add(0, starHeight, 0), STAR_SIZE, now);
                case WishAct.STAR_FALL -> {
                    Vec3 starPos = bossPos.add(0, dropProgress < 0 ? starHeight + 1.2 * Math.sin(Math.PI / 2 * progress / DROP_START)
                            : Mth.lerp(dropProgress * dropProgress, starHeight + 1.2, bossHeight * 0.6), 0);
                    MindFx.drawWishStar(pen, starPos, STAR_SIZE * (1.2 - 0.5 * progress), now);
                    if (dropProgress > 0) MindFx.drawWishStarTrail(pen, starPos, 2.2 * (progress - DROP_START), now);
                }
                default -> MindFx.drawWishHeal(pen, bossPos, getBossWidth(), bossHeight, now - startedAt, duration, now);
            }
        }
    }

    private static final class Charm extends Drifting {
        Charm() { super(CharmAct.BLOW, 0.5, CharmAct.CHARMED); }

        @Override void drawForming(GuardPen pen, Vec3 mouth, double progress, double now) {
            MindFx.drawCharmForming(pen, mouth, progress, now);
        }

        @Override void drawDrifting(GuardPen pen, Vec3 pos, Vec3 direction, double strength, double now) {
            MindFx.drawHeart(pen, pos, direction, radius, strength, now);
        }

        @Override void drawGone(GuardPen pen, Vec3 pos, boolean hitPlayer, double age) {
            MindFx.drawHeartEnd(pen, pos, hitPlayer, age);
        }

        @Override void drawOnPlayer(GuardPen pen, PlayerEffect effect, Vec3 pos, double width, double height, double strength, double now) {
            MindFx.drawCharmed(pen, pos, height, strength, now);
        }
    }

    private static final class Confuse extends Drifting {
        Confuse() { super(ConfuseAct.GATHER, 0.7, ConfuseAct.MUDDLED, ConfuseAct.TURNED); }

        @Override void drawForming(GuardPen pen, Vec3 mouth, double progress, double now) {
            MindFx.drawConfuseForming(pen, mouth, progress, now);
        }

        @Override void drawDrifting(GuardPen pen, Vec3 pos, Vec3 direction, double strength, double now) {
            MindFx.drawConfuseBall(pen, pos, direction, radius, strength, now);
        }

        @Override void drawGone(GuardPen pen, Vec3 pos, boolean hitPlayer, double age) {
            MindFx.drawConfuseEnd(pen, pos, hitPlayer, age);
        }

        @Override void drawOnPlayer(GuardPen pen, PlayerEffect effect, Vec3 pos, double width, double height, double strength, double now) {
            MindFx.drawConfused(pen, pos, width, height, strength, now);
        }
    }

    private static final class Wisps extends Drifting {
        Wisps() { super(WillOWispAct.AIM, 0.8, WillOWispAct.BURNED); }

        @Override void drawForming(GuardPen pen, Vec3 mouth, double progress, double now) {
            MindFx.drawWispForming(pen, mouth, progress, now);
        }

        @Override void drawDrifting(GuardPen pen, Vec3 pos, Vec3 direction, double strength, double now) {
            MindFx.drawWisp(pen, pos, direction, radius, now);
        }

        @Override void drawGone(GuardPen pen, Vec3 pos, boolean hitPlayer, double age) {
            MindFx.drawWispEnd(pen, pos, hitPlayer, age);
        }

        @Override void drawOnPlayer(GuardPen pen, PlayerEffect effect, Vec3 pos, double width, double height, double strength, double now) {
            MindFx.drawBurning(pen, pos, height, strength, now);
        }
    }

    private static final class Gaze extends MindView {
        private boolean isLockedOn;
        private double gazedAt = -99;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == HypnosisAct.CONTROLLED || nextStep == HypnosisAct.REFUSES) {
                addPlayerEffect(fx, nextStep, pos, now);
                return;
            }
            if (nextStep == GuardAct.OFF) playerEffects.removeIf(effect -> effect.step == HypnosisAct.CONTROLLED);
            if (nextStep == HypnosisAct.COMMAND || nextStep == HypnosisAct.MISSED) gazedAt = now;
            startStep(nextStep, fx, pos, direction, now);
            if (nextStep != HypnosisAct.GAZE) return;
            isLockedOn = fx.flags() == 1;
            startedAt = now - fx.grow() / 20.0;
        }

        @Override
        void draw(GuardPen pen, double now) {
            super.draw(pen, now);
            double progress = clamp01(((now - startedAt) * 20 - HypnosisAct.AIM_TICKS) / HypnosisAct.AIM_LOCKED_TICKS);
            if (step == HypnosisAct.GAZE) MindFx.drawGaze(pen, pos, direction, getBossHeight(), isLockedOn, progress, now);
            else if (step == HypnosisAct.COMMAND) MindFx.drawCommanding(pen, pos, direction, getBossHeight(), now);
            if (now - gazedAt < 0.5) MindFx.drawGazeFlash(pen, pos, direction, now - gazedAt);
        }

        @Override
        void drawOnPlayer(GuardPen pen, PlayerEffect effect, Vec3 pos, double width, double height, double strength, double now) {
            if (effect.step == HypnosisAct.CONTROLLED) MindFx.drawEntranced(pen, pos, width, height, strength, now);
            else MindFx.drawResisted(pen, pos.add(0, height * 0.6, 0), width, now - effect.startedAt);
        }

        @Override
        public void clear() {
            super.clear();
            gazedAt = -99;
        }
    }

    private static final class Gleam extends MindView {
        private double floorY;
        private double radius;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            if (nextStep == DazzlingGleamAct.BLINDED) {
                if (isLocalPlayer(fx)) MindFlash.start(fx.ticks());
                return;
            }
            if (nextStep == GuardAct.OFF && step == DazzlingGleamAct.FLASH) return;
            startStep(nextStep, fx, pos, direction, now);
            floorY = fx.grow();
            radius = fx.radius();
        }

        @Override
        void draw(GuardPen pen, double now) {
            if (step == DazzlingGleamAct.GATHER) MindFx.drawGleamGathering(pen, pos, getArenaCentre(floorY), radius, getProgress(now), now);
            else if (step == DazzlingGleamAct.FLASH) MindFx.drawGleamFlash(pen, pos, getArenaCentre(floorY), radius, now - startedAt, now);
        }

        @Override
        public void clear() {
            super.clear();
            MindFlash.clear();
        }
    }

    private static final class Lift extends MindView {
        private double radius;
        private double shutAt = -99;
        private final List<Vec3> ringPositions = new ArrayList<>();
        private @Nullable Vec3 liftedFrom;
        private int liftTicks;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            switch (nextStep) {
                case LiftAct.GRABBED -> {
                    addPlayerEffect(fx, nextStep, pos, now);
                    if (!isLocalPlayer(fx)) return;
                    liftedFrom = Minecraft.getInstance().player.position();
                    liftTicks = 0;
                }
                case LiftAct.SLAMMED, LiftAct.LET_GO -> {
                    removePlayerEffect(LiftAct.GRABBED, (int) fx.grow());
                    if (nextStep == LiftAct.SLAMMED) addPlayerEffect(fx, nextStep, pos, now);
                    if (isLocalPlayer(fx)) liftedFrom = null;
                }
                case GuardAct.OFF -> {
                    playerEffects.removeIf(effect -> effect.step == LiftAct.GRABBED);
                    liftedFrom = null;
                    step = nextStep;
                }
                default -> {
                    if (nextStep != LiftAct.WARN && step == LiftAct.WARN) shutAt = now;
                    if (nextStep == LiftAct.WARN) {
                        if (fx.flags() == 0) ringPositions.clear();
                        ringPositions.add(pos);
                    }
                    startStep(nextStep, fx, pos, direction, now);
                    radius = fx.radius();
                }
            }
        }

        void movePlayer(LocalPlayer player) {
            Vec3 from = liftedFrom;
            if (from == null) return;
            if (++liftTicks > LiftAct.LIFT_TICKS + LiftAct.HANG_TICKS + LiftAct.SLAM_TICKS + 4 || player.isSpectator()
                    || MegaFightRoll.isDown(player)) {
                liftedFrom = null;
                return;
            }
            double targetY = from.y + MindShape.getLiftHeight(liftTicks);
            double pull = liftTicks > LiftAct.LIFT_TICKS + LiftAct.HANG_TICKS ? 0.1 : 0;
            player.setDeltaMovement((from.x - player.getX()) * 0.3, targetY - player.getY() - pull, (from.z - player.getZ()) * 0.3);
        }

        @Override
        void draw(GuardPen pen, double now) {
            for (int i = 0; i < ringPositions.size(); i++) {
                Vec3 ringPos = ringPositions.get(i).add(0, 0.05 * i, 0);
                if (step == LiftAct.WARN) MindFx.drawLiftRing(pen, ringPos, radius, getProgress(now), now);
                else if (now - shutAt < 0.6) MindFx.drawLiftRingClosing(pen, ringPos, radius, now - shutAt);
            }
            super.draw(pen, now);
        }

        @Override
        void drawOnPlayer(GuardPen pen, PlayerEffect effect, Vec3 pos, double width, double height, double strength, double now) {
            if (effect.step == LiftAct.GRABBED) MindFx.drawLifted(pen, pos, width, height, effect.pos.y, now);
            else MindFx.drawSlam(pen, new Vec3(effect.pos.x, this.pos.y, effect.pos.z), now - effect.startedAt);
        }

        @Override
        public void clear() {
            super.clear();
            ringPositions.clear();
            liftedFrom = null;
            shutAt = -99;
        }
    }

    private static final class Freeze extends MindView {
        private double range;
        private double coldAt = -99;

        @Override
        void onStep(MegaFightNet.Fx fx, int nextStep, Vec3 pos, Vec3 direction, double now) {
            switch (nextStep) {
                case FreezeDryAct.FROZEN -> addPlayerEffect(fx, nextStep, pos, now);
                case FreezeDryAct.ICE_BREAKS -> {
                    removePlayerEffect(FreezeDryAct.FROZEN, (int) fx.grow());
                    addPlayerEffect(fx, nextStep, pos, now);
                }
                case GuardAct.OFF -> {
                    playerEffects.removeIf(effect -> effect.step == FreezeDryAct.FROZEN);
                    step = nextStep;
                }
                default -> {
                    startStep(nextStep, fx, pos, direction, now);
                    range = fx.radius();
                    if (nextStep == FreezeDryAct.AFTER_BREATH) coldAt = now;
                    else startedAt = now - fx.grow() / 20.0;
                }
            }
        }

        @Override
        void draw(GuardPen pen, double now) {
            double heldTicks = (now - startedAt) * 20 - FreezeDryAct.AIM_TICKS;
            if (step == FreezeDryAct.BREATH) {
                MindFx.drawFreezeBreath(pen, getMouthPos(0.3), pos, direction, range, clamp01(heldTicks / FreezeDryAct.AIM_LOCKED_TICKS),
                        heldTicks > 0, now);
            }
            if (now - coldAt < 1) MindFx.drawFreeze(pen, pos, direction, range, now - coldAt);
            super.draw(pen, now);
        }

        @Override
        void drawOnPlayer(GuardPen pen, PlayerEffect effect, Vec3 pos, double width, double height, double strength, double now) {
            double age = now - effect.startedAt;
            if (effect.step == FreezeDryAct.FROZEN) {
                MindFx.drawIceBlock(pen, pos, width, height, age, clamp01(age / (effect.endsAt - effect.startedAt)), now);
            } else {
                MindFx.drawIceBreaking(pen, effect.pos, height, age, now);
            }
        }

        @Override
        public void clear() {
            super.clear();
            coldAt = -99;
        }
    }
}
