package dev.raiddenplus.compat;

import dev.raiddenplus.Packets;
import dev.raiddenplus.RaidDenPlus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Scarlet's Tera den loop (sounds/sv_raid/tera_den_loop.ogg) at every active Tera den with no raid on near this player, as the
 * server sends them (TeraDenLoop). Quiet background in the Blocks slider, at the den, fading with distance; started within START
 * blocks and stopped past STOP, or when the den no longer loops (a raid on, gone out). Forgotten on leaving the server.
 */
public final class TeraDenLoopClient {
    private static final Set<BlockPos> DENS = ConcurrentHashMap.newKeySet();
    private static volatile ResourceLocation dimension;
    private static final float VOLUME = 0.5f, HEARD = 12f;
    private static final SoundEvent LOOP = SoundEvent.createFixedRangeEvent(RaidDenPlus.id("sv_raid.tera_den_loop"), HEARD);
    private static final double START = HEARD + 2, STOP = HEARD + 6;
    /** Ticks a loop may go unheard by the sound engine (dropped for a lack of channels) before it is started again. */
    private static final int LOST = 40;
    private static final Map<BlockPos, Loop> LOOPS = new HashMap<>();

    private TeraDenLoopClient() {
    }

    public static void register() {
        Packets.onClient(TeraDenLoop.Dens.TYPE, payload -> {
            DENS.clear();
            DENS.addAll(payload.dens());
            dimension = payload.dimension();
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            DENS.clear();
            dimension = null;
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> TeraDenLoopClient.tick(Minecraft.getInstance()));
    }

    /** Each looping den near this player playing its loop, once. */
    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            LOOPS.clear();
            return;
        }
        LOOPS.values().removeIf(loop -> loop.isStopped() || ++loop.age > LOST && !mc.getSoundManager().isActive(loop) && loop.lose());
        for (BlockPos pos : DENS) {
            if (LOOPS.containsKey(pos) || !loops(pos) || pos.distToCenterSqr(mc.player.position()) > START * START) continue;
            Loop loop = new Loop(pos);
            LOOPS.put(pos.immutable(), loop);
            mc.getSoundManager().play(loop);
        }
    }

    /** Whether the Tera den at this place loops now (active, no raid on, in the world this player is in). */
    private static boolean loops(BlockPos pos) {
        if (DENS.isEmpty()) return false;
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.dimension().location().equals(dimension) && DENS.contains(pos);
    }

    private static final class Loop extends AbstractTickableSoundInstance {
        private final BlockPos den;
        int age;

        Loop(BlockPos den) {
            super(LOOP, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.den = den.immutable();
            looping = true;
            delay = 0;
            volume = VOLUME;
            pitch = 1f;
            relative = false;
            attenuation = SoundInstance.Attenuation.LINEAR;
            x = den.getX() + 0.5;
            y = den.getY() + 0.5;
            z = den.getZ() + 0.5;
        }

        @Override
        public void tick() {
            var player = Minecraft.getInstance().player;
            if (player == null || !loops(den) || den.distToCenterSqr(player.position()) > STOP * STOP) stop();
        }

        /** Given up as unheard: stopped, so it can be started again. */
        boolean lose() {
            stop();
            return true;
        }
    }
}
