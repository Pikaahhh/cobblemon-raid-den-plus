package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.Packets;
import dev.raiddenplus.bodyacts.BodyActs;
import dev.raiddenplus.bodyacts.Boomerang;
import dev.raiddenplus.bodyacts.Brow;
import dev.raiddenplus.bodyacts.Shine;
import dev.raiddenplus.maxmove.MaxMoveFx;
import dev.raiddenplus.mega.DynamaxCloud;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Plays a battle's moves with the Mega fight's effects. */
final class BattleMovesClient {
    private static final double HIT = BattleMove.HIT;
    private static final double UNDER = 1.5;
    private static final Set<String> CRIES = Set.of("growl", "screech", "metalsound", "snarl", "faketears");
    private static final double FIELD = 2.5;
    private static final double LEAST_CHARGE = 0.35;
    private static final double FLIES = 0.6;
    private static final double BEAMS = 0.3;
    private static final double AGAIN = 0.14;
    private static final int MOST_HITS = 3;
    private static final int MOST_TIMES = 10;
    private static final double LARGEST = 5;

    private record Due(int tick, Runnable what) {
    }

    private static final List<Due> DUE = new ArrayList<>();

    private record Aimed(BattleMoves.Used used, BattleMove move, double radius, HandFx.Use use, Entity user, Entity target, FxClock clock,
            Vec3 from) {
    }

    private static final List<Aimed> AIMED = new ArrayList<>();
    private static final double MOVED = 0.1;
    private static int tick, shots;
    private static boolean started;

    private BattleMovesClient() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> {
            if (started) return;
            started = true;
            ZaMoves.get("");
            BattleMoveTable.get("");
            MoveSounds.preload();
            FxScripts.script("", 0);
        });
        Packets.onClient(BattleMoves.Used.TYPE, payload -> Minecraft.getInstance().execute(() -> play(payload)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                DUE.clear();
                AIMED.clear();
            }
            UserMoves.tick(mc);
            if (mc.level == null || mc.isPaused()) return;
            tick++;
            AIMED.replaceAll(BattleMovesClient::aim);
            AIMED.removeIf(a -> a.use.dropped >= 0 || a.clock.at(HandFxClient.now()) >= a.use.release || a.user.isRemoved()
                    || a.target.isRemoved());
            List<Due> due = DUE.stream().filter(d -> d.tick <= tick).toList();
            DUE.removeAll(due);
            due.forEach(d -> d.what.run());
        });
    }

    private static void at(double seconds, Runnable what) {
        DUE.add(new Due(tick + (int) Math.round(seconds * 20), what));
    }

    private static Aimed aim(Aimed a) {
        if (a.use.dropped >= 0 || a.target.isRemoved() || a.target.position().distanceTo(a.from) < MOVED
                || a.clock.at(HandFxClient.now()) >= a.use.release)
            return a;
        HandFxClient.again(a.use, laid(a.used, a.move, a.radius, a.user, a.target));
        return new Aimed(a.used, a.move, a.radius, a.use, a.user, a.target, a.clock, a.target.position());
    }

    private static BattleStage laid(BattleMoves.Used used, BattleMove m, double radius, Entity user, Entity target) {
        return new BattleStage(m, radius, HandFxClient.body(user, 1),
                List.of(new BattleStage.Target(HandFxClient.body(target, 1), used.result(0))), null, used.hit(), UserPath.WHOLE,
                used.times());
    }

    private static void fights(BattleMoves.Used used, BattleMove m, FxScripts.Script script, BattleStage stage, Entity user,
            @Nullable Entity target) {
        HandFxClient.staged(stage, new FxScript(script), user, target);
        HandFx.Use u = HandFxClient.latest(user.getId());
        if (u == null) return;
        boolean hurts = ZaMoves.usable(m.id()) instanceof ZaMoves.Move z && !z.status();
        u.fight = true;
        if (hurts) u.hits.clear();
        FxClock clock = HandFxClient.clock(user.getId());
        BodyActs.used(user, used.move(), used.as(), target,
                clock.when(m.aimed() && m.goes() == BattleMove.Goes.CONTACT ? stage.hit : stage.release));
        Brow.setTarget(user, target);
        if (stage.path != null) UserMoves.fights(user, m, u, stage.path, target, stage.hit);
        if (target == null || target == user) return;
        if (!used.targets().isEmpty()) AIMED.add(new Aimed(used, m, script.radius, u, user, target, clock, target.position()));
        UserPath moves = stage.lifts ? stage.carried : stage.struck.length > 0 ? stage.struck[0] : null;
        if (moves != null) {
            at(clock.when(stage.hit) + STRUCK, () -> {
                boolean lands = u.dropped < 0 && (!hurts || !u.hits.isEmpty());
                if (lands && UserMoves.stands(target) && !HandFxClient.acts(target.getId())) {
                    UserMoves.start(target, moves, -1, false, HandFxClient.now() - (stage.lifts ? stage.release : stage.hit + STRUCK));
                }
            });
        }
    }

    private static final double STRUCK = 0.1;

    private static void staged(BattleMoves.Used used, BattleMove m, Entity user, Minecraft mc) {
        FxScripts.Script script = FxScripts.script(m.art(), 0);
        String modelLook = BodyActs.look(user, used.move(), m.art());
        if (modelLook != null && FxScripts.script(modelLook, 0) instanceof FxScripts.Script its) script = its;
        if (script == null) {
            UserMoves.back(user.getId());
            return;
        }
        List<BattleStage.Target> on = new ArrayList<>();
        List<Entity> who = new ArrayList<>();
        Entity first = null;
        for (int i = 0; i < used.targets().size(); i++) {
            if (mc.level.getEntity(used.targets().get(i)) instanceof Entity e) {
                if (first == null) first = e;
                who.add(e);
                on.add(new BattleStage.Target(HandFxClient.body(e, 1), used.result(i)));
            }
        }
        if (first == null && m.aimed() && used.turn() != UserPath.GO && !BattleParts.LINGERS.contains(m.id())) {
            UserMoves.back(user.getId());
            return;
        }
        Entity foe = used.foe() < 0 ? null : mc.level.getEntity(used.foe());
        boolean was = UserMoves.away(user.getId());
        boolean fight = used.turn() == BattleMoves.FIGHT;
        int turn = fight || used.turn() == UserPath.COME && !was && m.user().leaves() && m.waits() ? UserPath.WHOLE : used.turn();
        boolean dives = m.user() == BattleMove.Moves.DIVES;
        boolean once = !fight && m.n() > 1 && (dives || m.every() >= WHOLE_USES)
                && (used.times() == 1 || on.stream().noneMatch(t -> t.result() == BattleStage.Result.HIT));
        BattleStage stage = new BattleStage(m, script.radius, HandFxClient.body(user, 1), on,
                foe == null ? null : HandFxClient.body(foe, 1), Mth.clamp(used.hit(), BattleParts.DOWN, BattleMove.LATEST), turn,
                once ? 1 : used.times());
        if (DynamaxCloud.dynamaxed(user) || BodyActs.travels(user, used.move())) stage.stay();
        if (fight) {
            fights(used, m, script, stage, user, first == null ? foe : first);
            return;
        }
        if (stage.lifts) {
            if (first != null && UserMoves.stands(first) && !DynamaxCloud.dynamaxed(first))
                UserMoves.start(first, stage.carried, -1, false);
            stage.carried = null;
        }
        for (int i = 0; i < stage.struck.length; i++) {
            Entity e = who.get(i);
            if (stage.struck[i] != null && e != user && UserMoves.stands(e) && !DynamaxCloud.dynamaxed(e))
                UserMoves.start(e, stage.struck[i], -1, false);
        }
        if (stage.own != null && UserMoves.stands(user) && !DynamaxCloud.dynamaxed(user)) UserMoves.start(user, stage.own, -1, false);
        if (stage.everyone != null && user instanceof PokemonEntity own && own.getBattleId() != null) {
            for (PokemonEntity e : mc.level.getEntitiesOfClass(PokemonEntity.class, user.getBoundingBox().inflate(24),
                    e -> own.getBattleId().equals(e.getBattleId()))) {
                if (!who.contains(e) && UserMoves.stands(e) && !DynamaxCloud.dynamaxed(e))
                    UserMoves.start(e, stage.everyone.apply(HandFxClient.body(e, 1)), -1, false);
            }
        }
        String uses = once ? "once" : dives && used.times() == 2 ? "twice" : "";
        double release = m.aimed() && m.goes() == BattleMove.Goes.CONTACT ? stage.hit : stage.release;
        BodyActs.used(user, used.move(), used.as() + uses, first, release, once ? 0 : used.times());
        Brow.setTarget(user, first);
        Boomerang.setTarget(user, first, !on.isEmpty() && on.getFirst().result() == BattleStage.Result.MISS);
        boolean ready = turn == UserPath.GO && BattleParts.READIES.contains(used.move());
        if (!ready && (turn == UserPath.WHOLE || !BodyActs.playPart(user, used.move(), turn == UserPath.GO)))
            BodyActs.begins(user, used.move(), stage.hit);
        for (int i = 0; i < who.size(); i++) {
            if (on.get(i).result() == BattleStage.Result.HIT && UserMoves.stands(who.get(i))) Shine.struck(who.get(i), m.art(), stage.hit);
        }
        if (m.goes() == BattleMove.Goes.SELF) Shine.struck(user, m.art(), stage.release);
        if (stage.path != null) {
            boolean carries = stage.carried != null && first != null;
            UserMoves.start(user, stage.path, carries ? first.getId() : -1, true);
            if (carries) UserMoves.start(first, stage.carried, user.getId(), false);
        } else if (was) {
            UserMoves.back(user.getId());
        }
        HandFxClient.staged(stage, new FxScript(script), user, first == null ? foe : first);
        if (FxScripts.covers(script)) coverField(user, foe, who, mc);
        List<MoveSoundsClient.Blow> blows = new ArrayList<>();
        for (BattleStage.Hit h : stage.hits) {
            Vec3 point = new Vec3(h.point()[0], h.point()[1], h.point()[2]);
            blows.add(new MoveSoundsClient.Blow(h.at(), point, h.target() < 0 ? user : who.get(h.target())));
        }
        MoveSoundsClient.used(used.move(), used.as(), user, turn, stage.release, stage.hit, blows, BattleMovesClient::at);
    }

    private static final double WHOLE_USES = 1.5;
    private static final double BATTLE = 32;

    private static void coverField(Entity user, @Nullable Entity foe, List<Entity> targets, Minecraft mc) {
        Set<Entity> all = new LinkedHashSet<>(targets);
        all.add(user);
        if (foe != null) all.add(foe);
        if (user instanceof PokemonEntity own && own.getBattleId() != null) {
            all.addAll(mc.level.getEntitiesOfClass(PokemonEntity.class, user.getBoundingBox().inflate(BATTLE),
                    e -> own.getBattleId().equals(e.getBattleId())));
        }
        List<MaxMoveFx.Body> bodies = new ArrayList<>();
        List<double[]> trainers = new ArrayList<>();
        for (Entity e : all) {
            bodies.add(HandFxClient.body(e, 1));
            if (e instanceof PokemonEntity p && p.getOwner() != null)
                trainers.add(new double[]{p.getOwner().getX(), p.getOwner().getY(), p.getOwner().getZ()});
        }
        HandFx.Use u = HandFxClient.latest(user.getId());
        if (u == null) return;
        u.field = BattleStage.ground(bodies, trainers);
        u.floor = HandFxClient.floors(bodies);
    }

    private static void stagedWithoutClip(BattleMoves.Used used, Entity user, Minecraft mc) {
        String species = user instanceof PokemonEntity p ? p.getPokemon().getSpecies().getResourceIdentifier().getPath() : "";
        String as = !species.isEmpty() && used.as().startsWith(species) ? used.as().substring(species.length()) : "";
        BattleMove m = BattleMoveTable.get(used.move(), as);
        if (m == null) {
            BattleMoves.Used ordinary = new BattleMoves.Used(used.move(), used.user(), used.targets(), used.results(), used.foe(),
                    used.turn(), (float) HIT, used.times(), as);
            at(used.turn() == BattleMoves.FIGHT ? 0 : Math.max(0, used.hit() - HIT), () -> play(ordinary));
            return;
        }
        double later = used.turn() == BattleMoves.FIGHT ? 0 : Math.max(0, used.hit() - m.hit());
        BattleMoves.Used its = new BattleMoves.Used(used.move(), used.user(), used.targets(), used.results(), used.foe(), used.turn(),
                (float) (used.hit() - later), used.times(), as);
        at(later, () -> {
            if (!user.isRemoved()) staged(its, m, user, mc);
        });
    }

    private static void play(BattleMoves.Used used) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (used.turn() == BattleMoves.BACK) {
            UserMoves.back(used.user());
            HandFxClient.settle(used.user());
            return;
        }
        if (used.turn() == BattleMoves.CHANGES) {
            if (!MegaFightClient.active() && mc.level.getEntity(used.user()) instanceof PokemonEntity e) FormChangeFx.play(e);
            return;
        }
        BattleMove only = BattleMoveTable.get(used.move(), used.as());
        if (only != null) {
            if (mc.level.getEntity(used.user()) instanceof Entity e && MegaFightClient.active() == (used.turn() == BattleMoves.FIGHT)) {
                if (only.user().needsClip() && !BodyActs.hasClip(e, used.move())) {
                    stagedWithoutClip(used, e, mc);
                } else {
                    staged(used, only, e, mc);
                }
            }
            return;
        }
        ZaMoves.Move m = ZaMoves.get(used.move());
        Entity user = mc.level == null ? null : mc.level.getEntity(used.user());
        if (m == null || user == null || MegaFightClient.active()) return;
        boolean script = FxScripts.script(m.id(), m.num()) != null;
        if (!script && KeptAnims.parts(m.id(), 0).isEmpty()) return;
        boolean second = script && MegaFight.secondLook(m.id(), user);
        List<Entity> targets = new ArrayList<>();
        for (int id : used.targets()) {
            if (mc.level.getEntity(id) instanceof Entity e) targets.add(e);
        }
        boolean apart = BattleParts.apart(m.id());
        boolean lingers = BattleParts.LINGERS.contains(m.id());
        boolean comes = used.turn() == UserPath.COME;
        double gathers = BattleParts.gathers(null, m);
        if (used.turn() == UserPath.GO && !lingers) {
            int full = script ? MegaFightNet.FX_FULL | (second ? MegaFightNet.FX_SECOND : 0) : 0;
            Entity to = used.foe() >= 0 && mc.level.getEntity(used.foe()) instanceof Entity e ? e : user;
            send(MegaFightNet.FX_CHARGE, m.num(), Mth.clamp(m.type(), 0, 17), user.getId(), to.getId(), to.position(), Vec3.ZERO, 1,
                    gathers, full);
            HandFxClient.part(user.getId(), UserPath.GO, apart ? 0 : gathers, 0, false);
            if (apart) {
                at(gathers, () -> send(MegaFightNet.FX_RELEASE, m.num(), Mth.clamp(m.type(), 0, 17), user.getId(), to.getId(),
                        to.position(), Vec3.ZERO, 1, 0.5, full));
            } else if (!script) {
                at(gathers, () -> send(MegaFightNet.FX_STOP, m.num(), Mth.clamp(m.type(), 0, 17), user.getId(), to.getId(), to.position(),
                        Vec3.ZERO, 1, 0, full));
            }
            MoveSoundsClient.used(used.move(), used.as(), user, UserPath.GO, gathers, gathers, List.of(), BattleMovesClient::at);
            return;
        }
        double due = apart && comes ? Math.max(0.5, used.hit()) : HIT;
        if (second) targets.clear();
        boolean lands = !second && (!m.status() || MegaFight.hasTargetEffects(m)) && !(lingers && comes);
        if (targets.isEmpty()) {
            if (lands && !m.self()) return;
            targets.add(user);
        }
        Entity first = targets.getFirst();
        Vec3 feet = user.position();
        Vec3 flat = new Vec3(first.getX() - feet.x, 0, first.getZ() - feet.z);
        Vec3 dir = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, user.getYRot()) : flat.normalize();
        Vec3 mouth = middle(user).add(dir.scale(user.getBbWidth() / 2 + 0.2))
                .add(new Vec3(-dir.z, 0, dir.x).scale(m.offX()))
                .add(0, m.offY(), 0);
        MoveAction.Placement placed = MegaFight.placement(false, m);
        boolean under = placed == MoveAction.Placement.AROUND_USER && m.origin() == 4 && first != user
                && !RollingWave.MOVES.contains(m.id());
        if (under) placed = MoveAction.Placement.AT_TARGET;
        boolean falls = MegaFight.falls(m);
        boolean area = FxClass.area(m);
        double size = Mth.clamp(user.getBbWidth() / 1.2, 0.75, 2.5);
        double radius = 1;
        ZaMoves.Bullet flies = null;
        ZaMoves.Bullet hits = null;
        for (ZaMoves.Attack a : m.attacks()) {
            for (ZaMoves.Bullet b : a.bullets()) {
                if (b.velocity() > 0 && flies == null) flies = b;
                if (b.velocity() <= 0 && b.hitRadius() > 0 && (hits == null || b.hitRadius() > hits.hitRadius())) hits = b;
            }
        }
        ZaMoves.Bullet main = placed == MoveAction.Placement.LINE ? MegaFight.beamOf(m).bullets().getFirst()
                : (falls || placed == MoveAction.Placement.FLYING) && flies != null ? flies : hits;
        if (main != null) radius = Math.max(0.3, main.hitRadius() * (main.attackerSize() ? size : 1));
        double gap = mouth.distanceTo(middle(first));
        double release;
        if (!lands) {
            release = Math.max(LEAST_CHARGE, HIT / 2);
        } else if (falls && flies != null) {
            release = HIT - m.offY() / flies.velocity();
        } else if (placed == MoveAction.Placement.LINE) {
            release = HIT - (RollingWave.MOVES.contains(m.id()) ? RollingWave.time(gap) : BEAMS);
        } else if (placed == MoveAction.Placement.FLYING && flies != null) {
            release = HIT - Math.min(FLIES, gap / flies.velocity());
        } else {
            release = HIT - 0.05;
        }
        release = apart && comes ? 0.1 : Math.max(LEAST_CHARGE, release);
        if (!(apart && comes)) BodyActs.used(user, used.move(), release);
        double before = Math.max(0.05, due - release);
        double wide = radius;
        int num = m.num();
        int type = Mth.clamp(m.type(), 0, 17);
        int full = script ? MegaFightNet.FX_FULL | (second ? MegaFightNet.FX_SECOND : 0) : 0;
        int id = user.getId();
        send(MegaFightNet.FX_CHARGE, num, type, id, first.getId(), first.position(), Vec3.ZERO, wide, release, full);
        if (used.turn() != UserPath.WHOLE) {
            HandFxClient.part(id, used.turn(), 0, comes && !apart ? BattleParts.lead(gathers) : 0, comes && apart);
        }
        boolean runs = lands && first != user && FxScripts.runs(m.id(), num);
        if (runs || lands && !area && !CRIES.contains(m.id()) && (placed == MoveAction.Placement.IN_FRONT || m.origin() == 2)) {
            if (runs && targets.size() == 1 && (used.turn() == UserPath.WHOLE || comes && !apart) && !UserMoves.away(id)
                    && !DynamaxCloud.dynamaxed(user) && !BodyActs.travels(user, used.move())) {
                UserPath run = UserPath.run(HandFxClient.body(user, 1), HandFxClient.body(first, 1), release,
                        result(used, first) != BattleStage.Result.MISS);
                UserMoves.start(user, run, -1, false);
                HandFxClient.runs(id, run);
            } else {
                HandFxClient.besideTarget(id);
            }
        }
        at(release, () -> send(MegaFightNet.FX_RELEASE, num, type, id, first.getId(), first.position(), Vec3.ZERO, wide,
                Math.max(0.3, m.loopFrames() / 30.0), full));
        List<MoveSoundsClient.Blow> blows = new ArrayList<>();
        int often = 1;
        if (m.shotsMax() > 1) {
            often = used.times() > 0 ? Math.min(MOST_TIMES, used.times()) : Math.min(MOST_HITS, m.shotsMax());
        }
        if (lands) {
            for (int n = 0; n < often; n++) {
                for (Entity target : targets) {
                    if (result(used, target) == BattleStage.Result.HIT)
                        blows.add(new MoveSoundsClient.Blow(due + n * AGAIN, middle(target), target));
                }
            }
        }
        MoveSoundsClient.used(used.move(), used.as(), user, used.turn(), release, due, blows, BattleMovesClient::at);
        if (!lands) return;
        double life = hits == null ? 0.4 : Math.min(FIELD, Math.max(0.3, hits.seconds()));
        boolean once = placed == MoveAction.Placement.LINE || placed == MoveAction.Placement.AROUND_USER
                || area && !under && placed != MoveAction.Placement.FLYING;
        double letGo = release;
        for (Entity target : once ? List.of(first) : targets) {
            BattleStage.Result came = result(used, target);
            boolean hit = came == BattleStage.Result.HIT;
            boolean there = came != BattleStage.Result.MISS;
            if (came == BattleStage.Result.BLOCKED && !once && !(falls && main != null) && placed != MoveAction.Placement.FLYING) continue;
            for (int n = 0; n < often; n++) {
                double later = n * AGAIN;
                int shot = --shots;
                Vec3 aim = middle(target).add(there ? Vec3.ZERO : new Vec3(-dir.z, 0, dir.x).scale(target.getBbWidth() / 2 + 0.8));
                if (falls && main != null) {
                    Vec3 from = new Vec3(aim.x, target.getY() + m.offY(), aim.z);
                    at(letGo + later, () -> send(MegaFightNet.FX_SHOT, num, type, id, shot, from, new Vec3(0, -m.offY() / before / 20, 0),
                            wide, before, full));
                } else if (placed == MoveAction.Placement.LINE) {
                    boolean wave = RollingWave.MOVES.contains(m.id());
                    Vec3 way = aim.subtract(mouth).multiply(1, wave ? 0 : 1, 1);
                    double length = wave ? way.length() + target.getBbWidth() / 2 + 1 : way.length() * 1.1 + target.getBbWidth() / 2;
                    double lasts = wave ? RollingWave.time(length) : BEAMS + 0.4;
                    at(letGo + later, () -> send(MegaFightNet.FX_SHOT, num, type, id, shot, mouth,
                            way.normalize().scale(length / lasts / 20), wide, lasts, full));
                } else if (placed == MoveAction.Placement.FLYING) {
                    double flight = there ? before : before * 1.6;
                    at(letGo + later, () -> send(MegaFightNet.FX_SHOT, num, type, id, shot, mouth,
                            aim.subtract(mouth).scale(1 / before / 20), wide, flight, full));
                    if (there) {
                        at(due + later, () -> send(MegaFightNet.FX_SHOT_END, num, type, id, shot, aim, Vec3.ZERO, 0, 0, full));
                    }
                } else {
                    boolean round = placed == MoveAction.Placement.AROUND_USER;
                    double reach = round ? Mth.clamp(Math.hypot(flat.x, flat.z) + first.getBbWidth() / 2, wide, Math.max(wide, LARGEST))
                            : under ? target.getBbWidth() / 2 + UNDER : wide;
                    Vec3 nearer = m.id().equals("waterfall") ? dir.scale(2 - target.getBbWidth() / 2) : Vec3.ZERO;
                    Vec3 spot = round ? feet.add(0, 0.5, 0)
                            : area ? target.position().add(0, 0.5, 0)
                                    : aim.subtract(dir.scale(target == user ? 0 : target.getBbWidth() * 0.3)).add(nearer);
                    at(letGo + later, () -> {
                        send(MegaFightNet.FX_SHOT, num, type, id, shot, spot, Vec3.ZERO, reach, life,
                                full | (area ? MegaFightNet.FX_AREA : 0));
                    });
                }
                if (hit) {
                    at(due + later, () -> send(MegaFightNet.FX_HIT, num, type, id, target.getId(), aim, Vec3.ZERO, m.power(), 0, full));
                }
            }
        }
        if (once) {
            for (Entity other : targets) {
                if (other != first && result(used, other) == BattleStage.Result.HIT) {
                    at(due, () -> send(MegaFightNet.FX_HIT, num, type, id, other.getId(), middle(other), Vec3.ZERO, m.power(), 0, full));
                }
            }
        }
    }

    private static BattleStage.Result result(BattleMoves.Used used, Entity target) {
        return used.result(used.targets().indexOf(target.getId()));
    }

    private static Vec3 middle(Entity e) {
        return e.position().add(0, e.getBbHeight() / 2, 0);
    }

    private static void send(int kind, int num, int type, int user, int target, Vec3 at, Vec3 vel, double radius, double seconds,
            int flags) {
        if (MegaFightClient.active()) return;
        HandFxClient.handle(new MegaFightNet.Fx(kind, num, type, user, target, (float) at.x, (float) at.y, (float) at.z, (float) vel.x,
                (float) vel.y, (float) vel.z, (float) radius, Math.max(kind == MegaFightNet.FX_HIT ? 0 : 1, (int) Math.round(seconds * 20)),
                flags, 0));
    }
}
