package dev.raiddenplus.arena;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.interpreter.BattleMessage;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.battles.dispatch.BattleDispatch;
import com.cobblemon.mod.common.battles.dispatch.UntilDispatch;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.github.yajatkaul.mega_showdown.api.event.DynamaxStartCallback;
import com.github.yajatkaul.mega_showdown.config.MegaShowdownConfig;
import com.github.yajatkaul.mega_showdown.tag.MegaShowdownTags;
import com.github.yajatkaul.mega_showdown.utils.AccessoriesUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleTrainers;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.RaidCam;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server side of the transformation sequences, for held battles only; other battles are untouched. */
public final class ArenaTransform {
    static final float MEGA_REVEAL = 6.2f;
    static final float TERA_REVEAL = 2.8f;
    static final float DYNAMAX_REVEAL = 0f;
    static final float PRIMAL_REVEAL = 4.7f;
    static final float ASH_REVEAL = 2.9f;
    static final float COMPLETE_REVEAL = 3.4f;
    static final float FORM_REVEAL = 1.0f;
    static final double DEFAULT = 1.5;
    static final double ANSWER_WAIT = 1.0;
    static final double MOST = 6.0;
    static final double DYNAMAX_DEFAULT = 10.0;
    static final double DYNAMAX_MOST = 11.5;
    static final float TERA_PAUSE = 6.6f;
    private static int letKind = -1;
    private static long letAt;

    private static final class Hold {
        final int token;
        final PokemonBattle battle;
        final String what;
        final double most;
        final long began = System.nanoTime();
        volatile long until;
        volatile boolean answered, planSent;
        boolean sized;

        Hold(int token, PokemonBattle battle, String what, double fallback, double most) {
            this.token = token;
            this.battle = battle;
            this.what = what;
            this.most = most;
            until = began + Math.round(fallback * 1e9);
        }

        boolean done() {
            long now = System.nanoTime();
            if (now - began >= most * 1e9) return true;
            if (!answered && now - began < ANSWER_WAIT * 1e9) return false;
            if (!answered && !planSent) plan(this, (until - began) / 1e9, "no answer: the default");
            return now >= until;
        }
    }

    private static int tokens;
    private static final Map<Integer, Hold> HOLDS = new ConcurrentHashMap<>();
    private static final Set<UUID> TOLD = ConcurrentHashMap.newKeySet();

    private ArenaTransform() {
    }

    static final Set<String> TRANSFORM_FORMES = Set.of("primal", "ultra", "complete", "ash");

    public static void init() {
        ArenaNet.register();
        register();
        BattleMega.register();
        CobblemonEvents.MEGA_EVOLUTION.subscribe(Priority.NORMAL, event -> {
            happened(event.getBattle(), event.getPokemon(), ArenaNet.MEGA);
            return kotlin.Unit.INSTANCE;
        });
        CobblemonEvents.TERASTALLIZATION.subscribe(Priority.NORMAL, event -> {
            happened(event.getBattle(), event.getPokemon(), ArenaNet.TERA);
            return kotlin.Unit.INSTANCE;
        });
        CobblemonEvents.FORME_CHANGE.subscribe(Priority.NORMAL, event -> {
            if (TRANSFORM_FORMES.contains(event.getFormeName().toLowerCase(Locale.ROOT)))
                happened(event.getBattle(), event.getPokemon(), ArenaNet.FORM);
            return kotlin.Unit.INSTANCE;
        });
        DynamaxStartCallback.EVENT.register((battle, pokemon, gmax) -> {
            if (battle != null) dynamax(battle, pokemon, Boolean.TRUE.equals(gmax));
        });
    }

    static void register() {
        DynamaxBehind.register();
        DynamaxShrink.register();
        ServerPlayNetworking.registerGlobalReceiver(ArenaNet.TransformGo.TYPE, (payload, context) -> {
            ServerPlayer from = context.player();
            context.server().execute(() -> answer(payload, from));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
    }

    private static void clear() {
        HOLDS.clear();
        TOLD.clear();
        BattleMega.clear();
        tokens = 0;
        letKind = -1;
        DynamaxBehind.clear();
    }

    public static void instruction(PokemonBattle battle, BattleMessage message, int kind, @Nullable String form) {
        if (!covers(battle)) {
            if (kind == ArenaNet.MEGA) BattleMega.uncovered(battle, message);
            return;
        }
        if (kind == ArenaNet.FORM && (form == null || !TRANSFORM_FORMES.contains(form))) return;
        BattlePokemon pokemon;
        try {
            pokemon = message.battlePokemon(0, battle);
        } catch (RuntimeException e) {
            return;
        }
        if (pokemon == null) return;
        boolean quick = kind == ArenaNet.MEGA && !BattleMega.old(battle, pokemon);
        float reveal = quick ? BattleMega.REVEAL : reveal(kind, form);
        String what = name(kind, form) + " of " + pokemon.getName().getString();
        String type = kind == ArenaNet.TERA ? teraType(message) : "";
        TOLD.add(pokemon.getUuid());
        battle.dispatch((BattleDispatch) b -> {
            Hold h = new Hold(++tokens, battle, what, DEFAULT, MOST);
            HOLDS.put(h.token, h);
            int sent = send(battle, pokemon, h.token, kind, reveal, true, form, type, 1f, 1f, false, null, quick);
            RaidDenPlus.LOGGER.debug("{}: battle held for its sequence (reveal {} s after the effect starts, sent to {})", what, reveal,
                    sent);
            return new UntilDispatch(() -> {
                boolean done = h.done();
                if (done && HOLDS.remove(h.token) != null) {
                    letKind = kind;
                    letAt = System.nanoTime();
                    if (quick) BattleMega.start(pokemon, audience(battle), true);
                    RaidDenPlus.LOGGER.debug("{}: hold let go after {} s ({})", what,
                            String.format(Locale.ROOT, "%.2f", (System.nanoTime() - h.began) / 1e9),
                            h.answered ? "a client's timing" : "no answer: the default");
                }
                return done;
            });
        });
    }

    static void dynamax(PokemonBattle battle, @Nullable BattlePokemon pokemon, boolean gmax) {
        if (pokemon == null || !covers(battle)) return;
        String what = (gmax ? "Gigantamax of " : "Dynamax of ") + pokemon.getName().getString();
        Hold h = new Hold(++tokens, battle, what, DYNAMAX_DEFAULT, DYNAMAX_MOST);
        HOLDS.put(h.token, h);
        float to = MegaShowdownConfig.dynamaxScaleFactor;
        float from = to;
        try {
            Pokemon mon = pokemon.getEffectedPokemon();
            CompoundTag data = mon.getPersistentData();
            from = data.contains("orignal_size") ? data.getFloat("orignal_size") : mon.getScaleModifier();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the original size for the {}, so its Dynamax size is used: {}", what, e.toString());
        }
        RaidDenPlus.LOGGER.debug("{}: scale {} -> {} ({}x)", what, from, to, String.format(Locale.ROOT, "%.3f", from > 0 ? to / from : 1));
        PokemonEntity out = pokemon.getEntity();
        float denSize = out != null && MaxRaids.isMaxDen(out.level(), out.position()) ? MaxRaids.giantScale(pokemon.getEffectedPokemon())
                : 0;
        if (denSize > 0) {
            RaidDenPlus.LOGGER.debug("{}: in a Max den, size {} in place of Mega Showdown's {}", what, denSize, to);
            to = denSize;
        }
        h.sized = denSize <= 0;
        LivingEntity trainer = pokemon.getActor() instanceof EntityBackedBattleActor<?> backed ? backed.getEntity() : null;
        Vec3 behind = DynamaxBehind.spot(trainer, out, from, to);
        if (behind != null) DynamaxBehind.send(out, behind, () -> h.until, from, to);
        int sent = send(battle, pokemon, h.token, ArenaNet.DYNAMAX, DYNAMAX_REVEAL, false, null, "", from, to, gmax, behind, false);
        battle.dispatch((BattleDispatch) b -> new UntilDispatch(() -> {
            if (!h.sized && (System.nanoTime() - h.began) / 1e9 >= DEN_SIZE_AT) {
                h.sized = true;
                PokemonEntity grown = pokemon.getEntity();
                if (grown != null && !grown.isRemoved()) {
                    grown.getPokemon().setScaleModifier(denSize);
                    MaxRaids.holdDenSize(grown, denSize);
                    RaidDenPlus.LOGGER.debug("{}: Max den size {} applied ({} blocks tall)", what, denSize,
                            String.format(Locale.ROOT, "%.1f", grown.getBbHeight()));
                }
            }
            boolean done = h.done();
            if (done && HOLDS.remove(h.token) != null) {
                RaidDenPlus.LOGGER.debug("{}: battle goes on after {} s ({})", what,
                        String.format(Locale.ROOT, "%.2f", (System.nanoTime() - h.began) / 1e9),
                        h.answered ? "a client's timing" : "no answer: the default");
            }
            return done;
        }));
        RaidDenPlus.LOGGER.debug("{}: sent to {}, battle held after the growth", what, sent);
    }

    static void happened(PokemonBattle battle, @Nullable BattlePokemon pokemon, int kind) {
        if (pokemon == null || !covers(battle)) return;
        if (TOLD.remove(pokemon.getUuid())) return;
        int sent = send(battle, pokemon, ++tokens, kind, reveal(kind, null), false, null, "");
        RaidDenPlus.LOGGER.debug("{} of {} wasn't held; sent unheld to {}", name(kind, null), pokemon.getName().getString(), sent);
    }

    static boolean covers(PokemonBattle battle) {
        return BattleTrainers.held(battle);
    }

    private static List<ServerPlayer> playersOf(PokemonBattle battle) {
        List<ServerPlayer> out = new ArrayList<>();
        for (var actor : battle.getActors()) {
            if (actor instanceof EntityBackedBattleActor<?> backed && backed.getEntity() instanceof ServerPlayer p && !out.contains(p))
                out.add(p);
        }
        return out;
    }

    private static List<ServerPlayer> audience(PokemonBattle battle) {
        List<ServerPlayer> out = new ArrayList<>(playersOf(battle));
        out.addAll(RaidCam.audience(battle, out));
        return out;
    }

    private static void answer(ArenaNet.TransformGo go, ServerPlayer from) {
        Hold h = HOLDS.get(go.token());
        if (h == null || h.answered) return;
        if (!playersOf(h.battle).contains(from)) return;
        double delay = Math.max(0, Math.min(h.most, go.delay()));
        h.until = h.began + Math.round(delay * 1e9);
        h.answered = true;
        plan(h, delay, "a client's timing");
    }

    private static void plan(Hold h, double delay, String why) {
        h.planSent = true;
        ArenaNet.TransformPlan payload = new ArenaNet.TransformPlan(h.token, (float) delay);
        for (ServerPlayer p : audience(h.battle)) {
            if (ServerPlayNetworking.canSend(p, ArenaNet.TransformPlan.TYPE)) ServerPlayNetworking.send(p, payload);
        }
        RaidDenPlus.LOGGER.debug("{}: effect {} s after Transform ({})", h.what, String.format(Locale.ROOT, "%.2f", delay), why);
    }

    private static String teraType(BattleMessage message) {
        try {
            String t = message.argumentAt(1);
            return t == null ? "" : t.trim().toLowerCase(Locale.ROOT);
        } catch (RuntimeException e) {
            return "";
        }
    }

    public static float pause(float asked) {
        if (BattleMega.paused()) return BattleMega.PAUSE;
        if (letKind < 0 || System.nanoTime() - letAt > 1_000_000_000L) return asked;
        int kind = letKind;
        letKind = -1;
        if (kind != ArenaNet.TERA || asked >= TERA_PAUSE) return asked;
        RaidDenPlus.LOGGER.debug("Terastallization: the battle waits {} s after its effect starts instead of {}", TERA_PAUSE, asked);
        return TERA_PAUSE;
    }

    static final double DEN_SIZE_AT = 3.4;

    private static int send(PokemonBattle battle, BattlePokemon pokemon, int token, int kind, float reveal, boolean held,
            @Nullable String form, String type) {
        return send(battle, pokemon, token, kind, reveal, held, form, type, 1f, 1f, false, null, false);
    }

    private static int send(PokemonBattle battle, BattlePokemon pokemon, int token, int kind, float reveal, boolean held,
            @Nullable String form, String type, float fromScale, float toScale, boolean gmax,
            net.minecraft.world.phys.@Nullable Vec3 behind, boolean quick) {
        PokemonEntity entity = pokemon.getEntity();
        int trainer = -1;
        LivingEntity who = null;
        if (pokemon.getActor() instanceof EntityBackedBattleActor<?> backed) {
            who = backed.getEntity();
            if (who != null) trainer = who.getId();
        }
        int wrist = ArenaNet.HELD;
        String item = item(who, kind, form, pokemon);
        boolean drawn = false;
        if (kind == ArenaNet.MEGA) {
            if (!OFF_WRIST.contains(item.substring(item.indexOf(':') + 1))) item = MEGA_BRACELET;
            Wrist at = megaWrist(who);
            wrist = at.wrist;
            drawn = at.drawn;
        }
        ArenaNet.Transform payload = new ArenaNet.Transform(token, kind, trainer, entity == null ? -1 : entity.getId(), reveal, held, item,
                wrist, type, drawn, fromScale, toScale, gmax, behind, quick);
        int sent = 0;
        for (ServerPlayer p : audience(battle)) {
            if (!ServerPlayNetworking.canSend(p, ArenaNet.Transform.TYPE)) continue;
            ServerPlayNetworking.send(p, payload);
            sent++;
        }
        return sent;
    }

    static final String MEGA_BRACELET = "mega_showdown:mega_bracelet";
    static final String[] MEGA_ITEMS = {"mega_showdown:mega_bracelet", "mega_showdown:mega_ring", "mega_showdown:may_bracelet",
            "mega_showdown:lysandre_ring", "mega_showdown:omni_ring", "mega_showdown:mega_bracelet_black",
            "mega_showdown:mega_bracelet_blue", "mega_showdown:mega_bracelet_green", "mega_showdown:mega_bracelet_pink",
            "mega_showdown:mega_bracelet_red", "mega_showdown:mega_bracelet_yellow"};
    static final String TERA_ITEM = "mega_showdown:tera_orb";
    static final String DYNAMAX_ITEM = "mega_showdown:dynamax_band";

    static final Set<String> OFF_WRIST = Set.of("mega_bracelet", "mega_bracelet_black", "mega_bracelet_blue", "mega_bracelet_green",
            "mega_bracelet_pink", "mega_bracelet_red", "mega_bracelet_yellow", "may_bracelet", "mega_ring", "lysandre_ring",
            "brendan_mega_cuff", "korrina_glove", "z_ring", "z_ring_black", "z_ring_blue", "z_ring_green", "z_ring_pink", "z_ring_red",
            "z_ring_yellow", "olivias_z_ring", "hapus_z_ring", "z_power_ring", "olivia_z_power_ring", "hapu_z_power_ring",
            "rocket_z_power_ring", "gladion_z_power_ring", "nanu_z_power_ring");
    static final Set<String> MAIN_WRIST = Set.of("dynamax_band", "omni_ring");

    static int wristOf(@Nullable LivingEntity who, String id) {
        String path = id.substring(id.indexOf(':') + 1);
        boolean rightHanded = who == null || who.getMainArm() == HumanoidArm.RIGHT;
        if (MAIN_WRIST.contains(path)) return rightHanded ? ArenaNet.RIGHT_WRIST : ArenaNet.LEFT_WRIST;
        if (OFF_WRIST.contains(path)) return rightHanded ? ArenaNet.LEFT_WRIST : ArenaNet.RIGHT_WRIST;
        return ArenaNet.WORN_ELSEWHERE;
    }

    static String item(@Nullable LivingEntity who, int kind, @Nullable String form, BattlePokemon pokemon) {
        String[] wanted = switch (kind) {
            case ArenaNet.MEGA -> MEGA_ITEMS;
            case ArenaNet.TERA -> new String[]{TERA_ITEM};
            case ArenaNet.DYNAMAX -> new String[]{DYNAMAX_ITEM};
            default -> {
                String species = pokemon.getEffectedPokemon().getSpecies().getName().toLowerCase(Locale.ROOT);
                String f = form == null ? "" : form;
                if (species.contains("groudon")) yield new String[]{"mega_showdown:red_orb"};
                if (species.contains("kyogre")) yield new String[]{"mega_showdown:blue_orb"};
                if (species.contains("zygarde") || f.equals("complete")) yield new String[]{"mega_showdown:zygarde_cube"};
                if (species.contains("necrozma") || f.equals("ultra")) yield new String[]{"mega_showdown:ultranecrozium_z"};
                if (f.equals("primal")) yield new String[]{"mega_showdown:red_orb"};
                yield new String[0];
            }
        };
        if (wanted.length == 0) return "";
        if (who instanceof ServerPlayer player) {
            var inv = player.getInventory();
            for (String id : wanted) {
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack s = inv.getItem(i);
                    if (!s.isEmpty() && id.equals(BuiltInRegistries.ITEM.getKey(s.getItem()).toString())) return id;
                }
            }
        } else if (who != null) {
            for (String id : wanted) {
                for (ItemStack s : new ItemStack[]{who.getMainHandItem(), who.getOffhandItem()}) {
                    if (!s.isEmpty() && id.equals(BuiltInRegistries.ITEM.getKey(s.getItem()).toString())) return id;
                }
            }
        }
        return wanted[0];
    }

    public record Wrist(int wrist, boolean drawn) {
    }

    public static Wrist megaWrist(@Nullable LivingEntity who) {
        if (who != null) {
            ItemStack worn = AccessoriesUtils.findFirstItemWithTag(who, MegaShowdownTags.Items.MEGA_BRACELET);
            if (worn != null && !worn.isEmpty() && !who.getOffhandItem().is(MegaShowdownTags.Items.MEGA_BRACELET)) {
                int wrist = wristOf(who, BuiltInRegistries.ITEM.getKey(worn.getItem()).toString());
                if (wrist != ArenaNet.WORN_ELSEWHERE) return new Wrist(wrist, false);
            }
            ItemStack held = who.getMainHandItem();
            if (held.is(MegaShowdownTags.Items.MEGA_BRACELET)
                    && OFF_WRIST.contains(BuiltInRegistries.ITEM.getKey(held.getItem()).getPath()))
                return new Wrist(who.getMainArm() == HumanoidArm.RIGHT ? ArenaNet.RIGHT_WRIST : ArenaNet.LEFT_WRIST, true);
        }
        return new Wrist(wristOf(who, MEGA_BRACELET), true);
    }

    static float reveal(int kind, @Nullable String form) {
        return switch (kind) {
            case ArenaNet.MEGA -> MEGA_REVEAL;
            case ArenaNet.TERA -> TERA_REVEAL;
            case ArenaNet.DYNAMAX -> DYNAMAX_REVEAL;
            default -> form == null ? FORM_REVEAL : switch (form) {
                case "primal" -> PRIMAL_REVEAL;
                case "ash" -> ASH_REVEAL;
                case "complete" -> COMPLETE_REVEAL;
                default -> FORM_REVEAL;
            };
        };
    }

    static String name(int kind) {
        return name(kind, null);
    }

    private static String name(int kind, @Nullable String form) {
        return switch (kind) {
            case ArenaNet.MEGA -> "Mega Evolution";
            case ArenaNet.TERA -> "Terastallization";
            case ArenaNet.DYNAMAX -> "Dynamax";
            default -> form == null ? "a form change" : "form change " + form;
        };
    }

    public static @Nullable String formOf(BattleMessage message) {
        String details = message.argumentAt(1);
        if (details == null) return null;
        String species = details.split(",")[0].toLowerCase(Locale.ROOT);
        int dash = species.lastIndexOf('-');
        return dash < 0 ? species : species.substring(dash + 1);
    }
}
