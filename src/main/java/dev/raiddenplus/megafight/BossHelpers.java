package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.moves.Move;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.google.gson.JsonArray;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

final class BossHelpers {
    static final double HELPER_DAMAGE_SHARE = 0.5;
    private static final String KAKUNA = "kakuna";
    private static final int ACTION_GAP_TICKS = 30;
    private static final int FIRST_ACTION_TICKS = 40;

    private static final int STING_MOVE = 40;
    private static final int THROW_TICKS = 26;
    private static final int ICICLE = MegaFightNet.STAND_ICICLE;
    private static final int ROCK = MegaFightNet.STAND_ROCK;
    private static final int WALL = MegaFightNet.STAND_WALL;

    private static final double RUN_SPEED = 0.24;
    private static final double MAX_ATTACK_DISTANCE = 7;
    private static final double ROCK_HALF_WIDTH = 1.5;

    private final class Helper implements BossBrain.Body {
        final Combatant body;
        final char letter;
        final BossBrain brain;
        long nextActionAt = fight.tick + FIRST_ACTION_TICKS;
        long runUntil;
        double stopDistance;
        int stingMove;
        ZaMoves.Move @Nullable [] knownMoves;
        ZaMoves.@Nullable Move plannedMove;
        @Nullable
        Combatant pokemon;
        @Nullable
        Fighter trainer;

        Helper(Combatant body, char letter, JsonArray trees) {
            this.body = body;
            this.letter = letter;
            brain = new BossBrain(trees, this);
        }

        private Vec3 getPos() { return body.entity.position(); }

        void tick() {
            if (body.action != null) {
                fight.moves.tickAction(body);
                if (body.action == null) nextActionAt = fight.tick + ACTION_GAP_TICKS;
                return;
            }

            if (!hasTarget() && !pickTarget(false)) {
                body.stand(null, 0.1, fight.tick);
                return;
            }

            Vec3 targetPos = getTargetPos();
            if (fight.tick < runUntil) {
                Vec3 offset = BossAct.horizontalOffset(getPos(), targetPos);
                if (offset.length() - body.halfWidth() > stopDistance) {
                    body.steer(offset.normalize().scale(RUN_SPEED), 0.1, targetPos, fight.tick);
                    return;
                }
                runUntil = 0;
            }

            if (knownMoves != null) useKnownMoves(targetPos);
            else if (stingMove <= 0) brain.tick(fight.tick);
            else if (!isBusy()) useMove(stingMove, "");
            if (body.action == null && fight.tick >= runUntil) body.stand(getTargetPos(), 0.1, fight.tick);
        }

        private void useKnownMoves(Vec3 targetPos) {
            if (isBusy()) return;
            if (plannedMove == null) plannedMove = knownMoves[fight.random.nextInt(knownMoves.length)];
            double attackDistance = Math.min(plannedMove.getReach() * 0.6, MAX_ATTACK_DISTANCE);
            if (BossAct.horizontalDistance(targetPos, getPos()) - body.halfWidth() > attackDistance + 0.3) {
                runTo(attackDistance, RUN_SPEED);
                return;
            }
            useMove(plannedMove.number, "");
            plannedMove = null;
            if (body.action == null) nextActionAt = fight.tick + ACTION_GAP_TICKS;
        }

        private boolean hasTarget() {
            if (pokemon != null) return pokemon.isOnField();
            return trainer != null && fight.trainers.getTrainerPos(trainer) != null;
        }

        private boolean pickTarget(boolean prefersPokemon) {
            Fighter fighter = fight.trainers.pickAnyFighter();
            if (fighter == null) return false;
            if (prefersPokemon || fight.trainers.getTrainerPos(fighter) == null) pokemon = fighter.activePartner();
            else pokemon = null;
            trainer = pokemon == null ? fighter : null;
            return hasTarget();
        }

        private Vec3 getTargetPos() {
            Vec3 pos;
            if (pokemon != null) pos = pokemon.entity.position();
            else if (trainer == null) pos = null;
            else pos = fight.trainers.getTrainerPos(trainer);
            if (pos == null) return getPos();
            return pos;
        }

        @Override public boolean isBusy() {
            return body.action != null || fight.tick < nextActionAt || fight.tick < runUntil;
        }

        @Override
        public boolean isInState(String state) {
            if (state.startsWith("tag:")) return fight.phases.hasBossTag(state.substring(4));
            if (state.startsWith("follower")) return state.length() == 8 || state.charAt(8) == letter;
            if (state.startsWith("gone")) return !hasHelper(state.charAt(4));
            return state.equals("shown") || state.equals("clone");
        }

        @Override
        public @Nullable Boolean getTag(String tag) {
            if (tag.equals("AfterClearMega")) return Boolean.FALSE;
            if (fight.phases.hasBossTag(tag)) return Boolean.TRUE;
            return null;
        }

        @Override
        public double getDistance(String target) {
            boolean isTarget = target.isEmpty();
            Vec3 goal = isTarget ? getTargetPos() : fight.arena.getArenaPoint("", target);
            double ownWidth = isTarget ? body.halfWidth() : 0;
            return Math.max(0, BossAct.horizontalDistance(goal, getPos()) - ownWidth);
        }

        @Override public boolean useMove(int moveNumber, String target) {
            return fight.turns.startHelperMove(body, moveNumber, target, pokemon, trainer);
        }

        @Override public boolean playAnimation(int animationId) { return false; }

        @Override
        public boolean runTo(double keep, double speed) {
            this.stopDistance = Math.max(1.5, keep);
            runUntil = fight.tick + 60;
            return true;
        }

        @Override public boolean goTo(String point, double speed) { return false; }

        @Override
        public boolean waitFor(double seconds) {
            nextActionAt = fight.tick + Math.round(seconds * 20);
            return true;
        }

        @Override public void setTag(String tag) {
            if (tag.startsWith("Aim")) pickTarget(!tag.equals("AimPlayer"));
        }

        @Override public double nextRandom() { return fight.random.nextDouble(); }
    }

    private final class Stand {
        final int id = ++lastId;
        final int kindAndFlags;
        final Vec3 pos;
        final Vec3 direction;
        final double height;
        final long landsAt;
        final List<Integer> solids = new ArrayList<>();
        boolean isPlaced;

        Stand(int kindAndFlags, Vec3 pos, Vec3 direction, double height, int ticks) {
            this.kindAndFlags = kindAndFlags;
            this.pos = pos;
            this.direction = direction;
            this.height = height;
            landsAt = fight.tick + ticks;
            stands.add(this);
        }

        void sendStep(int step, int ticks, double wear) {
            fight.packets.sendEffect(MegaFightNet.FX_STAND, null, -1, id, pos, direction, height, ticks, kindAndFlags | step, wear);
        }

        void place(List<ObstacleShape.Part> parts) {
            isPlaced = true;
            sendStep(MegaFightNet.STAND_UP, 0, 0);
            addSolids(solids, pos, parts);
        }

        boolean isKind(int kind) { return (kindAndFlags & MegaFightNet.STAND_THINGS) == kind; }
    }

    private final MegaFight fight;
    private final List<Helper> helpers = new ArrayList<>();
    private final List<Stand> stands = new ArrayList<>();
    private final List<Integer> whirlSolids = new ArrayList<>();
    private int lastId;

    BossHelpers(MegaFight fight) { this.fight = fight; }
    int getCount() { return helpers.size(); }

    int countSpecies() {
        return (int) helpers.stream().map(helper -> helper.body.pokemon.getSpecies()).distinct().count();
    }

    private boolean hasHelper(char letter) {
        return helpers.stream().anyMatch(helper -> helper.letter == letter);
    }

    void callCopies(int count) { callHelpers(true, Collections.nCopies(count, getBossSpecies())); }

    void callOthers(boolean heated) {
        callHelpers(false, heated ? List.of(KAKUNA, KAKUNA, getBossSpecies()) : List.of(KAKUNA, KAKUNA));
    }

    private String getBossSpecies() {
        return fight.boss.pokemon.getSpecies().getResourceIdentifier().getPath();
    }

    private void callHelpers(boolean copies, List<String> kinds) {
        JsonArray trees = ZaBosses.getTrees(getBossSpecies());
        if (trees == null) return;
        int wantedCount = kinds.size();
        for (int i = 0; i < wantedCount && helpers.size() < wantedCount; i++) {
            char letter = (char) ('A' + i);
            if (hasHelper(letter)) continue;
            Vec3 direction = BossAct.directionFromAngle(Math.PI * 2 * (i + 0.5) / wantedCount);
            Vec3 pos = fight.arena.keepInArena(fight.boss.entity.position().add(direction.scale(fight.boss.halfWidth() + 3)), 1);
            Helper helper = spawnHelper(kinds.get(i), pos, copies, letter, trees);
            if (helper == null) return;
            if (kinds.get(i).equals(KAKUNA)) helper.stingMove = STING_MOVE;
        }
    }

    private @Nullable Helper spawnHelper(String species, Vec3 pos, boolean copies, char letter, JsonArray trees) {
        try {
            Pokemon boss = fight.boss.pokemon;
            String aspect = copies ? BossMaker.getMegaAspect(boss.getSpecies()) : null;
            String properties = species + " level=" + boss.getLevel() + " uncatchable=yes" + (aspect == null ? "" : " " + aspect);
            PokemonEntity entity = BossMaker.createBody(fight.level, PokemonProperties.Companion.parse(properties).create(), aspect)
                    .entity();
            if (!copies) {
                entity.getPokemon().setScaleModifier(1.3f);
                entity.refreshDimensions();
            }
            entity.moveTo(pos.x, pos.y, pos.z, fight.boss.entity.getYRot(), 0);
            entity.setPersistenceRequired();
            if (!fight.level.addFreshEntity(entity)) {
                MegaFights.LIVE_ENTITIES.remove(entity.getUUID());
                return null;
            }
            Helper helper = new Helper(new Combatant(entity, null, 1, 1), letter, trees);
            helpers.add(helper);
            poof(entity);
            return helper;
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't call a helper for {}: {}", species, e.toString());
            return null;
        }
    }

    int countPack() { return (int) helpers.stream().filter(helper -> helper.knownMoves != null).count(); }

    boolean addToPack(String species, Vec3 pos, ZaMoves.Move... moves) {
        Helper helper = null;
        if (moves.length != 0) helper = spawnHelper(species, pos, false, 'P', new JsonArray());
        if (helper != null) helper.knownMoves = moves;
        return helper != null;
    }

    void onBossStunned() {
        for (Helper helper : List.copyOf(helpers)) if (helper.knownMoves == null) removeHelper(helper);
        clearStands();
    }

    void tick() {
        for (Stand stand : List.copyOf(stands)) {
            if (stand.isPlaced || fight.tick < stand.landsAt) continue;
            stand.place(ObstacleShape.getRockCollision());
            playSound(stand.pos, SoundEvents.STONE_BREAK);
        }
        for (Helper helper : List.copyOf(helpers)) {
            if (helper.body.entity.isRemoved()) {
                removeHelper(helper);
                continue;
            }
            helper.tick();
            if (fight.isOver) return;
            helper.body.updatePose(fight.tick);
        }
    }

    List<Combatant> getBodies() {
        return helpers.stream().map(helper -> helper.body).filter(body -> !body.gone && body.isAlive()).toList();
    }

    void onBeaten(Combatant combatant) {
        for (Helper helper : List.copyOf(helpers)) if (helper.body == combatant) removeHelper(helper);
    }

    private void removeHelper(Helper helper) {
        PokemonEntity entity = helper.body.entity;
        helpers.remove(helper);
        helper.body.hp = 0;
        MegaFights.LIVE_ENTITIES.remove(entity.getUUID());
        if (entity.isRemoved()) return;
        poof(entity);
        entity.discard();
    }

    private void poof(PokemonEntity entity) {
        fight.level.sendParticles(ParticleTypes.POOF, entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(), 20,
                entity.getBbWidth() * 0.5, entity.getBbHeight() * 0.3, entity.getBbWidth() * 0.5, 0.02);
    }

    private void addSolids(List<Integer> solidIds, Vec3 pos, List<ObstacleShape.Part> parts) {
        solidIds.addAll(fight.solids.add(parts.stream()
                .map(part -> new AABB(pos.x + part.x() - part.halfX(), pos.y + part.bottom(), pos.z + part.z() - part.halfZ(),
                pos.x + part.x() + part.halfX(), pos.y + part.top(), pos.z + part.z() + part.halfZ())).toList()));
    }

    void placeIcicle(Vec3 pos) {
        Vec3 base = new Vec3(Math.floor(pos.x) + 0.5, fight.arena.getFloorY(pos), Math.floor(pos.z) + 0.5);
        new Stand(ICICLE, base, Vec3.ZERO, ObstacleShape.ICICLE_HEIGHT, 0).place(ObstacleShape.ICICLE_COLLISION);
        playSound(base, SoundEvents.GLASS_BREAK);
    }

    void throwRock(Vec3 pos) {
        Vec3 base = fight.arena.moveToFloor(pos);
        Vec3 from = fight.boss.entity.position().add(0, fight.boss.entity.getBbHeight() + 0.5, 0);
        new Stand(ROCK, base, from.subtract(base), ObstacleShape.ROCK_HEIGHT, THROW_TICKS)
                .sendStep(MegaFightNet.STAND_THROWN, THROW_TICKS, 0);
    }

    List<Vec3> blowUpRocks() {
        List<Stand> rocks = stands.stream().filter(stand -> stand.isKind(ROCK)).toList();
        for (Stand stand : rocks) removeStand(stand, MegaFightNet.STAND_BLOWN);
        return rocks.stream().map(stand -> stand.pos).toList();
    }

    void breakRocks(Shot shot) {
        for (Stand stand : List.copyOf(stands)) {
            if (!stand.isKind(ROCK) || !stand.isPlaced) continue;
            Vec3 pos = stand.pos;
            AABB rockBox = new AABB(pos.x - ROCK_HALF_WIDTH, pos.y, pos.z - ROCK_HALF_WIDTH, pos.x + ROCK_HALF_WIDTH,
                    pos.y + 2 * ROCK_HALF_WIDTH, pos.z + ROCK_HALF_WIDTH);
            if (!shot.touches(rockBox)) {
                continue;
            }
            removeStand(stand, MegaFightNet.STAND_BROKEN);
            fight.stageShots.onRockBroken(pos);
        }
    }

    boolean hasRocks() { return stands.stream().anyMatch(stand -> stand.isKind(ROCK)); }

    int placeWalls(double halfWidth, double distance, double height, boolean heated, boolean onlyFront) {
        int halfWidthBlocks = (int) Math.round(halfWidth);
        int heightBlocks = (int) Math.round(height);
        int distanceBlocks = (int) Math.round(distance);
        int heatedFlag = heated ? MegaFightNet.STAND_HEATED : 0;
        int frontFlag = onlyFront ? MegaFightNet.STAND_FRONT : 0;
        int kindAndFlags = WALL | heatedFlag | frontFlag;
        int id = -1;
        for (int side = 0; side < (onlyFront ? 1 : 3); side++) {
            double lowest = Double.MAX_VALUE;
            double highest = -Double.MAX_VALUE;
            Vec3 first = Vec3.ZERO;
            Vec3 last = Vec3.ZERO;
            for (int x = -halfWidthBlocks; x <= halfWidthBlocks; x++) {
                if (side == 0) last = fight.arena.getArenaSpot(onlyFront ? -distanceBlocks : distanceBlocks, x);
                else last = fight.arena.getArenaSpot(x, side == 1 ? distanceBlocks : -distanceBlocks);
                if (x == -halfWidthBlocks) first = last;
                double floor = fight.arena.getFloorY(last);
                lowest = Math.min(lowest, floor);
                highest = Math.max(highest, floor + heightBlocks);
            }
            Vec3 direction = last.subtract(first).multiply(1, 0, 1).normalize();
            double halfLength = halfWidthBlocks + 0.5;
            double thickness = ObstacleShape.WALL_HALF_THICKNESS;
            Vec3 pos = new Vec3((first.x + last.x) / 2, lowest, (first.z + last.z) / 2);
            Stand stand = new Stand(kindAndFlags, pos, direction.scale(halfLength), highest - lowest, 0);
            stand.place(List.of(new ObstacleShape.Part(0, 0, Math.abs(direction.x) * halfLength + Math.abs(direction.z) * thickness,
                    Math.abs(direction.z) * halfLength + Math.abs(direction.x) * thickness, 0, stand.height)));
            id = stand.id;
        }
        return id;
    }

    void showWear(BossWard ward) {
        for (Stand stand : stands) if (stand.id == ward.wallId) stand.sendStep(MegaFightNet.STAND_WORN, 0, 1 - ward.hp / ward.maxHp);
    }

    void breakWall(BossWard ward) { breakStands(stand -> stand.id == ward.wallId); }

    void placeWhirl(Vec3 pos) {
        addSolids(whirlSolids, fight.arena.moveToFloor(pos), ObstacleShape.WHIRLPOOL_COLLISION);
    }

    void clearWalls() {
        breakStands(stand -> stand.isKind(WALL));
        fight.solids.remove(whirlSolids);
        whirlSolids.clear();
    }

    void clearStands() {
        breakStands(stand -> true);
        clearWalls();
    }

    void clear() {
        for (Helper helper : List.copyOf(helpers)) removeHelper(helper);
        clearStands();
    }

    private void breakStands(Predicate<Stand> condition) {
        for (Stand stand : List.copyOf(stands)) if (condition.test(stand)) removeStand(stand, MegaFightNet.STAND_BROKEN);
    }

    private void removeStand(Stand stand, int step) {
        stands.remove(stand);
        fight.solids.remove(stand.solids);
        stand.sendStep(stand.isPlaced || step == MegaFightNet.STAND_BLOWN ? step : MegaFightNet.STAND_OFF, 0, 0);
        if (!stand.isPlaced) return;
        SoundEvent sound = stand.isKind(ROCK) ? SoundEvents.STONE_BREAK : SoundEvents.GLASS_BREAK;
        playSound(stand.pos.add(0, 1, 0), sound);
        if (!stand.isKind(ROCK)) playSound(stand.pos.add(0, stand.height * 0.7, 0), sound);
        if (stand.isKind(WALL)) {
            for (int i = -2; i <= 2; i++) {
                if (i != 0) playSound(stand.pos.add(stand.direction.scale(i * 0.4)).add(0, stand.height / 2, 0), sound);
            }
        }
    }

    private void playSound(Vec3 pos, SoundEvent sound) {
        MegaFightSounds.play(fight.level, pos, sound, SoundSource.BLOCKS, 1f, 0.8f);
    }
}
