package dev.raiddenplus.compat;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.battle.ClientBattle;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.RaidCamFrame.Body;
import dev.raiddenplus.compat.RaidCamFrame.Fit;
import dev.raiddenplus.compat.RaidCamFrame.Style;
import dev.raiddenplus.compat.RaidCamFrame.Vec;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.maxmove.MaxMovesClient;
import dev.raiddenplus.megafight.MegaDuelClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class RaidCamClient {
    private static final double SAME_MOVE_SECONDS = 1.5;
    private static final double CALL_SECONDS = 0.7;
    private static final double WIND_UP_SECONDS = 1.1;
    private static final double DEFAULT_SECONDS = 2.5;
    private static final double MAX_EXTRA_SECONDS = 7;
    private static final double CAMERA_GAP = 0.8;
    private static final double MAX_GLOW_SCALE = 1.4;

    private static final class Shot {
        final RaidCam.Act act;
        final double start = SceneClock.seconds();
        final double length;
        final Set<Integer> targets = new LinkedHashSet<>();
        final boolean maxFilmed;
        boolean needsPlan;
        int beat = -1;
        double beatStart;
        double beatEnd;
        @Nullable
        Fit fit;

        Shot(RaidCam.Act act) {
            this.act = act;
            length = act.seconds() > 0 ? act.seconds() : DEFAULT_SECONDS;
            maxFilmed = act.maxMove() && MaxMovesClient.isFilming(act.userId());
            for (int target : act.targetIds()) targets.add(target);
        }
    }

    private static @Nullable Shot shot;
    private static double lens = -1;

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RaidCam.Act.TYPE, (payload, context) -> context.client().execute(() -> onAct(payload)));
        LeftWorld.onLeave(RaidCamClient::stop);
    }

    static double getLens() { return lens; }

    public static boolean canFilm(int trainerId) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && (SvRaidDensClient.isMax() || MegaDuelClient.getPlayerCount() > 1)
                && mc.level.getEntity(trainerId) instanceof LivingEntity entity && !entity.isRemoved();
    }

    static void yieldTo(String scene) { stop(); }
    static void reset() { stop(); }

    private static SvRaidIntroClient.@Nullable View stop() {
        shot = null;
        lens = -1;
        return null;
    }

    private static void onAct(RaidCam.Act act) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || SvRaidDensClient.getDenType() == null && !MegaDuelClient.isActive()) return;
        Shot current = shot;
        if (current == null || current.act.userId() != act.userId() || !current.act.move().equals(act.move())
                || SceneClock.seconds() - current.start >= SAME_MOVE_SECONDS) {
            shot = new Shot(act);
        } else {
            for (int target : act.targetIds()) current.needsPlan |= current.targets.add(target);
        }
    }

    static SvRaidIntroClient.@Nullable View getView(Minecraft mc, @Nullable PokemonEntity boss) {
        Shot current = shot;
        if (current == null || mc.level == null || mc.player == null || current.maxFilmed) return stop();

        int kind = current.act.kind();
        double seconds = SceneClock.seconds() - current.start;
        ClientBattle battle = CobblemonClient.INSTANCE.getBattle();
        boolean holdsStill = kind == RaidCam.LOOK_AT || kind == RaidCam.DYNAMAX_END;
        boolean choosing = battle != null && battle.getMustChoose() || RaidMaxCheerClient.isMenuOpen();
        if (choosing && kind != RaidCam.LOOK_AT || seconds > current.length + (holdsStill ? 0 : MAX_EXTRA_SECONDS)) return stop();
        Entity user = mc.level.getEntity(current.act.userId());
        if (!(user instanceof LivingEntity) || user.isRemoved()) return stop();
        List<Entity> targets = new ArrayList<>();
        for (int id : current.targets) {
            Entity entity = mc.level.getEntity(id);
            if (entity != null && !entity.isRemoved() && entity != user) targets.add(entity);
        }

        if (targets.isEmpty() && kind == RaidCam.MOVE && boss != null && boss != user) targets.add(boss);
        Entity trainer = null;
        if (current.act.trainerId() >= 0) trainer = mc.level.getEntity(current.act.trainerId());
        boolean callsOut = kind == RaidCam.MOVE && !current.act.maxMove() && trainer instanceof LivingEntity && trainer != mc.player
                && !trainer.isRemoved();
        // The boss winds up and trainers call out before the move, and that part gets its own shot
        double leadInSeconds = 0;
        if (kind == RaidCam.BOSS_MOVE && !targets.isEmpty()) leadInSeconds = WIND_UP_SECONDS;
        else if (callsOut) leadInSeconds = CALL_SECONDS;
        int beat = 1;
        if (holdsStill || seconds < leadInSeconds) beat = 0;
        if (beat != current.beat || current.needsPlan) {
            try {
                current.fit = planShot(mc, current, beat, user, trainer, targets, boss);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.error("Couldn't plan a raid camera shot", e);
                return stop();
            }
            if (current.fit == null) return stop();
            current.beat = beat;
            current.needsPlan = false;
            current.beatStart = beat == 0 ? 0 : leadInSeconds;
            if (holdsStill) current.beatEnd = current.length;
            else if (beat == 0) current.beatEnd = leadInSeconds;
            else current.beatEnd = Math.max(leadInSeconds + 3, current.length + MaxPace.GAP_TICKS / 20.0);
        }

        double progress = SvRaidFxRenderer.ease((seconds - current.beatStart) / Math.max(0.1, current.beatEnd - current.beatStart));
        lens = current.fit.lens();
        return IntroCamera.toView(toVec3(current.fit.from().lerp(current.fit.to(), progress)), toVec3(current.fit.look()));
    }

    private static @Nullable Fit planShot(Minecraft mc, Shot shot, int beat, Entity user, @Nullable Entity trainer, List<Entity> targets,
            @Nullable Entity boss) {
        int kind = shot.act.kind();
        int firstSide = (user.getId() & 1) == 0 ? 1 : -1;
        Map<Body, Entity> entities = new IdentityHashMap<>();
        Body body;
        if (kind == RaidCam.DYNAMAX_END) {
            body = new Body(toV(user.position()), Math.max(getHeight(user), MaxGlow.getTopHeight(user, 0)), getWidth(user));
        } else {
            body = createBody(entities, user);
        }

        entities.put(body, user);
        List<Style> styles;
        if (kind == RaidCam.DYNAMAX_END || kind == RaidCam.LOOK_AT) {
            Vec3 toBoss;
            if (boss == null || boss == user) toBoss = user.getLookAngle();
            else toBoss = boss.position().subtract(user.position());
            styles = RaidCamShots.getShrinkShots(body, toV(toBoss), firstSide);
        } else if (kind == RaidCam.BOSS_MOVE) {
            List<Body> hitBodies = targets.stream().map(entity -> createBody(entities, entity)).toList();
            if (beat == 0) styles = RaidCamShots.getWindUpShots(body, RaidCamShots.getCentre(hitBodies), firstSide);
            else styles = RaidCamShots.getHitShots(body, hitBodies, firstSide);
        } else if (beat == 0) styles = RaidCamShots.getCallShots(createBody(entities, trainer), body, firstSide);
        else styles = RaidCamShots.getAttackShots(body, targets.isEmpty() ? null : createBody(entities, targets.getFirst()),
                toV(user.getLookAngle()), firstSide);

        if (styles.isEmpty()) return null;
        double aspect = Math.max(1.0, (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight()));
        List<Fit> fits = RaidCamFrame.createFits(styles, aspect);
        if (fits.isEmpty()) fits = styles.stream().map(style -> RaidCamFrame.recentre(style.toFit(), aspect)).toList();
        List<Entity> nearbyEntities = mc.level.getEntities((Entity) null, user.getBoundingBox().inflate(48, 16, 48),
                entity -> !entity.isRemoved() && !entity.isInvisible()
                && (entity instanceof PokemonEntity || entity instanceof Player || entity instanceof HelperNpc));
        for (int attempt = 0; attempt < 3; attempt++) {
            for (Fit fit : fits) {
                List<Entity> subjects = fit.subjects().stream().map(entities::get).toList();
                if (isClear(mc, fit, subjects, nearbyEntities, attempt < 2, attempt == 0, aspect)) return fit;
            }
        }

        Fit fit = fits.getFirst();
        Vec3 aim = getPointAt(entities.get(fit.subjects().getFirst()), 0.55);
        return RaidCamFrame.recentre(new Fit(toV(pullIn(mc, aim, toVec3(fit.from()))), toV(pullIn(mc, aim, toVec3(fit.to()))), fit.look(),
                fit.lens(), fit.subjects()), aspect);
    }

    private static Body createBody(Map<Body, Entity> entities, Entity entity) {
        Body body = new Body(toV(entity.position()), getHeight(entity), getWidth(entity));
        entities.put(body, entity);
        return body;
    }

    private static Vec toV(Vec3 pos) { return new Vec(pos.x, pos.y, pos.z); }
    private static Vec3 toVec3(Vec pos) { return new Vec3(pos.x(), pos.y(), pos.z()); }

    private static boolean isClear(Minecraft mc, Fit fit, List<Entity> subjects, List<Entity> nearbyEntities, boolean othersMustBeClear,
            boolean hidePlayer, double aspect) {
        for (Vec3 eye : List.of(toVec3(fit.from()), toVec3(fit.to()))) {
            if (IntroCamera.findBlockage(mc, eye) != null) return false;
            if (nearbyEntities.stream().anyMatch(entity -> getDrawnBox(entity).inflate(getClearance(entity)).contains(eye))) return false;
            for (Entity subject : subjects) {
                Vec3 middle = getPointAt(subject, 0.5);
                if (isBlocked(mc, eye, middle) || isBlocked(mc, eye, getPointAt(subject, 0.9))) return false;
                if (othersMustBeClear && nearbyEntities.stream()
                        .anyMatch(entity -> !subjects.contains(entity) && getDrawnBox(entity).deflate(0.1).clip(eye, middle).isPresent())) {
                    return false;
                }
            }
            if (hidePlayer && showsPlayer(mc.player, toV(eye), fit, aspect)) return false;
        }
        return true;
    }

    private static boolean showsPlayer(Player player, Vec eye, Fit fit, double aspect) {
        for (double height : new double[]{0.1, 0.9, 1.7}) {
            double[] screenPos = RaidCamFrame.toScreen(eye, fit.look(), fit.lens(), aspect, toV(player.position()).add(0, height, 0));
            if (screenPos[0] >= -0.02 && screenPos[0] <= 1.02 && screenPos[1] >= -0.02 && screenPos[1] <= 1.02) return true;
        }
        return false;
    }

    private static HitResult clip(Minecraft mc, Vec3 from, Vec3 to) {
        return mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
    }

    private static boolean isBlocked(Minecraft mc, Vec3 from, Vec3 to) {
        return clip(mc, from, to).getType() != HitResult.Type.MISS;
    }

    private static Vec3 pullIn(Minecraft mc, Vec3 from, Vec3 wanted) {
        HitResult hit = clip(mc, from, wanted);
        Vec3 eye = wanted;
        Vec3 offset = wanted.subtract(from);
        if (hit.getType() != HitResult.Type.MISS && offset.length() >= 1e-6) {
            eye = from.add(offset.scale(Math.max(0.8, hit.getLocation().distanceTo(from) - 0.35) / offset.length()));
        }
        for (int i = 0; i < 16 && IntroCamera.findBlockage(mc, eye) != null; i++) eye = eye.lerp(from, 0.12);
        return eye;
    }

    private static Vec3 getPointAt(Entity entity, double heightShare) {
        return entity.position().add(0, getHeight(entity) * heightShare, 0);
    }

    static double getHeight(Entity entity) {
        if (!(entity instanceof PokemonEntity)) return entity.getBbHeight();
        double drawnHeight = SvRaidIntroClient.getDrawnHeight(entity);
        return Math.max(0.4, Math.max(drawnHeight, Math.min(MaxGlow.getTopHeight(entity, 0), drawnHeight * MAX_GLOW_SCALE)));
    }

    static double getWidth(Entity entity) {
        if (entity instanceof PokemonEntity) return Math.max(0.4, SvRaidIntroClient.getDrawnWidth(entity));
        return entity.getBbWidth();
    }

    private static double getClearance(Entity entity) {
        return CAMERA_GAP + 0.1 * Math.max(0, Math.max(getHeight(entity), getWidth(entity)) - 2);
    }

    // Models can stick out of their hitbox
    static AABB getDrawnBox(Entity entity) {
        double halfWidth = getWidth(entity) * 0.5;
        Vec3 pos = entity.position();
        return new AABB(pos.x - halfWidth, pos.y, pos.z - halfWidth, pos.x + halfWidth, pos.y + getHeight(entity), pos.z + halfWidth);
    }
}
