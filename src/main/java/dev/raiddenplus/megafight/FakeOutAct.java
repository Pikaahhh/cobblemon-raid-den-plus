package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Mega Kangaskhan's Fake Out: it runs right up to a trainer with its hands raised, again and again. */
final class FakeOutAct extends LeapAct {
    static final int READY = 1;
    static final int IN = 2;
    static final int RAISE = 3;
    static final int REAL = 4;
    static final int FAKE = 5;
    static final int AFTER = 6;
    static final int BLOW = 7;
    static final int REST = 8;
    static final int GOES = 5;
    static final int FEWEST = 2;
    static final int MOST = 3;
    static final int READIES = 26;
    static final int INS = 5;
    static final int LONGEST = 40;
    static final int RAISES = 8;
    static final int TELLS = 13;
    static final int FIXED = 6;
    static final int FAKES = 5;
    static final int AFTERS = 12;
    static final int RESTS = 36;
    static final int BLOWS = 24;
    static final int BLOW_FIXED = 12;
    static final int HOLDS = 27;
    private static final int FOLLOWS = 8;
    static final double WIDE = 2.2;
    static final double BLOW_WIDE = 2.0;
    static final double CLAP = 18;
    static final double HIT = 40;
    static final double LEAVES = 5;
    private static final double PARTNER = 1.0;
    static final double FAST = 0.95;
    static final double KEEPS = 0.34;
    static final double BACK = 3.2;
    private static final double REACH = 1.1;

    private final List<Boolean> order = new ArrayList<>();
    private int go = -1;
    private Vec3 spot = Vec3.ZERO;
    private @Nullable Fighter caught;

    FakeOutAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, PARTNER);
        int real = FEWEST + fight.random.nextInt(MOST - FEWEST + 1);
        for (int i = 0; i < GOES; i++) {
            order.add(i < real);
        }
        Collections.shuffle(order, new Random(fight.random.nextLong()));
        begin(READY);
    }

    @Override
    void begun() {
        switch (phase) {
            case READY -> {
                boss.stopSlide();
                fight.bossRoars();
                says();
                pose("ready", -1, 0, true);
            }
            case IN -> {
                go++;
                pose("run", -1, 0, true);
            }
            case RAISE -> {
                pose("raise", -1, 0, true);
                sound(boss.centre(), MegaFightSounds.release(move, true));
            }
            case REAL -> {
                looks(true, targetId(), spot, WIDE, TELLS);
                charges();
                pose("clap", MegaActs.packed(MegaActs.CLOSE, 0), TELLS, false);
            }
            case FAKE -> pose("feint", -1, 0, true);
            case AFTER -> clap();
            case BLOW -> {
                looks(true, -1, spot, BLOW_WIDE, BLOWS);
                charges();
                pose("blow", MegaActs.packed(MegaActs.CLOSE, 0), BLOWS, false);
            }
            case REST -> {
                if (caught == null) pose("rest", -1, 0, true);
            }
            default -> {
            }
        }
        tell(phase, from, Vec3.ZERO, WIDE, 0, 0, 0);
    }

    @Override
    boolean tick() {
        age++;
        Vec3 at = under();
        switch (phase) {
            case READY -> {
                stand(at);
                if (age >= READIES) begin(at == null ? REST : IN);
            }
            case IN -> {
                if (at == null) {
                    begin(REST);
                } else {
                    closes(at, FAST);
                    if (age >= LONGEST || age >= INS && flat(boss.entity.position(), at) < apart() + 0.8) {
                        spot = at;
                        begin(RAISE);
                    }
                }
            }
            case RAISE -> {
                if (at != null) {
                    spot = at;
                    closes(at, KEEPS);
                }
                if (age >= RAISES) begin(order.get(go) ? REAL : FAKE);
            }
            case REAL -> {
                if (at != null && age <= TELLS - FIXED) spot = at;
                closes(spot, KEEPS);
                if (age >= TELLS) begin(AFTER);
            }
            case FAKE -> {
                Vec3 off = from.subtract(spot);
                Vec3 back = off.lengthSqr() < 0.01 ? boss.forward().scale(-1) : new Vec3(off.x, 0, off.z).normalize();
                walks(fight.inside(from.add(back.scale(BACK * eased(age / (double) FAKES))), boss.halfWidth()));
                boss.turnTo(spot, 3);
                if (age >= FAKES) begin(another() ? IN : REST);
            }
            case AFTER -> {
                stand(at);
                if (caught != null) {
                    spot = under() instanceof Vec3 on ? on : spot;
                    begin(BLOW);
                } else if (age >= AFTERS) {
                    begin(another() ? IN : REST);
                }
            }
            case BLOW -> {
                Vec3 on = caught == null ? null : fight.standing(caught);
                if (on != null && age < BLOWS - BLOW_FIXED) spot = onFloor(on);
                closes(spot, KEEPS);
                if (age >= BLOWS) {
                    strikes(spot, BLOW_WIDE, HIT);
                    begin(REST);
                }
            }
            default -> {
                stand(at);
                if (caught != null && age == FOLLOWS) pose("rest", -1, 0, true);
                if (age >= RESTS) {
                    drop();
                    return true;
                }
            }
        }
        return false;
    }

    private boolean another() {
        return go + 1 < GOES && where() != null;
    }

    private void clap() {
        for (Fighter f : strikes(spot, WIDE, CLAP)) {
            f.ails.hold(TrainerAils.HELD, fight.player(f), fight.tick, HOLDS);
            if (caught == null || f == target) caught = f;
        }
        if (caught != null) target = caught;
    }

    private List<Fighter> strikes(Vec3 at, double wide, double damage) {
        strike(at, wide, damage, 0, 2, 0);
        List<Fighter> hit = new ArrayList<>();
        for (Fighter f : List.copyOf(fight.fighters.values())) {
            action.trainersHit.add(f.id);
            ServerPlayer p = fight.standing(f) == null ? null : fight.player(f);
            if (p == null || fight.tick <= f.invulnerableUntil || f.untouched(fight.tick) || along(at, at, p.getBoundingBox()) > wide
                    || Math.abs(p.getY() - at.y) > 3)
                continue;
            fight.hurtTrainer(f, action, Math.max(f.trainerHp * 0.02, Math.min(damage, f.trainerHp - LEAVES)), boss.entity.position());
            hit.add(f);
        }
        shows(MegaFightNet.FX_SHOT, true, 0, at.add(0, 0.5, 0), wide, 6);
        releases(at);
        return hit;
    }

    private double apart() {
        return boss.halfWidth() + REACH;
    }

    private void closes(Vec3 at, double most) {
        Vec3 here = boss.entity.position();
        Vec3 off = new Vec3(here.x - at.x, 0, here.z - at.z);
        Vec3 goal = at.add((off.lengthSqr() < 0.01 ? boss.forward().scale(-1) : off.normalize()).scale(apart()));
        if (flat(here, goal) > 0.05) walks(fight.inside(towards(here, goal, most), boss.halfWidth()));
        boss.turnTo(at, 3);
    }

    private void walks(Vec3 at) {
        land(at);
        boss.entity.getEntityData().set(PokemonEntity.getPOSE_TYPE(), PoseType.WALK);
        boss.entity.getEntityData().set(PokemonEntity.getMOVING(), true);
    }

    @Override
    List<MegaFightNet.Mark> marks() {
        return switch (phase) {
            case RAISE -> List.of(ring(spot, WIDE, 0, 0));
            case REAL -> List.of(ring(spot, WIDE, age, TELLS));
            case BLOW -> List.of(ring(spot, BLOW_WIDE, age, BLOWS));
            default -> List.of();
        };
    }
}
