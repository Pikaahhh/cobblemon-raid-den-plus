package dev.raiddenplus.megafight;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What a Mega raid boss's Raid Dens file says of how it fights in real time. */
record BossFile(List<ZaMoves.Move> moves, List<BossActs.Entry> specials, List<At> at) {
    record At(When when, double much, BossActs.Entry act) {
        enum When {
            HP, AFTER, REPEAT
        }

        boolean due(double hp, double seconds, int times) {
            return switch (when) {
                case HP -> times == 0 && hp <= much;
                case AFTER -> times == 0 && seconds >= much;
                case REPEAT -> seconds >= much * (times + 1);
            };
        }
    }

    static final BossFile NOTHING = new BossFile(List.of(), List.of(), List.of());
    static final String BIG = "_boss";
    private static final Pattern USE = Pattern.compile("use_move_([a-z0-9]+)(_\\d+)?");

    static BossFile of(MinecraftServer server, RaidBoss boss, List<BossActs.Entry> own) {
        ResourceLocation id = boss.getId();
        Resource file = server.getResourceManager().getResource(id.withPath("raid/boss/" + id.getPath() + ".json")).orElse(null);
        if (file == null) return NOTHING;
        try (Reader in = file.openAsReader()) {
            JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
            List<ZaMoves.Move> moves = new ArrayList<>();
            List<BossActs.Entry> specials = new ArrayList<>();
            if (all.has("mega_moves")) {
                for (JsonElement e : all.getAsJsonArray("mega_moves")) {
                    String name = e.getAsString().toLowerCase(Locale.ROOT);
                    ZaMoves.Move move = name.endsWith(BIG) ? null : ZaMoves.forBoss(name);
                    BossActs.Entry big = name.endsWith(BIG) ? big(name, own) : null;
                    if (move != null) {
                        moves.add(move);
                    } else if (big != null) {
                        specials.add(big);
                    } else {
                        RaidDenPlus.LOGGER.warn("{}: there's no \"{}\" for a Mega to use", id, name);
                    }
                }
            }
            return new BossFile(List.copyOf(moves), List.copyOf(specials), script(id, all, own));
        } catch (Exception e) {
            RaidDenPlus.LOGGER.warn("Couldn't read how {} fights", id, e);
            return NOTHING;
        }
    }

    private static List<At> script(ResourceLocation id, JsonObject all, List<BossActs.Entry> own) {
        List<At> out = new ArrayList<>();
        if (!all.has("script")) return out;
        for (Map.Entry<String, JsonElement> e : all.getAsJsonObject("script").entrySet()) {
            At.When when = switch (e.getKey().split(":")[0]) {
                case "hp" -> At.When.HP;
                case "after" -> At.When.AFTER;
                case "repeat" -> At.When.REPEAT;
                default -> null;
            };
            if (when == null) continue;
            double much = Double.parseDouble(e.getKey().substring(e.getKey().indexOf(':') + 1));
            if (much <= 0) continue;
            for (JsonElement what : e.getValue().isJsonArray() ? e.getValue().getAsJsonArray() : one(e.getValue())) {
                if (!what.isJsonPrimitive()) continue;
                String name = what.getAsString().toLowerCase(Locale.ROOT);
                Matcher use = USE.matcher(name);
                if (use.matches()) {
                    name = use.group(1);
                } else if (!name.endsWith(BIG) && name.contains("_")) {
                    continue;
                }
                BossActs.Entry act = act(name, own);
                if (act == null) {
                    RaidDenPlus.LOGGER.warn("{}: there's no \"{}\" for a Mega to use", id, name);
                } else {
                    out.add(new At(when, much, act));
                }
            }
        }
        return out;
    }

    private static BossActs.@Nullable Entry big(String name, List<BossActs.Entry> own) {
        String move = name.substring(0, name.length() - BIG.length());
        for (BossActs.Entry e : own) {
            if (e.move().equals(move)) return e;
        }
        return BossActs.named(move);
    }

    private static BossActs.@Nullable Entry act(String name, List<BossActs.Entry> own) {
        if (name.endsWith(BIG)) return big(name, own);
        return ZaMoves.forBoss(name) == null ? null
                : new BossActs.Entry(BossActs.When.TURN, name, 0, 0, (fight, m) -> new StageAct(fight, m, ""));
    }

    private static JsonArray one(JsonElement e) {
        JsonArray out = new JsonArray();
        out.add(e);
        return out;
    }
}
