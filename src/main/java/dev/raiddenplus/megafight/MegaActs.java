package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import kotlin.jvm.functions.Function1;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class MegaActs {
    static final String ACTS_FILE = "raid_den_plus_acts";
    public static final int CLOSE = 16;
    public static final int RUSH = 17;
    public static final int THROWN = 18;
    public static final int FIRED = 19;

    static final double STRIKE_SECONDS = 40 / 60.0;
    public static final float STRIKE_START = (float) STRIKE_SECONDS;
    private static final float FADE_IN_SECONDS = 0.12f;
    private static final float FADE_OUT_SECONDS = 0.25f;
    private static final float MIN_WIND_UP_SECONDS = 0.2f;

    private static final float MAX_ROAM = 16;
    private static final float MAX_RISE = 8;
    private static final float MAX_DIVE = 5;
    private static final String TIMES_FILE = "/assets/raid_den_plus/mega_fx/acts.json";
    private static final String OPEN_WINGED = ACTS_FILE + ".pidgeot_mega_";
    private static final Map<Integer, List<String>> CLIP_NAMES_BY_LOOK = Map.of(
            CLOSE, List.of("physical"),
            RUSH, List.of("rush", "physical"),
            THROWN, List.of("special"),
            FIRED, List.of("beam", "special"));
    private static final Set<String> ROAMING_CLIPS = Set.of("animation.gengar_mega.physical", "animation.gengar_mega.special",
            "animation.gengar_mega.shadowball", "animation.gengar_mega.status", "animation.excadrill_mega.physical",
            "animation.pinsir_mega.physical", "animation.eelektross_mega.physical", "animation.skarmory.physical",
            "animation.blaziken_mega.physical", "animation.zacian_crown.physical", "animation.zamazenta_crown.physical");
    private static final List<String> OPEN_WINGS = List.of("wing_open_left", "wing_open_right");
    private static final List<String> EXTRA_HANDS = List.of("left_hand_purple", "left_fingers_purple", "right_hand_purple",
            "right_fingers_purple");

    private record Due(int look, double loopSeconds, long strikeTime) {}

    private static final Map<Integer, Due> QUEUED = new HashMap<>();
    private static final Map<String, Float> OWN_STRIKES = new HashMap<>(Map.ofEntries(strikeEntry("blaziken_mega.physical", 1.1f),
            strikeEntry("blaziken_mega.special", 1.4f), strikeEntry("charizard_mega_y.physical", 1.4f),
            strikeEntry("charizard_mega_y.special", 1.4f), strikeEntry("golurk_mega.physical", 1.4f),
            strikeEntry("golurk_mega.special", 1.4f), strikeEntry("pinsir_mega.physical", 1.2f),
            strikeEntry("sceptile_mega.leafblade", 1.45f), strikeEntry("sceptile_mega.leafstorm", 1.35f),
            strikeEntry("scizor_mega.physical", 1.4f), strikeEntry("scizor_mega.special", 1.4f), strikeEntry("skarmory.physical", 1.25f),
            strikeEntry("excadrill_mega.special", 1.2f), strikeEntry("gengar_mega.physical", 0.9f),
            strikeEntry("gengar_mega.special", 1.15f), strikeEntry("eelektross_mega.physical", 1.2f),
            strikeEntry("zacian_crown.physical", 3.1f)));
    private static @Nullable Map<String, float[]> loopSpans;

    private MegaActs() {}

    private static Map.Entry<String, Float> strikeEntry(String clip, float seconds) {
        return Map.entry("animation." + clip, seconds);
    }

    static int getLook(int motion) {
        return switch (motion) {
            case 37, 38, 41, 42, 43, 44, 45 -> CLOSE;
            case 46 -> RUSH;
            case 39 -> THROWN;
            case 47, 49, 57 -> FIRED;
            default -> 0;
        };
    }

    static int packLook(int look, int loopTicks) { return look | Math.clamp(loopTicks, 0, 400) << 8; }

    static boolean hasClip(PokemonEntity entity, int packedLook) {
        List<String> names = CLIP_NAMES_BY_LOOK.get(packedLook & 255);
        return names != null && findClip(entity, names) != null;
    }

    static void queue(PokemonEntity entity, int packedLook, int ticksUntilStrike) {
        if (hasClip(entity, packedLook)) {
            QUEUED.put(entity.getId(), new Due(packedLook & 255, (packedLook >> 8) / 20.0,
                    MegaFightClock.getMillis() + ticksUntilStrike * 50L));
        }
    }

    // Starts early enough for its strike to land at the same time as the move's
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (MegaDefeatClient.isActive() || mc.level == null) QUEUED.clear();
        if (QUEUED.isEmpty()) return;
        long now = MegaFightClock.getMillis();
        QUEUED.entrySet().removeIf(entry -> {
            Due due = entry.getValue();
            double clipTime = STRIKE_SECONDS - (due.strikeTime - now) / 1000.0;
            if (clipTime < 0) return false;
            if (clipTime < 1 && mc.level.getEntity(entry.getKey()) instanceof PokemonEntity entity) {
                playClip(entity, CLIP_NAMES_BY_LOOK.get(due.look), (float) Math.min(clipTime, STRIKE_SECONDS), due.loopSeconds);
            }
            return true;
        });
    }

    static void clear() { QUEUED.clear(); }

    static boolean playLate(PokemonEntity entity, int kind) {
        return switch (kind) {
            case MegaFightAnims.RELEASE_PHYSICAL -> playClip(entity, CLIP_NAMES_BY_LOOK.get(CLOSE), STRIKE_START, 0);
            case MegaFightAnims.RELEASE_SPECIAL -> playClip(entity, CLIP_NAMES_BY_LOOK.get(FIRED), STRIKE_START, 0);
            case MegaFightAnims.FLINCH -> playClip(entity, List.of("recoil"), 0, 0);
            case MegaFightAnims.STATUS -> playClip(entity, List.of("status"), 0, 0);
            default -> false;
        };
    }

    public static boolean isFighting() { return MegaFightClient.isActive() || MegaDefeatClient.isActive(); }

    public static boolean allowsBodyAnimation(String move) { return !isFighting() || BattleMoves.FIGHT_BODY_MOVES.contains(move); }

    public static @Nullable String getBattleAnimation(PosableState state, String name) {
        boolean physical = name.equals("physical");
        boolean strike = physical || name.equals("special");
        if (!strike && !name.equals("recoil") && !name.equals("status")
                || !(MegaFightAnims.getEntity(state) instanceof PokemonEntity entity)) {
            return null;
        }
        if (strike && MegaFightAnims.getGroups(entity).contains("sceptile_mega")) {
            return "q.bedrock_primary('sceptile_mega', '" + (physical ? "leafblade" : "leafstorm") + "', q.curve('symmetrical_wide'))";
        }
        String clip = MegaFightClient.isActive() ? null : findClip(entity, List.of(name));
        if (clip == null) return null;
        return "q.bedrock_primary('" + ACTS_FILE + "', '" + clip + "', q.curve('symmetrical'))";
    }

    public static boolean isStrike(String animation) {
        return animation.contains(ACTS_FILE) && !animation.contains("_recoil'") && !animation.contains("_status'");
    }

    private static @Nullable String findClip(PokemonEntity entity, List<String> names) {
        String clip = findClip(ACTS_FILE, MegaFightAnims.getGroups(entity), MegaFightAnims.isMega(entity), names);
        if (clip != null && MegaFightAnims.fitsModel(entity, ACTS_FILE, clip)) return clip;
        return null;
    }

    static @Nullable String findClip(String file, List<String> groups, boolean mega, List<String> names) {
        for (String name : names) {
            for (String group : groups) {
                boolean isInGroupName = group.contains("_mega") || group.contains("_primal");
                String clip = group + (isInGroupName ? "_" : "_mega_") + name;
                if ((isInGroupName || mega) && MegaFightAnims.hasAnimation(file, clip)) return clip;
            }
        }
        return null;
    }

    private static boolean playClip(PokemonEntity entity, List<String> names, float clipTime, double loopSeconds) {
        String clip = findClip(entity, names);
        if (clip == null || !(entity.getDelegate() instanceof PosableState state)) return false;

        PrimaryAnimation playing = state.getPrimaryAnimation();
        if (playing != null && !MegaFightAnims.isCry(playing)) {
            if (!(playing.getCurve() instanceof Pace || playing.getAnimation() instanceof HeldPoseAnimation) || names.contains("recoil")) {
                return true;
            }
            state.setPrimaryAnimation(null);
        }

        try {
            state.addFirstAnimation(new LinkedHashSet<>(List.of(MegaFightAnims.asPrimary(ACTS_FILE, clip))));
        } catch (RuntimeException | LinkageError ex) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't play {}", clip, ex);
            return true;
        }

        PrimaryAnimation started = state.getPrimaryAnimation();
        if (started == null || started == playing || !(started.getAnimation() instanceof BedrockActiveAnimation body)) return true;
        float[] loopSpan = getLoopSpans().get(clip);
        startAt(state, started, body, clipTime, loopSpan, loopSpan == null ? 0
                : (int) Math.round(loopSeconds / (loopSpan[1] - loopSpan[0])) - 1);
        return true;
    }

    private static void startAt(PosableState state, PrimaryAnimation primary, BedrockActiveAnimation body, float clipTime,
            float @Nullable [] loopSpan, int loopsLeft) {
        float startTime = state.getAnimationSeconds() - clipTime;
        primary.setStarted(startTime);
        body.setStartedSeconds(startTime);
        primary.setCurve(new Pace(primary, body, clipTime, loopSpan, loopsLeft));
    }

    private static void shiftStart(PrimaryAnimation primary, BedrockActiveAnimation body, float seconds) {
        primary.setStarted(primary.getStarted() + seconds);
        body.setStartedSeconds(body.getStartedSeconds() + seconds);
    }

    static final class Pace implements Function1<Float, Float> {
        private final PrimaryAnimation primary;
        private final BedrockActiveAnimation body;
        private final float fadeInStart;
        private final float @Nullable [] loopSpan;
        private int loopsLeft;
        private boolean hasFadedIn;

        Pace(PrimaryAnimation primary, BedrockActiveAnimation body, float fadeInStart, float @Nullable [] loopSpan, int loopsLeft) {
            this.primary = primary;
            this.body = body;
            this.fadeInStart = fadeInStart;
            this.loopSpan = loopSpan;
            this.loopsLeft = loopsLeft;
        }

        float @Nullable [] getLoopSpan() { return loopsLeft > 0 ? loopSpan : null; }

        @Override
        public Float invoke(Float progress) {
            float duration = primary.getDuration();
            float time = progress * duration;
            while (loopSpan != null && loopsLeft > 0 && time >= loopSpan[1]) {
                float loopLength = loopSpan[1] - loopSpan[0];
                loopsLeft--;
                time -= loopLength;
                shiftStart(primary, body, loopLength);
            }
            float fadeIn = 1;
            if (!hasFadedIn) fadeIn = Math.clamp((time - fadeInStart) / FADE_IN_SECONDS, 0f, 1f);
            if (fadeIn >= 1) hasFadedIn = true;
            float strength = Math.min(fadeIn, Math.clamp((duration - time) / FADE_OUT_SECONDS, 0f, 1f));
            return strength * strength * (3 - 2 * strength);
        }
    }

    private static Map<String, float[]> getLoopSpans() {
        if (loopSpans != null) return loopSpans;
        Map<String, float[]> spans = new HashMap<>();
        try (InputStream in = AddonFiles.openOurs(TIMES_FILE)) {
            if (in != null) {
                JsonObject ours = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                AddonFiles.merge(TIMES_FILE, ours, false).asMap().forEach((clip, times) -> {
                    if (times.isJsonPrimitive()) OWN_STRIKES.putIfAbsent("animation." + clip, times.getAsFloat());
                    else spans.put(clip, new float[]{times.getAsJsonArray().get(0).getAsFloat(),
                            times.getAsJsonArray().get(1).getAsFloat()});
                });
            }
        } catch (IOException | RuntimeException ex) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't read acts.json", ex);
        }
        return loopSpans = spans;
    }

    private static @Nullable Float getOwnStrike(String clip) {
        getLoopSpans();
        return OWN_STRIKES.get(clip);
    }

    static boolean hasOwnStrike(String clip) { return getOwnStrike(clip) != null; }

    public static void onAnimationStart(PosableState state, PrimaryAnimation started) {
        if (!MegaFightClient.isActive() || state.getPrimaryAnimation() != started
                || !(started.getAnimation() instanceof BedrockActiveAnimation body) || body instanceof HeldPoseAnimation
                || !(MegaFightAnims.getEntity(state) instanceof PokemonEntity entity)) {
            return;
        }
        Float strike = getOwnStrike(body.getAnimation().getName());
        if (strike == null) {
            if (HandFxClient.isPaced(entity.getId())) started.setCurve(new Along(started, body, entity.getId()));
            return;
        }
        float clipTime = strike - Math.max(MIN_WIND_UP_SECONDS, (float) HandFxClient.getWindUpLeft(entity.getId()));
        if (clipTime < 0.1f) return;
        startAt(state, started, body, clipTime, null, 0);
    }

    private static final class Along implements Function1<Float, Float> {
        private final PrimaryAnimation primary;
        private final BedrockActiveAnimation body;
        private final Function1<? super Float, Float> originalCurve;
        private final int userId;
        private @Nullable FxClock clock;
        private double lastTime = HandFxClient.now();

        Along(PrimaryAnimation primary, BedrockActiveAnimation body, int userId) {
            this.primary = primary;
            this.body = body;
            originalCurve = primary.getCurve();
            this.userId = userId;
        }

        @Override
        public Float invoke(Float progress) {
            if (clock == null && HandFxClient.hasPendingCharge(userId)) return originalCurve.invoke(progress);
            if (clock == null) clock = HandFxClient.getClock(userId);
            double now = HandFxClient.now();
            float extraTime = (float) clock.extraTime(lastTime, now);
            lastTime = now;
            shiftStart(primary, body, -extraTime);
            return originalCurve.invoke(Math.clamp(progress + extraTime / Math.max(0.05f, primary.getDuration()), 0f, 1f));
        }
    }

    public static @Nullable ModelPart findRoamingBody(String clip, PosableModel model) {
        if (ROAMING_CLIPS.contains(clip) && MegaFightClient.isActive()
                && model.getRelevantPartsByName().get("body") instanceof ModelPart part) {
            return part;
        }
        return null;
    }

    // Some clips take the body away from where it really is so they only get to go part of the way
    public static void limitRoaming(ModelPart part, float x, float y, float z) {
        float dx = part.x - x, dy = part.y - y, dz = part.z - z;
        float share = MAX_ROAM / (MAX_ROAM + (float) Math.hypot(dx, dz));
        float maxOffset = dy > 0 ? MAX_DIVE : MAX_RISE;
        part.x = x + dx * share;
        part.y = y + dy * maxOffset / (maxOffset + Math.abs(dy));
        part.z = z + dz * share;
    }

    public static @Nullable String getStandIn(PosableState state, String name) {
        if (!name.equals("physical") && !name.equals("q.bedrock_stateful('excadrill_mega', 'physical')") || !MegaFightClient.isActive()) {
            return null;
        }
        if (MegaFightAnims.getEntity(state) instanceof PokemonEntity entity
                && MegaFightAnims.getGroups(entity).contains("excadrill_mega")) {
            return "special";
        }
        return null;
    }

    public static void resetHandSizes(PosableModel model) {
        if (!MegaFightClient.isActive() && !MegaEntranceClient.isActive()) return;
        for (String hand : EXTRA_HANDS) {
            if (model.getRelevantPartsByName().get(hand) instanceof ModelPart part && part.xScale > 1) {
                part.xScale = part.yScale = part.zScale = 1;
            }
        }
    }

    public static void showOpenWings(String clip, PosableModel model, float strength) {
        if (strength < 0.5f || !clip.contains(OPEN_WINGED)) return;
        for (String wing : OPEN_WINGS) if (model.getRelevantPartsByName().get(wing) instanceof ModelPart part) part.visible = true;
    }
}
