package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockPoseAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.megafight.MegaActs;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

/** The games' own body animations for models that don't have any. */
public final class BodyActs implements SimpleSynchronousResourceReloadListener {
    static final Set<ModelPart> MOVED = Collections.newSetFromMap(new IdentityHashMap<>());

    private static final ResourceLocation ID = RaidDenPlus.id("body_acts");
    private static final float HIT = 1.2f;
    private static final float DOWN = 4;
    private static final int MANY_USES = 64;
    private static final long RECENT_MS = 4000;
    private static final long FORGET_MS = 5000;
    static final String TEST = "body_act.";

    private static final String IN_WATER = "_water";
    static final String AIR = "_air";
    private static final String STRIKES = "_x";
    private static final String OTHER_MODEL = "_atm";
    private static final float RESTART_WITHIN = 0.15f;
    private static final float STRIKE_OFF = 0.04f;
    private static final Set<String> DRAWN_IN = Set.of("palkia_origin");

    private record Entry(String file, Set<String> aspects, @Nullable String unless, @Nullable String pose, @Nullable String stands,
            float packStrike) {
    }

    private record Fit(BodyFile file, ModelPart[] parts) {
    }

    private record Used(String move, String as, long release, @Nullable String reach, int times) {
        boolean recent() {
            return Math.abs(release - now()) < RECENT_MS;
        }
    }

    private static final Map<String, List<Entry>> INDEX = new HashMap<>();
    private static final Map<String, Optional<BodyFile>> FILES = new HashMap<>();
    private static final Map<PosableModel, Map<String, Optional<Fit>>> FITS = new WeakHashMap<>();
    private static final Map<Integer, Used> USED = new HashMap<>();

    private BodyActs() {
    }

    public static void register() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new BodyActs());
    }

    @Override
    public ResourceLocation getFabricId() {
        return ID;
    }

    @Override
    public void onResourceManagerReload(ResourceManager resources) {
        INDEX.clear();
        FILES.clear();
        FITS.clear();
        USED.clear();
        Cudgel.load(resources);
        Chain.load(resources);
        Drift.load(resources);
        FireWheel.load(resources);
        Shine.load(resources);
        LitSkin.load(resources);
        Maw.load(resources);
        HeartTail.load(resources);
        Brow.load(resources);
        Prism.load(resources);
        Core.load(resources);
        Aim.load(resources);
        Boomerang.load(resources);
        FlowerBomb.load(resources);
        resources.getResourceStack(RaidDenPlus.id("body_acts/index.json")).forEach(r -> {
            try (InputStreamReader in = new InputStreamReader(r.open(), StandardCharsets.UTF_8)) {
                for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                    List<Entry> all = new ArrayList<>();
                    for (JsonElement x : e.getValue().getAsJsonArray()) {
                        JsonObject o = x.getAsJsonObject();
                        JsonArray a = o.has("aspects") ? o.getAsJsonArray("aspects") : new JsonArray();
                        Set<String> aspects = Set.copyOf(a.asList().stream().map(JsonElement::getAsString).toList());
                        float packStrike = o.has("theirs") ? o.get("theirs").getAsFloat() : -1;
                        all.add(new Entry(o.get("file").getAsString(), aspects, text(o, "unless"), text(o, "pose"), text(o, "stands"),
                                packStrike));
                    }
                    INDEX.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).addAll(all);
                }
            } catch (IOException | RuntimeException ex) {
                RaidDenPlus.LOGGER.warn("Couldn't read the list of body clips", ex);
            }
        });
    }

    private static @Nullable String text(JsonObject o, String name) {
        return o.has(name) ? o.get(name).getAsString() : null;
    }

    public static void used(Entity user, String move, double release) {
        used(user, move, "", null, release);
    }

    public static void used(Entity user, String move, String as, @Nullable Entity target, double release) {
        used(user, move, as, target, release, 0);
    }

    public static void used(Entity user, String move, String as, @Nullable Entity target, double release, int times) {
        if (USED.size() > MANY_USES) USED.values().removeIf(u -> u.release < now() - FORGET_MS);
        USED.put(user.getId(), new Used(move, as, now() + Math.round(release * 1000), Core.clipReaching(user, target, move), times));
        Maw.setTarget(user, target);
        Aim.setTarget(user, target);
    }

    private static String clipName(PokemonEntity e, PosableModel model, String act) {
        PoseType pose = e.getCurrentPoseType();
        boolean swims = pose == PoseType.FLOAT || pose == PoseType.SWIM;
        boolean flies = pose == PoseType.HOVER || pose == PoseType.FLY || pose == PoseType.SWIM;
        if (swims && fit(e, model, act + IN_WATER) != null) return act + IN_WATER;
        if (flies && fit(e, model, act + AIR) != null) return act + AIR;
        Used used = USED.get(e.getId());
        if (used == null || !used.move.equals(act) || !used.recent()) return act;
        if (used.reach != null && fit(e, model, used.reach) != null) return used.reach;
        if (used.times > 0 && fit(e, model, act + STRIKES + used.times) != null) return act + STRIKES + used.times;
        if (used.as.isEmpty()) return act;
        String its = act + "_" + used.as;
        return fit(e, model, its) == null ? act : its;
    }

    public static void begins(Entity user, String move, double hit) {
        if (!(user instanceof PokemonEntity e) || !(e.getDelegate() instanceof PosableState state) || state.getCurrentModel() == null
                || MegaActs.fighting())
            return;
        PackAnimation pack = packAnimation(e, state, state.getCurrentModel(), move);
        if (pack != null) {
            boolean early = hit > HIT + 0.05 && (pack.strikes > HIT || left(e) - pack.strikes < hit - HIT);
            if (early && state.getCurrentModel().getAnimation(state, pack.name, state.getRuntime()) instanceof PrimaryAnimation p) {
                state.addPrimaryAnimation(p);
            }
            return;
        }
        String act = clipName(e, state.getCurrentModel(), move);
        Fit fit = fit(e, state.getCurrentModel(), act);
        if (fit == null) return;
        float strike = fit.file.clips.get(act).strike();
        float asked = (float) hit - HIT;
        if (restart(e, state, fit, act, strike)) return;
        if (strike < 0 || strike <= HIT && (asked < 0.05f || left(e) - strike >= asked)) return;
        if (state.getCurrentModel().getAnimation(state, move, state.getRuntime()) instanceof PrimaryAnimation p
                && p.getAnimation() instanceof BodyClip) {
            state.addPrimaryAnimation(p);
        }
    }

    private static boolean restart(PokemonEntity e, PosableState state, Fit fit, String act, float strike) {
        if (strike < 0 || !(state.getPrimaryAnimation() instanceof PrimaryAnimation p) || !(p.getAnimation() instanceof BodyClip now)
                || now.file != fit.file)
            return false;
        BodyFile.Clip clip = fit.file.clips.get(act);
        float[] on = now.on(state);
        if (on == null || on[1] > RESTART_WITHIN || now.clip != clip && !act.startsWith(now.clip.name() + "_")) return false;
        float left = left(e);
        if (now.clip == clip && Math.abs(on[0] + strike - on[1] - left) < STRIKE_OFF) return false;
        BodyClip body = new BodyClip(fit.file, clip, fit.parts, Math.max(0, left - strike), Math.clamp(strike - left, 0, strike), 0, null,
                false);
        state.addPrimaryAnimation(new PrimaryAnimation(body, body, Set.of(), false));
        RaidDenPlus.LOGGER.debug("Body act: {} begins {} again, to strike in {} s", fit.file.name, act, left);
        return true;
    }

    public static boolean playPart(Entity user, String move, boolean first) {
        if (!(user instanceof PokemonEntity e) || !(e.getDelegate() instanceof PosableState state) || state.getCurrentModel() == null
                || MegaActs.fighting())
            return false;
        String act = move + (first ? "_first" : "_second");
        Fit fit = fit(e, state.getCurrentModel(), act);
        if (fit == null) return false;
        USED.put(e.getId(),
                new Used(move, first ? "first" : "second", now() + Math.round(fit.file.clips.get(act).strike() * 1000), null, 0));
        if (state.getCurrentModel().getAnimation(state, move, state.getRuntime()) instanceof PrimaryAnimation p
                && p.getAnimation() instanceof BodyClip) {
            state.addPrimaryAnimation(p);
        }
        return true;
    }

    public static boolean hasClip(Entity user, String move) {
        if (!(user instanceof PokemonEntity e) || !(e.getDelegate() instanceof PosableState state) || state.getCurrentModel() == null
                || MegaActs.fighting())
            return false;
        return state.getCurrentModel().getAnimation(state, move, state.getRuntime()) instanceof PrimaryAnimation p
                && p.getAnimation() instanceof BodyClip;
    }

    public static boolean travels(Entity user, String move) {
        if (!(user instanceof PokemonEntity e) || !(e.getDelegate() instanceof PosableState state) || state.getCurrentModel() == null)
            return false;
        Fit fit = fit(e, state.getCurrentModel(), move);
        return fit != null && fit.file.clips.get(move).travels();
    }

    public static float size(Entity user) {
        if (!(user instanceof PokemonEntity e) || !(ClipData.playing(e) instanceof BodyClip clip) || !DRAWN_IN.contains(clip.file.name))
            return 1;
        return clip.clip.size(clip.frame);
    }

    public static @Nullable ActiveAnimation missing(PosableModel model, PosableState state, String name) {
        if (INDEX.isEmpty() || MegaActs.fighting() || !(state.getEntity() instanceof PokemonEntity e)) return null;
        boolean test = name.startsWith(TEST);
        String act = test ? name.substring(TEST.length()) : name;
        if (!INDEX.containsKey(species(e))) return null;
        if (!test) act = clipName(e, model, act);
        Fit fit = fit(e, model, act, test);
        if (fit == null) {
            if (test) RaidDenPlus.LOGGER.info("Body act: {} has no {} that fits", species(e), act);
            return null;
        }
        BodyFile.Clip clip = fit.file.clips.get(act);
        boolean faint = act.equals("faint");
        boolean hit = act.equals("recoil");
        boolean goesOn = false;
        float wait = 0;
        float from = 0;
        if (!test && !faint && !hit && state.getPrimaryAnimation() instanceof PrimaryAnimation p && p.getAnimation() instanceof BodyClip now
                && now.clip == clip && now.on(state) instanceof float[] on) {
            wait = on[0];
            from = on[1];
            goesOn = wait <= 0;
        } else if (!faint && !hit && clip.strike() >= 0) {
            float left = test ? HIT : left(e);
            wait = Math.max(0, left - clip.strike());
            from = Math.clamp(clip.strike() - left, 0, clip.strike());
        }
        BodyClip body = new BodyClip(fit.file, clip, fit.parts, wait, from, faint ? DOWN : 0,
                faint || hit ? ShutEyes.of(List.of(fit.file.name, species(e))) : null, goesOn);
        RaidDenPlus.LOGGER.debug("Body act: {} plays {} after {} s, from {} s", fit.file.name, act, wait, from);
        return faint && !test ? body : new PrimaryAnimation(body, body, Set.of(), false);
    }

    private record PackAnimation(String name, float strikes) {
    }

    private static @Nullable PackAnimation packAnimation(PokemonEntity e, PosableState state, PosableModel model, String move) {
        List<Entry> all = INDEX.get(species(e));
        if (all == null) return null;
        Set<String> aspects = e.getPokemon().getAspects();
        for (int round = 0; round < 2; round++) {
            for (Entry entry : all) {
                if (entry.packStrike <= 0 || aspects.containsAll(entry.aspects) != (round == 0) || !has(model, state, entry.unless))
                    continue;
                BodyFile file = file(entry.file);
                if (file != null && file.clips.containsKey(move))
                    return new PackAnimation(has(model, state, move) ? move : entry.unless, entry.packStrike);
            }
        }
        return null;
    }

    private static boolean has(PosableModel model, PosableState state, @Nullable String name) {
        if (name == null) return false;
        if (model.getAnimations().containsKey(name)) return true;
        Pose pose = state.getCurrentPose() == null ? null : model.getPoses().get(state.getCurrentPose());
        return pose != null && pose.getNamedAnimations().containsKey(name);
    }

    public static ActiveAnimation timedToHit(PosableModel model, PosableState state, String name, ActiveAnimation its) {
        if (INDEX.isEmpty() || !(state.getEntity() instanceof PokemonEntity e) || MegaActs.fighting()) return its;
        Used used = USED.get(e.getId());
        if (used == null || !used.recent()) return its;
        PackAnimation pack = packAnimation(e, state, model, used.move);
        if (pack == null || !pack.name.equals(name)) return its;
        boolean goesOn = state.getPrimaryAnimation() instanceof PrimaryAnimation p && p.getAnimation() instanceof LateClip;
        return LateClip.of(its, pack.strikes, left(e), goesOn);
    }

    public static ActiveAnimation timed(ActiveAnimation attack, PosableState state, float strikes) {
        return state.getEntity() instanceof PokemonEntity e ? LateClip.of(attack, strikes, left(e)) : attack;
    }

    private static float left(PokemonEntity e) {
        Used used = USED.get(e.getId());
        return used != null && used.recent() ? (used.release - now()) / 1000f : HIT;
    }

    public static void back(PosableModel model) {
        if (!MOVED.isEmpty() && (Object) model.getRootPart() instanceof ModelPart root && MOVED.remove(root)) root.resetPose();
    }

    private static @Nullable Fit fit(PokemonEntity e, PosableModel model, String act) {
        return fit(e, model, act, false);
    }

    static String @Nullable [] upcoming(PokemonEntity e) {
        Used used = USED.get(e.getId());
        if (used == null || used.release < now() || !(e.getDelegate() instanceof PosableState state) || state.getCurrentModel() == null)
            return null;
        String act = clipName(e, state.getCurrentModel(), used.move);
        Fit fit = fit(e, state.getCurrentModel(), act);
        return fit == null ? null : new String[]{fit.file.name, act};
    }

    public static @Nullable String look(Entity user, String move, String look) {
        String file = user instanceof PokemonEntity e ? fileName(e, move) : null;
        return file != null && file.endsWith(OTHER_MODEL) ? look + OTHER_MODEL : null;
    }

    static @Nullable String fileName(PokemonEntity e, String act) {
        Fit fit = e.getDelegate() instanceof PosableState state && state.getCurrentModel() != null ? fit(e, state.getCurrentModel(), act)
                : null;
        return fit == null ? null : fit.file.name;
    }

    private static @Nullable Fit fit(PokemonEntity e, PosableModel model, String act, boolean any) {
        Set<String> aspects = e.getPokemon().getAspects();
        List<Entry> all = INDEX.get(species(e));
        if (all == null) return null;
        for (int round = 0; round < 2; round++) {
            for (Entry entry : all) {
                if (aspects.containsAll(entry.aspects) != (round == 0)) continue;
                if (!any && entry.unless != null) {
                    boolean itsOwn = e.getDelegate() instanceof PosableState state ? has(model, state, entry.unless)
                            : model.getAnimations().containsKey(entry.unless);
                    if (itsOwn) continue;
                }
                if (entry.pose != null && !model.getPoses().containsKey(entry.pose)) continue;
                if (entry.stands != null && !hasStance(model, entry.stands)) continue;
                BodyFile file = file(entry.file);
                if (file == null || !file.clips.containsKey(act)) continue;
                Optional<Fit> fit = FITS.computeIfAbsent(model, m -> new HashMap<>()).computeIfAbsent(entry.file, f -> {
                    ModelPart[] parts = file.fit(model);
                    if (parts == null) {
                        RaidDenPlus.LOGGER.debug("Body act: {}'s model isn't {}: {}", species(e), entry.file, file.misfit(model));
                    }
                    return Optional.ofNullable(parts).map(p -> new Fit(file, p));
                });
                if (fit.isPresent()) return fit.get();
            }
        }
        return null;
    }

    private static boolean hasStance(PosableModel model, String animation) {
        for (Pose pose : model.getPoses().values()) {
            for (PoseAnimation a : pose.getAnimations()) {
                if (a instanceof BedrockPoseAnimation b && b.getAnimation().getName().endsWith("." + animation)) return true;
            }
        }
        return false;
    }

    private static @Nullable BodyFile file(String name) {
        return FILES.computeIfAbsent(name, n -> {
            var resource = Minecraft.getInstance().getResourceManager().getResource(RaidDenPlus.id("body_acts/" + n + ".act"));
            if (resource.isEmpty()) return Optional.empty();
            try (InputStream in = resource.get().open()) {
                return Optional.of(new BodyFile(n, new BufferedInputStream(in)));
            } catch (IOException | RuntimeException ex) {
                RaidDenPlus.LOGGER.warn("Couldn't read the body clips of {}", n, ex);
                return Optional.empty();
            }
        }).orElse(null);
    }

    private static String species(PokemonEntity e) {
        return e.getPokemon().getSpecies().getResourceIdentifier().getPath();
    }

    private static long now() {
        return Util.getMillis();
    }
}
