package dev.raiddenplus.megafight;

import com.google.gson.*;
import com.necro.raid.dens.common.data.raid.RaidBoss;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

record BossFile(List<ZaMoves.Move> moves, List<BossActs.Entry> specials, List<TimedAct> timedActs, @Nullable Boolean givesMegaStone) {
    record TimedAct(When when, double threshold, BossActs.Entry act) {
        enum When { HP, AFTER, REPEAT }

        boolean isDue(double hp, double seconds, int timesUsed) {
            return switch (when) {
                case HP -> timesUsed == 0 && hp <= threshold;
                case AFTER -> timesUsed == 0 && seconds >= threshold;
                case REPEAT -> seconds >= threshold * (timesUsed + 1);
            };
        }
    }

    static final BossFile NOTHING = new BossFile(List.of(), List.of(), List.of(), null);
    static final String BOSS_MOVE_SUFFIX = "_boss";
    private static final Pattern USE_MOVE = Pattern.compile("use_move_([a-z0-9]+)(_\\d+)?");

    static BossFile load(MinecraftServer server, RaidBoss boss, List<BossActs.Entry> ownActs) {
        ResourceLocation id = boss.getId();
        Resource file = server.getResourceManager().getResource(id.withPath("raid/boss/" + id.getPath() + ".json")).orElse(null);
        if (file == null) return NOTHING;

        try (Reader reader = file.openAsReader()) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            List<ZaMoves.Move> moves = new ArrayList<>();
            List<BossActs.Entry> specials = new ArrayList<>();
            for (JsonElement element : AddonFiles.streamList(json, "mega_moves").toList()) {
                String name = element.getAsString().toLowerCase(Locale.ROOT);
                BossActs.Entry act = findAct(id, name, ownActs);
                if (act != null && name.endsWith(BOSS_MOVE_SUFFIX)) specials.add(act);
                else if (act != null) moves.add(ZaMoves.getForBoss(name));
            }
            Boolean givesMegaStone = json.has("gives_mega_stone") ? json.get("gives_mega_stone").getAsBoolean() : null;
            return new BossFile(List.copyOf(moves), List.copyOf(specials), readScript(id, json, ownActs), givesMegaStone);
        } catch (Exception e) {
            RaidDenPlus.LOGGER.warn("Couldn't read how {} fights", id, e);
            return NOTHING;
        }
    }

    // The script from Raid Dens also has things for its normal battles and those don't work here
    private static List<TimedAct> readScript(ResourceLocation id, JsonObject json, List<BossActs.Entry> ownActs) {
        List<TimedAct> timedActs = new ArrayList<>();
        if (!json.has("script")) return timedActs;

        for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("script").entrySet()) {
            TimedAct.When when = switch (entry.getKey().split(":")[0]) {
                case "hp" -> TimedAct.When.HP;
                case "after" -> TimedAct.When.AFTER;
                case "repeat" -> TimedAct.When.REPEAT;
                default -> null;
            };
            if (when == null) continue;
            double threshold = Double.parseDouble(entry.getKey().substring(entry.getKey().indexOf(':') + 1));
            if (threshold <= 0) continue;
            for (JsonElement action : entry.getValue().isJsonArray()
                    ? entry.getValue().getAsJsonArray().asList() : List.of(entry.getValue())) {
                if (!action.isJsonPrimitive()) continue;
                String name = action.getAsString().toLowerCase(Locale.ROOT);
                Matcher useMove = USE_MOVE.matcher(name);
                if (useMove.matches()) name = useMove.group(1);
                else if (!name.endsWith(BOSS_MOVE_SUFFIX) && name.contains("_")) continue;
                BossActs.Entry act = findAct(id, name, ownActs);
                if (act != null) timedActs.add(new TimedAct(when, threshold, act));
            }
        }
        return timedActs;
    }

    private static BossActs.@Nullable Entry findAct(ResourceLocation id, String name, List<BossActs.Entry> ownActs) {
        BossActs.Entry act = null;
        if (name.endsWith(BOSS_MOVE_SUFFIX)) {
            String move = name.substring(0, name.length() - BOSS_MOVE_SUFFIX.length());
            act = ownActs.stream().filter(entry -> entry.move().equals(move)).findFirst().orElseGet(() -> BossActs.findByMove(move));
        } else if (ZaMoves.getForBoss(name) != null) {
            act = new BossActs.Entry(BossActs.When.TURN, name, 0, 0, (fight, move) -> new StageAct(fight, move, ""));
        }
        if (act == null) RaidDenPlus.LOGGER.warn("{}: there's no \"{}\" for a Mega to use", id, name);
        return act;
    }
}
