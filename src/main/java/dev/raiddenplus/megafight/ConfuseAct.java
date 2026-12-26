package dev.raiddenplus.megafight;

import net.minecraft.world.phys.Vec3;

/** Mega Eelektross's Confuse Ray, beside its attacks: ghostly lights drift after a trainer or their Pokémon, one for each trainer. */
final class ConfuseAct extends MindAct {
    static final int GATHERS = 1;
    static final int MUDDLED = 2;
    static final int TURNED = 3;
    static final int WINDS = 24;
    static final int LASTS = 190;
    static final int FADES = 24;
    static final double SPEED = 0.2;
    static final double BENDS = 2.4;
    static final double WIDE = 0.75;
    static final double HIGH = 1.1;
    private static final double TRAINER = 0.6;
    static final int CONFUSED = 240;
    static final double WRONG = 0.4;
    static final double TURNS = 0.35;

    private final MindDrifts lights;

    ConfuseAct(MegaFight fight, ZaMoves.Move move) {
        super(fight, move, MoveAction.Placement.FLYING);
        lights = new MindDrifts(this, WIDE, HIGH, true, this::confuses);
        charges(move);
        fight.pose(boss, "confuseray", MegaFightAnims.STATUS);
        begins(GATHERS, boss.entity.position(), Vec3.ZERO, 0, WINDS, 0, 0);
    }

    private boolean confuses(Fighter f, Combatant pokemon) {
        if (pokemon == null) {
            f.ails.muddle(fight.tick, CONFUSED, WRONG);
            on(MUDDLED, fight.player(f).getId(), fight.standing(f), CONFUSED);
        } else {
            pokemon.confusedUntil = fight.tick + CONFUSED;
            pokemon.confused = TURNS;
            on(TURNED, pokemon.entity.getId(), pokemon.entity.position(), CONFUSED);
        }
        sound(pokemon == null ? fight.standing(f) : pokemon.centre(), MegaFightSounds.impact(move, true), 1, 1);
        return true;
    }

    @Override
    boolean step() {
        age++;
        if (age < WINDS) return false;
        if (age == WINDS) {
            says(move);
            releases(move, boss.centre());
            Vec3 from = boss.entity.position();
            for (Fighter f : fight.fighters.values()) {
                Vec3 p = fight.standing(f);
                if (p == null) continue;
                boolean pokemon = f.active() != null && fight.random.nextDouble() >= TRAINER;
                Vec3 way = towards(from, pokemon ? f.active().entity.position() : p);
                lights.send(from.add(way.scale(boss.halfWidth() + 0.4)), way, SPEED, BENDS, LASTS, FADES, f, pokemon);
            }
        }
        lights.tick();
        if (!lights.none()) return false;
        drop();
        return true;
    }

    @Override
    void drop() {
        lights.clear();
        super.drop();
    }
}
