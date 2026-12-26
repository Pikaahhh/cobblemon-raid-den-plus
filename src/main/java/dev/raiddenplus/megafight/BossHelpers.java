package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.JsonArray;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What some Rogue Megas bring into the fight beside themselves. */
final class BossHelpers {
    private static final int GAP = 30;
    private static final int FIRST = 40;
    private static final double RUN = 0.24;
    private static final double NEAR = 7;
    static final double SHARE = 0.5;

    private final class Helper implements BossBrain.Body {
        final Combatant body;
        final char letter;
        final BossBrain brain;
        long next = fight.tick + FIRST;
        long runUntil;
        double keep;
        int sting;
        ZaMoves.Move @Nullable [] knows;
        @Nullable
        ZaMoves.Move plan;
        @Nullable
        Combatant pokemon;
        @Nullable
        Fighter trainer;

        Helper(Combatant body, char letter, JsonArray trees) {
            this.body = body;
            this.letter = letter;
            this.brain = new BossBrain(trees, this);
        }

        void tick() {
            if (body.action != null) {
                fight.helperAction(body);
                if (body.action == null) next = fight.tick + GAP;
                return;
            }
            if (!aims() && !pick(false)) {
                body.stand(null, 0.1, fight.tick);
                return;
            }
            Vec3 to = where();
            if (fight.tick < runUntil) {
                Vec3 gap = new Vec3(to.x - body.entity.getX(), 0, to.z - body.entity.getZ());
                if (gap.length() - body.halfWidth() > keep) {
                    body.steer(gap.normalize().scale(RUN), 0.1, to, fight.tick);
                    return;
                }
                runUntil = 0;
            }
            if (knows != null) {
                attacks(to);
            } else if (sting > 0) {
                if (!busy()) fight.helperMove(body, sting, "", pokemon, trainer);
            } else {
                brain.tick(fight.tick);
            }
            if (body.action == null && fight.tick >= runUntil) body.stand(where(), 0.1, fight.tick);
        }

        private void attacks(Vec3 to) {
            if (busy()) return;
            if (plan == null) plan = knows[fight.random.nextInt(knows.length)];
            double from = Math.min(plan.reach() * 0.6, NEAR);
            if (Math.hypot(to.x - body.entity.getX(), to.z - body.entity.getZ()) - body.halfWidth() > from + 0.3) {
                run(from, RUN);
                return;
            }
            fight.helperMove(body, plan.num(), "", pokemon, trainer);
            plan = null;
            if (body.action == null) next = fight.tick + GAP;
        }

        private boolean aims() {
            return pokemon != null ? pokemon.alive() && pokemon.owner != null && pokemon.owner.active() == pokemon
                    : trainer != null && fight.standing(trainer) != null;
        }

        private boolean pick(boolean partner) {
            Fighter f = fight.anyone();
            if (f == null) return false;
            pokemon = partner || fight.standing(f) == null ? f.active() : null;
            trainer = pokemon == null ? f : null;
            return aims();
        }

        private Vec3 where() {
            Vec3 at = pokemon != null ? pokemon.entity.position() : trainer == null ? null : fight.standing(trainer);
            return at == null ? body.entity.position() : at;
        }

        @Override
        public boolean busy() {
            return body.action != null || fight.tick < next || fight.tick < runUntil;
        }

        @Override
        public boolean state(String what) {
            if (what.startsWith("tag:")) return fight.bossTag(what.substring(4));
            if (what.startsWith("follower")) return what.length() == 8 || what.charAt(8) == letter;
            if (what.startsWith("gone")) return !has(what.charAt(4));
            return what.equals("shown") || what.equals("clone");
        }

        @Override
        public @Nullable Boolean tag(String tag) {
            return tag.equals("AfterClearMega") ? Boolean.FALSE : fight.bossTag(tag) ? Boolean.TRUE : null;
        }

        @Override
        public double distance(String to) {
            Vec3 at = to.isEmpty() ? where() : fight.arenaPoint("", to);
            return Math.max(0, Math.hypot(at.x - body.entity.getX(), at.z - body.entity.getZ()) - (to.isEmpty() ? body.halfWidth() : 0));
        }

        @Override
        public boolean move(int waza, String at) {
            return fight.helperMove(body, waza, at, pokemon, trainer);
        }

        @Override
        public boolean anim(int id) {
            return false;
        }

        @Override
        public boolean run(double keep, double speed) {
            this.keep = Math.max(1.5, keep);
            runUntil = fight.tick + 60;
            return true;
        }

        @Override
        public boolean goTo(String point, double speed) {
            return false;
        }

        @Override
        public boolean pause(double seconds) {
            next = fight.tick + Math.round(seconds * 20);
            return true;
        }

        @Override
        public void set(String tag) {
            if (tag.startsWith("Aim")) pick(!tag.equals("AimPlayer"));
        }

        @Override
        public double random() {
            return fight.random.nextDouble();
        }
    }

    private final MegaFight fight;
    private final List<Helper> helpers = new ArrayList<>();

    BossHelpers(MegaFight fight) {
        this.fight = fight;
    }

    int count() {
        return helpers.size();
    }

    int kinds() {
        Set<Object> out = new HashSet<>();
        for (Helper h : helpers) {
            out.add(h.body.pokemon.getSpecies());
        }
        return out.size();
    }

    private boolean has(char letter) {
        for (Helper h : helpers) {
            if (h.letter == letter) return true;
        }
        return false;
    }

    private static final int STING = 40;
    private static final String KAKUNA = "kakuna";

    void split(int many) {
        String own = own();
        String[] all = new String[many];
        Arrays.fill(all, own);
        call(true, all);
    }

    void callOthers(boolean heated) {
        if (heated) {
            call(false, KAKUNA, KAKUNA, own());
        } else {
            call(false, KAKUNA, KAKUNA);
        }
    }

    private String own() {
        return fight.boss.pokemon.getSpecies().getResourceIdentifier().getPath();
    }

    private void call(boolean copies, String... kinds) {
        JsonArray trees = ZaBosses.trees(own());
        if (trees == null) return;
        int many = kinds.length;
        for (int i = 0; i < many && helpers.size() < many; i++) {
            String species = kinds[i];
            char letter = (char) ('A' + i);
            if (has(letter)) continue;
            double turn = Math.PI * 2 * (i + 0.5) / many;
            double out = fight.boss.halfWidth() + 3;
            Vec3 at = fight.inside(fight.boss.entity.position().add(Math.cos(turn) * out, 0, Math.sin(turn) * out), 1);
            Helper made = bring(species, at, copies, letter, trees);
            if (made == null) return;
            if (species.equals(KAKUNA)) made.sting = STING;
        }
        RaidDenPlus.LOGGER.debug("Mega fight {}: {} has {} helpers", fight.tick, own(), helpers.size());
    }

    private @Nullable Helper bring(String species, Vec3 at, boolean copies, char letter, JsonArray trees) {
        try {
            String aspect = copies ? MegaFight.megaAspect(fight.boss.pokemon.getSpecies()) : null;
            PokemonEntity e = MegaFight
                    .body(fight.level,
                            PokemonProperties.Companion.parse(species + " level=" + fight.boss.pokemon.getLevel() + " uncatchable=yes"
                                    + (aspect == null ? "" : " " + aspect)).create(),
                            aspect)
                    .entity();
            if (!copies) {
                e.getPokemon().setScaleModifier(1.3f);
                e.refreshDimensions();
            }
            e.moveTo(at.x, at.y, at.z, fight.boss.entity.getYRot(), 0);
            e.setPersistenceRequired();
            if (!fight.level.addFreshEntity(e)) {
                MegaFights.LIVE.remove(e.getUUID());
                return null;
            }
            Helper made = new Helper(new Combatant(e, null, 1, 1), letter, trees);
            helpers.add(made);
            poof(e);
            return made;
        } catch (RuntimeException x) {
            RaidDenPlus.LOGGER.warn("Mega fight: couldn't call a helper for {}: {}", species, x.toString());
            return null;
        }
    }

    int pack() {
        int n = 0;
        for (Helper h : helpers) {
            if (h.knows != null) n++;
        }
        return n;
    }

    boolean pack(String species, Vec3 at, ZaMoves.Move... knows) {
        Helper made = knows.length == 0 ? null : bring(species, at, false, 'P', new JsonArray());
        if (made != null) made.knows = knows;
        return made != null;
    }

    void knocked() {
        for (Helper h : List.copyOf(helpers)) {
            if (h.knows == null) drop(h);
        }
        clearStands();
    }

    void tick() {
        for (Stand s : List.copyOf(stands)) {
            if (!s.down && fight.tick >= s.lands) land(s);
        }
        for (Helper h : List.copyOf(helpers)) {
            if (h.body.entity.isRemoved()) {
                drop(h);
                continue;
            }
            h.tick();
            if (fight.over) return;
            h.body.pose(fight.tick);
        }
    }

    List<Combatant> bodies() {
        List<Combatant> out = new ArrayList<>();
        for (Helper h : helpers) {
            if (!h.body.gone && h.body.alive()) out.add(h.body);
        }
        return out;
    }

    boolean ours(Combatant c) {
        for (Helper h : helpers) {
            if (h.body == c) return true;
        }
        return false;
    }

    void beaten(Combatant c) {
        for (Helper h : List.copyOf(helpers)) {
            if (h.body == c) drop(h);
        }
    }

    private void drop(Helper h) {
        helpers.remove(h);
        h.body.hp = 0;
        MegaFights.LIVE.remove(h.body.entity.getUUID());
        if (h.body.entity.isRemoved()) return;
        poof(h.body.entity);
        h.body.entity.discard();
    }

    private void poof(PokemonEntity e) {
        fight.level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 20, e.getBbWidth() * 0.5,
                e.getBbHeight() * 0.3, e.getBbWidth() * 0.5, 0.02);
    }

    private static final int ICICLE = MegaFightNet.STAND_ICICLE;
    private static final int ROCK = MegaFightNet.STAND_ROCK;
    private static final int WALL = MegaFightNet.STAND_WALL;
    private static final int THROWN = 26;
    private static final double ROCK_HALF = 1.5;

    private final class Stand {
        final int id = ++ids;
        final int what;
        final Vec3 at, way;
        final double high;
        final long lands;
        final List<Integer> stops = new ArrayList<>();
        boolean down;

        Stand(int what, Vec3 at, Vec3 way, double high, long lands) {
            this.what = what;
            this.at = at;
            this.way = way;
            this.high = high;
            this.lands = lands;
        }

        void tell(int step, int ticks, double worn) {
            fight.fx(MegaFightNet.FX_STAND, null, -1, id, at, way, high, ticks, what | step, worn);
        }

        void up(List<StandShape.Part> parts) {
            down = true;
            tell(MegaFightNet.STAND_UP, 0, 0);
            stop(stops, at, parts);
        }

        boolean is(int thing) {
            return (what & MegaFightNet.STAND_THINGS) == thing;
        }
    }

    private final List<Stand> stands = new ArrayList<>();
    private final List<Integer> whirls = new ArrayList<>();
    private int ids;

    private void stop(List<Integer> into, Vec3 at, List<StandShape.Part> parts) {
        into.addAll(fight.solids.add(parts.stream()
                .map(p -> new AABB(at.x + p.x() - p.halfX(), at.y + p.low(), at.z + p.z() - p.halfZ(), at.x + p.x() + p.halfX(),
                        at.y + p.high(), at.z + p.z() + p.halfZ()))
                .toList()));
    }

    void icicle(Vec3 at) {
        Stand s = new Stand(ICICLE, new Vec3(Math.floor(at.x) + 0.5, fight.floor(at), Math.floor(at.z) + 0.5), Vec3.ZERO,
                StandShape.ICICLE_HIGH, fight.tick);
        stands.add(s);
        s.up(StandShape.ICICLE_STOPS);
        sound(s.at, SoundEvents.GLASS_BREAK);
    }

    void rock(Vec3 at) {
        Vec3 foot = new Vec3(at.x, fight.floor(at), at.z);
        Vec3 from = fight.boss.entity.position().add(0, fight.boss.entity.getBbHeight() + 0.5, 0);
        Stand s = new Stand(ROCK, foot, from.subtract(foot), StandShape.ROCK_HIGH, fight.tick + THROWN);
        stands.add(s);
        s.tell(MegaFightNet.STAND_THROWN, THROWN, 0);
    }

    private void land(Stand s) {
        s.up(StandShape.rockStops());
        sound(s.at, SoundEvents.STONE_BREAK);
    }

    List<Vec3> setOff() {
        List<Vec3> out = new ArrayList<>();
        for (Stand s : List.copyOf(stands)) {
            if (!s.is(ROCK)) continue;
            out.add(s.at);
            gone(s, MegaFightNet.STAND_BLOWN);
        }
        return out;
    }

    void breakRocks(Shot shot) {
        for (Stand s : List.copyOf(stands)) {
            if (!s.is(ROCK) || !s.down || !shot.touches(new AABB(s.at.x - ROCK_HALF, s.at.y, s.at.z - ROCK_HALF, s.at.x + ROCK_HALF,
                    s.at.y + 2 * ROCK_HALF, s.at.z + ROCK_HALF)))
                continue;
            gone(s, MegaFightNet.STAND_BROKEN);
            fight.rockBroken(s.at);
        }
    }

    boolean hasRocks() {
        for (Stand s : stands) {
            if (s.is(ROCK)) return true;
        }
        return false;
    }

    int walls(double half, double out, double high, boolean heated, boolean front) {
        int wide = (int) Math.round(half);
        int tall = (int) Math.round(high);
        int off = (int) Math.round(out);
        int id = -1;
        for (int side = 0; side < (front ? 1 : 3); side++) {
            double low = Double.MAX_VALUE;
            double top = -Double.MAX_VALUE;
            Vec3 first = Vec3.ZERO;
            Vec3 last = Vec3.ZERO;
            for (int x = -wide; x <= wide; x++) {
                Vec3 at = front ? fight.wallSpot(-off, x) : side == 0 ? fight.wallSpot(off, x) : fight.wallSpot(x, side == 1 ? off : -off);
                double floor = fight.floor(at);
                low = Math.min(low, floor);
                top = Math.max(top, floor + tall);
                if (x == -wide) first = at;
                last = at;
            }
            Vec3 way = last.subtract(first).multiply(1, 0, 1).normalize();
            double along = wide + 0.5;
            double thick = StandShape.WALL_THICK;
            Stand s = new Stand(WALL | (heated ? MegaFightNet.STAND_HEATED : 0) | (front ? MegaFightNet.STAND_FRONT : 0),
                    new Vec3((first.x + last.x) / 2, low, (first.z + last.z) / 2), way.scale(along), top - low, fight.tick);
            stands.add(s);
            s.up(List.of(new StandShape.Part(0, 0, Math.abs(way.x) * along + Math.abs(way.z) * thick,
                    Math.abs(way.z) * along + Math.abs(way.x) * thick, 0, s.high)));
            id = s.id;
        }
        return id;
    }

    void worn(BossWard ward) {
        for (Stand s : stands) {
            if (s.id == ward.wall) s.tell(MegaFightNet.STAND_WORN, 0, 1 - ward.hp / ward.most);
        }
    }

    void broken(BossWard ward) {
        for (Stand s : List.copyOf(stands)) {
            if (s.id == ward.wall) gone(s, MegaFightNet.STAND_BROKEN);
        }
    }

    void pillar(Vec3 at) {
        stop(whirls, new Vec3(at.x, fight.floor(at), at.z), StandShape.WHIRL);
    }

    void wallsOver() {
        for (Stand s : List.copyOf(stands)) {
            if (s.is(WALL)) gone(s, MegaFightNet.STAND_BROKEN);
        }
        fight.solids.remove(whirls);
        whirls.clear();
    }

    private void gone(Stand s, int step) {
        stands.remove(s);
        fight.solids.remove(s.stops);
        s.tell(s.down || step == MegaFightNet.STAND_BLOWN ? step : MegaFightNet.STAND_OFF, 0, 0);
        if (!s.down) return;
        SoundEvent sound = s.is(ROCK) ? SoundEvents.STONE_BREAK : SoundEvents.GLASS_BREAK;
        sound(s.at.add(0, 1, 0), sound);
        if (!s.is(ROCK)) sound(s.at.add(0, s.high * 0.7, 0), sound);
        if (s.is(WALL)) {
            for (int i = -2; i <= 2; i++) {
                if (i != 0) sound(s.at.add(s.way.scale(i * 0.4)).add(0, s.high / 2, 0), sound);
            }
        }
    }

    private void sound(Vec3 at, SoundEvent sound) {
        MegaFightSounds.play(fight.level, at, sound, SoundSource.BLOCKS, 1f, 0.8f);
    }

    void clearStands() {
        for (Stand s : List.copyOf(stands)) {
            gone(s, MegaFightNet.STAND_BROKEN);
        }
        wallsOver();
    }

    void clear() {
        for (Helper h : List.copyOf(helpers)) {
            drop(h);
        }
        clearStands();
    }
}
