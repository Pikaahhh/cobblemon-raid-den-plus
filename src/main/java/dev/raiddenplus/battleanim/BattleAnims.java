package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.api.pokeball.PokeBalls;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.player.RecallArmAnimationTracker;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.RenderStages;
import dev.raiddenplus.arena.ArenaClient;
import dev.raiddenplus.arena.TransformPackets;
import dev.raiddenplus.battleanim.BattleMotions.BodyPose;
import dev.raiddenplus.battleanim.ModelParts.Rig;
import dev.raiddenplus.battleanim.gestures.*;
import dev.raiddenplus.compat.ShaderPacks;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.helper.HelperNpcRenderer;
import dev.raiddenplus.helper.TrainerSkins;
import dev.raiddenplus.mega.DynamaxPalette;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.*;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static dev.raiddenplus.battleanim.BattleMotions.*;
import static dev.raiddenplus.battleanim.ModelParts.*;

public final class BattleAnims {
    private static final double RENDER_SCALE = 0.9375;
    private static final double AFTER_BATTLE_SECONDS = 3;
    private static final double ACT_FADE_SECONDS = 0.5;
    private static final double ACT_TIMEOUT_SECONDS = 0.4;

    record Ball(PokeBall ball, double @Nullable [] position, float size, float tilt, float turn, boolean giant) {}

    record WornBand(int kind, boolean left, boolean drawnByUs) {}

    static final class Frame {
        final float[] torsoBeforePose;
        double[] cape;
        Ball ball;
        ItemStack item;
        WornBand worn;
        float glow;

        Frame(ModelPart body) { torsoBeforePose = getPartPose(body); }
    }

    public interface ScenePose {
        BodyPose body();

        float facing();

        double[] cape();
    }

    private static final class Trainer {
        final int id;
        final TrainerTimeline track;
        DynamaxPalette palette = DynamaxPalette.RED;
        Frame frame;
        boolean slim;
        boolean drawsBand;
        boolean keepsWalking;
        PokemonEntity recalledPokemon;
        PokeBall ball;
        ItemStack item;
        int wrist;
        ScenePose act;
        double lastActTime;
        double actStart;
        double actEnd;
        double pausedAt;

        Trainer(int id) {
            this.id = id;
            track = new TrainerTimeline((id * 0.6180339887) % 1 * 13.1); // Otherwise they'd all breathe at the same time
            slim = hasSlimArms(getEntity(id));
        }

        boolean isOnWrist() {
            return wrist == TransformPackets.RIGHT_WRIST || wrist == TransformPackets.LEFT_WRIST;
        }
    }

    private record Hand(Vec3 pos, double seenAt) {}

    private static final Int2ObjectOpenHashMap<Trainer> TRAINERS = new Int2ObjectOpenHashMap<>();
    private static final IntOpenHashSet IN_BATTLE = new IntOpenHashSet();
    private static final Map<Integer, Hand> HANDS = new ConcurrentHashMap<>();
    private static ClientLevel lastLevel;

    public static void register() {
        Packets.setClientHandler(BattleTrainers.Trainers.TYPE, payload -> updateTrainers(payload.ids()));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            Minecraft mc = Minecraft.getInstance();
            update(mc);
            SendOuts.tick(mc);
            RecallBeams.tick(mc);
        });

        RaidDenPlus.modBus.addListener(EntityRenderersEvent.AddLayers.class, event -> {
            for (PlayerSkin.Model skin : event.getSkins()) {
                if (event.getSkin(skin) instanceof PlayerRenderer player) player.addLayer(new BattleBall<>(player));
            }
            if (event.getRenderer(HelperNpc.TYPE.get()) instanceof HelperNpcRenderer npc) npc.addLayer(new BattleBall<>(npc));
        });

        HelperNpcRenderer.customPose = BattleAnims::pose;
        RenderStages.onRenderStart(context -> {
            update(Minecraft.getInstance());
            RecallBeams.onFrameStart();
        });
        RenderStages.onAfterEntities(SendOuts::draw);
        RenderStages.onAfterEntities(RecallBeams::draw);
        LeftWorld.onLeave(BattleAnims::clear);
        ArenaClient.register();
    }

    static double now() { return System.nanoTime() / 1e9; }

    private static void clear() {
        IN_BATTLE.clear();
        TRAINERS.clear();
        SendOuts.clear();
        SendOutFx.clear();
        RecallBeams.clear();
    }

    private static void updateTrainers(int[] ids) {
        IntOpenHashSet before = new IntOpenHashSet(IN_BATTLE);
        IN_BATTLE.clear();
        for (int id : ids) if (IN_BATTLE.add(id) && !before.contains(id)) getOrCreateTrainer(id).track.setInBattle(true, now());
        for (int id : before) if (!IN_BATTLE.contains(id) && TRAINERS.containsKey(id)) TRAINERS.get(id).track.setInBattle(false, now());
    }

    public static void startIntroStance(List<Integer> ids) {
        for (int id : ids) if (IN_BATTLE.add(id)) getOrCreateTrainer(id).track.setInBattle(true, now());
    }

    public static int[] getTrainersInBattle() { return IN_BATTLE.toIntArray(); }
    static boolean isInBattle(int id) { return IN_BATTLE.contains(id); }

    private static Trainer getOrCreateTrainer(int id) {
        Trainer trainer = TRAINERS.get(id);
        if (trainer == null) TRAINERS.put(id, trainer = new Trainer(id));
        return trainer;
    }

    static @Nullable Entity getEntity(int id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || id < 0) return null;
        if (mc.player != null && mc.player.getId() == id) return mc.player;
        return mc.level.getEntity(id);
    }

    static boolean hasSlimArms(@Nullable Entity entity) {
        if (entity instanceof AbstractClientPlayer player) return player.getSkin().model() == PlayerSkin.Model.SLIM;
        if (!(entity instanceof HelperNpc npc)) return false;
        HelperNpc.Look look = TrainerSkins.getLook(npc);
        return look.isSlim() && !look.isTall();
    }

    private static boolean canPose(@Nullable Entity entity) {
        return (entity instanceof Player || entity instanceof HelperNpc) && entity instanceof LivingEntity living && !living.isPassenger()
                && !living.isSleeping() && !living.isSwimming() && !living.isFallFlying() && !living.isVisuallySwimming();
    }

    private static boolean isOwnFirstPerson(int id) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == id && !mc.gameRenderer.getMainCamera().isDetached();
    }

    static boolean canAnimate(@Nullable Entity entity, PokemonEntity pokemon) {
        if (!canPose(entity) || isOwnFirstPerson(entity.getId()) || !BattleTrainers.isInRaidDen(entity)) return false;
        Trainer trainer = TRAINERS.get(entity.getId());
        return isInBattle(entity.getId()) || pokemon.isBattling()
                || trainer != null && trainer.track.getSecondsSinceBattle(now()) < AFTER_BATTLE_SECONDS;
    }

    public static boolean shouldHideSwing(LivingEntity entity) {
        int id = entity.getId();
        if (!canPose(entity) || !entity.level().isClientSide() || !BattleTrainers.isInRaidDen(entity) || isOwnFirstPerson(id)) return false;
        Trainer trainer = TRAINERS.get(id);
        return isInBattle(id) || SendOuts.expectsThrow(entity)
                || trainer != null && (trainer.track.getWeight(now()) > 0 || trainer.track.getCurrentKind(now()) != NONE);
    }

    private static void update(Minecraft mc) {
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            clear();
        }
        if (mc.level == null) return;
        double now = now();
        float partialTick = mc.getTimer().getGameTimeDeltaPartialTick(false);
        SendOuts.update(now, partialTick);
        SendOutFx.tick(now);
        TRAINERS.values().removeIf(trainer -> isFinished(trainer, now, partialTick));
    }

    private static boolean isFinished(Trainer trainer, double now, float partialTick) {
        int currentKind = trainer.track.getCurrentKind(now);
        if (trainer.recalledPokemon != null) {
            if (currentKind == RECALL && !trainer.recalledPokemon.isRemoved() && SendOuts.getBeamMode(trainer.recalledPokemon) == 3) {
                moveBeamToHand(trainer, trainer.recalledPokemon, now, partialTick);
            } else {
                trainer.recalledPokemon = null;
            }
        }
        if (currentKind == NONE) {
            trainer.ball = null;
            trainer.keepsWalking = false;
        }
        if (trainer.act != null && now - trainer.lastActTime > ACT_TIMEOUT_SECONDS + ACT_FADE_SECONDS) trainer.act = null;
        return !isInBattle(trainer.id) && trainer.track.isDone(now) && trainer.act == null;
    }

    private static void moveBeamToHand(Trainer trainer, PokemonEntity pokemon, double now, float partialTick) {
        Vec3 ball = getBallInHandAt(trainer.id, now, partialTick);
        if (ball == null || !(pokemon.getDelegate() instanceof PokemonClientDelegate delegate)) return;
        delegate.setSendOutPosition(ball);
        if (delegate.getSendOutOffset() == null) delegate.setSendOutOffset(pokemon.position().subtract(ball));
        RecallBeams.setBallPosition(pokemon, ball);
        if (!(getEntity(trainer.id) instanceof Player player)) return;
        RecallArmAnimationTracker.RecallAnim anim = RecallArmAnimationTracker.INSTANCE.get(player.getUUID());
        if (anim != null) anim.setBeamOrigin(ball);
    }

    public static boolean isPosed(Entity entity) {
        Trainer trainer = TRAINERS.get(entity.getId());
        return trainer != null && trainer.frame != null;
    }

    public static boolean pose(PlayerModel<?> model, LivingEntity entity, float partialTick) {
        Trainer trainer = TRAINERS.get(entity.getId());
        if (trainer == null) return false;

        trainer.frame = null;
        Minecraft mc = Minecraft.getInstance();
        if (entity.level() != mc.level) return false;
        // now() keeps going while the game's paused and that makes held arms shake
        double now;
        if (mc.isPaused() && now() - trainer.pausedAt < 0.25) now = trainer.pausedAt;
        else now = now();
        double actWeight = computeActWeight(trainer, entity, now, partialTick);
        if (entity.isPassenger() || entity.isFallFlying() || entity.getSwimAmount(partialTick) > 0f || entity.isSleeping()
                || entity.isAutoSpinAttack() || isOwnFirstPerson(entity.getId())) return false;
        if (actWeight > 0) {
            BodyPose body = trainer.act.body();
            body.yaw += Mth.wrapDegrees(trainer.act.facing() - getBodyYaw(entity, partialTick));
            double[] cape = trainer.act.cape();
            trainer.frame = new Frame(model.body);
            trainer.frame.cape = new double[]{cape[0], cape[1], actWeight};
            poseModel(model, rig -> BattleMotions.blendWithHead(rig, body, actWeight));
            return true;
        }

        trainer.slim = hasSlimArms(entity);
        double battleWeight = trainer.track.getWeight(now);
        double legWeight = battleWeight * getStandingWeight(entity, partialTick);
        double upperWeight;
        if (trainer.keepsWalking && trainer.track.getCurrentKind(now) == TRANSFORM) upperWeight = battleWeight;
        else upperWeight = legWeight;
        if (upperWeight <= 0) return false;
        trainer.frame = new Frame(model.body);
        BodyPose body = trainer.track.computeBody(now);
        poseModel(model, rig -> blend(rig, body, upperWeight, legWeight));
        updateHeldThings(trainer, model, body, upperWeight, legWeight, now);
        return true;
    }

    private static double computeActWeight(Trainer trainer, LivingEntity entity, double now, float partialTick) {
        if (trainer.act == null) return 0;
        // The scene stopped without calling endAct, end it here or they'd be stuck in the pose
        if (trainer.actEnd == 0 && now - trainer.lastActTime > ACT_TIMEOUT_SECONDS) trainer.actEnd = now;
        if (trainer.actEnd == 0) return smooth((now - trainer.actStart) / 0.2);
        double weight = 1 - smooth((now - trainer.actEnd) / ACT_FADE_SECONDS);
        if (weight <= 0) trainer.act = null;
        if (weight <= 0) return 0;
        return weight * getStandingWeight(entity, partialTick);
    }

    private static double getStandingWeight(LivingEntity entity, float partialTick) {
        return 1 - smooth((entity.walkAnimation.speed(partialTick) - 0.08f) / 0.25f);
    }

    private static float getBodyYaw(LivingEntity entity, float partialTick) {
        return Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
    }

    static float[] getPartPose(ModelPart part) {
        return new float[]{part.x, part.y, part.z, part.xRot, part.yRot, part.zRot};
    }

    private static void poseModel(PlayerModel<?> model, Consumer<Rig> poser) {
        ModelPart[] parts = {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        Rig rig = new Rig();
        for (int i = 0; i < 6; i++) rig.parts[i] = getPartPose(parts[i]);
        poser.accept(rig);
        for (int i = 0; i < 6; i++) {
            float[] pose = rig.parts[i];
            parts[i].setPos(pose[X], pose[Y], pose[Z]);
            parts[i].setRotation(pose[X_ROT], pose[Y_ROT], pose[Z_ROT]);
        }
    }

    private static void updateHeldThings(Trainer trainer, PlayerModel<?> model, BodyPose body, double upperWeight, double legWeight,
            double now) {
        int currentKind = trainer.track.getCurrentKind(now);
        double time = trainer.track.getActTime(now);
        Gesture gesture = trainer.track.getCurrentGesture(now);
        if (gesture == null) {
            boolean holdsBall = currentKind == THROW && time < THROW_RELEASE || currentKind == RECALL && time < RECALL_BALL_AWAY;
            if (holdsBall && legWeight > 0.5 && trainer.ball != null) {
                trainer.frame.ball = new Ball(trainer.ball, null, BattleBall.SIZE, 0, 0, false);
            }
            return;
        }

        if (gesture.kind() == Gestures.TERA_CATCH && legWeight > 0.3 && trainer.ball != null && time < TeraCatchGesture.RELEASE) {
            trainer.frame.ball = new Ball(trainer.ball, null, BattleBall.SIZE, TeraCatchGesture.getBallTilt(time),
                    TeraCatchGesture.getBallTurn(time), false);
        }
        if (gesture.kind() == Gestures.DYNAMAX && legWeight > 0.5 && time >= 0 && time < DynamaxGesture.RELEASE && body.bigBallRadius > 0) {
            boolean giant = DynamaxGesture.getGrowth(time) >= 0.04 || trainer.ball == null;
            trainer.frame.ball = new Ball(giant ? PokeBalls.INSTANCE.getPREMIER_BALL() : trainer.ball,
                    getBigBallPosition(getPartPose(model.body), getPartPose(model.rightArm), trainer.slim, body),
                    (float) (body.bigBallRadius / 4), 0, 0, giant);
        }

        if (upperWeight > 0.3 && time < gesture.itemUntil()) {
            trainer.frame.glow = (float) (smooth((time - gesture.holdAt() + 0.3) / 0.6)
                    * (1 - smooth((time - gesture.releaseAt()) / 0.35)));
            if (trainer.isOnWrist()) {
                trainer.frame.worn = new WornBand(gesture.kind(), trainer.wrist == TransformPackets.LEFT_WRIST, trainer.drawsBand);
            } else {
                trainer.frame.item = trainer.item;
            }
        }
    }

    static @Nullable Frame getFrame(int id) {
        Trainer trainer = TRAINERS.get(id);
        if (trainer == null) return null;
        return trainer.frame;
    }

    public static double @Nullable [] getCape(Entity entity) {
        Frame frame = getFrame(entity.getId());
        if (frame == null) return null;
        return frame.cape;
    }

    public static boolean hidesHeldItem(int id) {
        Frame frame = getFrame(id);
        return frame != null && frame.cape == null;
    }

    // Moves capes and belts along with the body when it leans. Vanilla would leave them where they were
    public static void followTorso(PoseStack poseStack, EntityModel<?> model, Entity entity) {
        Frame frame = getFrame(entity.getId());
        if (frame == null || !(model instanceof HumanoidModel<?> humanoid)) return;
        float[] before = frame.torsoBeforePose;
        ModelPart torso = humanoid.body;
        poseStack.translate(torso.x / 16f, torso.y / 16f, torso.z / 16f);
        poseStack.mulPose(new Quaternionf().rotationZYX(torso.zRot, torso.yRot, torso.xRot));
        poseStack.mulPose(new Quaternionf().rotationZYX(before[Z_ROT], before[Y_ROT], before[X_ROT]).conjugate());
        poseStack.translate(-before[X] / 16f, -before[Y] / 16f, -before[Z] / 16f);
    }

    public static boolean drawsRecallBall(int id) {
        Trainer trainer = TRAINERS.get(id);
        return trainer != null && trainer.ball != null && trainer.track.getCurrentKind(now()) == RECALL;
    }

    // Puts a trainer in a scene's pose. It has to be called every frame or the act stops by itself
    public static void playAct(int id, ScenePose act) {
        Trainer trainer = getOrCreateTrainer(id);
        if (trainer.act == null) trainer.actStart = now();
        trainer.act = act;
        trainer.lastActTime = now();
        trainer.actEnd = 0;
    }

    public static void endAct(int id) {
        Trainer trainer = TRAINERS.get(id);
        if (trainer != null && trainer.act != null && trainer.actEnd == 0) trainer.actEnd = now();
    }

    public static void replayAspects(PokemonEntity pokemon) {
        if (pokemon.getDelegate() instanceof PokemonClientDelegate delegate) SendOuts.replayUpdates(delegate, PokemonEntity.getASPECTS());
    }

    static void startBallAct(int kind, LivingEntity entity, PokemonEntity pokemon, double now, float partialTick) {
        Trainer trainer = getOrCreateTrainer(entity.getId());
        trainer.track.start(kind, now, getAimAngle(entity, pokemon, partialTick));
        trainer.ball = pokemon.getExposedBall();
        trainer.recalledPokemon = kind == RECALL ? pokemon : null;
    }

    private static double getAimAngle(LivingEntity entity, PokemonEntity pokemon, float partialTick) {
        Vec3 offset = pokemon.getPosition(partialTick).subtract(entity.getPosition(partialTick));
        if (offset.x * offset.x + offset.z * offset.z < 1e-4) return 0;
        return Mth.wrapDegrees(Math.toDegrees(Math.atan2(-offset.x, offset.z)) - getBodyYaw(entity, partialTick));
    }

    public static void startGesture(int trainerId, int pokemonId, int kind) {
        startGesture(trainerId, pokemonId, kind, 0, null, TransformPackets.IN_HAND);
    }

    public static void startGesture(int trainerId, int pokemonId, int kind, double holdSeconds, @Nullable String itemId, int wrist) {
        startGesture(trainerId, pokemonId, kind, holdSeconds, itemId, wrist, false, false);
    }

    public static void startGesture(int trainerId, int pokemonId, int kind, double holdSeconds, @Nullable String itemId, int wrist,
            boolean drawn, boolean behind) {
        if (!(getEntity(trainerId) instanceof LivingEntity trainerEntity) || !canPose(trainerEntity)) return;

        Entity target = getEntity(pokemonId);
        Gesture gesture = behind ? Gestures.DYNAMAX_BEHIND : Gestures.fromKind(kind).held(holdSeconds);
        if (wrist == TransformPackets.LEFT_WRIST) gesture = gesture.mirrored();
        Trainer trainer = getOrCreateTrainer(trainerId);
        trainer.palette = DynamaxPalette.fromEntity(target);
        trainer.keepsWalking = false;
        trainer.wrist = wrist;
        trainer.drawsBand = drawn;
        trainer.item = null;
        HANDS.remove(trainerId);
        if (wrist == TransformPackets.IN_HAND && itemId != null && !itemId.isEmpty()) {
            ResourceLocation itemKey = ResourceLocation.tryParse(itemId);
            Item item = itemKey == null ? Items.AIR : BuiltInRegistries.ITEM.get(itemKey);
            if (item != Items.AIR) trainer.item = new ItemStack(item);
            else RaidDenPlus.LOGGER.warn("Unknown item {} for a trainer gesture, so the hand stays empty", itemId);
        }

        PokemonEntity pokemon = target instanceof PokemonEntity entity ? entity : null;
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        trainer.track.start(TRANSFORM, now(), pokemon == null ? 0 : getAimAngle(trainerEntity, pokemon, partialTick), gesture);
        if (pokemon != null && gesture.kind() == Gestures.DYNAMAX) trainer.ball = pokemon.getExposedBall();
        else trainer.ball = null;
        trainer.recalledPokemon = null;
    }

    public static boolean startMegaRing(int trainerId, int pokemonId, int wrist, boolean drawn) {
        return startWhileWalking(Gestures.MEGA_RING, trainerId, pokemonId, wrist, drawn);
    }

    public static boolean startOldMegaRaise(int trainerId, int pokemonId, int wrist, boolean drawn) {
        return startWhileWalking(Gestures.MEGA, trainerId, pokemonId, wrist, drawn);
    }

    // Nobody stands still in Mega fights so the legs just keep walking
    private static boolean startWhileWalking(int kind, int trainerId, int pokemonId, int wrist, boolean drawn) {
        startGesture(trainerId, pokemonId, kind, 0, null, wrist, drawn, false);
        Trainer trainer = getTrainerDoing(trainerId, kind);
        if (trainer != null) trainer.keepsWalking = true;
        return trainer != null;
    }

    public static void holdGestureAt(int trainerId, int kind, double seconds) {
        Trainer trainer = getTrainerDoing(trainerId, kind);
        if (trainer == null) return;
        trainer.pausedAt = now();
        trainer.track.skipAhead(seconds - trainer.track.getActTime(trainer.pausedAt));
    }

    private static @Nullable Trainer getTrainerDoing(int trainerId, int kind) {
        Trainer trainer = TRAINERS.get(trainerId);
        Gesture gesture = trainer == null ? null : trainer.track.getCurrentGesture(now());
        if (gesture != null && gesture.kind() == kind) return trainer;
        return null;
    }

    public static double startMaxCatch(int trainerId, int pokemonId, double skippedSeconds, PokeBall ball) {
        Trainer trainer = startCatch(trainerId, pokemonId, Gestures.DYNAMAX, ball);
        if (trainer == null) return Double.NaN;
        trainer.track.skipAhead(skippedSeconds);
        return trainer.track.getActStart();
    }

    public static boolean startTeraCatch(int trainerId, PokeBall ball) {
        return startCatch(trainerId, -1, Gestures.TERA_CATCH, ball) != null;
    }

    public static @Nullable Vec3 getCatchBallPosition(int trainerId, double seconds) {
        Trainer trainer = getTrainerDoing(trainerId, Gestures.TERA_CATCH);
        if (trainer == null) return null;
        return getBallInHandAt(trainerId, trainer.track.getActStart() + seconds, 1);
    }

    private static @Nullable Trainer startCatch(int trainerId, int pokemonId, int kind, PokeBall ball) {
        startGesture(trainerId, pokemonId, kind);
        Trainer trainer = getTrainerDoing(trainerId, kind);
        if (trainer == null || trainer.track.getActTime(now()) > 0.5) return null;
        trainer.ball = ball;
        return trainer;
    }

    public static void changeHold(int trainerId, double holdSeconds) {
        Trainer trainer = TRAINERS.get(trainerId);
        if (trainer != null) trainer.track.changeHold(holdSeconds, now());
    }

    static DynamaxPalette getPalette(int trainerId) {
        Trainer trainer = TRAINERS.get(trainerId);
        if (trainer == null) return DynamaxPalette.RED;
        return trainer.palette;
    }

    static void rememberHand(int id, Vec3 pos) {
        if (ShaderPacks.isShadowPass()) return;
        if (HANDS.size() > 64) HANDS.clear();
        HANDS.put(id, new Hand(pos, now()));
    }

    public static @Nullable Vec3 getRecentHandPosition(int id, double maxAge) {
        Hand hand = HANDS.get(id);
        if (hand == null || now() - hand.seenAt > maxAge) return null;
        return hand.pos;
    }

    public static double getHandBallRadius(int trainerId) {
        return 4 * BattleBall.SIZE / 16 * getScale(getEntity(trainerId));
    }

    public static double getBigBallRadius(int trainerId) {
        return DynamaxGesture.BIG_BALL_RADIUS / 16 * getScale(getEntity(trainerId));
    }

    private static double getScale(@Nullable Entity entity) {
        return RENDER_SCALE * (entity instanceof LivingEntity living ? living.getScale() : 1);
    }

    public static @Nullable Vec3 getBallInHand(int trainerId, float partialTick) {
        return getBallInHandAt(trainerId, now(), partialTick);
    }

    static @Nullable Vec3 getBallInHandAt(int trainerId, double time, float partialTick) {
        return findOnBody(trainerId, time, partialTick, (trainer, rig, body) -> getPalmPosition(rig.parts[RIGHT_ARM], trainer.slim));
    }

    public static @Nullable Vec3 getBigBallInWorld(int trainerId, double time, float partialTick) {
        return findOnBody(trainerId, time, partialTick, (trainer, rig, body) -> body.bigBallRadius <= 0 ? null
                : getBigBallPosition(rig.parts[BODY], rig.parts[RIGHT_ARM], trainer.slim, body));
    }

    public static @Nullable Vec3 getItemPosition(int trainerId, float partialTick) {
        double now = now();
        return findOnBody(trainerId, now, partialTick, (trainer, rig, body) -> {
            Gesture gesture = trainer.track.getCurrentGesture(now);
            boolean left = trainer.wrist == TransformPackets.LEFT_WRIST;
            if (gesture != null && trainer.isOnWrist()) return getStonePosition(rig.parts[left ? LEFT_ARM : RIGHT_ARM], left, trainer.slim);
            if (gesture != null && gesture.kind() == Gestures.TERA) {
                return getOrbFrontPosition(rig.parts[RIGHT_ARM], trainer.slim);
            }
            return null;
        });
    }

    private interface Spot {
        double @Nullable [] find(Trainer trainer, Rig rig, BodyPose body);
    }

    // Finds a spot on a trainer's body. The real model might not have been drawn yet so it can't use that
    private static @Nullable Vec3 findOnBody(int trainerId, double time, float partialTick, Spot spot) {
        Trainer trainer = TRAINERS.get(trainerId);
        if (trainer == null || !(getEntity(trainerId) instanceof LivingEntity entity)) return null;
        float yaw = getBodyYaw(entity, partialTick);
        Rig rig = Rig.createResting(trainer.slim);
        rig.parts[HEAD][X_ROT] = (float) Math.toRadians(entity.getViewXRot(partialTick));
        rig.parts[HEAD][Y_ROT] = (float) Math.toRadians(
                Mth.clamp(Mth.wrapDegrees(Mth.rotLerp(partialTick, entity.yHeadRotO, entity.yHeadRot) - yaw), -85f, 85f));
        BodyPose body = trainer.track.computeBody(time);
        poseRig(rig, body);
        double[] pixels = spot.find(trainer, rig, body);
        if (pixels == null) return null;
        double[] offset = toBlocks(pixels, yaw, getScale(entity));
        return entity.getPosition(partialTick).add(offset[0], offset[1], offset[2]);
    }
}
