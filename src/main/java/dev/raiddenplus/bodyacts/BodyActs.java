package dev.raiddenplus.bodyacts;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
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
    static final String TEST = "body_act.";

    private record Entry(String file, Set<String> aspects) {
    }

    private record Fit(BodyFile file, ModelPart[] parts) {
    }

    private record Used(String move, long release) {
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
        resources.getResource(RaidDenPlus.id("body_acts/index.json")).ifPresent(r -> {
            try (InputStreamReader in = new InputStreamReader(r.open(), StandardCharsets.UTF_8)) {
                for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(in).getAsJsonObject().entrySet()) {
                    List<Entry> all = new ArrayList<>();
                    for (JsonElement x : e.getValue().getAsJsonArray()) {
                        JsonObject o = x.getAsJsonObject();
                        JsonArray a = o.has("aspects") ? o.getAsJsonArray("aspects") : new JsonArray();
                        all.add(new Entry(o.get("file").getAsString(),
                                Set.copyOf(a.asList().stream().map(JsonElement::getAsString).toList())));
                    }
                    INDEX.put(e.getKey(), all);
                }
            } catch (IOException | RuntimeException ex) {
                RaidDenPlus.LOGGER.warn("Couldn't read the list of body clips", ex);
            }
        });
    }

    public static void used(Entity user, String move, double release) {
        if (USED.size() > 64) USED.values().removeIf(u -> u.release < now() - 5000);
        USED.put(user.getId(), new Used(move, now() + Math.round(release * 1000)));
    }

    public static void begins(Entity user, String move) {
        if (!(user instanceof PokemonEntity e) || !(e.getDelegate() instanceof PosableState state) || state.getCurrentModel() == null
                || MegaActs.fighting())
            return;
        Fit fit = fit(e, state.getCurrentModel(), move);
        if (fit == null || fit.file.clips.get(move).strike() <= HIT) return;
        if (state.getCurrentModel().getAnimation(state, move, state.getRuntime()) instanceof PrimaryAnimation p
                && p.getAnimation() instanceof BodyClip)
            state.addPrimaryAnimation(p);
    }

    public static boolean travels(Entity user, String move) {
        if (!(user instanceof PokemonEntity e) || !(e.getDelegate() instanceof PosableState state) || state.getCurrentModel() == null)
            return false;
        Fit fit = fit(e, state.getCurrentModel(), move);
        return fit != null && fit.file.clips.get(move).travels();
    }

    public static @Nullable ActiveAnimation missing(PosableModel model, PosableState state, String name) {
        if (INDEX.isEmpty() || MegaActs.fighting() || !(state.getEntity() instanceof PokemonEntity e)) return null;
        boolean test = name.startsWith(TEST);
        String act = test ? name.substring(TEST.length()) : name;
        if (!INDEX.containsKey(species(e))) return null;
        Fit fit = fit(e, model, act);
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

    public static ActiveAnimation timed(ActiveAnimation attack, PosableState state, float strikes) {
        return state.getEntity() instanceof PokemonEntity e ? LateClip.of(attack, strikes, left(e)) : attack;
    }

    private static float left(PokemonEntity e) {
        Used used = USED.get(e.getId());
        return used != null && Math.abs(used.release - now()) < 4000 ? (used.release - now()) / 1000f : HIT;
    }

    public static void back(PosableModel model) {
        if (!MOVED.isEmpty() && (Object) model.getRootPart() instanceof ModelPart root && MOVED.remove(root)) root.resetPose();
    }

    private static @Nullable Fit fit(PokemonEntity e, PosableModel model, String act) {
        Set<String> aspects = e.getPokemon().getAspects();
        List<Entry> all = INDEX.get(species(e));
        if (all == null) return null;
        for (int round = 0; round < 2; round++) {
            for (Entry entry : all) {
                if (aspects.containsAll(entry.aspects) != (round == 0)) continue;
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
