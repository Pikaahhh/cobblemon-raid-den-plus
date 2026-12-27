package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockActiveAnimation;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.raiddenplus.RaidDenPlus;
import kotlin.jvm.functions.Function1;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Z-A's own attacks for the Megas whose models have none. */
public final class MegaActs {
    static final String FILE = "raid_den_plus_acts";
    public static final int CLOSE = 16;
    public static final int RUSH = 17;
    public static final int THROWN = 18;
    public static final int FIRED = 19;
    private static final Map<Integer, List<String>> NAMES = Map.of(CLOSE, List.of("physical"), RUSH, List.of("rush", "physical"), THROWN,
            List.of("special"), FIRED, List.of("beam", "special"));
    static final double STRIKE = 40 / 60.0;
    public static final float STRIKES = (float) STRIKE;
    private static final float FADE_IN = 0.12f;
    private static final float FADE_OUT = 0.25f;

    private record Due(int kind, double loop, long strike) {
    }

    private static final Map<Integer, Due> DUE = new HashMap<>();
    private static final Map<String, Float> ADDED_STRIKES = new HashMap<>();
    private static final String TIMES = "/assets/raid_den_plus/mega_fx/acts.json";
    private static @Nullable Map<String, float[]> loops;

    private MegaActs() {
    }

    static int look(int motion) {
        return switch (motion) {
            case 37, 38, 41, 42, 43, 44, 45 -> CLOSE;
            case 46 -> RUSH;
            case 39 -> THROWN;
            case 47, 49, 57 -> FIRED;
            default -> 0;
        };
    }

    static int packed(int look, int loop) {
        return look | Math.clamp(loop, 0, 400) << 8;
    }

    static boolean has(PokemonEntity e, int packed) {
        return NAMES.containsKey(packed & 255) && clip(e, NAMES.get(packed & 255)) != null;
    }

    static void cue(PokemonEntity e, int packed, int ticks) {
        int kind = packed & 255;
        if (NAMES.containsKey(kind) && clip(e, NAMES.get(kind)) != null) {
            DUE.put(e.getId(), new Due(kind, (packed >> 8) / 20.0, MegaFightClock.millis() + ticks * 50L));
        }
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (MegaDefeatClient.active() || mc.level == null) DUE.clear();
        if (DUE.isEmpty()) return;
        long now = MegaFightClock.millis();
        DUE.entrySet().removeIf(entry -> {
            Due due = entry.getValue();
            double in = STRIKE - (due.strike - now) / 1000.0;
            if (in < 0) return false;
            if (in < 1 && mc.level.getEntity(entry.getKey()) instanceof PokemonEntity e)
                begin(e, NAMES.get(due.kind), (float) Math.min(in, STRIKE), due.loop);
            return true;
        });
    }

    static void clear() {
        DUE.clear();
    }

    static boolean late(PokemonEntity e, int kind) {
        return switch (kind) {
            case MegaFightAnims.RELEASE_PHYSICAL -> begin(e, NAMES.get(CLOSE), (float) STRIKE, 0);
            case MegaFightAnims.RELEASE_SPECIAL -> begin(e, NAMES.get(FIRED), (float) STRIKE, 0);
            case MegaFightAnims.FLINCH -> begin(e, List.of("recoil"), 0, 0);
            default -> false;
        };
    }

    public static boolean fighting() {
        return MegaFightClient.active() || MegaDefeatClient.active();
    }

    public static @Nullable String battle(PosableState state, String name) {
        if (!(name.equals("physical") || name.equals("special") || name.equals("recoil"))
                || !(MegaFightAnims.entity(state) instanceof PokemonEntity e))
            return null;
        if (!name.equals("recoil") && MegaFightAnims.groups(e).contains("sceptile_mega")) return "q.bedrock_primary('sceptile_mega', '"
                + (name.equals("physical") ? "leafblade" : "leafstorm") + "', q.curve('symmetrical_wide'))";
        if (MegaFightClient.active()) return null;
        String clip = clip(e, List.of(name));
        return clip == null ? null : "q.bedrock_primary('" + FILE + "', '" + clip + "', q.curve('symmetrical'))";
    }

    public static boolean strikes(String battle) {
        return battle.contains(FILE) && !battle.contains("_recoil'");
    }

    private static @Nullable String clip(PokemonEntity e, List<String> names) {
        String clip = clip(FILE, MegaFightAnims.groups(e), MegaFightAnims.mega(e), names);
        return clip != null && MegaFightAnims.fits(e, FILE, clip) ? clip : null;
    }

    static @Nullable String clip(String file, List<String> groups, boolean mega, List<String> names) {
        for (String name : names) {
            for (String group : groups) {
                String own = group.contains("_mega") || group.contains("_primal") ? group : null;
                if (own != null && MegaFightAnims.has(file, own + "_" + name)) return own + "_" + name;
                if (own == null && mega && MegaFightAnims.has(file, group + "_mega_" + name)) return group + "_mega_" + name;
            }
        }
        return null;
    }

    private static boolean begin(PokemonEntity e, List<String> names, float in, double loop) {
        String clip = clip(e, names);
        if (clip == null || !(e.getDelegate() instanceof PosableState state)) return false;
        PrimaryAnimation on = state.getPrimaryAnimation();
        if (on != null && !MegaFightAnims.cries(on)) {
            if (!(on.getCurve() instanceof Pace || on.getAnimation() instanceof Posing) || names.contains("recoil")) return true;
            state.setPrimaryAnimation(null);
        }
        try {
            state.addFirstAnimation(new LinkedHashSet<>(List.of(MegaFightAnims.alone(FILE, clip))));
        } catch (RuntimeException | LinkageError ex) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't play {}", clip, ex);
            return true;
        }
        PrimaryAnimation now = state.getPrimaryAnimation();
        if (now == null || now == on || !(now.getAnimation() instanceof BedrockActiveAnimation body)) return true;
        float started = state.getAnimationSeconds() - in;
        now.setStarted(started);
        body.setStartedSeconds(started);
        float[] turn = loops().get(clip);
        now.setCurve(new Pace(now, body, in, turn, turn == null ? 0 : (int) Math.round(loop / (turn[1] - turn[0])) - 1));
        RaidDenPlus.LOGGER.debug("Mega fight: {} from {} s", clip, String.format(Locale.ROOT, "%.2f", in));
        return true;
    }

    static final class Pace implements Function1<Float, Float> {
        private final PrimaryAnimation all;
        private final BedrockActiveAnimation body;
        private final float from;
        private final float @Nullable [] turn;
        private int rounds;
        private boolean full;

        Pace(PrimaryAnimation all, BedrockActiveAnimation body, float from, float @Nullable [] turn, int rounds) {
            this.all = all;
            this.body = body;
            this.from = from;
            this.turn = turn;
            this.rounds = rounds;
        }

        @Override
        public Float invoke(Float part) {
            float long_ = all.getDuration();
            float at = part * long_;
            while (turn != null && rounds > 0 && at >= turn[1]) {
                float back = turn[1] - turn[0];
                rounds--;
                at -= back;
                all.setStarted(all.getStarted() + back);
                body.setStartedSeconds(body.getStartedSeconds() + back);
            }
            float in = full ? 1 : Math.clamp((at - from) / FADE_IN, 0f, 1f);
            if (in >= 1) full = true;
            float k = Math.min(in, Math.clamp((long_ - at) / FADE_OUT, 0f, 1f));
            return k * k * (3 - 2 * k);
        }
    }

    private static Map<String, float[]> loops() {
        if (loops != null) return loops;
        Map<String, float[]> out = new HashMap<>();
        try (InputStream in = AddonFiles.openOurs(TIMES)) {
            if (in != null) {
                JsonObject o = AddonFiles.merge(TIMES,
                        JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(), false);
                for (Map.Entry<String, JsonElement> k : o.entrySet()) {
                    if (k.getValue().isJsonPrimitive()) {
                        ADDED_STRIKES.put("animation." + k.getKey(), k.getValue().getAsFloat());
                    } else {
                        out.put(k.getKey(), new float[]{k.getValue().getAsJsonArray().get(0).getAsFloat(),
                                k.getValue().getAsJsonArray().get(1).getAsFloat()});
                    }
                }
            }
        } catch (IOException | RuntimeException ex) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't read acts.json", ex);
        }
        return loops = out;
    }

    private static final Map<String, Float> OWN_STRIKES = Map.ofEntries(own("blaziken_mega.physical", 1.1f),
            own("blaziken_mega.special", 1.4f), own("charizard_mega_y.physical", 1.4f), own("charizard_mega_y.special", 1.4f),
            own("golurk_mega.physical", 1.4f), own("golurk_mega.special", 1.4f), own("pinsir_mega.physical", 1.2f),
            own("sceptile_mega.leafblade", 1.45f), own("sceptile_mega.leafstorm", 1.35f), own("scizor_mega.physical", 1.4f),
            own("scizor_mega.special", 1.4f), own("skarmory.physical", 1.25f), own("excadrill_mega.special", 1.2f),
            own("gengar_mega.physical", 0.9f), own("gengar_mega.special", 1.15f), own("eelektross_mega.physical", 1.2f));
    private static final float WINDS = 0.2f;

    private static Map.Entry<String, Float> own(String clip, float at) {
        return Map.entry("animation." + clip, at);
    }

    private static @Nullable Float strike(String clip) {
        Float ours = OWN_STRIKES.get(clip);
        if (ours != null) return ours;
        loops();
        return ADDED_STRIKES.get(clip);
    }

    static boolean ownStrike(String clip) {
        return strike(clip) != null;
    }

    public static void begun(PosableState state, PrimaryAnimation next) {
        if (!MegaFightClient.active() || state.getPrimaryAnimation() != next
                || !(next.getAnimation() instanceof BedrockActiveAnimation body) || body instanceof Posing)
            return;
        Float strike = strike(body.getAnimation().getName());
        if (!(MegaFightAnims.entity(state) instanceof PokemonEntity e)) return;
        if (strike == null) {
            if (HandFxClient.paced(e.getId())) next.setCurve(new Along(next, body, e.getId()));
            return;
        }
        float in = strike - Math.max(WINDS, (float) HandFxClient.winds(e.getId()));
        if (in < 0.1f) return;
        float started = state.getAnimationSeconds() - in;
        next.setStarted(started);
        body.setStartedSeconds(started);
        next.setCurve(new Pace(next, body, in, null, 0));
    }

    private static final class Along implements Function1<Float, Float> {
        private final PrimaryAnimation all;
        private final BedrockActiveAnimation body;
        private final Function1<? super Float, Float> was;
        private final int user;
        private @Nullable FxClock clock;
        private double last = HandFxClient.now();

        Along(PrimaryAnimation all, BedrockActiveAnimation body, int user) {
            this.all = all;
            this.body = body;
            was = all.getCurve();
            this.user = user;
        }

        @Override
        public Float invoke(Float part) {
            if (clock == null && HandFxClient.awaits(user)) return was.invoke(part);
            if (clock == null) clock = HandFxClient.clock(user);
            double now = HandFxClient.now();
            float gains = (float) clock.gains(last, now);
            last = now;
            all.setStarted(all.getStarted() - gains);
            body.setStartedSeconds(body.getStartedSeconds() - gains);
            return was.invoke(Math.clamp(part + gains / Math.max(0.05f, all.getDuration()), 0f, 1f));
        }
    }

    private static final Set<String> ROAMS = Set.of("animation.gengar_mega.physical", "animation.gengar_mega.special",
            "animation.gengar_mega.shadowball", "animation.gengar_mega.status", "animation.excadrill_mega.physical",
            "animation.pinsir_mega.physical", "animation.eelektross_mega.physical", "animation.skarmory.physical",
            "animation.blaziken_mega.physical");
    private static final float ROAM = 16;
    private static final float RISE = 8;
    private static final float DIVE = 5;

    public static @Nullable ModelPart roams(String clip, PosableModel model) {
        return ROAMS.contains(clip) && MegaFightClient.active() && model.getRelevantPartsByName().get("body") instanceof ModelPart part
                ? part
                : null;
    }

    public static void stays(ModelPart part, float x, float y, float z) {
        float dx = part.x - x;
        float dy = part.y - y;
        float dz = part.z - z;
        float flat = (float) Math.hypot(dx, dz);
        float k = ROAM / (ROAM + flat);
        float down = dy > 0 ? DIVE : RISE;
        part.x = x + dx * k;
        part.y = y + dy * down / (down + Math.abs(dy));
        part.z = z + dz * k;
    }

    public static @Nullable String stands(PosableState state, String name) {
        if (!name.equals("physical") && !name.equals("q.bedrock_stateful('excadrill_mega', 'physical')") || !MegaFightClient.active())
            return null;
        return MegaFightAnims.entity(state) instanceof PokemonEntity e && MegaFightAnims.groups(e).contains("excadrill_mega") ? "special"
                : null;
    }

    public static void sizes(PosableModel model) {
        if (!MegaFightClient.active() && !MegaEntranceClient.active()) return;
        for (String hand : OTHER_HANDS) {
            if (model.getRelevantPartsByName().get(hand) instanceof ModelPart part && part.xScale > 1)
                part.xScale = part.yScale = part.zScale = 1;
        }
    }

    private static final List<String> OTHER_HANDS = List.of("left_hand_purple", "left_fingers_purple", "right_hand_purple",
            "right_fingers_purple");

    public static void shows(String clip, PosableModel model, float strength) {
        if (strength < 0.5f || !clip.contains(OPEN_WINGED)) return;
        for (String wing : OPEN_WINGS) {
            if (model.getRelevantPartsByName().get(wing) instanceof ModelPart part) part.visible = true;
        }
    }

    private static final String OPEN_WINGED = FILE + ".pidgeot_mega_";
    private static final List<String> OPEN_WINGS = List.of("wing_open_left", "wing_open_right");
}
