package dev.raiddenplus.compat;

import com.cobblemon.mod.common.battles.runner.ShowdownService;
import dev.raiddenplus.RaidDenPlus;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.*;

// Hooks into Showdown and only lets one move through at a time across the whole raid
public final class RaidShowdown {
    private static @Nullable Object installedFor, hook;
    private static Method invokeMember;
    private static Method asString;
    private static boolean warned;

    public static boolean isAvailable() { return getHook() != null; }

    public static boolean attach(String battleId, String pool) {
        return callHook("attach", battleId, pool).equals("ok");
    }

    public static Map<String, String> getStates(String pool) {
        Map<String, String> states = new LinkedHashMap<>();
        for (String entry : callHook("status", pool).split(";")) {
            String[] parts = entry.split("=");
            if (parts.length >= 3) states.put(parts[0], parts.length > 3 ? "error" : parts[1]);
        }
        return states;
    }

    public static String takeError(String battleId) { return callHook("error", battleId); }
    public static String step(String pool) { return callHook("step", pool); }
    public static void finish(String pool) { callHook("finish", pool); }
    public static void moveBossTogether(String pool, boolean spread) { callHook("together", pool, spread); }
    public static void detach(String battleId) { callHook("detach", battleId); }
    public static void release(String pool) { callHook("release", pool); }

    static int cheer(String pool, String cheer, boolean onlyCheck) {
        return (int) parseNumber(callHook("cheer", pool, cheer, onlyCheck));
    }

    static String findProblem(String battleId) { return callHook("lost", battleId); }
    static String getMoveTarget(String moveId) { return callHook("target", moveId); }
    static String getBossTypes(String battleId) { return callHook("types", battleId); }

    static String getBestMove(String battleId, String moveIds, boolean ignoreBoosts) {
        return callHook("best", battleId, moveIds, ignoreBoosts);
    }

    static String knockOut(String battleId) {
        return String.valueOf(runScript(ShowdownScripts.call("knock_out", battleId)));
    }

    static String hurt(List<String> battleIds) {
        return String.valueOf(runScript(ShowdownScripts.call("hurt", battleIds)));
    }

    static Map<String, Double> rateMoves(String battleId, List<String> moveIds) {
        Map<String, Double> ratings = new LinkedHashMap<>();
        if (moveIds.isEmpty()) return ratings;
        for (String rating : callHook("rate", battleId, String.join(",", moveIds)).split(",")) {
            int slash = rating.indexOf('/');
            if (slash > 0) ratings.put(rating.substring(0, slash), parseNumber(rating.substring(slash + 1)));
        }
        return ratings;
    }

    static double @Nullable [] getEffectiveness(List<String> moveIds, List<String> types) {
        if (moveIds.isEmpty() || types.isEmpty()) return null;
        String[] answers = callHook("hits", String.join(",", moveIds), String.join("/", types)).split(",");
        if (answers.length != moveIds.size()) return null;
        return Arrays.stream(answers).mapToDouble(RaidShowdown::parseNumber).toArray();
    }

    static double parseNumber(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static @Nullable String runScript(String script) {
        if (getHook() == null) return null;
        try {
            return (String) asString.invoke(evaluate(installedFor, script));
        } catch (ReflectiveOperationException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("A script failed in Showdown", e);
            return null;
        }
    }

    private static String callHook(String function, Object... args) {
        Object target = getHook();
        if (target == null) return "";
        try {
            return (String) asString.invoke(invokeMember.invoke(target, function, args));
        } catch (ReflectiveOperationException | RuntimeException e) {
            RaidDenPlus.LOGGER.error("Shared raid turn call {} failed in Showdown", function, e);
            return "";
        }
    }

    private static Object evaluate(Object context, String script) throws ReflectiveOperationException {
        return context.getClass().getMethod("eval", String.class, CharSequence.class).invoke(context, "js", script);
    }

    // Cobblemon bundles the script engine and we can't compile against it
    static @Nullable Object getHook() {
        try {
            ShowdownService service = ShowdownService.Companion.getService();
            Method getContext;
            try {
                getContext = service.getClass().getMethod("getContext");
            } catch (NoSuchMethodException e) {
                if (!warned) {
                    RaidDenPlus.LOGGER.warn("Showdown runner {} has no script context: raids stay one battle each",
                            service.getClass().getName());
                }
                warned = true;
                return null;
            }
            Object context = getContext.invoke(service);
            if (context == null) return null;
            if (context != installedFor || hook == null) {
                Object newHook = evaluate(context, ShowdownScripts.get("shared_raid"));
                invokeMember = newHook.getClass().getMethod("invokeMember", String.class, Object[].class);
                asString = newHook.getClass().getMethod("asString");
                hook = newHook;
                installedFor = context;
            }
            return hook;
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!warned) RaidDenPlus.LOGGER.error("Couldn't put the shared turn hook into Showdown", e);
            warned = true;
            return null;
        }
    }
}
