package dev.raiddenplus.compat;

import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.api.battles.model.PokemonBattle;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.moves.MoveSet;
import com.cobblemon.mod.common.api.moves.MoveTemplate;
import com.cobblemon.mod.common.api.moves.categories.DamageCategories;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.types.ElementalTypes;
import com.cobblemon.mod.common.battles.interpreter.instructions.MoveInstruction;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.*;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.necro.raid.dens.common.CobblemonRaidDens;
import com.necro.raid.dens.common.config.TierConfig;
import com.necro.raid.dens.common.data.dimension.RaidRegion;
import com.necro.raid.dens.common.data.raid.RaidTier;
import com.necro.raid.dens.common.raids.RaidInstance;
import com.necro.raid.dens.common.raids.RaidSession;
import com.necro.raid.dens.common.raids.helpers.*;
import com.necro.raid.dens.common.util.RaidUtils;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.dev.DevBuild;
import dev.raiddenplus.dev.DevCommands;
import dev.raiddenplus.helper.HelperNpc;
import dev.raiddenplus.helper.HelperRoster;
import kotlin.Unit;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class SvRaidHelpers {
    public record Helper(UUID id, String name, String look, String species, int level, String aspects) {}

    public static final String KIND = "sv_raid_helper";
    public static final String TAG = "raid_den_plus.sv_raid_helper";
    private static final int MAX_TRAINERS = 4;
    private static final int MAX_LEVELS_OVER_BOSS = 5;
    private static final int MAX_SPECIES_TRIES = 60;

    private static final int MIN_ATTACKS = 2;
    private static final int[] DEFAULT_BOSS_LEVELS = {12, 20, 35, 45, 75, 90, 100};
    private static final double MAX_WIDTH = 1.8;
    private static final double MAX_HEIGHT = 2.6;
    private static final int MAX_FIND_TICKS = 600;
    private static final int MAX_ARRIVE_TICKS = 1200;
    private static final int MAX_GONE_TICKS = 40;

    private static final int SEND_OUT_DELAY = 2;
    private static final int TICKS_BETWEEN_THROWS = 1;
    private static final int SETTLE_TICKS = 40;
    private static final int MAX_JOIN_TICKS = 160;
    private static final int TICKS_BETWEEN_BATTLES = 3;
    private static final int RETRY_TICKS = 60;
    private static final int MAX_BATTLE_TRIES = 4;
    private static final int FAINT_REMOVE_TICKS = 100;
    private static final int FAINT_STOP_BATTLE_TICKS = 240;
    private static final int RECALL_DEATH_TIME = 30;
    private static final int RECALL_BEAM_MODE = 3;
    private static final Set<String> UNWANTED_MOVES = Set.of("explosion", "selfdestruct", "mistyexplosion", "mindblown", "steelbeam",
            "chloroblast", "memento", "finalgambit", "healingwish", "lunardance", "perishsong", "destinybond", "curse", "bellydrum",
            "transform", "teleport", "batonpass", "shedtail", "revivalblessing", "allyswitch", "followme", "ragepowder", "roar",
            "whirlwind", "dragontail", "circlethrow", "snore", "sleeptalk", "spite", "grudge", "splash", "celebrate", "holdhands",
            "lastresort", "synchronoise", "dreameater", "focuspunch", "belch", "fling", "spitup", "swallow", "stockpile", "naturalgift",
            "copycat", "mefirst", "mirrormove", "guardswap", "luckychant", "lockon", "mindreader", "magiccoat", "snatch");

    private static final class Member {
        final Helper helper;
        final int order;
        final Vec3 pos;
        final HelperNpc npc;
        PokemonEntity pokemonEntity;
        Vec3 pokemonPos;
        @Nullable
        SvRaidHelperBattle fight;
        boolean hasThrown;
        boolean fainted;
        boolean recalled;
        int battleTries;
        int faints;
        int reviveTurn;
        long settledAt = -1;
        long nextBattleAt = -1;
        long faintedAt = -1;
        long reviveAt = -1;

        Member(Helper helper, int order, Vec3 pos, HelperNpc npc) {
            this.helper = helper;
            this.order = order;
            this.pos = pos;
            this.npc = npc;
        }

        boolean isHere() { return !npc.isRemoved(); }
        boolean isFighting() { return fight != null && !fight.isOver(); }
        void stopFight() { if (isFighting()) fight.stop(); }
    }

    private static final class HelperRaid {
        final UUID id;
        final UUID hostId;
        final RaidInstance instance;
        final ServerLevel level;
        final Vec3 hostSpot;
        final Vec3 bossPos;
        final Vec3 forward;
        final float yaw;
        final double bossHalfWidth;
        final long createdAt = currentTick;
        final List<Member> members = new ArrayList<>();
        long battleStartedAt = -1, playersGoneSince = -1;
        boolean seenPlayer;
        boolean steppedOut;

        HelperRaid(UUID id, UUID hostId, RaidInstance instance, ServerLevel level, Vec3 hostSpot) {
            this.id = id;
            this.hostId = hostId;
            this.instance = instance;
            this.level = level;
            this.hostSpot = hostSpot;
            bossPos = instance.getBossEntity().position();
            bossHalfWidth = SvRaidIntro.getDrawnHalfWidth(instance.getBossEntity());
            Vec3 toBoss = new Vec3(bossPos.x - hostSpot.x, 0, bossPos.z - hostSpot.z);
            forward = toBoss.lengthSqr() < 1e-6 ? new Vec3(0, 0, -1) : toBoss.normalize();
            yaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
        }
    }

    private record Pending(UUID hostId, String hostName, List<Helper> helpers, long expiresAt) {}

    private static final List<Pending> PENDING = new ArrayList<>();
    private static final Map<UUID, HelperRaid> RAIDS = new LinkedHashMap<>();
    private static final Set<UUID> LIVE_ENTITIES = new HashSet<>();
    // If the game crashed there can be helpers left in the world, they get removed once they load
    private static final List<Entity> LEFTOVERS = new ArrayList<>();
    private static long currentTick;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (!event.getLevel().isClientSide() && entity.getTags().contains(TAG) && !LIVE_ENTITIES.contains(entity.getUUID())) {
                LEFTOVERS.add(entity);
            }
        });

        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            List.copyOf(RAIDS.values()).forEach(SvRaidHelpers::removeHelpers);
            RAIDS.clear();
            PENDING.clear();
            LIVE_ENTITIES.clear();
            LEFTOVERS.clear();
            SvRaidHelperBattle.clear();
        });

        if (DevBuild.isDevBuild()) DevCommands.register(dev -> dev.then(Commands.literal("raidhelpers").executes(context -> joinCommand(context, -1))
                .then(Commands.argument("count", IntegerArgumentType.integer(0, MAX_TRAINERS - 1))
                        .executes(context -> joinCommand(context, IntegerArgumentType.getInteger(context, "count"))))
                .then(Commands.literal("clear").executes(SvRaidHelpers::clearCommand)).then(SvRaidHelperSim.createLogCommand())
                .then(SvRaidHelperSim.createReportCommand()).then(SvRaidHelperSim.createSimCommand())));
        SvRaidHelperSim.register();
    }

    public static List<Helper> rollHelpers(ServerLevel level, int stars, int count, List<String> bossTypes) {
        int clampedStars = Mth.clamp(stars, 1, 7);
        int bossLevel = getBossLevel(clampedStars);
        Random random = new Random(level.getRandom().nextLong());
        List<Species> pool = HelperRoster.getFamilyBases();
        Set<String> usedNames = new HashSet<>();
        Set<Species> usedSpecies = new HashSet<>();
        List<Helper> helpers = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String[] nameAndLook = HelperRoster.createTrainer(random.nextLong(), usedNames);
            if (nameAndLook == null) nameAndLook = new String[]{"Trainer", ""};
            int pokemonLevel = Math.min(100, bossLevel + random.nextInt(MAX_LEVELS_OVER_BOSS + 1));
            Species species = null;
            Pokemon pokemon = null;
            for (int attempt = 0; attempt < MAX_SPECIES_TRIES && !pool.isEmpty() && pokemon == null; attempt++) {
                species = HelperRoster.evolveToLevel(pool.get(random.nextInt(pool.size())), pokemonLevel, random);
                if (usedSpecies.contains(species) || !isSmallEnough(species)) continue;
                pokemon = createPokemon(species.getResourceIdentifier().toString(), pokemonLevel, "", bossTypes);
                if (pokemon != null && findHurtingMoves(pokemon.getMoveSet().getMoveTemplates(), bossTypes).isEmpty()) pokemon = null;
            }
            if (pokemon == null) {
                species = PokemonSpecies.getByName("pikachu");
                if (species == null) pokemon = null;
                else pokemon = createPokemon(species.getResourceIdentifier().toString(), pokemonLevel, "", bossTypes);
                RaidDenPlus.LOGGER.warn("No species fit for a {}-star helper after {} tries: {}", clampedStars, MAX_SPECIES_TRIES,
                        pokemon == null ? "none" : "a Pikachu");
                if (pokemon == null) continue;
            }
            usedSpecies.add(species);
            String aspects = String.join(",", new TreeSet<>(pokemon.getAspects()));
            helpers.add(new Helper(UUID.randomUUID(), nameAndLook[0], nameAndLook[1], species.getResourceIdentifier().toString(),
                    pokemonLevel, aspects));
        }
        return helpers;
    }

    private static boolean isSmallEnough(Species species) {
        FormData form = species.getStandardForm();
        float scale = form.getBaseScale();
        return form.getHitbox().width() * scale <= MAX_WIDTH && form.getHitbox().height() * scale <= MAX_HEIGHT;
    }

    static @Nullable Pokemon createPokemon(String species, int level, String aspects, List<String> bossTypes) {
        List<String> aspectList = List.of(aspects.split(","));
        String gender = "";
        if (aspectList.contains("female")) gender = " gender=female";
        else if (aspectList.contains("male")) gender = " gender=male";
        String properties = species + " level=" + level + " shiny=no uncatchable=yes" + gender;
        try {
            for (int attempt = 0; attempt < 8; attempt++) {
                Pokemon pokemon = PokemonProperties.Companion.parse(properties).create();
                if (RaidUtils.isAbilityBlacklisted(pokemon.getAbility())) continue;
                pickMoves(pokemon, bossTypes);
                return pokemon;
            }
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't create a helper's {} at level {}: {}", species, level, e.toString());
        }
        return null;
    }

    private static boolean isUnwanted(MoveTemplate move) {
        return UNWANTED_MOVES.contains(move.getName()) || RaidUtils.isMoveBlacklisted(move.getName());
    }

    private static boolean isAttack(MoveTemplate move) {
        return move.getDamageCategory() != DamageCategories.INSTANCE.getSTATUS() && move.getPower() > 0;
    }

    private static Set<MoveTemplate> findHurtingMoves(List<MoveTemplate> moves, List<String> bossTypes) {
        List<MoveTemplate> attacks = moves.stream().filter(SvRaidHelpers::isAttack).toList();
        double[] damages = null;
        if (!bossTypes.isEmpty()) {
            damages = RaidShowdown.getEffectiveness(attacks.stream().map(MoveTemplate::getName).toList(), bossTypes);
        }
        if (damages == null) return new HashSet<>(attacks);
        Set<MoveTemplate> hurtingMoves = new HashSet<>();
        for (int i = 0; i < damages.length; i++) if (damages[i] > 0) hurtingMoves.add(attacks.get(i));
        return hurtingMoves;
    }

    static List<String> getBossTypes(String teraType, @Nullable FormData form) {
        String type = teraType.toLowerCase(Locale.ROOT);
        if (!type.isEmpty() && !type.equals(MaxRaids.STELLAR) && ElementalTypes.get(type) != null) return List.of(type);
        List<String> types = new ArrayList<>();
        if (form != null) form.getTypes().forEach(elementalType -> types.add(elementalType.showdownId()));
        return types;
    }

    private static List<String> getBossTypes(RaidInstance raid) {
        PokemonEntity boss = SvRaidAccess.getBoss(raid);
        if (boss == null) return List.of();
        return getBossTypes(MaxRaids.isMax(raid) ? MaxRaids.STELLAR : boss.getPokemon().getTeraType().showdownId(),
                boss.getPokemon().getForm());
    }

    private static void pickMoves(Pokemon pokemon, List<String> bossTypes) {
        MoveSet moveSet = pokemon.getMoveSet();
        List<MoveTemplate> oldMoves = moveSet.getMoveTemplates();
        List<MoveTemplate> newMoves = new ArrayList<>(oldMoves);
        newMoves.removeIf(SvRaidHelpers::isUnwanted);
        List<MoveTemplate> learnt = new ArrayList<>(pokemon.getForm().getMoves().getLevelUpMovesUpTo(pokemon.getLevel()));
        Collections.reverse(learnt);
        learnt.removeIf(move -> isUnwanted(move) || newMoves.contains(move));
        while (newMoves.size() < MoveSet.MOVE_COUNT && !learnt.isEmpty()) newMoves.add(learnt.removeFirst());
        List<MoveTemplate> allMoves = new ArrayList<>(newMoves);
        allMoves.addAll(learnt);
        Set<MoveTemplate> hurting = findHurtingMoves(allMoves, bossTypes);
        learnt.retainAll(hurting);
        while (!learnt.isEmpty() && newMoves.stream().filter(hurting::contains).count() < MIN_ATTACKS) {
            int replacedIndex = -1;
            for (int i = 0; i < newMoves.size(); i++) {
                if (!hurting.contains(newMoves.get(i)) && (replacedIndex < 0 || isAttack(newMoves.get(i))
                        || !isAttack(newMoves.get(replacedIndex)))) {
                    replacedIndex = i;
                }
            }
            if (replacedIndex < 0) break;
            newMoves.set(replacedIndex, learnt.removeFirst());
        }

        if (newMoves.equals(oldMoves)) return;
        moveSet.clear();
        for (MoveTemplate move : newMoves) moveSet.add(move.create());
    }

    private static int getBossLevel(int stars) {
        RaidTier tier = RaidTier.values()[stars - 1];
        TierConfig config = CobblemonRaidDens.TIER_CONFIG.get(tier);
        int level = 0;
        if (config != null) level = SvRaidTiers.adjustBossLevel(tier, config.bossLevel());
        if (level > 0) return Math.min(100, level);
        return DEFAULT_BOSS_LEVELS[stars - 1];
    }

    public static void queueHelpers(ServerPlayer host, List<Helper> helpers) {
        if (!helpers.isEmpty()) PENDING.add(new Pending(host.getUUID(), host.getName().getString(), helpers, currentTick + MAX_FIND_TICKS));
    }

    public static List<LivingEntity> getTrainers() {
        return RAIDS.values().stream().filter(raid -> raid.battleStartedAt >= 0).flatMap(raid -> raid.members.stream())
                .filter(Member::isHere).<LivingEntity>map(member -> member.npc).toList();
    }

    private static void tick(MinecraftServer server) {
        currentTick++;
        for (Entity entity : LEFTOVERS) if (!entity.isRemoved()) entity.discard();
        LEFTOVERS.clear();
        for (Pending pending : List.copyOf(PENDING)) if (tryPlaceHelpers(server, pending)) PENDING.remove(pending);
        for (HelperRaid raid : List.copyOf(RAIDS.values())) if (!tickRaid(raid)) RAIDS.remove(raid.id);
    }

    // Returns false if the raid isn't up yet and tries again next tick
    private static boolean tryPlaceHelpers(MinecraftServer server, Pending pending) {
        if (currentTick > pending.expiresAt()) {
            RaidDenPlus.LOGGER.warn("{}'s raid wasn't found within {} s, so it gets no helpers", pending.hostName(), MAX_FIND_TICKS / 20);
            return true;
        }

        ServerPlayer host = server.getPlayerList().getPlayer(pending.hostId());
        UUID raidId = host == null ? null : getRaidId(host);
        RaidInstance instance = SvRaidAccess.getRaid(raidId);
        if (instance == null) return false;
        if (RAIDS.containsKey(raidId) || instance.isFinished()) return true;
        PokemonEntity boss = instance.getBossEntity();
        if (boss == null || boss.isRemoved() || !(boss.level() instanceof ServerLevel level)) return false;
        RaidRegion region = RaidRegionHelper.getRegion(raidId);
        Vec3 denSpot = region == null ? null : region.getPlayerPos();
        if (denSpot == null && host.level() != level) return false;
        Vec3 spot = denSpot == null ? host.position() : denSpot;
        if (!level.isLoaded(BlockPos.containing(spot))) return false;
        if (denSpot != null) spot = MaxRaids.getSpacedSpot(boss, spot);
        placeHelpers(new HelperRaid(raidId, pending.hostId(), instance, level, spot), pending.helpers());
        return true;
    }

    private static void placeHelpers(HelperRaid raid, List<Helper> helpers) {
        int order = Math.max(raid.instance.session().activePlayers().size(), MAX_TRAINERS - helpers.size()) - 1;
        SvRaidIntro.setWideRight(raid.bossPos, false);
        for (Helper helper : helpers) {
            order++;
            Vec3 pos = SvRaidIntro.getTrainerSpot(raid.hostSpot, raid.forward, raid.bossPos, order);
            HelperNpc npc = HelperNpc.create(raid.level, KIND, HelperNpc.lookFromText(helper.look()), helper.name(), pos, raid.yaw);
            if (npc == null) {
                RaidDenPlus.LOGGER.warn("Couldn't create helper {}", helper.name());
                continue;
            }
            npc.dontSave();
            npc.setNoAi(true);
            npc.addTag(TAG);
            // Add it before it's in the world or it counts as a leftover
            LIVE_ENTITIES.add(npc.getUUID());
            if (raid.level.addFreshEntity(npc)) {
                raid.members.add(new Member(helper, order, pos, npc));
                continue;
            }
            LIVE_ENTITIES.remove(npc.getUUID());
            RaidDenPlus.LOGGER.warn("Couldn't place helper {} at {}", helper.name(), BlockPos.containing(pos).toShortString());
        }
        if (!raid.members.isEmpty()) RAIDS.put(raid.id, raid);
    }

    private static boolean tickRaid(HelperRaid raid) {
        if (isOver(raid)) {
            removeHelpers(raid);
            return false;
        }

        keepInPlace(raid);
        PokemonBattle playerBattle = findPlayerBattle(raid);
        if (raid.battleStartedAt < 0) {
            if (playerBattle == null) return true;
            raid.battleStartedAt = currentTick;
        }

        boolean isMax = MaxRaids.isMax(raid.instance);
        boolean fighting = playerBattle != null || SvRaidTimer.findDownedPlayer(raid.instance, raid.hostId) != null;
        boolean canFight = fighting && SvRaidAccess.getHealth(raid.instance) > 0 && !SvRaidTimer.isOutOfTime(raid.instance);
        for (int i = 0; i < raid.members.size(); i++) {
            Member member = raid.members.get(i);
            if (!member.isHere()) {
                member.stopFight();
                continue;
            }
            if (member.fainted) {
                if (!tickFainted(raid, member, isMax) || !canFight) continue;
                member.fainted = member.hasThrown = false;
                member.pokemonEntity = null;
                member.pokemonPos = null;
                member.fight = null;
            }
            if (!member.hasThrown && currentTick >= raid.battleStartedAt + SEND_OUT_DELAY + (long) i * TICKS_BETWEEN_THROWS) {
                sendOutPokemon(raid, member);
            }
            if (member.pokemonEntity == null) continue;
            if (member.pokemonEntity.getPokemon().getCurrentHealth() <= 0) {
                onFainted(raid, member, isMax);
                continue;
            }
            if (member.fight != null && member.fight.isOver()) {
                if (member.fight.getTurnsPlayed() > 1) member.battleTries = 0;
                member.fight = null;
                member.nextBattleAt = currentTick + RETRY_TICKS;
            }
            if (member.pokemonEntity.isRemoved()) member.stopFight();
            else if (member.fight != null) member.fight.tick(currentTick, fighting);
            else if (canFight && member.battleTries < MAX_BATTLE_TRIES && currentTick >= member.nextBattleAt) startBattle(raid, member);
        }
        setBossBattle(raid, playerBattle);
        return true;
    }

    private static void startBattle(HelperRaid raid, Member member) {
        member.battleTries++;
        try {
            member.fight = SvRaidHelperBattle.start(raid.instance, member.helper.id(), member.helper.name(), member.npc,
                    member.pokemonEntity);
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't start {}'s raid battle", member.helper.name(), e);
        }
        if (member.fight == null) member.nextBattleAt = currentTick + RETRY_TICKS;
    }

    // The boss can only be in one battle at a time. If there's no players left it goes into an NPC trainer's battle
    private static void setBossBattle(HelperRaid raid, @Nullable PokemonBattle playerBattle) {
        PokemonEntity boss = raid.instance.getBossEntity();
        UUID battleId = playerBattle == null ? null : playerBattle.getBattleId();
        for (Member member : raid.members) if (battleId == null && member.isFighting()) battleId = member.fight.battle.getBattleId();
        if (boss != null && battleId != null && !battleId.equals(boss.getBattleId())) boss.setBattleId(battleId);
    }

    private static boolean isOver(HelperRaid raid) {
        Entity boss = raid.instance.getBossEntity();
        if (raid.instance.isFinished() || SvRaidAccess.getRaid(raid.id) != raid.instance || boss == null || boss.isRemoved()) return true;
        if (raid.members.stream().noneMatch(Member::isHere)) return true;
        if (raid.instance.session().activePlayers().stream().anyMatch(player -> !player.isRemoved() && player.level() == raid.level)) {
            raid.seenPlayer = true;
            raid.playersGoneSince = -1;
            return false;
        }
        if (!raid.seenPlayer) return currentTick - raid.createdAt > MAX_ARRIVE_TICKS;
        if (raid.playersGoneSince < 0) raid.playersGoneSince = currentTick;
        return currentTick - raid.playersGoneSince > MAX_GONE_TICKS;
    }

    private static @Nullable PokemonBattle findPlayerBattle(HelperRaid raid) {
        PokemonBattle firstBattle = null;
        for (PokemonBattle battle : raid.instance.getBattles()) {
            if (battle.getEnded() || battle.getPlayers().isEmpty() || battle.getPlayers().getFirst().isRemoved()) continue;
            if (battle.getPlayers().getFirst().getUUID().equals(raid.hostId)) return battle;
            if (firstBattle == null) firstBattle = battle;
        }
        return firstBattle;
    }

    private static void keepInPlace(HelperRaid raid) {
        if (!raid.steppedOut && SvRaidIntro.isIntroOver(raid.id)) stepOut(raid);
        for (Member member : raid.members) {
            boolean inBattlePlace = SvRaidIntro.hasMovedToBattle(raid.id);
            Vec3 pos;
            if (inBattlePlace) {
                pos = SvRaidIntro.getBattleTrainerSpot(member.npc.level(), raid.hostSpot, raid.forward, raid.bossPos,
                    member.order);
            } else {
                pos = member.pos;
            }
            float yaw = inBattlePlace ? SvRaidIntro.getYawTowards(pos, raid.bossPos) : raid.yaw;
            if (member.isHere() && member.npc.position().distanceToSqr(pos) > 0.01) {
                member.npc.moveTo(pos.x, pos.y, pos.z, yaw, 0f);
                member.npc.setYHeadRot(yaw);
                member.npc.setYBodyRot(yaw);
            }
            PokemonEntity pokemonEntity = member.pokemonEntity;
            if (pokemonEntity == null || pokemonEntity.isRemoved() || currentTick < member.settledAt) continue;
            if (member.pokemonPos == null) {
                member.pokemonPos = pokemonEntity.position();
                continue;
            }
            if (pokemonEntity.position().distanceToSqr(member.pokemonPos) > 0.04) {
                pokemonEntity.moveTo(member.pokemonPos.x, member.pokemonPos.y, member.pokemonPos.z,
                        SvRaidIntro.getYawTowards(member.pokemonPos, raid.bossPos), 0f);
            }
            SvRaidIntro.faceBoss(pokemonEntity, raid.bossPos);
        }
    }

    private static void stepOut(HelperRaid raid) {
        raid.steppedOut = true;
        if (MaxRaids.isMax(raid.instance)) return;
        for (Member member : raid.members) {
            if (member.order != SvRaidIntro.OUTER_RIGHT_ORDER) continue;
            SvRaidIntro.setWideRight(raid.bossPos, true);
            if (member.pokemonEntity != null && !member.pokemonEntity.isRemoved()) {
                member.pokemonPos = getPokemonSpot(raid, member, SvRaidIntro.getDrawnHalfWidth(member.pokemonEntity));
            }
        }
    }

    private static Vec3 getPokemonSpot(HelperRaid raid, Member member, double halfWidth) {
        return SvRaidIntro.getPokemonSpot(raid.level, raid.hostSpot, raid.forward, raid.bossPos, member.order, halfWidth,
                raid.bossHalfWidth);
    }

    private static void sendOutPokemon(HelperRaid raid, Member member) {
        member.hasThrown = true;
        Helper helper = member.helper;
        Pokemon pokemon = createPokemon(helper.species(), helper.level(), helper.aspects(), getBossTypes(raid.instance));
        if (pokemon == null) return;

        FormData form = pokemon.getForm();
        Vec3 target = getPokemonSpot(raid, member, form.getHitbox().width() * form.getBaseScale() * 0.5);
        float yaw = SvRaidIntro.getYawTowards(target, raid.bossPos);
        try {
            pokemon.sendOutWithAnimation(member.npc, raid.level, target, null, true, null, entity -> {
                entity.setNoAi(true);
                entity.setPersistenceRequired();
                entity.setInvulnerable(true);
                entity.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
                entity.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
                entity.getEntityData().set(PokemonEntity.getSPAWN_DIRECTION(), Mth.wrapDegrees(yaw));
                entity.setYRot(yaw);
                entity.setYBodyRot(yaw);
                entity.setYHeadRot(yaw);
                entity.yRotO = entity.yBodyRotO = entity.yHeadRotO = yaw;
                entity.addTag(TAG);
                LIVE_ENTITIES.add(entity.getUUID());
                member.pokemonEntity = entity;
                return Unit.INSTANCE;
            });
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Helper {} couldn't send out their {}: {}", helper.name(), helper.species(), e.toString());
            return;
        }

        member.settledAt = currentTick + SETTLE_TICKS;
        member.nextBattleAt = member.settledAt + (long) raid.members.indexOf(member) * TICKS_BETWEEN_BATTLES;
        member.battleTries = 0;
        member.fight = null;
    }

    private static void onFainted(HelperRaid raid, Member member, boolean isMax) {
        member.fainted = true;
        member.recalled = false;
        member.faints++;
        member.faintedAt = currentTick;
        if (isMax) {
            member.reviveTurn = MaxStorm.getReviveTurn(raid.instance);
            MaxStorm.addFaint(raid.instance);
        } else {
            member.reviveAt = currentTick + Math.round(Math.min(SvRaidTimer.MAX_REVIVE_SECONDS, SvRaidTimer.REVIVE_SECONDS * member.faints)
                    * 20);
        }
    }

    private static boolean tickFainted(HelperRaid raid, Member member, boolean isMax) {
        PokemonEntity pokemonEntity = member.pokemonEntity;
        if (!pokemonEntity.isRemoved()) {
            if (!member.recalled && pokemonEntity.deathTime >= RECALL_DEATH_TIME) {
                member.recalled = true;
                raid.level.playSound(null, member.npc.getX(), member.npc.getY(), member.npc.getZ(), CobblemonSounds.POKE_BALL_RECALL,
                        SoundSource.NEUTRAL, 0.6f, 1f);
                pokemonEntity.setPhasingTargetId(member.npc.getId());
                pokemonEntity.setBeamMode(RECALL_BEAM_MODE);
            }
            if (currentTick < member.faintedAt + FAINT_REMOVE_TICKS) return false;
            pokemonEntity.discard();
        }

        LIVE_ENTITIES.remove(pokemonEntity.getUUID());
        if (member.isFighting() && currentTick < member.faintedAt + FAINT_STOP_BATTLE_TICKS) return false;

        member.stopFight();
        if (isMax) return MaxStorm.getTurnsWaited(raid.instance) >= member.reviveTurn;
        return currentTick >= member.reviveAt;
    }

    private static @Nullable HelperRaid findRaid(RaidInstance raid) {
        return RAIDS.values().stream().filter(helperRaid -> helperRaid.instance == raid).findFirst().orElse(null);
    }

    static boolean hasHelpers(RaidInstance raid) { return findRaid(raid) != null; }

    static boolean isAnyoneJoining(RaidInstance raid) {
        HelperRaid helperRaid = findRaid(raid);
        return helperRaid != null && helperRaid.battleStartedAt >= 0
                && helperRaid.members.stream().anyMatch(member -> !member.fainted && member.isHere()
                && (member.fight == null || !member.fight.isOver() && !RaidTurns.isShared(member.fight.battle))
                && currentTick < (member.hasThrown ? member.settledAt : helperRaid.battleStartedAt) + MAX_JOIN_TICKS);
    }

    public static boolean isHelperBattle(@Nullable PokemonBattle battle) {
        return SvRaidHelperBattle.getHelperBattle(battle) != null;
    }

    public static float scaleDamage(RaidInstance raid, @Nullable PokemonBattle battle, float damage) {
        return SvRaidHelperBattle.scaleDamage(raid, battle, damage);
    }

    public static boolean shouldKeepRequest(BattleActor actor) {
        return SvRaidHelperBattle.shouldKeepRequest(actor);
    }

    public static void onMoveUsed(MoveInstruction move, PokemonBattle battle) {
        SvRaidHelperBattle.onMoveUsed(move, battle);
    }

    static List<SvRaidAllies.Ally> getAllies(RaidInstance raid) {
        HelperRaid helperRaid = findRaid(raid);
        if (helperRaid == null) return List.of();
        return helperRaid.members.stream().map(member -> {
            Helper helper = member.helper;
            Pokemon pokemon = member.pokemonEntity == null ? null : member.pokemonEntity.getPokemon();
            if (pokemon == null) return SvRaidAllies.Ally.withoutPokemon(helper.id(), helper.name(), helper.look());
            return SvRaidAllies.createAlly(helper.id(), helper.name(), helper.look(), pokemon, member.fainted ? 0f
                    : pokemon.getCurrentHealth() / (float) Math.max(1, pokemon.getMaxHealth()));
        }).toList();
    }

    public static int recallQuietly(UUID host) {
        int recalled = 0;
        for (HelperRaid raid : RAIDS.values()) {
            if (!raid.hostId.equals(host)) continue;
            for (Member member : raid.members) {
                member.stopFight();
                if (member.pokemonEntity == null || member.pokemonEntity.isRemoved()) continue;
                discard(member.pokemonEntity);
                recalled++;
            }
        }
        return recalled;
    }

    private static void removeHelpers(HelperRaid raid) {
        for (Member member : raid.members) {
            member.stopFight();
            discard(member.npc);
            if (member.pokemonEntity != null) discard(member.pokemonEntity);
        }
    }

    private static void discard(Entity entity) {
        LIVE_ENTITIES.remove(entity.getUUID());
        if (!entity.isRemoved()) entity.discard();
    }

    private static @Nullable UUID getRaidId(ServerPlayer player) {
        RaidJoinHelper.Participant participant = RaidJoinHelper.getParticipant(player);
        if (participant == null) return null;
        return participant.raid();
    }

    private static @Nullable UUID getCallersRaid(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        UUID id = getRaidId(context.getSource().getPlayerOrException());
        if (id != null && RaidHelper.ACTIVE_RAIDS.containsKey(id)) return id;
        reply(context, "You're not in a raid: start one (crd dens <x y z> tier TIER_THREE, then right-click the crystal) "
                + "and run this in its den.");

        return null;
    }

    private static int joinCommand(CommandContext<CommandSourceStack> context, int count) throws CommandSyntaxException {
        UUID raidId = getCallersRaid(context);
        if (raidId == null) return 0;
        if (RAIDS.containsKey(raidId)) return reply(context, "This raid already has its helpers (the clear command takes them out).");

        RaidSession session = RaidHelper.ACTIVE_RAIDS.get(raidId);
        int stars = session.boss() == null ? 3 : session.boss().getTier().ordinal() + 1;
        int helperCount = count;
        if (count < 0) helperCount = Math.max(0, MAX_TRAINERS - session.activePlayers().size());
        if (helperCount == 0) return reply(context, "The line is full: no helpers needed.");
        ServerPlayer player = context.getSource().getPlayerOrException();
        RaidInstance instance = SvRaidAccess.getRaid(raidId);
        List<Helper> helpers = rollHelpers(player.serverLevel(), stars, helperCount, instance == null ? List.of() : getBossTypes(instance));
        queueHelpers(player, helpers);
        reply(context, "Rolled " + helpers.size() + " helper(s) for your " + stars + "-star raid: "
                + String.join(", ", helpers.stream().map(helper -> helper.name() + " (" + helper.species() + " Lv. " + helper.level()
                + ")").toList())
                + ". They throw once your battle is on.");
        return helpers.size();
    }

    private static int clearCommand(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        UUID raidId = getCallersRaid(context);
        if (raidId == null) return 0;
        HelperRaid helperRaid = RAIDS.remove(raidId);
        if (helperRaid == null) return reply(context, "This raid has no helpers.");
        removeHelpers(helperRaid);
        reply(context, "Helpers taken out.");
        return 1;
    }

    private static int reply(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 0;
    }
}
