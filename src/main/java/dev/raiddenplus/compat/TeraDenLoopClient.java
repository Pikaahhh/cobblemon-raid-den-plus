package dev.raiddenplus.compat;

import dev.raiddenplus.LeftWorld;
import dev.raiddenplus.RaidDenPlus;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.*;

public final class TeraDenLoopClient {
    private static final float AUDIBLE_RANGE = 12f;
    private static final double START_RANGE = AUDIBLE_RANGE + 2;
    private static final double STOP_RANGE = AUDIBLE_RANGE + 6;
    private static final SoundEvent LOOP_SOUND = SoundEvent.createFixedRangeEvent(RaidDenPlus.id("sv_raid.tera_den_loop"), AUDIBLE_RANGE);
    private static final Set<BlockPos> DENS = new HashSet<>();
    private static final Map<BlockPos, Loop> LOOPS = new HashMap<>();
    private static ResourceLocation dimension;

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(TeraDenLoop.Dens.TYPE, (payload, context) -> {
            DENS.clear();
            DENS.addAll(payload.dens());
            dimension = payload.dimension();
        });
        LeftWorld.onLeave(() -> {
            DENS.clear();
            dimension = null;
        });
        ClientTickEvents.END_CLIENT_TICK.register(TeraDenLoopClient::tick);
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            LOOPS.clear();
            return;
        }
        // The game can drop a sound without telling us so this starts it again after 2 seconds
        LOOPS.values().removeIf(loop -> loop.isStopped() || ++loop.ticksPlayed > 40 && !mc.getSoundManager().isActive(loop)
                && loop.stopLoop());
        for (BlockPos pos : DENS) {
            if (LOOPS.containsKey(pos) || !shouldLoop(pos) || pos.distToCenterSqr(mc.player.position()) > START_RANGE * START_RANGE) {
                continue;
            }
            Loop loop = new Loop(pos.immutable());
            LOOPS.put(loop.den, loop);
            mc.getSoundManager().play(loop);
        }
    }

    private static boolean shouldLoop(BlockPos pos) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.dimension().location().equals(dimension) && DENS.contains(pos);
    }

    private static final class Loop extends AbstractTickableSoundInstance {
        final BlockPos den;
        int ticksPlayed;

        Loop(BlockPos den) {
            super(LOOP_SOUND, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.den = den;
            looping = true;
            volume = 0.5f;
            x = den.getX() + 0.5;
            y = den.getY() + 0.5;
            z = den.getZ() + 0.5;
        }

        @Override
        public void tick() {
            var player = Minecraft.getInstance().player;
            if (player == null || !shouldLoop(den) || den.distToCenterSqr(player.position()) > STOP_RANGE * STOP_RANGE) stop();
        }

        boolean stopLoop() {
            stop();
            return true;
        }
    }
}
