package dev.raiddenplus.arena;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Places a Dynamaxed Pokémon behind its trainer, as in Sword and Shield: clear of them, on the line from where it stood through the
 * trainer. The trainer turns round for the throw (gestures.Gestures.DYNAMAX_BEHIND). The server moves the Pokémon while it is inside
 * the ball and hidden (DynamaxShow hides it from the recall to the burst), keeps it there (at, for the code that pins battling
 * Pokémon), and puts it back SETTLE ticks after Mega Showdown has shrunk it to its normal size, once the shrink's own camera shot and
 * shine are done. With no room behind the trainer it stays in front.
 * <p>How far back: GAP clear of its near side (half its grown width) plus HEIGHT_SHARE of its grown height, so from the trainer its
 * head is never much more than 60 degrees up and the camera behind them sees the trainer small against its feet. Never nearer than
 * NEAREST or further than FURTHEST; where a wall or rock is in the way it comes in, to LEAST of that at most.
 */
public final class DynamaxBehind {
    /** How far behind the trainer, in blocks: GAP past its near side and HEIGHT_SHARE of its grown height, clamped to
     *  NEAREST..FURTHEST; with no room there, in to LEAST of that. */
    private static final double GAP = 2.5, HEIGHT_SHARE = 0.5, NEAREST = 6, FURTHEST = 22, LEAST = 0.6;
    /** Ticks after its shrink before it is put back in front of its trainer. */
    private static final int SETTLE = 15;
    /** Seconds before the burst to move it (it is in the ball from 4.4 s before). */
    private static final double BEFORE = 1.8;

    private static final class Out {
        final PokemonEntity mon;
        final Vec3 spot;
        final LongSupplier until;
        final float from, to;
        Vec3 home;
        boolean grown;
        /** Its tick count when it got its normal size back, or -1. */
        int shrunkAt = -1;

        Out(PokemonEntity mon, Vec3 spot, LongSupplier until, float from, float to) {
            this.mon = mon;
            this.spot = spot;
            this.until = until;
            this.from = from;
            this.to = to;
        }
    }

    private static final List<Out> WAITING = new ArrayList<>();
    private static final Map<UUID, Out> OUT = new ConcurrentHashMap<>();

    private DynamaxBehind() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick());
    }

    /** Where a Dynamaxing Pokémon goes behind its trainer (from, to: its scale before and after), or null if there's no room. */
    static @Nullable Vec3 spot(@Nullable LivingEntity trainer, @Nullable PokemonEntity mon, float from, float to) {
        if (trainer == null || mon == null || trainer.level() != mon.level()) return null;
        Vec3 base = trainer.position(), back = new Vec3(base.x - mon.getX(), 0, base.z - mon.getZ());
        back = back.lengthSqr() < 0.25 ? Vec3.directionFromRotation(0, trainer.getYRot()).scale(-1) : back;
        back = new Vec3(back.x, 0, back.z).normalize();
        float now = mon.getPokemon().getScaleModifier();
        double grow = now > 1e-4 ? to / now : 1, w = mon.getBbWidth() * grow, h = mon.getBbHeight() * grow;
        double want = Math.max(NEAREST, Math.min(FURTHEST, GAP + 0.5 * w + HEIGHT_SHARE * h));
        for (double d = want; d >= Math.max(NEAREST, want * LEAST) - 1e-6; d -= 0.5) {
            Vec3 at = base.add(back.scale(d));
            BlockHitResult floor = mon.level().clip(new ClipContext(at.add(0, 1.5, 0), at.add(0, -1.6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mon));
            if (floor.getType() != HitResult.Type.BLOCK) continue;
            at = new Vec3(at.x, floor.getLocation().y, at.z);
            double half = Math.max(0.6, Math.min(2, w * 0.35)), high = Math.max(2, Math.min(10, h * 0.8));
            if (!mon.level().noCollision(null, new AABB(at.x - half, at.y + 0.6, at.z - half, at.x + half, at.y + high, at.z + half))) continue;
            // no wall between it and its trainer
            if (mon.level().clip(new ClipContext(base.add(0, 1.6, 0), at.add(0, 1.6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mon)).getType() != HitResult.Type.MISS) continue;
            RaidDenPlus.LOGGER.debug("{} goes behind {}, {} blocks back at {} ({} wide, {} tall grown)", mon.getPokemon().getSpecies().getName(), trainer.getName().getString(),
                    f(d), at, f(w), f(h));
            return at;
        }
        RaidDenPlus.LOGGER.debug("No room for {} behind {} ({} blocks back, {} wide, {} tall grown), so it stays in front", mon.getPokemon().getSpecies().getName(),
                trainer.getName().getString(), f(want), f(w), f(h));
        return null;
    }

    /** Queues the move for while it's in the ball; until is when its sequence ends (System.nanoTime, as the clients ask). */
    static void send(PokemonEntity mon, Vec3 spot, LongSupplier until, float from, float to) {
        WAITING.removeIf(o -> o.mon == mon);
        WAITING.add(new Out(mon, spot, until, from, to));
    }

    /** Forgets every queued and current move (ArenaTransform.clear, as the server stops). */
    static void clear() {
        WAITING.clear();
        OUT.clear();
    }

    /** Where this Pokémon is kept while it's Dynamaxed behind its trainer, or null. */
    public static @Nullable Vec3 at(PokemonEntity mon) {
        Out o = OUT.get(mon.getUUID());
        return o == null || o.mon != mon ? null : o.spot;
    }

    private static void tick() {
        if (WAITING.isEmpty() && OUT.isEmpty()) return;
        long now = System.nanoTime();
        for (Iterator<Out> it = WAITING.iterator(); it.hasNext(); ) {
            Out o = it.next();
            if (o.mon.isRemoved()) {
                it.remove();
                continue;
            }
            if (now < o.until.getAsLong() - (long) ((DynamaxFx.AFTER + BEFORE) * 1e9)) continue;
            it.remove();
            o.home = o.mon.position();
            OUT.put(o.mon.getUUID(), o);
            put(o.mon, o.spot);
            RaidDenPlus.LOGGER.debug("{} moved behind its trainer", o.mon.getPokemon().getSpecies().getName());
        }
        for (Iterator<Out> it = OUT.values().iterator(); it.hasNext(); ) {
            Out o = it.next();
            if (o.mon.isRemoved() || o.mon.getPokemon().getCurrentHealth() <= 0) {
                it.remove();
                continue;
            }
            float scale = o.mon.getPokemon().getScaleModifier();
            if (scale >= o.from + (o.to - o.from) * 0.9f) o.grown = true;
            if (o.grown && scale <= o.from + (o.to - o.from) * 0.05f) {
                if (o.shrunkAt < 0) o.shrunkAt = o.mon.tickCount;
                if (o.mon.tickCount - o.shrunkAt < SETTLE) continue;
                it.remove();
                put(o.mon, o.home);
                RaidDenPlus.LOGGER.debug("{} is back to normal size and in front of its trainer", o.mon.getPokemon().getSpecies().getName());
            } else if (o.mon.position().distanceToSqr(o.spot.x, o.mon.getY(), o.spot.z) > 0.04) {
                put(o.mon, o.spot);
            }
        }
    }

    private static void put(PokemonEntity mon, Vec3 at) {
        mon.getNavigation().stop();
        mon.setDeltaMovement(Vec3.ZERO);
        mon.teleportTo(at.x, at.y, at.z);
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }
}
