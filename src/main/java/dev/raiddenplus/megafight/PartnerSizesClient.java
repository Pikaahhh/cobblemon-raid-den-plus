package dev.raiddenplus.megafight;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import dev.raiddenplus.PacketsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

final class PartnerSizesClient {
    private static final int MIN_AGE_TICKS = 30;
    private static final int MAX_WAIT_TICKS = 100;
    private static final double MAX_STILL_SPEED = 0.02;
    private static final double RANGE = 48;
    private static final Set<String> SENT_FORMS = new HashSet<>();

    private PartnerSizesClient() {}

    static void clear() { SENT_FORMS.clear(); }

    static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;

        for (PokemonEntity entity : getNearbyPokemon(mc)) {
            boolean isMoving = entity.tickCount < MAX_WAIT_TICKS
                    && Math.hypot(entity.getX() - entity.xo, entity.getZ() - entity.zo) > MAX_STILL_SPEED;
            if (entity.tickCount < MIN_AGE_TICKS || entity.getBeamMode() != 0 || isMoving
                    || !SENT_FORMS.add(entity.getId() + "/" + entity.getPokemon().getForm().getName())) {
                continue;
            }
            if (!PartnerPlace.isKnown(entity)) {
                double[] extents = MegaEntranceClient.measureExtents(entity, entity.yBodyRot);
                if (extents == null) continue;
                PartnerPlace.saveSize(entity, extents[0], extents[1], extents[2], extents[3]);
            }
            PartnerPlace.Size size = PartnerPlace.getSize(entity);
            if (PacketsClient.canSend(PartnerSizes.DrawnSizePacket.TYPE)) {
                PacketDistributor.sendToServer(new PartnerSizes.DrawnSizePacket(entity.getId(), (float) size.front(), (float) size.back(),
                        (float) size.side(), (float) size.height()));
            }
        }
    }

    static List<PokemonEntity> getNearbyPokemon(Minecraft mc) {
        List<PokemonEntity> nearby = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof PokemonEntity entity && !entity.isRemoved() && entity.distanceToSqr(mc.player) < RANGE * RANGE) {
                nearby.add(entity);
            }
        }
        return nearby;
    }

    private static float getBodyYaw(PokemonEntity entity, float partialTick) {
        return Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
    }

    static double getCameraRoom(Vec3 from, Vec3 direction, double maxDistance, float partialTick) {
        double room = maxDistance;
        double minRoom = Math.min(maxDistance, MegaFightCamera.MIN_PULL_DISTANCE);
        PokemonEntity boss = MegaFightClient.getBoss();
        for (PokemonEntity entity : getNearbyPokemon(Minecraft.getInstance())) {
            PartnerPlace.Size size = PartnerPlace.getSize(entity);
            if (entity != boss && !size.isLarge() || entity.getBeamMode() != 0) continue;
            double distance = maxDistance * PartnerPlace.findIntersection(from, from.add(direction.scale(maxDistance)),
                    entity.getPosition(partialTick), getBodyYaw(entity, partialTick), size.withoutLimbs());
            if (distance > 0 && distance < maxDistance && distance - MegaFightCamera.PULL_MARGIN < room) {
                room = Math.max(minRoom, distance - MegaFightCamera.PULL_MARGIN);
            }
        }
        return room;
    }

    static double getHiddenAmount(Vec3 camera, PokemonEntity boss, float partialTick) {
        double mostHidden = 0;
        for (PokemonEntity entity : getNearbyPokemon(Minecraft.getInstance())) {
            PartnerPlace.Size size = PartnerPlace.getSize(entity);
            if (entity == boss || !size.isLarge() || entity.getBeamMode() != 0) continue;
            mostHidden = Math.max(mostHidden, PartnerPlace.getHiddenAmount(camera, boss.getPosition(partialTick), PartnerPlace.getSize(boss),
                    entity.getPosition(partialTick), getBodyYaw(entity, partialTick), size));
        }
        return mostHidden;
    }
}
