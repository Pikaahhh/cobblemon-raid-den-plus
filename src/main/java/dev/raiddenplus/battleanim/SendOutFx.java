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

/** Plays a send-out's particle effect when our ball opens. */
public final class SendOutFx {
    static final double SPARKS_AFTER = 0.01667;
    static final double SPARKLE_AFTER = 0.4;
    static final double OURS_FOR = 3.0;
    static final double WATCH_FOR = 3.0;
    static final double OPEN_EARLIEST = 0.25;

    private record Later(double at, ResourceLocation id, Vec3 pos) {
    }

    private static final List<Later> LATER = new ArrayList<>();
    private static final Map<PokemonEntity, Double> PLAYED = new WeakHashMap<>();
    private static final Map<PokemonEntity, Double> WATCH = new WeakHashMap<>();

    private SendOutFx() {
    }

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

    static ResourceLocation id(String ball, String mode, String part) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", mode == null ? ball + "/" + part : ball + "/" + mode + "/" + part);
    }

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

    static void play(PokemonEntity mon, Vec3 at, String how) {
        if (mon.isRemoved() || !mon.level().isClientSide()) return;
        double now = BattleAnims.now();
        PLAYED.put(mon, now);
        WATCH.remove(mon);
        String mode = mon.isBattling() ? "battle" : "casual";
        String ball = ballName(mon);
        String used = ball;
        if (BedrockParticleOptionsRepository.INSTANCE.getEffect(id(ball, mode, "sendflash")) == null) used = "pokeball";
        ResourceLocation flash = id(used, mode, "sendflash");
        boolean shown = spawn(flash, at);
        LATER.add(new Later(now + SPARKS_AFTER, id(used, mode, "ballsparks"), at));
        LATER.add(new Later(now + SPARKS_AFTER, id(used, mode, "ballsendsparkle"), at));
        LATER.add(new Later(now + SPARKS_AFTER + SPARKLE_AFTER, id(used, null, "ballsparkle"), at));
        boolean npc = mon.getOwnerUUID() == null;
        boolean shiny = mon.getPokemon().getShiny();
        RaidDenPlus.LOGGER.debug(
                "Send-out effect {} at {} {} {} {} ({}; then ballsparks and ballsendsparkle, ballsparkle {} s later{}{}; {}{})", flash,
                name(mon), String.format(Locale.ROOT, "%.2f", at.x), String.format(Locale.ROOT, "%.2f", at.y),
                String.format(Locale.ROOT, "%.2f", at.z), how, String.format(Locale.ROOT, "%.2f", SPARKS_AFTER + SPARKLE_AFTER),
                used.equals(ball) ? "" : "; Cobblemon has no effect for the " + ball + ": the Poke Ball's",
                shown ? "" : "; NOT FOUND in Cobblemon's effects",
                npc ? "Cobblemon plays none for an NPC trainer's Pokemon" : "in place of Cobblemon's own",
                shiny ? (npc ? "; shiny: Cobblemon's wild shiny ring as it's shown" : "; shiny: Cobblemon's shiny send-out sound") : "");
    }

    static void watch(PokemonEntity mon) {
        if (mon.getOwnerUUID() == null) WATCH.put(mon, BattleAnims.now());
    }

    static void tick(double now) {
        if (!LATER.isEmpty()) {
            for (Iterator<Later> it = LATER.iterator(); it.hasNext();) {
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
            Vec3 at = d.getSendOutPosition() != null && d.getSendOutOffset() != null ? d.getSendOutPosition().add(d.getSendOutOffset())
                    : mon.position();
            play(mon, at, String.format(Locale.ROOT, "Cobblemon's own ball opened %.2f s after the send-out went on unthrown here", since));
        }
    }

    static void clear() {
        LATER.clear();
        PLAYED.clear();
        WATCH.clear();
    }

    public static boolean effect(ResourceLocation id, Vec3 at) {
        return spawn(id, at);
    }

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
