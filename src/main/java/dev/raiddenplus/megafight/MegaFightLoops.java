package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

final class MegaFightLoops {
    private static @Nullable Loop currentLoop;
    private static @Nullable SoundEvent currentSound;

    private MegaFightLoops() {}

    static void tick(Minecraft mc) {
        MegaFightNet.State state = MegaFightClient.state;
        Entity boss;
        if (!state.active() || mc.level == null || state.boss().entity() < 0) boss = null;
        else boss = mc.level.getEntity(state.boss().entity());
        SoundEvent wantedSound = null;
        if (boss != null && boss.isAlive()) {
            if (state.boss().stunned()) wantedSound = MegaFightSounds.LOOP_STUN;
            else if (state.boss().phase() > 0) wantedSound = MegaFightSounds.LOOP_AURA_HEATED;
            else wantedSound = MegaFightSounds.LOOP_AURA;
        }

        if (wantedSound == currentSound && (currentLoop == null || !currentLoop.isStopped())) return;
        clear();
        currentSound = wantedSound;
        if (wantedSound == null) return;
        currentLoop = new Loop(wantedSound, boss, wantedSound == MegaFightSounds.LOOP_STUN ? 1.8f : 1.6f);
        mc.getSoundManager().play(currentLoop);
    }

    static void clear() {
        if (currentLoop != null) currentLoop.fadeOut();
        currentLoop = null;
        currentSound = null;
    }

    private static final class Loop extends AbstractTickableSoundInstance {
        private static final float FADE_TICKS = 10;
        private final Entity entity;
        private final float fullVolume;
        private int ticks;
        private int fadeStartTick = -1;

        Loop(SoundEvent sound, Entity entity, float fullVolume) {
            super(sound, SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
            this.entity = entity;
            this.fullVolume = fullVolume;
            looping = true;
            volume = 0.01f; // The game doesn't start the sound at all if it's 0
            followEntity();
        }

        private void followEntity() {
            x = entity.getX();
            y = entity.getY() + entity.getBbHeight() * 0.5;
            z = entity.getZ();
        }

        void fadeOut() { if (fadeStartTick < 0) fadeStartTick = ticks; }

        @Override
        public void tick() {
            ticks++;
            float fadeOut = 1f;
            if (fadeStartTick >= 0) fadeOut = 1f - (ticks - fadeStartTick) / FADE_TICKS;
            if (entity.isRemoved() || fadeOut <= 0) {
                stop();
                return;
            }
            followEntity();
            volume = Math.max(0.01f, fullVolume * Math.min(1f, ticks / FADE_TICKS) * fadeOut);
        }
    }
}
