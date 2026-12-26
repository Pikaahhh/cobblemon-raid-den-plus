package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.PacketsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Tells the server how large this player's Pokémon are drawn. */
final class PartnerSizesClient {
    private static final int OUT = 30;
    private static final int LATEST = 100;
    private static final double STILL = 0.02;
    private static final double NEAR = 48;

    private static final Set<String> TOLD = new HashSet<>();

    private PartnerSizesClient() {
    }

    static void clear() {
        TOLD.clear();
    }

    static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        for (PokemonEntity e : near(mc)) {
            String key = e.getId() + "/" + e.getPokemon().getForm().getName();
            if (e.tickCount < OUT || e.getBeamMode() != 0 || e.tickCount < LATEST && Math.hypot(e.getX() - e.xo, e.getZ() - e.zo) > STILL
                    || !TOLD.add(key))
                continue;
            if (!PartnerPlace.known(e)) {
                double[] d = MegaEntranceClient.extents(e, e.yBodyRot);
                if (d == null) continue;
                PartnerPlace.learn(e, d[0], d[1], d[2], d[3]);
            }
            PartnerPlace.Size s = PartnerPlace.size(e);
            if (PacketsClient.canSend(PartnerSizes.Drawn.TYPE)) {
                PacketDistributor.sendToServer(
                        new PartnerSizes.Drawn(e.getId(), (float) s.front(), (float) s.back(), (float) s.side(), (float) s.high()));
            }
        }
    }

    static List<PokemonEntity> near(Minecraft mc) {
        List<PokemonEntity> out = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof PokemonEntity p && !p.isRemoved() && p.distanceToSqr(mc.player) < NEAR * NEAR) out.add(p);
        }
        return out;
    }

    static double room(Vec3 from, Vec3 way, double far, float partial) {
        double room = far;
        PokemonEntity boss = MegaFightClient.boss();
        for (PokemonEntity e : near(Minecraft.getInstance())) {
            if (e != boss && !PartnerPlace.size(e).large() || e.getBeamMode() != 0) continue;
            Vec3 at = e.getPosition(partial);
            double t = far * PartnerPlace.meets(from, from.add(way.scale(far)), at, Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot),
                    PartnerPlace.size(e).core());
            if (t > 0 && t < far && t - MegaFightCamera.PULL_OFF < room)
                room = Math.max(Math.min(far, MegaFightCamera.PULL_LEAST), t - MegaFightCamera.PULL_OFF);
        }
        return room;
    }

    static double hidden(Vec3 camera, PokemonEntity boss, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 at = boss.getPosition(partial);
        PartnerPlace.Size size = PartnerPlace.size(boss);
        double most = 0;
        for (PokemonEntity e : near(mc)) {
            PartnerPlace.Size s = PartnerPlace.size(e);
            if (e == boss || !s.large() || e.getBeamMode() != 0) continue;
            most = Math.max(most,
                    PartnerPlace.hides(camera, at, size, e.getPosition(partial), Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), s));
        }
        return most;
    }
}
