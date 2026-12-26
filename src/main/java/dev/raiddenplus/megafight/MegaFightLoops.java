package dev.raiddenplus.megafight;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/** The boss's looping sounds on this client, from the fight's state. */
final class MegaFightLoops {
    static final float AURA_VOLUME = 1.6f;
    static final float STUN_VOLUME = 1.8f;
    static final int FADE_TICKS = 10;

    private static @Nullable Loop playing;
    private static @Nullable SoundEvent current;

    private MegaFightLoops() {
    }

    static void tick(Minecraft mc) {
        MegaFightNet.State s = MegaFightClient.state;
        Entity boss = !s.active() || mc.level == null || s.boss() < 0 ? null : mc.level.getEntity(s.boss());
        SoundEvent want = boss == null || !boss.isAlive() ? null
                : s.bossStunned() ? MegaFightSounds.LOOP_STUN
                        : s.bossPhase() > 0 ? MegaFightSounds.LOOP_AURA_HEATED : MegaFightSounds.LOOP_AURA;
        if (want == current && (playing == null || !playing.isStopped())) return;
        if (playing != null) playing.fadeOut();
        playing = null;
        current = want;
        if (want == null) return;
        playing = new Loop(want, boss, want == MegaFightSounds.LOOP_STUN ? STUN_VOLUME : AURA_VOLUME);
        mc.getSoundManager().play(playing);
    }

    static void clear() {
        if (playing != null) playing.fadeOut();
        playing = null;
        current = null;
    }

    private static final class Loop extends AbstractTickableSoundInstance {
        private final Entity entity;
        private final float full;
        private int age;
        private int fadingFrom = -1;

        Loop(SoundEvent sound, Entity entity, float full) {
            super(sound, SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
            this.entity = entity;
            this.full = full;
            this.looping = true;
            this.delay = 0;
            this.volume = 0.01f;
            this.attenuation = SoundInstance.Attenuation.LINEAR;
            this.x = entity.getX();
            this.y = entity.getY() + entity.getBbHeight() * 0.5;
            this.z = entity.getZ();
        }

        void fadeOut() {
            if (fadingFrom < 0) fadingFrom = age;
        }

        @Override
        public void tick() {
            age++;
            if (entity.isRemoved()) {
                stop();
                return;
            }
            x = entity.getX();
            y = entity.getY() + entity.getBbHeight() * 0.5;
            z = entity.getZ();
            float in = Math.min(1f, age / (float) FADE_TICKS);
            float out = fadingFrom < 0 ? 1f : 1f - (age - fadingFrom) / (float) FADE_TICKS;
            if (out <= 0) {
                stop();
                return;
            }
            volume = Math.max(0.01f, full * in * out);
        }
    }
}
