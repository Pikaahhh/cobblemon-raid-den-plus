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
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleanim.BattleTrainers;
import dev.raiddenplus.compat.MaxRaids;
import dev.raiddenplus.compat.RaidCam;
import kotlin.Unit;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

public final class ArenaTransform {
    static final double MAX_DYNAMAX_SECONDS = 11.5;
    private static final double DEN_SIZE_DELAY = 3.4;
    private static final double ANSWER_WAIT = 1.0;
    private static final float TERA_PAUSE = 6.6f;
    private static final Set<String> PLAYED_FORMS = Set.of("primal", "ultra", "complete", "ash");

    private static final String MEGA_SHOWDOWN = "mega_showdown:";
    private static final String MEGA_BRACELET = MEGA_SHOWDOWN + "mega_bracelet";
    private static final List<String> MEGA_ITEMS = List.of(MEGA_BRACELET, MEGA_SHOWDOWN + "mega_ring", MEGA_SHOWDOWN + "may_bracelet",
            MEGA_SHOWDOWN + "lysandre_ring", MEGA_SHOWDOWN + "omni_ring", MEGA_SHOWDOWN + "mega_bracelet_black",
            MEGA_SHOWDOWN + "mega_bracelet_blue", MEGA_SHOWDOWN + "mega_bracelet_green", MEGA_SHOWDOWN + "mega_bracelet_pink",
            MEGA_SHOWDOWN + "mega_bracelet_red", MEGA_SHOWDOWN + "mega_bracelet_yellow");
    private static final Set<String> MAIN_ARM_ITEMS = Set.of("dynamax_band", "omni_ring");
    private static final Set<String> OFF_ARM_ITEMS = Set.of("mega_bracelet", "mega_bracelet_black", "mega_bracelet_blue",
            "mega_bracelet_green", "mega_bracelet_pink", "mega_bracelet_red", "mega_bracelet_yellow", "may_bracelet", "mega_ring",
            "lysandre_ring", "brendan_mega_cuff", "korrina_glove", "z_ring", "z_ring_black", "z_ring_blue", "z_ring_green", "z_ring_pink",
            "z_ring_red", "z_ring_yellow", "olivias_z_ring", "hapus_z_ring", "z_power_ring", "olivia_z_power_ring", "hapu_z_power_ring",
            "rocket_z_power_ring", "gladion_z_power_ring", "nanu_z_power_ring");

    private static final Map<Integer, BattlePause> HOLDS = new ConcurrentHashMap<>();
    private static final Set<UUID> ALREADY_SENT = ConcurrentHashMap.newKeySet(); // Keeps the next event from playing it again
    private static int lastToken;
    private static int releasedKind = -1;
    private static long releasedAt;

    private static final class BattlePause {
        final int token = ++lastToken;
        final PokemonBattle battle;
        final double maxSeconds;
        final long startedAt = System.nanoTime();
        volatile long endsAt;
        volatile boolean isAnswered;
        volatile boolean planSent;

        BattlePause(PokemonBattle battle, double fallbackSeconds, double maxSeconds) {
            this.battle = battle;
            this.maxSeconds = maxSeconds;
            endsAt = startedAt + Math.round(fallbackSeconds * 1e9);
            HOLDS.put(token, this);
        }

        double getSeconds() { return (System.nanoTime() - startedAt) / 1e9; }

        boolean isDone() {
            double waited = getSeconds();
            if (waited >= maxSeconds) return true;
            if (!isAnswered && waited < ANSWER_WAIT) return false;
            if (!isAnswered && !planSent) sendPlan((endsAt - startedAt) / 1e9);
            return System.nanoTime() >= endsAt;
        }

        void sendPlan(double delay) {
            planSent = true;
            for (ServerPlayer player : getAudience(battle)) Packets.send(player, new TransformPackets.TransformPlan(token, (float) delay));
        }
    }

    public static void register() {
        Packets.registerToClient(TransformPackets.MegaSeen.TYPE, TransformPackets.MegaSeen.CODEC);
        Packets.registerToClient(TransformPackets.Transform.TYPE, TransformPackets.Transform.CODEC);
        Packets.registerToClient(TransformPackets.TransformPlan.TYPE, TransformPackets.TransformPlan.CODEC);
        Packets.registerToClient(DynamaxShrink.ShrinkPacket.TYPE, DynamaxShrink.ShrinkPacket.CODEC);
        Packets.registerToServer(TransformPackets.TransformAnswer.TYPE, TransformPackets.TransformAnswer.CODEC,
                (payload, player) -> player.server.execute(() -> onAnswer(payload, player)));
        DynamaxBehind.register();
        BattleMega.register();
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            HOLDS.clear();
            ALREADY_SENT.clear();
            BattleMega.clear();
            DynamaxBehind.clear();
            lastToken = 0;
            releasedKind = -1;
        });

        CobblemonEvents.MEGA_EVOLUTION.subscribe(Priority.NORMAL, event -> {
            playWithoutHold(event.getBattle(), event.getPokemon(), TransformPackets.MEGA);
            return Unit.INSTANCE;
        });
        CobblemonEvents.TERASTALLIZATION.subscribe(Priority.NORMAL, event -> {
            playWithoutHold(event.getBattle(), event.getPokemon(), TransformPackets.TERA);
            return Unit.INSTANCE;
        });

        CobblemonEvents.FORME_CHANGE.subscribe(Priority.NORMAL, event -> {
            if (PLAYED_FORMS.contains(event.getFormeName().toLowerCase(Locale.ROOT))) {
                playWithoutHold(event.getBattle(), event.getPokemon(), TransformPackets.FORM_CHANGE);
            }
            return Unit.INSTANCE;
        });

        DynamaxStartCallback.EVENT.register((battle, pokemon, gmax) -> {
            if (battle != null) startDynamax(battle, pokemon, Boolean.TRUE.equals(gmax));
        });
    }

    // Runs just before the battle does its own bit because ours has to play first
    public static void onInstruction(PokemonBattle battle, BattleMessage message, int kind, @Nullable String form) {
        if (!BattleTrainers.isHeldInPlace(battle)) {
            if (kind == TransformPackets.MEGA) BattleMega.playWithoutCamera(battle, message);
            return;
        }
        if (kind == TransformPackets.FORM_CHANGE && (form == null || !PLAYED_FORMS.contains(form))) return;

        BattlePokemon pokemon = getPokemon(battle, message);
        if (pokemon == null) return;
        boolean isQuick = kind == TransformPackets.MEGA && !BattleMega.usesOld(battle, pokemon);
        float revealDelay = isQuick ? BattleMega.REVEAL_DELAY : getRevealDelay(kind, form);
        String type = kind == TransformPackets.TERA ? getTeraType(message) : "";
        ALREADY_SENT.add(pokemon.getUuid());
        battle.dispatch((BattleDispatch) dispatched -> {
            BattlePause hold = new BattlePause(battle, 1.5, 6);
            sendTransform(battle, pokemon, hold.token, kind, revealDelay, true, form, type, 1, 1, false, null, isQuick);
            return new UntilDispatch(() -> {
                boolean done = hold.isDone();
                if (done && HOLDS.remove(hold.token) != null) {
                    releasedKind = kind;
                    releasedAt = System.nanoTime();
                    if (isQuick) BattleMega.start(pokemon, getAudience(battle), true);
                }
                return done;
            });
        });
    }

    static @Nullable BattlePokemon getPokemon(PokemonBattle battle, BattleMessage message) {
        try {
            return message.battlePokemon(0, battle);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void startDynamax(PokemonBattle battle, @Nullable BattlePokemon pokemon, boolean isGigantamax) {
        if (pokemon == null || !BattleTrainers.isHeldInPlace(battle)) return;

        BattlePause hold = new BattlePause(battle, 10, MAX_DYNAMAX_SECONDS);
        float dynamaxScale = MegaShowdownConfig.dynamaxScaleFactor;
        float originalScale = dynamaxScale;
        try {
            Pokemon effectedPokemon = pokemon.getEffectedPokemon();
            CompoundTag data = effectedPokemon.getPersistentData();
            // Mega Showdown spells it like this
            if (data.contains("orignal_size")) originalScale = data.getFloat("orignal_size");
            else originalScale = effectedPokemon.getScaleModifier();
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't read {}'s original size, so its Dynamax size is used", pokemon.getName().getString(), e);
        }

        PokemonEntity entity = pokemon.getEntity();
        boolean inMaxDen = entity != null && MaxRaids.isMaxDen(entity.level(), entity.position());
        float denScale = inMaxDen ? MaxRaids.getGiantScale(pokemon.getEffectedPokemon()) : 0;
        if (denScale > 0) dynamaxScale = denScale;
        Vec3 behindTrainer = DynamaxBehind.findSpot(getTrainer(pokemon), entity, dynamaxScale);
        if (behindTrainer != null) DynamaxBehind.queueMove(entity, behindTrainer, () -> hold.endsAt, originalScale, dynamaxScale);
        sendTransform(battle, pokemon, hold.token, TransformPackets.DYNAMAX, 0, false, null, "", originalScale, dynamaxScale, isGigantamax,
                behindTrainer, false);
        boolean[] isSized = {denScale <= 0};
        battle.dispatch((BattleDispatch) dispatched -> new UntilDispatch(() -> {
            // Waits until it's in the ball so nobody sees it jump
            if (!isSized[0] && hold.getSeconds() >= DEN_SIZE_DELAY) {
                isSized[0] = true;
                PokemonEntity grownEntity = pokemon.getEntity();
                if (grownEntity != null && !grownEntity.isRemoved()) {
                    grownEntity.getPokemon().setScaleModifier(denScale);
                    MaxRaids.keepDenSize(grownEntity, denScale);
                }
            }
            boolean done = hold.isDone();
            if (done) HOLDS.remove(hold.token);
            return done;
        }));
    }

    private static void playWithoutHold(PokemonBattle battle, @Nullable BattlePokemon pokemon, int kind) {
        if (pokemon == null || !BattleTrainers.isHeldInPlace(battle) || ALREADY_SENT.remove(pokemon.getUuid())) return;
        sendTransform(battle, pokemon, ++lastToken, kind, getRevealDelay(kind, null), false, null, "", 1, 1, false, null, false);
    }

    private static List<ServerPlayer> getPlayers(PokemonBattle battle) {
        List<ServerPlayer> players = new ArrayList<>();
        for (var actor : battle.getActors()) {
            if (actor instanceof EntityBackedBattleActor<?> backed && backed.getEntity() instanceof ServerPlayer player
                    && !players.contains(player)) {
                players.add(player);
            }
        }
        return players;
    }

    private static List<ServerPlayer> getAudience(PokemonBattle battle) {
        List<ServerPlayer> audience = getPlayers(battle);
        audience.addAll(RaidCam.getExtraWatchers(battle, audience));
        return audience;
    }

    private static void onAnswer(TransformPackets.TransformAnswer answer, ServerPlayer player) {
        BattlePause hold = HOLDS.get(answer.token());
        if (hold == null || hold.isAnswered || !getPlayers(hold.battle).contains(player)) return;
        double delay = Math.max(0, Math.min(hold.maxSeconds, answer.delay()));
        hold.endsAt = hold.startedAt + Math.round(delay * 1e9);
        hold.isAnswered = true;
        hold.sendPlan(delay);
    }

    private static String getTeraType(BattleMessage message) {
        try {
            String type = message.argumentAt(1);
            if (type == null) return "";
            return type.trim().toLowerCase(Locale.ROOT);
        } catch (RuntimeException e) {
            return "";
        }
    }

    public static float getPause(float defaultPause) {
        if (BattleMega.takePause()) return BattleMega.PAUSE_SECONDS;
        if (releasedKind < 0 || System.nanoTime() - releasedAt > 1_000_000_000L) return defaultPause;
        boolean isTera = releasedKind == TransformPackets.TERA;
        releasedKind = -1;
        if (isTera) return Math.max(defaultPause, TERA_PAUSE);
        return defaultPause;
    }

    static @Nullable LivingEntity getTrainer(BattlePokemon pokemon) {
        if (pokemon.getActor() instanceof EntityBackedBattleActor<?> backed) return backed.getEntity();
        return null;
    }

    private static void sendTransform(PokemonBattle battle, BattlePokemon pokemon, int token, int kind, float revealDelay,
            boolean waitsForItem, @Nullable String form, String type, float fromScale, float toScale, boolean isGigantamax,
            @Nullable Vec3 behindTrainer, boolean isQuick) {
        PokemonEntity entity = pokemon.getEntity();
        LivingEntity trainer = getTrainer(pokemon);
        String item = findItem(trainer, getWantedItems(kind, form, pokemon));
        Wrist wrist = new Wrist(TransformPackets.IN_HAND, false);
        if (kind == TransformPackets.MEGA) {
            if (!OFF_ARM_ITEMS.contains(getPath(item))) item = MEGA_BRACELET;
            wrist = findMegaWrist(trainer);
        }
        int trainerId = trainer == null ? -1 : trainer.getId();
        int entityId = entity != null ? entity.getId() : -1;
        TransformPackets.Transform payload = new TransformPackets.Transform(token, kind, trainerId, entityId, revealDelay, waitsForItem,
                item, wrist.position, type, wrist.drawsBracelet, fromScale, toScale, isGigantamax, behindTrainer, isQuick);
        for (ServerPlayer player : getAudience(battle)) Packets.send(player, payload);
    }

    private static List<String> getWantedItems(int kind, @Nullable String form, BattlePokemon pokemon) {
        if (kind == TransformPackets.MEGA) return MEGA_ITEMS;
        if (kind == TransformPackets.TERA) return List.of(MEGA_SHOWDOWN + "tera_orb");
        if (kind == TransformPackets.DYNAMAX) return List.of(MEGA_SHOWDOWN + "dynamax_band");
        String species = pokemon.getEffectedPokemon().getSpecies().getName().toLowerCase(Locale.ROOT);
        if (species.contains("groudon")) return List.of(MEGA_SHOWDOWN + "red_orb");
        if (species.contains("kyogre")) return List.of(MEGA_SHOWDOWN + "blue_orb");
        if (species.contains("zygarde") || "complete".equals(form)) return List.of(MEGA_SHOWDOWN + "zygarde_cube");
        if (species.contains("necrozma") || "ultra".equals(form)) return List.of(MEGA_SHOWDOWN + "ultranecrozium_z");
        if ("primal".equals(form)) return List.of(MEGA_SHOWDOWN + "red_orb");
        return List.of();
    }

    private static String findItem(@Nullable LivingEntity holder, List<String> wanted) {
        List<ItemStack> stacks = List.of();
        if (holder instanceof ServerPlayer player) {
            Inventory inventory = player.getInventory();
            stacks = IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem).toList();
        } else if (holder != null) stacks = List.of(holder.getMainHandItem(), holder.getOffhandItem());
        List<String> ids = stacks.stream().filter(stack -> !stack.isEmpty()).map(ArenaTransform::getItemId).toList();
        return wanted.stream().filter(ids::contains).findFirst().orElse(wanted.isEmpty() ? "" : wanted.getFirst());
    }

    private static String getItemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static String getPath(String id) { return id.substring(id.indexOf(':') + 1); }

    public record Wrist(int position, boolean drawsBracelet) {}

    public static Wrist findMegaWrist(@Nullable LivingEntity trainer) {
        if (trainer == null) return new Wrist(TransformPackets.LEFT_WRIST, true);
        ItemStack wornItem = AccessoriesUtils.findFirstItemWithTag(trainer, MegaShowdownTags.Items.MEGA_BRACELET);
        if (wornItem != null && !wornItem.isEmpty() && !trainer.getOffhandItem().is(MegaShowdownTags.Items.MEGA_BRACELET)) {
            String itemPath = getPath(getItemId(wornItem));
            if (MAIN_ARM_ITEMS.contains(itemPath)) return new Wrist(getWrist(trainer, true), false);
            if (OFF_ARM_ITEMS.contains(itemPath)) return new Wrist(getWrist(trainer, false), false);
        }
        ItemStack heldItem = trainer.getMainHandItem();
        return new Wrist(getWrist(trainer, heldItem.is(MegaShowdownTags.Items.MEGA_BRACELET)
                && OFF_ARM_ITEMS.contains(getPath(getItemId(heldItem)))), true);
    }

    private static int getWrist(LivingEntity holder, boolean isMainArm) {
        if ((holder.getMainArm() == HumanoidArm.RIGHT) == isMainArm) return TransformPackets.RIGHT_WRIST;
        return TransformPackets.LEFT_WRIST;
    }

    private static float getRevealDelay(int kind, @Nullable String form) {
        if (kind == TransformPackets.MEGA) return 6.2f;
        if (kind == TransformPackets.TERA) return 2.8f;
        return switch (form == null ? "" : form) {
            case "primal" -> 4.7f;
            case "ash" -> 2.9f;
            case "complete" -> 3.4f;
            default -> 1.0f;
        };
    }

    public static @Nullable String getForm(BattleMessage message) {
        String details = message.argumentAt(1);
        if (details == null) return null;
        String species = details.split(",")[0].toLowerCase(Locale.ROOT);
        return species.substring(species.lastIndexOf('-') + 1);
    }
}
