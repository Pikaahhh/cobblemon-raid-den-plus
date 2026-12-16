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
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleTrainers;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.RaidCam;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server side of the transformation sequences, for held battles only (covers, which in practice means raid battles); other battles
 * are untouched.
 * <p>For Mega Evolution, Terastallization and the form changes in TRANSFORM_FORMES, battleanim.mixin.ArenaTransformHoldMixin queues a
 * hold in front of the instruction's own dispatch. When the battle reaches the hold, its players are sent Transform (a token, the
 * kind, the trainer and Pokémon entity ids, and the reveal: seconds from Mega Showdown's effect starting to the moment the new form
 * shows, taken from its effect files) and the battle waits. Each client plans its sequence (ArenaShow) and answers TransformGo with how
 * long after receiving Transform the effect should start. The first answer sets when the hold lets go and is sent to everyone as
 * TransformPlan, so all clients time their camera to the same start. With no answer within ANSWER_WAIT the hold lets go at DEFAULT,
 * and never later than MOST. The instruction's own dispatch then runs as normal.
 * <p>A Dynamax can't be held before its effect, since Mega Showdown's DynamaxStartCallback fires as the instruction is read and the
 * growth starts at once. Transform goes out unheld, and a hold queued after it keeps the battle waiting through the sequence until
 * the client's answer (DYNAMAX_DEFAULT without one, never past DYNAMAX_MOST from the growth's start).
 * <p>A transformation the hold didn't catch still tells the players when its Cobblemon event fires (happened, unheld).
 */
public final class ArenaTransform {
    /** Seconds from Mega Showdown's effect start to the reveal, from its 1.3.3 effect files: mega_evolution.json applies at 6.3 with
     *  the burst at 6.0-6.2; tera_init_*.json applies at 3.1 with the explosion at 2.8; Primal 4.8, Ash-Greninja 3.0, Zygarde Complete
     *  3.4-3.6; Ultra Burst is immediate. */
    static final float MEGA_REVEAL = 6.2f, TERA_REVEAL = 2.8f, DYNAMAX_REVEAL = 0f, PRIMAL_REVEAL = 4.7f, ASH_REVEAL = 2.9f, COMPLETE_REVEAL = 3.4f,
            FORM_REVEAL = 1.0f;
    /** Hold timing in seconds from its start: let go at DEFAULT if no client answers within ANSWER_WAIT, and never past MOST. For a
     *  Dynamax (from the growth's start): DYNAMAX_DEFAULT and DYNAMAX_MOST. */
    static final double DEFAULT = 1.5, ANSWER_WAIT = 1.0, MOST = 6.0, DYNAMAX_DEFAULT = 10.0, DYNAMAX_MOST = 11.5;
    /** The battle's wait after a Terastallization's effect starts, used in place of Mega Showdown's 4 s (battleanim.mixin.ArenaPauseMixin)
     *  so the end of the sequence after the crystal breaks at 2.8 s still plays. Mega Evolution's own 10.3 s already outlasts its
     *  sequence. */
    static final float TERA_PAUSE = 6.6f;
    /** The kind and time of the last hold let go (server thread), for pause. */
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
        /** A Dynamax in a Max den: whether the den size has been applied yet. */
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
    /** Pokémon whose transformation a hold has already announced, so their event doesn't announce it again. */
    private static final Set<UUID> TOLD = ConcurrentHashMap.newKeySet();

    private ArenaTransform() {
    }

    /** The form changes that count as transformations (Primal Reversion, Ultra Burst, Zygarde Complete, Ash-Greninja). */
    static final Set<String> TRANSFORM_FORMES = Set.of("primal", "ultra", "complete", "ash");

    /** Registers the payloads, the answer receiver and the battle events that start a transformation's sequence. Called from
     *  battleanim.BattleTrainers. */
    public static void init() {
        ArenaNet.register();
        register();
        // transformations the hold didn't catch are still announced when their event fires
        CobblemonEvents.MEGA_EVOLUTION.subscribe(Priority.NORMAL, event -> {
            happened(event.getBattle(), event.getPokemon(), ArenaNet.MEGA);
            return kotlin.Unit.INSTANCE;
        });
        CobblemonEvents.TERASTALLIZATION.subscribe(Priority.NORMAL, event -> {
            happened(event.getBattle(), event.getPokemon(), ArenaNet.TERA);
            return kotlin.Unit.INSTANCE;
        });
        CobblemonEvents.FORME_CHANGE.subscribe(Priority.NORMAL, event -> {
            if (TRANSFORM_FORMES.contains(event.getFormeName().toLowerCase(Locale.ROOT))) happened(event.getBattle(), event.getPokemon(), ArenaNet.FORM);
            return kotlin.Unit.INSTANCE;
        });
        // Mega Showdown's Dynamax: announce it as the growth begins and hold the battle after it
        DynamaxStartCallback.EVENT.register((battle, pokemon, gmax) -> {
            if (battle != null) dynamax(battle, pokemon, Boolean.TRUE.equals(gmax));
        });
    }

    static void register() {
        DynamaxBehind.register();
        DynamaxShrink.register();
        Packets.onServer(ArenaNet.TransformGo.TYPE, (payload, player) -> {
            ServerPlayer from = player;
            player.server.execute(() -> answer(payload, from));
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> clear());
    }

    /** Forgets every hold, for the next world. */
    private static void clear() {
        HOLDS.clear();
        TOLD.clear();
        tokens = 0;
        letKind = -1;
        DynamaxBehind.clear();
    }

    /** Called by battleanim.mixin.ArenaTransformHoldMixin at the start of a Mega, Tera or form change instruction. In a held battle it
     *  queues a hold ahead of the instruction's own dispatch. form is the form change's name (null for Mega and Tera). */
    public static void instruction(PokemonBattle battle, BattleMessage message, int kind, @Nullable String form) {
        if (!covers(battle)) return;
        if (kind == ArenaNet.FORM && (form == null || !TRANSFORM_FORMES.contains(form))) return;
        BattlePokemon pokemon;
        try {
            pokemon = message.battlePokemon(0, battle);
        } catch (RuntimeException e) {
            return;
        }
        if (pokemon == null) return;
        float reveal = reveal(kind, form);
        String what = name(kind, form) + " of " + pokemon.getName().getString();
        String type = kind == ArenaNet.TERA ? teraType(message) : "";
        TOLD.add(pokemon.getUuid());
        battle.dispatch((BattleDispatch) b -> {
            Hold h = new Hold(++tokens, battle, what, DEFAULT, MOST);
            HOLDS.put(h.token, h);
            int sent = send(battle, pokemon, h.token, kind, reveal, true, form, type);
            RaidDenPlus.LOGGER.debug("{}: battle held for its sequence (reveal {} s after the effect starts, sent to {})", what, reveal, sent);
            return new UntilDispatch(() -> {
                boolean done = h.done();
                if (done && HOLDS.remove(h.token) != null) {
                    letKind = kind;
                    letAt = System.nanoTime();
                    RaidDenPlus.LOGGER.debug("{}: hold let go after {} s ({})", what,
                            String.format(Locale.ROOT, "%.2f", (System.nanoTime() - h.began) / 1e9), h.answered ? "a client's timing" : "no answer: the default");
                }
                return done;
            });
        });
    }

    /** Handles a Dynamax start. Mega Showdown's own listener has already started the growth and stored the original size in the
     *  Pokémon's persistent data ("orignal_size", Mega Showdown's spelling). The players are told unheld, with the scale before and
     *  after (DynamaxShow plays the recall, ball, throw and the Pokémon coming out big), and the battle is held after it until the
     *  client's end time (DYNAMAX_DEFAULT without one, never past DYNAMAX_MOST). gmax is Mega Showdown's Gigantamax flag. */
    static void dynamax(PokemonBattle battle, @Nullable BattlePokemon pokemon, boolean gmax) {
        if (pokemon == null || !covers(battle)) return;
        String what = (gmax ? "Gigantamax of " : "Dynamax of ") + pokemon.getName().getString();
        Hold h = new Hold(++tokens, battle, what, DYNAMAX_DEFAULT, DYNAMAX_MOST);
        HOLDS.put(h.token, h);
        float to = MegaShowdownConfig.dynamaxScaleFactor, from = to;
        try {
            Pokemon mon = pokemon.getEffectedPokemon();
            CompoundTag data = mon.getPersistentData();
            from = data.contains("orignal_size") ? data.getFloat("orignal_size") : mon.getScaleModifier();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read the original size for the {}, so its Dynamax size is used: {}", what, e.toString());
        }
        RaidDenPlus.LOGGER.debug("{}: scale {} -> {} ({}x)", what, from, to, String.format(Locale.ROOT, "%.3f", from > 0 ? to / from : 1));
        // out behind its trainer, as in Sword and Shield, where there's room
        PokemonEntity out = pokemon.getEntity();
        // in a Max den, use the Max raid size (MaxRaids.giantScale) in place of Mega Showdown's, applied once its growth is done
        float denSize = out != null && MaxRaids.isMaxDen(out.level(), out.position())
                ? MaxRaids.giantScale(pokemon.getEffectedPokemon()) : 0;
        if (denSize > 0) {
            RaidDenPlus.LOGGER.debug("{}: in a Max den, size {} in place of Mega Showdown's {}", what, denSize, to);
            to = denSize;
        }
        h.sized = denSize <= 0;
        LivingEntity trainer = pokemon.getActor() instanceof EntityBackedBattleActor<?> backed ? backed.getEntity() : null;
        Vec3 behind = DynamaxBehind.spot(trainer, out, from, to);
        if (behind != null) DynamaxBehind.send(out, behind, () -> h.until, from, to);
        int sent = send(battle, pokemon, h.token, ArenaNet.DYNAMAX, DYNAMAX_REVEAL, false, null, "", from, to, gmax, behind);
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
                        String.format(Locale.ROOT, "%.2f", (System.nanoTime() - h.began) / 1e9), h.answered ? "a client's timing" : "no answer: the default");
            }
            return done;
        }));
        RaidDenPlus.LOGGER.debug("{}: sent to {}, battle held after the growth", what, sent);
    }

    /** A transformation's Cobblemon event: announced unheld, unless a hold already announced it. */
    static void happened(PokemonBattle battle, @Nullable BattlePokemon pokemon, int kind) {
        if (pokemon == null || !covers(battle)) return;
        if (TOLD.remove(pokemon.getUuid())) return;
        int sent = send(battle, pokemon, ++tokens, kind, reveal(kind, null), false, null, "");
        RaidDenPlus.LOGGER.debug("{} of {} wasn't held; sent unheld to {}", name(kind, null), pokemon.getName().getString(), sent);
    }

    /** Whether a battle's transformations get their sequence: every held battle (battleanim.BattleTrainers.held). */
    static boolean covers(PokemonBattle battle) {
        return BattleTrainers.held(battle);
    }

    /** A battle's players. */
    private static List<ServerPlayer> playersOf(PokemonBattle battle) {
        List<ServerPlayer> out = new ArrayList<>();
        for (var actor : battle.getActors())
            if (actor instanceof EntityBackedBattleActor<?> backed && backed.getEntity() instanceof ServerPlayer p && !out.contains(p)) out.add(p);
        return out;
    }

    /** Who is sent Transform and TransformPlan: the battle's players, plus in a Max raid the raid's other players, who watch the same
     *  sequence (compat.RaidCam.audience). */
    private static List<ServerPlayer> audience(PokemonBattle battle) {
        List<ServerPlayer> out = new ArrayList<>(playersOf(battle));
        out.addAll(RaidCam.audience(battle, out));
        return out;
    }

    private static void answer(ArenaNet.TransformGo go, ServerPlayer from) {
        Hold h = HOLDS.get(go.token());
        if (h == null || h.answered) return;
        // only the battle's own players set the timing; other raiders only watch
        if (!playersOf(h.battle).contains(from)) return;
        double delay = Math.max(0, Math.min(h.most, go.delay()));
        h.until = h.began + Math.round(delay * 1e9);
        h.answered = true;
        plan(h, delay, "a client's timing");
    }

    /** Sends the settled timing to everyone watching (TransformPlan). */
    private static void plan(Hold h, double delay, String why) {
        h.planSent = true;
        ArenaNet.TransformPlan payload = new ArenaNet.TransformPlan(h.token, (float) delay);
        for (ServerPlayer p : audience(h.battle))
            if (Packets.canSend(p, ArenaNet.TransformPlan.TYPE)) PacketDistributor.sendToPlayer(p, payload);
        RaidDenPlus.LOGGER.debug("{}: effect {} s after Transform ({})", h.what, String.format(Locale.ROOT, "%.2f", delay), why);
    }

    /** A Terastallization line's Tera type (Showdown's "|-terastallize|p1a: Name|Fire": its second argument), lower case; "" if none. */
    private static String teraType(BattleMessage message) {
        try {
            String t = message.argumentAt(1);
            return t == null ? "" : t.trim().toLowerCase(Locale.ROOT);
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Called by battleanim.mixin.ArenaPauseMixin when Mega Showdown's effect asks the battle to wait. If a Terastallization's hold let
     *  go within the last second, the wait becomes TERA_PAUSE; anything else keeps what was asked. Server thread. */
    public static float pause(float asked) {
        if (letKind < 0 || System.nanoTime() - letAt > 1_000_000_000L) return asked;
        int kind = letKind;
        letKind = -1;
        if (kind != ArenaNet.TERA || asked >= TERA_PAUSE) return asked;
        RaidDenPlus.LOGGER.debug("Terastallization: the battle waits {} s after its effect starts instead of {}", TERA_PAUSE, asked);
        return TERA_PAUSE;
    }

    /** Seconds after a Dynamax starts that the Max den size is applied, after Mega Showdown's 60 tick growth. */
    static final double DEN_SIZE_AT = 3.4;


    private static int send(PokemonBattle battle, BattlePokemon pokemon, int token, int kind, float reveal, boolean held, @Nullable String form, String type) {
        return send(battle, pokemon, token, kind, reveal, held, form, type, 1f, 1f, false, null);
    }

    private static int send(PokemonBattle battle, BattlePokemon pokemon, int token, int kind, float reveal, boolean held, @Nullable String form, String type,
                            float fromScale, float toScale, boolean gmax, net.minecraft.world.phys.@Nullable Vec3 behind) {
        PokemonEntity entity = pokemon.getEntity();
        int trainer = -1;
        LivingEntity who = null;
        if (pokemon.getActor() instanceof EntityBackedBattleActor<?> backed) {
            who = backed.getEntity();
            if (who != null) trainer = who.getId();
        }
        // nothing counts as worn: a Mega Evolution's bracelet is drawn on the wrist for the gesture and the other items are held
        int wrist = ArenaNet.HELD;
        String item = item(who, kind, form, pokemon);
        boolean drawn = false;
        if (kind == ArenaNet.MEGA) {
            // Mega Evolution always shows a bracelet on the wrist, never a bare Key Stone in the hand: the one the trainer carries, or
            // Mega Showdown's Mega Bracelet, drawn by the client on the off hand's wrist
            if (!OFF_WRIST.contains(item.substring(item.indexOf(':') + 1))) item = MEGA_BRACELET;
            wrist = wristOf(who, item);
            drawn = true;
        }
        ArenaNet.Transform payload = new ArenaNet.Transform(token, kind, trainer, entity == null ? -1 : entity.getId(), reveal, held, item, wrist, type, drawn,
                fromScale, toScale, gmax, behind);
        int sent = 0;
        for (ServerPlayer p : audience(battle)) {
            if (!Packets.canSend(p, ArenaNet.Transform.TYPE)) continue;
            PacketDistributor.sendToPlayer(p, payload);
            sent++;
        }
        return sent;
    }

    /** Mega Showdown's item ids for each kind, shown in the trainer's gesture (battleanim.BattleBall). */
    static final String MEGA_BRACELET = "mega_showdown:mega_bracelet";
    static final String[] MEGA_ITEMS = {"mega_showdown:mega_bracelet", "mega_showdown:mega_ring", "mega_showdown:may_bracelet",
            "mega_showdown:lysandre_ring", "mega_showdown:omni_ring", "mega_showdown:mega_bracelet_black", "mega_showdown:mega_bracelet_blue",
            "mega_showdown:mega_bracelet_green", "mega_showdown:mega_bracelet_pink", "mega_showdown:mega_bracelet_red", "mega_showdown:mega_bracelet_yellow"};
    static final String TERA_ITEM = "mega_showdown:tera_orb", DYNAMAX_ITEM = "mega_showdown:dynamax_band";

    /** Mega Showdown's wearable items by where its renderers draw them: the off hand's wrist (Mega bracelets and rings, Z-Rings) or
     *  the main hand's wrist (Dynamax Band, Omni Ring). */
    static final Set<String> OFF_WRIST = Set.of("mega_bracelet", "mega_bracelet_black", "mega_bracelet_blue", "mega_bracelet_green",
            "mega_bracelet_pink", "mega_bracelet_red", "mega_bracelet_yellow", "may_bracelet", "mega_ring", "lysandre_ring", "brendan_mega_cuff", "korrina_glove",
            "z_ring", "z_ring_black", "z_ring_blue", "z_ring_green", "z_ring_pink", "z_ring_red", "z_ring_yellow", "olivias_z_ring", "hapus_z_ring",
            "z_power_ring", "olivia_z_power_ring", "hapu_z_power_ring", "rocket_z_power_ring", "gladion_z_power_ring", "nanu_z_power_ring"),
            MAIN_WRIST = Set.of("dynamax_band", "omni_ring");

    /** Where a worn item is drawn: the right or left wrist (by the trainer's main hand), or elsewhere. */
    static int wristOf(@Nullable LivingEntity who, String id) {
        String path = id.substring(id.indexOf(':') + 1);
        boolean rightHanded = who == null || who.getMainArm() == HumanoidArm.RIGHT;
        if (MAIN_WRIST.contains(path)) return rightHanded ? ArenaNet.RIGHT_WRIST : ArenaNet.LEFT_WRIST;
        if (OFF_WRIST.contains(path)) return rightHanded ? ArenaNet.LEFT_WRIST : ArenaNet.RIGHT_WRIST;
        return ArenaNet.WORN_ELSEWHERE;
    }

    /** The item the trainer's gesture shows: the first of the kind's items they carry (a player's inventory, otherwise their hands), or
     *  else the kind's default (for a form change the species' item: Red Orb, Blue Orb, Zygarde Cube or Ultranecrozium Z; Ash-Greninja
     *  has none). "" for none. */
    static String item(@Nullable LivingEntity who, int kind, @Nullable String form, BattlePokemon pokemon) {
        String[] wanted = switch (kind) {
            case ArenaNet.MEGA -> MEGA_ITEMS;
            case ArenaNet.TERA -> new String[] {TERA_ITEM};
            case ArenaNet.DYNAMAX -> new String[] {DYNAMAX_ITEM};
            default -> {
                String species = pokemon.getEffectedPokemon().getSpecies().getName().toLowerCase(Locale.ROOT);
                String f = form == null ? "" : form;
                if (species.contains("groudon")) yield new String[] {"mega_showdown:red_orb"};
                if (species.contains("kyogre")) yield new String[] {"mega_showdown:blue_orb"};
                if (species.contains("zygarde") || f.equals("complete")) yield new String[] {"mega_showdown:zygarde_cube"};
                if (species.contains("necrozma") || f.equals("ultra")) yield new String[] {"mega_showdown:ultranecrozium_z"};
                if (f.equals("primal")) yield new String[] {"mega_showdown:red_orb"};
                yield new String[0];
            }
        };
        if (wanted.length == 0) return "";
        if (who instanceof ServerPlayer player) {
            var inv = player.getInventory();
            for (String id : wanted)
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack s = inv.getItem(i);
                    if (!s.isEmpty() && id.equals(BuiltInRegistries.ITEM.getKey(s.getItem()).toString())) return id;
                }
        } else if (who != null) {
            for (String id : wanted)
                for (ItemStack s : new ItemStack[] {who.getMainHandItem(), who.getOffhandItem()})
                    if (!s.isEmpty() && id.equals(BuiltInRegistries.ITEM.getKey(s.getItem()).toString())) return id;
        }
        return wanted[0];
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

    /** Showdown's form name in a forme change line, as Cobblemon's FormeChangeInstruction reads it ("Groudon-Primal" to "primal"). */
    public static @Nullable String formOf(BattleMessage message) {
        String details = message.argumentAt(1);
        if (details == null) return null;
        String species = details.split(",")[0].toLowerCase(Locale.ROOT);
        int dash = species.lastIndexOf('-');
        return dash < 0 ? species : species.substring(dash + 1);
    }
}
