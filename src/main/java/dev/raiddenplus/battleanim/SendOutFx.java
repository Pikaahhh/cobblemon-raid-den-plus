package dev.raiddenplus.battleanim;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.net.effect.SpawnSnowstormParticleHandler;
import com.cobblemon.mod.common.client.particle.BedrockParticleOptionsRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.client.effect.SpawnSnowstormParticlePacket;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Plays a send-out's particle effect when our ball opens. Client side.
 * <p>
 * Cobblemon plays its effect in PokemonClientDelegate's ball-open lambda, POKEBALL_AIR_TIME (0.5 s) after beam mode 1:
 * {@code cobblemon:<ball>/<battle|casual>/sendflash} at sendOutPosition + sendOutOffset, a sixtieth of a second later
 * {@code <ball>/<mode>/ballsparks} and {@code <ball>/<mode>/ballsendsparkle}, and 0.4 s after those {@code <ball>/ballsparkle}. ball
 * is the caught ball's path without underscores and mode is battle while the Pokémon battles. Cobblemon only does this for a Pokémon
 * with an owner UUID, so NPC trainers' Pokémon get no effect at all.
 * <p>
 * Every send-out we throw (BattleAnims.Hold) plays the same effect here as its ball opens, at our ball's position and with the ball's
 * own effect ids. mixin.SendOutFxMixin skips Cobblemon's particles for it (its sounds still play), so it is never doubled. An NPC
 * trainer's send-out that goes ahead unthrown on this client gets the same effect when Cobblemon's own ball opens. Cobblemon has no
 * shiny send-out particles, only the shiny sound, which is left alone.
 */
public final class SendOutFx {
    /** Cobblemon's delays after the flash, in seconds: the sparks (afterOnClient 0.01667) and the sparkle 0.4 s after them. */
    static final double SPARKS_AFTER = 0.01667, SPARKLE_AFTER = 0.4;
    /** How long after ours Cobblemon's effect for the same Pokémon is still skipped (s), and how long an unthrown NPC send-out is
     *  watched for its ball to open. */
    static final double OURS_FOR = 3.0, WATCH_FOR = 3.0;
    /** The earliest an opening counts after the send-out is handed to Cobblemon (s); its ball flies for POKEBALL_AIR_TIME, 0.5 s. */
    static final double OPEN_EARLIEST = 0.25;

    private record Later(double at, ResourceLocation id, Vec3 pos) {
    }

    private static final List<Later> LATER = new ArrayList<>();
    private static final Map<PokemonEntity, Double> PLAYED = new WeakHashMap<>();
    private static final Map<PokemonEntity, Double> WATCH = new WeakHashMap<>();

    private SendOutFx() {
    }

    /** Called by mixin.SendOutFxMixin from Cobblemon's ball-open lambda. True when this send-out's effect is ours (a send-out we hold
     *  or throw, or one we played an effect for in the last OURS_FOR seconds), so Cobblemon spawns none. */
    public static boolean ours(PokemonClientDelegate d) {
        PokemonEntity e;
        try {
            e = d.getCurrentEntity();
        } catch (RuntimeException notYet) {
            return false;
        }
        if (BattleAnims.holding(e)) return true;
        Double at = PLAYED.get(e);
        return at != null && BattleAnims.now() - at < OURS_FOR;
    }

    /** Cobblemon's id for one of the ball's send-out effects: cobblemon:&lt;ball&gt;/&lt;mode&gt;/&lt;part&gt; (mode null: cobblemon:&lt;ball&gt;/&lt;part&gt;). */
    static ResourceLocation id(String ball, String mode, String part) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", mode == null ? ball + "/" + part : ball + "/" + mode + "/" + part);
    }

    /** The caught ball's name as used in Cobblemon's effect ids (poke_ball becomes pokeball). */
    static String ballName(PokemonEntity mon) {
        try {
            return mon.getPokemon().getCaughtBall().getName().getPath().toLowerCase(Locale.ROOT).replace("_", "");
        } catch (RuntimeException e) {
            return "pokeball";
        }
    }

    private static String name(PokemonEntity mon) {
        try {
            return mon.getPokemon().getSpecies().getName() + " (" + mon.getId() + ")";
        } catch (RuntimeException e) {
            return "Pokemon " + mon.getId();
        }
    }

    /** Plays the send-out effect for this Pokémon now at the ball's centre where it opens; how says what opened it, for the log. */
    static void play(PokemonEntity mon, Vec3 at, String how) {
        if (mon.isRemoved() || !mon.level().isClientSide()) return;
        double now = BattleAnims.now();
        PLAYED.put(mon, now);
        WATCH.remove(mon);
        String mode = mon.isBattling() ? "battle" : "casual", ball = ballName(mon), used = ball;
        if (BedrockParticleOptionsRepository.INSTANCE.getEffect(id(ball, mode, "sendflash")) == null) used = "pokeball";
        ResourceLocation flash = id(used, mode, "sendflash");
        boolean shown = spawn(flash, at);
        LATER.add(new Later(now + SPARKS_AFTER, id(used, mode, "ballsparks"), at));
        LATER.add(new Later(now + SPARKS_AFTER, id(used, mode, "ballsendsparkle"), at));
        LATER.add(new Later(now + SPARKS_AFTER + SPARKLE_AFTER, id(used, null, "ballsparkle"), at));
        boolean npc = mon.getOwnerUUID() == null, shiny = mon.getPokemon().getShiny();
        RaidDenPlus.LOGGER.debug("Send-out effect {} at {} {} {} {} ({}; then ballsparks and ballsendsparkle, ballsparkle {} s later{}{}; {}{})",
                flash, name(mon), String.format(Locale.ROOT, "%.2f", at.x), String.format(Locale.ROOT, "%.2f", at.y), String.format(Locale.ROOT, "%.2f", at.z),
                how, String.format(Locale.ROOT, "%.2f", SPARKS_AFTER + SPARKLE_AFTER),
                used.equals(ball) ? "" : "; Cobblemon has no effect for the " + ball + ": the Poke Ball's",
                shown ? "" : "; NOT FOUND in Cobblemon's effects",
                npc ? "Cobblemon plays none for an NPC trainer's Pokemon" : "in place of Cobblemon's own",
                shiny ? (npc ? "; shiny: Cobblemon's wild shiny ring as it's shown" : "; shiny: Cobblemon's shiny send-out sound") : "");
    }

    /** Watches an NPC trainer's send-out that goes ahead unthrown on this client, so tick plays the effect when Cobblemon's ball
     *  opens. */
    static void watch(PokemonEntity mon) {
        if (mon.getOwnerUUID() == null) WATCH.put(mon, BattleAnims.now());
    }

    /** Each tick and frame (BattleAnims.update): spawns the delayed parts of the effects and checks watched send-outs for opening. */
    static void tick(double now) {
        if (!LATER.isEmpty()) {
            for (Iterator<Later> it = LATER.iterator(); it.hasNext(); ) {
                Later l = it.next();
                if (now < l.at()) continue;
                it.remove();
                spawn(l.id(), l.pos());
            }
        }
        if (WATCH.isEmpty()) return;
        for (Map.Entry<PokemonEntity, Double> en : new ArrayList<>(WATCH.entrySet())) {
            PokemonEntity mon = en.getKey();
            double since = now - en.getValue();
            if (mon.isRemoved() || since > WATCH_FOR) {
                WATCH.remove(mon);
                continue;
            }
            if (since < OPEN_EARLIEST || !(mon.getDelegate() instanceof PokemonClientDelegate d) || !d.getBallDone()) continue;
            Vec3 at = d.getSendOutPosition() != null && d.getSendOutOffset() != null ? d.getSendOutPosition().add(d.getSendOutOffset()) : mon.position();
            play(mon, at, String.format(Locale.ROOT, "Cobblemon's own ball opened %.2f s after the send-out went on unthrown here", since));
        }
    }

    static void clear() {
        LATER.clear();
        PLAYED.clear();
        WATCH.clear();
    }

    /** Spawns one of Cobblemon's particle effects (by id, such as cobblemon:capturestar) at a position in this client's level. Returns
     *  false when Cobblemon has no such effect. Used by compat.MaxCatchClient for the capture success at the Max raid ball. */
    public static boolean effect(ResourceLocation id, Vec3 at) {
        return spawn(id, at);
    }

    /** Spawns one of Cobblemon's effects at a position through Cobblemon's own handler for its spawn-particle packet, as Cobblemon spawns
     *  its send-out ones (no entity). */
    private static boolean spawn(ResourceLocation id, Vec3 at) {
        if (BedrockParticleOptionsRepository.INSTANCE.getEffect(id) == null) return false;
        try {
            SpawnSnowstormParticleHandler.INSTANCE.handle(new SpawnSnowstormParticlePacket(id, at), Minecraft.getInstance());
        } catch (RuntimeException e) {
            RaidDenPlus.LOGGER.warn("Couldn't spawn the particle effect {}: {}", id, e.toString());
            return false;
        }
        return true;
    }
}
