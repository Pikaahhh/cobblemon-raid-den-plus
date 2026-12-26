package dev.raiddenplus.megafight;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Mega Aerodactyl's Rock Blast. */
final class RockBlastAct extends BossAct {
    static final int UP = 1;
    static final int FIRE = 2;
    static final int DOWN = 3;
    static final int ROCK = 8;
    static final int BREAKS = 9;
    static final int STAYS = 1 << 16;
    private static final int RISES = 34;
    private static final int SINKS = 30;
    private static final int MANY = 6;
    private static final int APART = 26;
    private static final int FIRST = 12;
    private static final int DRAWS = 6;
    static final int FLIES = 32;
    private static final double HIGH = 9;
    private static final double WIDE = 1.2;
    private static final double NUDGE = 1.5;
    private static final double KEEPS = 12;
    private static final double TRAINER = 35;
    private static final double PARTNER = 5;

    private static final class Rock {
        final int id, seed;
        final Vec3 at;
        final long lands;
        final boolean stays;

        Rock(int id, int seed, Vec3 at, long lands, boolean stays) {
            this.id = id;
            this.seed = seed;
            this.at = at;
            this.lands = lands;
            this.stays = stays;
        }
    }

    private final List<Rock> rocks = new ArrayList<>();
    private final RockWalls walls;
    private Vec3 from, to;
    private int fired;

    RockBlastAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.AT_TARGET);
        action.damageScale = PARTNER;
        RockWalls left = fight.left(RockWalls.class);
        if (left == null) fight.leaves(left = new RockWalls(fight, move));
        walls = left;
        fight.bigStarted();
        fight.bossRoars();
        fight.pose(boss, "rockblast_rise", -1);
        from = boss.entity.position();
        Vec3 off = new Vec3(from.x - fight.wallCentre.x, 0, from.z - fight.wallCentre.z);
        double far = off.length();
        if (far > KEEPS) off = off.scale(KEEPS / far);
        to = new Vec3(fight.wallCentre.x + off.x, fight.floor(fight.wallCentre) + HIGH, fight.wallCentre.z + off.z);
        begin(UP);
    }

    private void begin(int next) {
        phase = next;
        age = 0;
        if (next == FIRE) {
            fight.log(boss,
                    Component.translatable("raid_den_plus.megafight.log.used", boss.pokemon.getDisplayName(false), fight.moveName(move)),
                    move);
        }
        if (next == DOWN) {
            fight.pose(boss, "rockblast_land", -1);
            from = boss.entity.position();
            to = lands();
        }
    }

    private Vec3 lands() {
        double half = boss.halfWidth() + 0.5;
        for (double k = 1; k > 0; k -= 0.1) {
            Vec3 at = fight.wallCentre.add((from.x - fight.wallCentre.x) * k, 0, (from.z - fight.wallCentre.z) * k);
            if (walls.clear(at, half)) return new Vec3(at.x, fight.floor(at), at.z);
        }
        return new Vec3(fight.wallCentre.x, fight.floor(fight.wallCentre), fight.wallCentre.z);
    }

    @Override
    boolean tick() {
        age++;
        Fighter near = fight.pickFocus();
        Vec3 at = near == null ? null : fight.standing(near);
        if (at != null) boss.turnTo(at, 2);
        switch (phase) {
            case UP -> {
                glide(age / (double) RISES);
                if (age >= RISES) begin(FIRE);
            }
            case FIRE -> {
                fight.stepTo(boss, to.add(0, 0.25 * Math.sin(age * 0.15), 0));
                boss.aloft = true;
                if (fired < MANY && age == FIRST - DRAWS + fired * APART)
                    fight.pose(boss, "rockblast_fire", MegaFightAnims.RELEASE_PHYSICAL);
                if (fired < MANY && age == FIRST + fired * APART) fire();
                if (fired >= MANY && rocks.isEmpty()) begin(DOWN);
            }
            default -> glide(age / (double) SINKS);
        }
        for (Rock r : List.copyOf(rocks)) {
            if (fight.tick >= r.lands) land(r);
        }
        if (phase != DOWN || age < SINKS) return false;
        fight.stepTo(boss, to);
        drop();
        return true;
    }

    private void glide(double k) {
        k = Mth.clamp(k, 0, 1);
        fight.stepTo(boss, from.lerp(to, k * k * (3 - 2 * k)));
        boss.aloft = true;
    }

    private void fire() {
        int id = fired++;
        Fighter f = fight.pickFocus();
        if (f == null) return;
        Combatant c = f.active();
        Vec3 at = id % 2 == 1 && c != null ? c.entity.position() : fight.standing(f);
        if (at == null) return;
        List<Vec3> coming = new ArrayList<>();
        for (Rock r : rocks) {
            if (r.stays) coming.add(r.at);
        }
        Vec3 stays = walls.place(at, NUDGE, coming);
        Vec3 spot = stays != null ? stays : new Vec3(at.x, fight.floor(fight.wallCentre), at.z);
        Rock r = new Rock(id, fight.random.nextInt(STAYS), spot, fight.tick + FLIES, stays != null);
        rocks.add(r);
        Vec3 mouth = boss.centre().add(boss.forward().scale(boss.halfWidth() + 1));
        tell(ROCK, mouth, spot.subtract(mouth), WIDE, FLIES, id, r.stays ? r.seed + STAYS : r.seed);
        MegaFightSounds.play(fight.level, mouth, MegaFightSounds.release(move, true), SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME,
                0.8f);
    }

    private void land(Rock r) {
        rocks.remove(r);
        ZaMoves.Attack attack = move.attacks().getFirst();
        Shot s = new Shot(action, attack, attack.bullets().getFirst(), r.at.add(0, 0.5, 0), Vec3.ZERO, fight.tick + 1, WIDE);
        s.starts = fight.tick;
        s.quiet = true;
        s.repeatEvery = 10000;
        s.trainer = TRAINER;
        fight.add(s);
        MegaFightSounds.play(fight.level, r.at, MegaFightSounds.impact(move, true), SoundSource.HOSTILE, MegaFightSounds.BOSS_VOLUME, 0.8f);
        if (r.stays) walls.add(r.at, r.seed);
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        List<MegaFightNet.Mark> out = new ArrayList<>();
        for (Rock r : rocks) {
            out.add(new MegaFightNet.Mark(-(action.id * 64 + r.id), MegaFightNet.MARK_RING, (float) r.at.x, (float) r.at.y, (float) r.at.z,
                    (float) WIDE, 0, 0, 0, (int) (FLIES - (r.lands - fight.tick)), FLIES));
        }
        return out;
    }

    @Override
    void drop() {
        for (Rock r : rocks) {
            tell(BREAKS, r.at, Vec3.ZERO, WIDE, 0, r.id, 0);
        }
        rocks.clear();
        phase = 0;
        age = 0;
        ActsShot.down(fight, boss);
    }
}
