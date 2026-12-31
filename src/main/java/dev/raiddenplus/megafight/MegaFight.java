package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.necro.raid.dens.common.raids.RaidInstance;
import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.battleheal.BattleHeal;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.regex.Pattern;

final class MegaFight {
    static final String FIGHT_TAG = MegaFightTags.IN_FIGHT;
    static final String FIT_PATH_TAG = MegaFightTags.FIT_PATH;
    static final int MAX_PLAYERS = 4;

    static final int EARLY_PRESS_TICKS = 10;
    static final int TARGET_LOSE_TICKS = 20;
    static final int DODGE_COOLDOWN = 20;
    static final int SWITCH_COOLDOWN = 80;

    static final int RECALL_RETURN_TICKS = 30;
    static final int RECALL_COOLDOWN = 36;
    static final int ROLL_TICKS = 14;
    static final int BOSS_MIN_PAUSE = 20;
    static final int FIRST_BIG_MOVE_TICKS = 600;

    static final int BIG_MOVE_INTERVAL = 1200;
    static final int BIG_SPREAD_TICKS = 42;
    static final int BIG_LINGER_TICKS = 20;

    static final int ORB_MAX = 3;
    static final double RANGED_REACH = 16;
    static final double LEAVE_DISTANCE = 64;
    static final double TRAINER_STILL_SPEED = 0.03;
    static final double ROLL_BLOCKS = 3.6;
    static final double AREA_RADIUS = 1.75;
    static final double LINE_START_SHARE = 0.8;
    static final double LINE_MIN_RADIUS = 0.5;
    static final double BOSS_LUNGE_REACH_HEATED = 12;
    static final float BOSS_TURN_SPEED = 4.4f;

    static final Set<Integer> UNNAMED_MOVES = Set.of(2122, 2150);
    static final String INVINCIBLE_TAG = "Invincible";
    static final String BEEDRILL_ARENA = "0015";

    static final int ROAR_TICKS = 26;
    static final int ZYGARDE_BIG_MOVE_INTERVAL = 900;
    static final int RUSH_HIT_DELAY = 4;
    static final int PROTECT_RGB = 0x7FC8FF;
    static final Pattern STAGGER_TAG = Pattern.compile("Stantrigger_\\w+_(\\d\\d|stop)");

    static final int FIRST_SIDESTEP = 230;
    static final int LAST_SIDESTEP = 299;
    static final int FIRST_ROAR = 4000;
    static final int LAST_ROAR = 4135;
    static final int TAKE_DOWN = 2036;
    static final int DARK_FIELD = 2399;
    static final int LIGHT_SCREEN = 113;
    static final int REFLECT = 115;
    static final int ROAR = 40;
    static final int CALL_HELPERS = 3522;
    static final int DROP_ROCKS = 4111;
    static final int CALL_MORE = 4112;
    static final int SHAKEN = 4114;
    static final int DAZED = 4118;
    static final int ALL_STRIKE = 4119;
    static final int SPLIT = 4128;
    static final int NEXT_ROUND = 4129;
    static final int LAST_ROUND = 4130;

    final ServerLevel level;
    final Combatant boss;
    final Component bossName;
    final Component bossTitle;
    final boolean isMegaBoss;
    final boolean inArena;
    final Vec3 wallCentre;
    final double wallRadius;
    final float bossNormalScale;
    final double hpMultiplier;
    private final @Nullable RaidInstance raidInstance;
    final String bossArena;
    final int startingPlayers;

    final Map<UUID, Fighter> fighters = new LinkedHashMap<>();
    final List<MoveAction> attacksToCheck = new ArrayList<>();
    final ArenaSolids solids = new ArenaSolids(this);
    final PartnerSpots partnerSpots = new PartnerSpots(this);
    final Partners partners = new Partners(this);
    final TrainerInput orders = new TrainerInput(this);
    final BossHelpers helpers = new BossHelpers(this);
    final MegaOrbs orbs = new MegaOrbs();
    final SpecialMoves specialMoves = new SpecialMoves(this);
    final Traits traits = new Traits(this);
    final RandomSource random = RandomSource.create();
    @Nullable
    MegaEntrance entrance;
    @Nullable
    MegaDuel duel;
    long tick;
    boolean isOver;
    boolean isCleanedUp;
    boolean isPaused;
    private long cleanupAt = -1;

    String bossKey = "";
    int bossBaseStatTotal;
    BossFile bossFile = BossFile.NOTHING;
    List<BossActs.Entry> bossActs = List.of();
    @Nullable BossAct currentAct;
    @Nullable BossAct tickingAct;
    final List<BossAct> sideActs = new ArrayList<>();

    boolean isZygarde;
    boolean hasNextForm;
    int formChanges;
    long formChangeAt;
    long hpRefillUntil;
    boolean usedMegaMove;
    boolean wasStunned;
    long lightScreenUntil;
    long reflectUntil;
    long nextHelperCallAt = 300;
    double runStopDistance;
    double runSpeed;
    long runUntil;
    @Nullable Vec3 runTarget;

    final Map<String, Long> bossCooldowns = new HashMap<>();

    long nextBossMoveAt = 60;
    long nextBigMoveAt = FIRST_BIG_MOVE_TICKS;
    @Nullable BossTurns.BossTarget bossAim;
    boolean isChasing;
    boolean isBigMoveDue;
    boolean isHeated;
    boolean heatUpAfterStun;
    @Nullable
    String damageCheck;
    double checkDamage;
    double checkHpShare = 1;
    int stunStage;
    long bigFieldStartedAt = Long.MIN_VALUE / 2;
    Vec3 bigFieldPos = Vec3.ZERO;
    MoveAction bigFieldMove;

    final ArenaSpots arena = new ArenaSpots(this);
    final MoveReach reach = new MoveReach(this);
    final Footwork footwork = new Footwork(this);
    final FightMoves moves = new FightMoves(this);
    final FightShots shots = new FightShots(this);
    final StageShots stageShots = new StageShots(this);
    final FightDamage damage = new FightDamage(this);
    final FightTrainers trainers = new FightTrainers(this);
    final BossPhases phases = new BossPhases(this);
    final BossTurns turns = new BossTurns(this);
    final AttackMarks marks = new AttackMarks(this);
    final FightPackets packets = new FightPackets(this);

    private MegaFight(BossMaker.Body body, int players, Vec3 arenaCentre, double radius, @Nullable RaidInstance raidInstance,
            double hpMultiplier) {
        PokemonEntity entity = body.entity();
        Pokemon pokemon = entity.getPokemon();
        Species species = pokemon.getSpecies();
        level = (ServerLevel) entity.level();
        isMegaBoss = body.aspect() != null;
        bossName = isMegaBoss ? MegaEntrance.getBossName(species, body.aspect()) : species.getTranslatedName();
        bossTitle = Component.translatable("raid_den_plus.megafight.boss_title" + (isMegaBoss ? "" : "_plain"), bossName,
                pokemon.getLevel());
        bossArena = BossMaker.getDexNumber(species);
        bossNormalScale = body.normalScale();
        inArena = radius > 0;
        wallCentre = arenaCentre;
        wallRadius = inArena ? radius : 22.5;
        this.raidInstance = raidInstance;
        this.hpMultiplier = hpMultiplier;
        startingPlayers = Math.max(1, players);
        phases.zygardePart = ZaBosses.isWholeZygardeFight(pokemon) ? ZaBosses.CELLS_10 : "";
        String key = phases.zygardePart.isEmpty() ? ZaBosses.getFormKey(pokemon) : phases.zygardePart;
        double hp = BossMaker.getMaxHp(pokemon, key, players) * hpMultiplier;
        boss = new Combatant(entity, null, hp, hp);
        phases.updateBossForm(BossMaker.pickMoves(pokemon, key));
        boss.statMultipliers = phases.health.statMultipliers();
        hasNextForm = bossKey.equals(ZaBosses.CELLS_10);
    }

    void setBossFile(BossFile file) {
        this.bossFile = file;
        turns.scriptedActUses = new int[file.timedActs().size()];
        phases.updateBossForm(turns.bossMoves);
    }

    static @Nullable MegaFight startFromCommand(ServerPlayer caller, Species species, String form, int level, List<ServerPlayer> players,
            List<String> messages) {
        ServerLevel serverLevel = caller.serverLevel();
        String name = species.getResourceIdentifier().getPath();
        boolean isZygarde = name.equals(ZaBosses.ZYGARDE);
        boolean isMega = form.equals("mega");
        String aspect;
        if (isZygarde && !isMega) aspect = null;
        else if (form.length() == 1) aspect = "mega_evolution=mega_" + form;
        else aspect = BossMaker.getMegaAspect(species);
        String properties = name + " level=" + level + " uncatchable=yes";
        if (aspect != null) properties += BossMaker.getBaseForm(species, aspect) + " " + aspect;
        else if (isZygarde) {
            String cells = form;
            if (form.isEmpty()) cells = "10";
            else if (form.length() == 3 || isMega) cells = "complete";
            properties += " percent_cells=" + cells;
        }

        Pokemon pokemon;
        try {
            pokemon = PokemonProperties.Companion.parse(properties).create();
        } catch (RuntimeException e) {
            messages.add("couldn't make " + properties + ": " + e.getMessage());
            return null;
        }

        if (aspect == null && (!isZygarde || isMega)) {
            messages.add(species.getName() + " has no Mega form in Mega Showdown, so the boss is its normal form");
        }
        BossMaker.Body body = BossMaker.createBody(serverLevel, pokemon, aspect);
        PokemonEntity entity = body.entity();
        Vec3 forward = Vec3.directionFromRotation(0, caller.getYRot());
        Vec3 bossPos = ArenaSpots.findGround(serverLevel, caller.position().add(forward.scale(10.0 + entity.getBbWidth() / 2)),
                caller.getY());
        facePlayer(entity, bossPos, caller);
        if (!serverLevel.addFreshEntity(entity)) {
            MegaFights.LIVE_ENTITIES.remove(entity.getUUID());
            messages.add("the boss couldn't be put in the world");
            return null;
        }

        Vec3 arenaCentre = new Vec3((caller.getX() + bossPos.x) / 2, caller.getY(), (caller.getZ() + bossPos.z) / 2);
        MegaFight fight = startFight(body, players, messages, arenaCentre, null, 1, 0);
        if (!form.isEmpty() && !isMega) fight.hasNextForm = false;
        return fight;
    }

    static void markAsOurs(PokemonEntity entity) {
        entity.setInvulnerable(true);
        entity.getEntityData().set(PokemonEntity.getUNBATTLEABLE(), true);
        entity.getEntityData().set(PokemonEntity.getCOUNTS_TOWARDS_SPAWN_CAP(), false);
        entity.addTag(FIGHT_TAG);
        if (entity.getBbWidth() > 1) entity.addTag(FIT_PATH_TAG);
        MegaFights.LIVE_ENTITIES.add(entity.getUUID());
    }

    private static void facePlayer(PokemonEntity entity, Vec3 pos, ServerPlayer caller) {
        float yaw = Combatant.yawOf(caller.position().subtract(pos));
        entity.moveTo(pos.x, pos.y, pos.z, yaw, 0f);
        entity.setYBodyRot(yaw);
        entity.setYHeadRot(yaw);
    }

    static MegaFight startRaid(BossMaker.Body body, List<ServerPlayer> players, List<String> messages, Vec3 arenaCentre,
            @Nullable RaidInstance raidInstance, double hpMultiplier, double radius) {
        facePlayer(body.entity(), MegaArena.getSpot(arenaCentre, MegaArena.BOSS_DISTANCE, 0), players.getFirst());
        return startFight(body, players, messages, arenaCentre, raidInstance, hpMultiplier, radius);
    }

    private static MegaFight startFight(BossMaker.Body body, List<ServerPlayer> players, List<String> messages, Vec3 arenaCentre,
            @Nullable RaidInstance raidInstance, double hpMultiplier, double radius) {
        if (devNoTrainerDamage) messages.add("trainer damage is OFF (dev god toggle; /raiddenplus megafight god turns it back on)");
        MegaFight fight = new MegaFight(body, players.size(), arenaCentre, radius, raidInstance, hpMultiplier);
        Pokemon pokemon = fight.boss.pokemon;
        messages.add("boss " + pokemon.getSpecies().getName() + " " + pokemon.getAspects() + " Lv. " + pokemon.getLevel() + ", "
                + (int) fight.boss.maxHp
                + " HP, x" + String.format(Locale.ROOT, "%.2f", body.scale()) + " ("
                + String.format(Locale.ROOT, "%.1f", body.entity().getBbHeight())
                + " blocks tall, turns " + fight.boss.turnRate + " deg/tick), base total " + fight.bossBaseStatTotal + ", moves "
                + fight.turns.bossMoves.stream().map(move -> move.id).toList() + ", big attack "
                + (fight.turns.getStrongestMove() == null ? "none" : fight.turns.getStrongestMove().id));
        for (ServerPlayer player : players) fight.addPlayer(player);
        if (fight.inArena) {
            try {
                fight.entrance = MegaEntrance.open(fight, pokemon.getSpecies(), body.aspect(), body.scale(), players);
            } catch (RuntimeException e) {
                RaidDenPlus.LOGGER.warn("The Mega entrance couldn't be opened; the fight begins without it", e);
            }
        }

        if (fight.entrance == null) {
            for (ServerPlayer player : players) MegaFightSounds.playTo(player, MegaFightSounds.FIGHT_START, 1f, 1f);
            fight.beginBattle();
        }
        return fight;
    }

    private void addPlayer(ServerPlayer player) {
        fighters.put(player.getUUID(), new Fighter(player.getUUID(), player.getDisplayName()));
        MegaFights.BY_PLAYER.put(player.getUUID(), this);
        BattleHeal.trySnapshot(player);
        for (Pokemon pokemon : Partners.getParty(player)) if (pokemon != null && pokemon.getEntity() != null) pokemon.recall();
    }

    private void beginBattle() {
        if (raidInstance != null) {
            duel = new MegaDuel(this, raidInstance);
            duel.start(getPlayers());
            return;
        }
        for (Fighter fighter : List.copyOf(fighters.values())) {
            ServerPlayer player = getPlayer(fighter);
            if (player == null) continue;
            Pokemon lead = Partners.findHealthy(fighter, player);
            if (lead != null) partners.sendOut(fighter, player, lead, false, partnerSpots.findStartSpot(player, lead));
            else fighter.outOfFight = true;
            packets.sendState(player, fighter);
        }
        logLine(Component.translatable("raid_den_plus.megafight.start", bossName), true, null);
    }

    private boolean isStillHere(@Nullable ServerPlayer player) {
        return player != null && player.level() == level && !player.isDeadOrDying();
    }

    private void tickEntrance() {
        for (Fighter fighter : List.copyOf(fighters.values())) {
            ServerPlayer player = getOnlinePlayer(fighter);
            if (!isStillHere(player) || player.distanceToSqr(boss.entity) > LEAVE_DISTANCE * LEAVE_DISTANCE) {
                trainers.removeFighter(fighter, player);
            }
        }

        if (fighters.isEmpty() || boss.entity.isRemoved()) {
            close();
            return;
        }

        trainers.holdControl(boss);
        boolean hasFailed = false;
        try {
            if (!entrance.tick(getPlayers())) return;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("The Mega entrance failed; the fight begins now", e);
            hasFailed = true;
        }

        MegaEntrance finishedEntrance = entrance;
        entrance = null;
        finishedEntrance.close(getPlayers(), hasFailed);
        beginBattle();
    }

    void showRoar() {
        FightPackets.playAnimation(boss.entity, List.of("cry"));
        packets.sendBodyAnimation(boss, MegaFightAnims.ROAR);
    }

    void tick() {
        if (entrance != null && !isOver) {
            tickEntrance();
            return;
        }
        if (duel != null && !isOver) {
            duel.tick();
            return;
        }

        if (isPaused && !isOver) {
            Fighter fighter = fighters.isEmpty() ? null : fighters.values().iterator().next();
            if (fighter != null && isStillHere(getOnlinePlayer(fighter)) && !boss.entity.isRemoved()) {
                boss.entity.setDeltaMovement(Vec3.ZERO);
                if (fighter.activePartner() != null) fighter.activePartner().entity.setDeltaMovement(Vec3.ZERO);
                return;
            }
            isPaused = false;
        }

        tick++;
        if (isOver) {
            if (tick >= cleanupAt) cleanup();
            return;
        }
        if (boss.entity.isRemoved()) {
            close();
            return;
        }
        trainers.holdControl(boss);
        orbs.tick(level, tick);
        specialMoves.tick();
        for (Fighter fighter : List.copyOf(fighters.values())) {
            ServerPlayer player = getOnlinePlayer(fighter);
            double maxDistance = LEAVE_DISTANCE * (damage.isBossUntouchable() ? 2 : 1);
            if (!isStillHere(player) || Math.min(player.distanceToSqr(boss.entity), player.distanceToSqr(wallCentre)) > maxDistance
                    * maxDistance) {
                trainers.removeFighter(fighter, player);
                continue;
            }
            fighter.trackMovement(player.position());
            if (tick >= 900) fighter.loadedIn = true;
            trainers.collectOrbs(fighter, player);
            trainers.tickTrainer(fighter, player);
            trainers.tickFighter(fighter, player);
            if (isOver) return;
        }

        if (fighters.isEmpty()) {
            close();
            return;
        }
        double statusDamage = boss.tickStatus(tick);
        if (statusDamage > 0 && !damage.isBossUntouchable()) damage.dealDamage(boss, statusDamage, null);
        if (!isOver) traits.tick();
        if (!isOver) turns.tickBoss();
        if (!isOver) helpers.tick();
        if (!isOver) shots.tickShots();
        if (isOver) return;
        shots.checkMisses();
        boss.updatePose(tick);
        for (Fighter fighter : fighters.values()) {
            if (fighter.partner != null && !fighter.partner.entity.isRemoved()) fighter.partner.updatePose(tick);
        }
        Revive.tick(this);
        if (!fighters.values().stream().allMatch(fighter -> fighter.outOfFight)) turns.allOutAt = -1;
        else if (turns.allOutAt < 0) turns.allOutAt = tick;
        if (turns.allOutAt >= 0 && tick - turns.allOutAt >= 70) {
            for (ServerPlayer player : getPlayers()) MegaFightSounds.playTo(player, MegaFightSounds.FIGHT_LOSE, 1f, 1f);
            boolean everyoneFell = fighters.values().stream().allMatch(fighter -> fighter.fallen);
            end(Component.translatable("raid_den_plus.megafight.lost" + (everyoneFell ? "_fell" : ""), bossName), false);
            return;
        }
        if (tick % MegaFightNet.STATE_TICKS == 0) packets.sendStates();
    }

    static boolean devNoTrainerDamage;

    void runDevCommand(ServerPlayer player, int command, int value) {
        Fighter fighter = fighters.get(player.getUUID());
        if (fighter == null || isOver) return;

        switch (command) {
            case 6 -> {
                if (value > 0 && value <= bossActs.size()) turns.requestedAct = bossActs.get(value - 1);
                else isBigMoveDue = true;
            }
            case 7 -> boss.hp = Math.max(1, boss.maxHp * value / 9);
            case 8 -> {
                if (!fighter.outOfFight) partners.knockOutTrainer(fighter, player);
            }
            case 9 -> fighter.megaEnergy = value * 100.0 / 9;
            case 10 -> damage.dealDamage(boss, boss.maxHp * value / 100, fighter.activePartner());
            case 11 -> {
                if (fighter.activePartner() != null) {
                    damage.dealDamage(fighter.activePartner(), fighter.activePartner().maxHp * value / 100, null);
                }
            }
        }
    }

    void win() {
        if (isOver) return;

        Vec3 pos = boss.centre();
        String species = boss.pokemon.getSpecies().getResourceIdentifier().getPath();
        ResourceLocation voice = MegaVoice.findCry(species, boss.pokemon.getAspects());
        if (voice == null) voice = ResourceLocation.fromNamespaceAndPath("cobblemon", "pokemon." + species + ".cry");
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvent.createVariableRangeEvent(voice), SoundSource.HOSTILE, 1.5f, 0.9f);
        end(Component.translatable("raid_den_plus.megafight.won", bossName), true);
        if (MegaRaids.winRaid(this)) {
            cleanupAt = tick + MegaWin.CLEAR_TICKS;
            return;
        }
        packets.playBossSound(pos, MegaFightSounds.BOSS_DEFEAT);
        packets.playBossSound(pos, MegaFightSounds.BOSS_DOWN);
        for (ServerPlayer player : getPlayers()) MegaFightSounds.playTo(player, MegaFightSounds.FIGHT_WIN, 1f, 1f);
        packets.sendCue(MegaFightNet.CUE_WON, boss.entity.getId(), pos, 0, 0);
        FightPackets.playAnimation(boss.entity, List.of("faint"));
    }

    void end(Component message, boolean hasWon) {
        turns.stopActs(true);
        for (Fighter fighter : fighters.values()) {
            trainers.thawTrainer(fighter, getPlayer(fighter));
            fighter.ailments.clear(getPlayer(fighter));
        }

        helpers.clear();
        solids.clear();
        if (isOver) return;
        isOver = true;
        cleanupAt = tick + (hasWon ? 40 : 0);
        packets.tellPlayers(message);
        shots.live.clear();
        attacksToCheck.clear();
        orbs.orbs.clear();
        boss.action = null;
        for (Fighter fighter : fighters.values()) {
            if (fighter.partner == null) continue;
            fighter.partner.action = null;
            fighter.partner.velocity = Vec3.ZERO;
        }
        if (hasWon) packets.sendStates();
        else cleanup();
    }

    void close() {
        end(Component.translatable("raid_den_plus.megafight.stopped"), false);
        cleanup();
    }

    private void cleanup() {
        if (isCleanedUp) return;
        isCleanedUp = true;
        if (entrance != null) {
            for (Fighter fighter : fighters.values()) entrance.removePlayer(fighter.id, getOnlinePlayer(fighter));
            entrance.close(List.of(), false);
            entrance = null;
        }
        if (duel != null) duel.close(getPlayers(), false);
        for (Fighter fighter : List.copyOf(fighters.values())) trainers.restorePlayer(fighter, getOnlinePlayer(fighter));
        fighters.clear();
        MegaFights.LIVE_ENTITIES.remove(boss.entity.getUUID());
        if (MegaRaids.startCatching(this)) return;
        boss.pokemon.setScaleModifier(bossNormalScale);
        if (!boss.entity.isRemoved()) boss.entity.discard();
    }

    @Nullable ServerPlayer getOnlinePlayer(Fighter fighter) {
        return level.getServer().getPlayerList().getPlayer(fighter.id);
    }

    @Nullable
    ServerPlayer getPlayer(@Nullable Fighter fighter) {
        ServerPlayer player;
        if (fighter == null || fighter.leftFight) player = null;
        else player = getOnlinePlayer(fighter);
        if (player != null && player.level() == level) return player;
        return null;
    }

    List<ServerPlayer> getPlayers() {
        return fighters.values().stream().map(this::getPlayer).filter(Objects::nonNull).toList();
    }

    void log(Combatant combatant, String key) {
        log(combatant, Component.translatable("raid_den_plus.megafight.log." + key, combatant.pokemon.getDisplayName(false)), null);
    }

    void log(Combatant subject, Component text, @Nullable ZaMoves.Move usedMove) {
        Pokemon pokemon = subject.pokemon;
        Component move = usedMove == null ? Component.empty() : FightMoves.getMoveName(usedMove);
        int entity = -1;
        if (usedMove != null) entity = subject.entity.getId();
        packets.sendToAll(new MegaFightNet.Log(text, pokemon.getSpecies().getResourceIdentifier().toString(),
                String.join(",", pokemon.getAspects()), subject.isBoss(), move, entity));
    }

    void logLine(Component text, boolean bossSide, @Nullable ServerPlayer onlyPlayer) {
        MegaFightNet.Log line = new MegaFightNet.Log(text, "", "", bossSide, Component.empty(), -1);
        for (ServerPlayer player : onlyPlayer != null ? List.of(onlyPlayer) : getPlayers()) Packets.send(player, line);
    }

    String describe() {
        return bossName.getString() + " " + (int) boss.hp + "/" + (int) boss.maxHp + " HP, " + fighters.size() + " player(s)";
    }
}
