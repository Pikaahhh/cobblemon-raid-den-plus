package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockPoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.MegaActs;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.Util;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.util.*;

// Plays our own body animations for moves. They start late or partway in to make the hit line up
public final class BodyActs implements SimpleSynchronousResourceReloadListener {
    // Model roots that we've moved. Cobblemon doesn't put them back so we have to
    static final Set<ModelPart> MOVED_ROOTS = Collections.newSetFromMap(new IdentityHashMap<>());
    static final String TEST_PREFIX = "body_act.";
    static final String AIR_SUFFIX = "_air";
    private static final String OTHER_MODEL_SUFFIX = "_atm";
    private static final float HIT_SECONDS = 1.2f; // When Cobblemon's own moves hit

    private record FittingClip(BodyFile file, BodyFile.Clip clip, Map<String, ModelPart> parts) {}

    private record PackAnimation(String name, float strikeTime) {}

    private record RecentMove(String move, String version, long hitsAt, @Nullable String reachClip, int hits) {}

    private record Posed(PokemonEntity entity, PosableState state, PosableModel model) {
        static @Nullable Posed fromEntity(@Nullable Entity user) {
            if (user instanceof PokemonEntity pokemon && pokemon.getDelegate() instanceof PosableState state
                    && state.getCurrentModel() != null) {
                return new Posed(pokemon, state, state.getCurrentModel());
            }
            return null;
        }

        @Nullable PrimaryAnimation getAnimation(String name) {
            if (model.getAnimation(state, name, state.getRuntime()) instanceof PrimaryAnimation animation) return animation;
            return null;
        }

        @Nullable PrimaryAnimation getOurClip(String move) {
            PrimaryAnimation animation = getAnimation(move);
            if (animation != null && animation.getAnimation() instanceof BodyClip) return animation;
            return null;
        }
    }

    private static final Map<String, List<BodyFile>> FILES_BY_SPECIES = new HashMap<>();
    private static final Map<PosableModel, Map<BodyFile, Optional<Map<String, ModelPart>>>> PARTS_BY_MODEL = new WeakHashMap<>();
    private static final Map<Integer, RecentMove> RECENT_MOVES = new HashMap<>();

    private BodyActs() {}

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new BodyActs());
    }

    @Override public ResourceLocation getFabricId() { return RaidDenPlus.id("body_acts"); }

    @Override
    public void onResourceManagerReload(ResourceManager resources) {
        FILES_BY_SPECIES.clear();
        PARTS_BY_MODEL.clear();
        RECENT_MOVES.clear();
        ClipData.TARGETS.clear();
        IvyCudgel.load(resources);
        Chain.load(resources);
        ElectroDrift.load(resources);
        FireWheel.load(resources);
        BodyShine.load(resources);
        GlowingParts.load(resources);
        BeamMouth.load(resources);
        HeartTail.load(resources);
        UrsalunaBeam.load(resources);
        NecrozmaPrism.load(resources);
        EternatusCore.load(resources);
        Aim.load(resources);
        Boomerang.load(resources);
        FlowerBomb.load(resources);
        for (Resource index : resources.getResourceStack(RaidDenPlus.id("body_acts/index.json"))) {
            try (Reader in = index.openAsReader()) {
                new Gson().fromJson(in, new TypeToken<Map<String, List<BodyFile>>>() {})
                        .forEach((species, files) -> FILES_BY_SPECIES.computeIfAbsent(species, k -> new ArrayList<>())
                        .addAll(List.copyOf(files)));
            } catch (IOException | RuntimeException e) {
                RaidDenPlus.LOGGER.warn("Couldn't read the list of body clips", e);
            }
        }
    }

    public static void onMoveUsed(Entity user, String move, double secondsUntilHit) {
        onMoveUsed(user, move, "", null, secondsUntilHit);
    }

    public static void onMoveUsed(Entity user, String move, String version, @Nullable Entity target, double secondsUntilHit) {
        onMoveUsed(user, move, version, target, secondsUntilHit, 0);
    }

    public static void onMoveUsed(Entity user, String move, String version, @Nullable Entity target, double secondsUntilHit, int hits) {
        if (RECENT_MOVES.size() > 64) RECENT_MOVES.values().removeIf(used -> used.hitsAt < Util.getMillis() - 5000);
        RECENT_MOVES.put(user.getId(), new RecentMove(move, version, Util.getMillis() + Math.round(secondsUntilHit * 1000),
                EternatusCore.findClosestClip(user, target, move), hits));
        ClipData.setTarget(ClipData.TARGETS, user, target);
    }

    private static @Nullable RecentMove getRecentMove(PokemonEntity entity) {
        RecentMove used = RECENT_MOVES.get(entity.getId());
        if (used != null && Math.abs(used.hitsAt - Util.getMillis()) < 4000) return used;
        return null;
    }

    private static float getSecondsUntilHit(PokemonEntity entity) {
        RecentMove used = getRecentMove(entity);
        if (used == null) return HIT_SECONDS;
        return (used.hitsAt - Util.getMillis()) / 1000f;
    }

    private static String pickClipName(PokemonEntity entity, PosableModel model, String act) {
        PoseType pose = entity.getCurrentPoseType();
        List<String> names = new ArrayList<>();
        if (pose == PoseType.FLOAT || pose == PoseType.SWIM) names.add(act + "_water");
        if (pose == PoseType.HOVER || pose == PoseType.FLY || pose == PoseType.SWIM) names.add(act + AIR_SUFFIX);
        RecentMove used = getRecentMove(entity);
        if (used != null && used.move.equals(act)) {
            if (used.reachClip != null) names.add(used.reachClip);
            if (used.hits > 0) names.add(act + "_x" + used.hits);
            if (!used.version.isEmpty()) names.add(act + "_" + used.version);
        }
        return names.stream().filter(name -> findFit(entity, model, name, false) != null).findFirst().orElse(act);
    }

    // Cobblemon starts it as soon as the move is used. Moves that hit later have to be restarted
    public static void onMoveStarted(Entity user, String move, double hitSeconds) {
        Posed posed = Posed.fromEntity(user);
        if (posed == null || !MegaActs.allowsBodyAnimation(move)) return;

        PackAnimation pack = getPackAnimation(posed.entity, posed.state, posed.model, move);
        if (pack != null) {
            boolean strikesEarly = hitSeconds > HIT_SECONDS + 0.05
                    && (pack.strikeTime > HIT_SECONDS || getSecondsUntilHit(posed.entity) - pack.strikeTime < hitSeconds - HIT_SECONDS);
            if (strikesEarly && posed.getAnimation(pack.name) instanceof PrimaryAnimation animation) {
                posed.state.addPrimaryAnimation(animation);
            }
            return;
        }

        String act = pickClipName(posed.entity, posed.model, move);
        FittingClip fit = findFit(posed.entity, posed.model, act, false);
        if (fit == null) return;
        float strike = fit.clip.strikeSeconds();
        if (strike < 0 || restart(posed, fit, strike)) return;
        float extraDelay = (float) hitSeconds - HIT_SECONDS;
        if (strike <= HIT_SECONDS && (extraDelay < 0.05f || getSecondsUntilHit(posed.entity) - strike >= extraDelay)) return;
        if (posed.getOurClip(move) instanceof PrimaryAnimation animation) posed.state.addPrimaryAnimation(animation);
    }

    private static boolean restart(Posed posed, FittingClip fit, float strike) {
        if (!(posed.state.getPrimaryAnimation() instanceof PrimaryAnimation animation)
                || !(animation.getAnimation() instanceof BodyClip playing) || playing.file != fit.file) {
            return false;
        }
        float[] timing = playing.getTiming(posed.state);
        if (timing == null || timing[1] > 0.15f || playing.clip != fit.clip && !fit.clip.name().startsWith(playing.clip.name() + "_")) {
            return false;
        }
        float secondsUntilHit = getSecondsUntilHit(posed.entity);
        if (playing.clip == fit.clip && Math.abs(timing[0] + strike - timing[1] - secondsUntilHit) < 0.04f) return false;
        BodyClip body = new BodyClip(fit.file, fit.clip, fit.parts, Math.max(0, secondsUntilHit - strike),
                Math.clamp(strike - secondsUntilHit, 0, strike), 0, null, false);
        posed.state.addPrimaryAnimation(new PrimaryAnimation(body, body, Set.of(), false));
        return true;
    }

    public static void stopMove(Entity user) {
        if (user instanceof PokemonEntity entity && ClipData.getPlayingClip(entity) instanceof BodyClip clip) {
            clip.stop((PosableState) entity.getDelegate());
        }
    }

    public static boolean playPart(Entity user, String move, boolean first) {
        Posed posed = Posed.fromEntity(user);
        if (posed == null || MegaActs.isFighting()) return false;
        String part = first ? "first" : "second";
        FittingClip fit = findFit(posed.entity, posed.model, move + "_" + part, false);
        if (fit == null) return false;
        long strike = Math.round(fit.clip.strikeSeconds() * 1000);
        RECENT_MOVES.put(posed.entity.getId(), new RecentMove(move, part, Util.getMillis() + strike, null, 0));
        if (posed.getOurClip(move) instanceof PrimaryAnimation animation) posed.state.addPrimaryAnimation(animation);
        return true;
    }

    public static boolean hasClip(Entity user, String move) {
        Posed posed = Posed.fromEntity(user);
        return posed != null && MegaActs.allowsBodyAnimation(move) && posed.getOurClip(move) != null;
    }

    public static boolean travels(Entity user, String move) {
        Posed posed = Posed.fromEntity(user);
        FittingClip fit = posed == null ? null : findFit(posed.entity, posed.model, move, false);
        return fit != null && fit.clip.travels();
    }

    // Origin Forme Palkia shrinks to nothing and the shadow has to go with it
    public static float getShadowSize(Entity user) {
        if (user instanceof PokemonEntity entity && ClipData.getPlayingClip(entity) instanceof BodyClip clip
                && clip.file.name.equals("palkia_origin")) {
            return clip.getSize("body");
        }
        return 1;
    }

    public static @Nullable ActiveAnimation findAnimation(PosableModel model, PosableState state, String name) {
        if (!MegaActs.allowsBodyAnimation(name) || !(state.getEntity() instanceof PokemonEntity entity)
                || !FILES_BY_SPECIES.containsKey(getSpeciesId(entity))) {
            return null;
        }

        boolean isTest = name.startsWith(TEST_PREFIX);
        String act = isTest ? name.substring(TEST_PREFIX.length()) : pickClipName(entity, model, name);
        FittingClip fit = findFit(entity, model, act, isTest);
        if (fit == null) {
            if (isTest) RaidDenPlus.LOGGER.info("Body act: {} has no {} that fits", getSpeciesId(entity), act);
            return null;
        }
        BodyFile.Clip clip = fit.clip;
        boolean faint = act.equals("faint");
        boolean hurt = faint || act.equals("recoil");
        boolean continues = false;
        float delay = 0, startAt = 0;
        if (!isTest && !hurt && state.getPrimaryAnimation() instanceof PrimaryAnimation animation
                && animation.getAnimation() instanceof BodyClip playing && playing.clip == clip
                && playing.getTiming(state) instanceof float[] timing) {
            delay = timing[0];
            startAt = timing[1];
            continues = delay <= 0;
        } else if (!hurt && clip.strikeSeconds() >= 0) {
            float secondsUntilHit = isTest ? HIT_SECONDS : getSecondsUntilHit(entity);
            delay = Math.max(0, secondsUntilHit - clip.strikeSeconds());
            startAt = Math.clamp(clip.strikeSeconds() - secondsUntilHit, 0, clip.strikeSeconds());
        }

        ShutEyes eyes = null;
        if (hurt) eyes = ShutEyes.findBlink(fit.file.name, getSpeciesId(entity));
        BodyClip body = new BodyClip(fit.file, clip, fit.parts, delay, startAt, faint ? 4 : 0, eyes, continues);
        if (faint && !isTest) return body;
        return new PrimaryAnimation(body, body, Set.of(), false);
    }

    private static @Nullable PackAnimation getPackAnimation(PokemonEntity entity, PosableState state, PosableModel model, String move) {
        for (BodyFile file : getFiles(entity)) {
            if (file.packStrikeSeconds > 0 && hasAnimation(model, state, file.packAnimation) && file.getClip(move) != null) {
                return new PackAnimation(hasAnimation(model, state, move) ? move : file.packAnimation, file.packStrikeSeconds);
            }
        }
        return null;
    }

    private static boolean hasAnimation(PosableModel model, @Nullable PosableState state, @Nullable String name) {
        if (name == null) return false;
        if (model.getAnimations().containsKey(name)) return true;
        Pose pose;
        if (state == null || state.getCurrentPose() == null) pose = null;
        else pose = model.getPoses().get(state.getCurrentPose());
        return pose != null && pose.getNamedAnimations().containsKey(name);
    }

    public static ActiveAnimation delayToHit(PosableModel model, PosableState state, String name, ActiveAnimation original) {
        if (!(state.getEntity() instanceof PokemonEntity entity) || MegaActs.isFighting()) return original;
        RecentMove used = getRecentMove(entity);
        PackAnimation pack = used == null ? null : getPackAnimation(entity, state, model, used.move);
        if (pack == null || !pack.name.equals(name)) return original;
        boolean continues = state.getPrimaryAnimation() instanceof PrimaryAnimation animation
                && animation.getAnimation() instanceof DelayedAnimation;
        return DelayedAnimation.createTimed(original, pack.strikeTime, getSecondsUntilHit(entity), continues);
    }

    public static ActiveAnimation delayAttack(ActiveAnimation attack, PosableState state, float strikeTime) {
        if (state.getEntity() instanceof PokemonEntity entity) {
            return DelayedAnimation.createTimed(attack, strikeTime, getSecondsUntilHit(entity), false);
        }
        return attack;
    }

    public static void resetRoot(PosableModel model) {
        if (!MOVED_ROOTS.isEmpty() && (Object) model.getRootPart() instanceof ModelPart root && MOVED_ROOTS.remove(root)) root.resetPose();
    }

    static String @Nullable [] getUpcomingClip(PokemonEntity entity) {
        RecentMove used = RECENT_MOVES.get(entity.getId());
        Posed posed;
        if (used == null || used.hitsAt < Util.getMillis()) posed = null;
        else posed = Posed.fromEntity(entity);
        if (posed == null) return null;
        String act = pickClipName(entity, posed.model, used.move);
        FittingClip fit = findFit(entity, posed.model, act, false);
        if (fit == null) return null;
        return new String[]{fit.file.name, act};
    }

    public static @Nullable String getEffectLook(Entity user, String move, String look) {
        String file = user instanceof PokemonEntity entity ? getFileName(entity, move) : null;
        if (file != null && file.endsWith(OTHER_MODEL_SUFFIX)) return look + OTHER_MODEL_SUFFIX;
        return null;
    }

    static @Nullable String getFileName(PokemonEntity entity, String act) {
        Posed posed = Posed.fromEntity(entity);
        FittingClip fit = posed == null ? null : findFit(entity, posed.model, act, false);
        if (fit == null) return null;
        return fit.file.name;
    }

    private static @Nullable FittingClip findFit(PokemonEntity entity, PosableModel model, String act, boolean ignoreUnless) {
        PosableState state = entity.getDelegate() instanceof PosableState delegate ? delegate : null;
        for (BodyFile file : getFiles(entity)) {
            BodyFile.Clip clip = file.getClip(act);
            if (clip == null || !ignoreUnless && hasAnimation(model, state, file.packAnimation)) continue;
            if (file.requiredPose != null && !model.getPoses().containsKey(file.requiredPose)) continue;
            if (file.standingAnimation != null && !hasStandingAnimation(model, file.standingAnimation)) continue;
            Optional<Map<String, ModelPart>> parts = PARTS_BY_MODEL.computeIfAbsent(model, key -> new HashMap<>())
                    .computeIfAbsent(file, bodyFile -> Optional.ofNullable(bodyFile.matchParts(model)));
            if (parts.isPresent()) return new FittingClip(file, clip, parts.get());
        }
        return null;
    }

    private static List<BodyFile> getFiles(PokemonEntity entity) {
        List<BodyFile> all = FILES_BY_SPECIES.getOrDefault(getSpeciesId(entity), List.of());
        if (all.size() < 2) return all;
        Set<String> aspects = entity.getPokemon().getAspects();
        return all.stream().sorted(Comparator.comparing(file -> !aspects.containsAll(file.aspects))).toList();
    }

    private static boolean hasStandingAnimation(PosableModel model, String animation) {
        return model.getPoses().values().stream().flatMap(pose -> Arrays.stream(pose.getAnimations()))
                .anyMatch(poseAnimation -> poseAnimation instanceof BedrockPoseAnimation bedrock
                && bedrock.getAnimation().getName().endsWith("." + animation));
    }

    static String getSpeciesId(PokemonEntity entity) {
        return entity.getPokemon().getSpecies().getResourceIdentifier().getPath();
    }
}
