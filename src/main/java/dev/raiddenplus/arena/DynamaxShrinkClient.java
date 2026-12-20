package dev.raiddenplus.arena;

import dev.raiddenplus.mega.DynamaxPalette;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.RaidDenPlus;
import dev.raiddenplus.compat.SvRaidDensClient;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * The Dynamax end on each client near it (DynamaxShrink.Go), as Sword's:
 * <ul>
 * <li>Sword's shrink sound (sounds/max_raid/dyn_shrink.ogg) as it starts: heard everywhere at once for a player in a battle or a den,
 *     as the growth's sounds are (ShowSounds), else from the Pokémon.</li>
 * <li>The red energy and clouds bursting off its whole body and its shine at its normal size (DynamaxFx.shrink, drawn by ArenaFx).</li>
 * <li>Its size eased down, smooth in and out over DynamaxShrink.SECONDS (the renderer's send-out scale over Mega Showdown's even
 *     steps, as DynamaxShow draws the growth), then handed back at 1.</li>
 * </ul>
 * Mega Showdown takes its glow and clouds off as the shrink starts; the burst hides that. In a Max raid compat.RaidCamClient has the
 * camera on it.
 */
public final class DynamaxShrinkClient {
    private static final class Run {
        final int id;
        final String name;
        final double from, to, start, giant, own;
        final long seed;
        Vec3 feet;
        boolean handed;

        Run(int id, String name, double from, double to, double start, double giant, double own, Vec3 feet) {
            this.id = id;
            this.name = name;
            this.from = from;
            this.to = to;
            this.start = start;
            this.giant = giant;
            this.own = own;
            this.feet = feet;
            seed = 0x5EEDL * id + (long) (start * 1000);
        }
    }

    private static final ResourceLocation SOUND = RaidDenPlus.id("max_raid.dyn_shrink");
    private static final List<Run> RUNS = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private DynamaxShrinkClient() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(DynamaxShrink.Go.TYPE, (payload, context) -> context.client().execute(() -> start(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(RUNS::clear));
    }

    static double now() {
        return System.nanoTime() / 1e9;
    }

    private static void start(DynamaxShrink.Go go) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity e = mc.level.getEntity(go.entity());
        if (!(e instanceof PokemonEntity mon)) {
            RaidDenPlus.LOGGER.debug("A Dynamax shrink of entity {}, which this client doesn't have", go.entity());
            return;
        }
        RUNS.removeIf(r -> r.id == go.entity());
        // its height now (its box is at Mega Showdown's scale) and at its normal size
        double giant = Math.max(0.4, e.getBbHeight()), own = giant * go.to() / Math.max(1e-3, go.from());
        Run r = new Run(go.entity(), mon.getPokemon().getSpecies().getName(), go.from(), go.to(), now(), giant, own, e.position());
        RUNS.add(r);
        boolean everywhere = CobblemonClient.INSTANCE.getBattle() != null || SvRaidDensClient.type() != null;
        mc.getSoundManager().play(everywhere
                ? new SimpleSoundInstance(SOUND, SoundSource.PLAYERS, 1f, 1f, RANDOM, false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true)
                : new SimpleSoundInstance(SOUND, SoundSource.PLAYERS, 2f, 1f, RANDOM, false, 0, SoundInstance.Attenuation.LINEAR, e.getX(), e.getY() + giant * 0.5, e.getZ(), false));
        RaidDenPlus.LOGGER.debug("{} shrinks back (id {}): scale {} -> {}, {} -> {} blocks tall over {} s, sound {}", r.name, r.id, f(r.from), f(r.to),
                f(giant), f(own), f(DynamaxShrink.SECONDS), everywhere ? "everywhere (in a battle or a den)" : "from the Pokémon");
    }

    /** Each frame (ArenaFx): the Pokémon's drawn size, and finished runs dropped. */
    static void frame() {
        if (RUNS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            RUNS.clear();
            return;
        }
        double t0 = now();
        for (Iterator<Run> it = RUNS.iterator(); it.hasNext(); ) {
            Run r = it.next();
            double t = t0 - r.start;
            Entity e = mc.level.getEntity(r.id);
            PokemonEntity mon = e instanceof PokemonEntity p && !p.isRemoved() ? p : null;
            // where it shrank (it is put back in front of its trainer afterwards: DynamaxBehind)
            if (mon != null && t < DynamaxShrink.SECONDS) r.feet = mon.position();
            if (mon != null && mon.getDelegate() instanceof PokemonClientDelegate d && !r.handed) {
                if (t >= DynamaxShrink.SECONDS + 0.25) {
                    r.handed = true;
                    d.setActiveSendoutScale(1f);
                    RaidDenPlus.LOGGER.debug("{} is its normal size again, drawn at Mega Showdown's scale {} ({} s)", r.name, f(mon.getPokemon().getScaleModifier()), f(t));
                } else {
                    double u = Math.max(0, Math.min(1, t / DynamaxShrink.SECONDS));
                    double want = r.from + (r.to - r.from) * u * u * (3 - 2 * u), now = mon.getPokemon().getScaleModifier();
                    d.setActiveSendoutScale(now > 1e-4 ? (float) Math.min(1, want / now) : 1f);
                }
            }
            if (t > DynamaxFx.SHRINK_LIFE) {
                if (!r.handed && mon != null && mon.getDelegate() instanceof PokemonClientDelegate d) d.setActiveSendoutScale(1f);
                it.remove();
            }
        }
    }

    static boolean active() {
        return !RUNS.isEmpty();
    }

    /** The bursts and shines (ArenaFx, world space). */
    static void draw(TransformStreaks.Sink out, Vec3 cam, Vec3 eyeRight, Vec3 eyeUp) {
        double t0 = now();
        double[] eye = {cam.x, cam.y, cam.z}, er = {eyeRight.x, eyeRight.y, eyeRight.z}, eu = {eyeUp.x, eyeUp.y, eyeUp.z};
        for (Run r : RUNS) {
            DynamaxPalette before = DynamaxPalette.use(DynamaxPalette.of(r.name));
            try {
                DynamaxFx.shrink(out, new double[]{r.feet.x, r.feet.y, r.feet.z}, r.giant, r.own, t0 - r.start, DynamaxShrink.SECONDS, r.seed, eye, er, eu);
            } finally {
                DynamaxPalette.use(before);
            }
        }
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
