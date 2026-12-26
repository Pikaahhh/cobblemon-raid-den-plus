package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/** What a boss's own acts leave a trainer with for a while. */
final class TrainerAils {
    static final int BURN = 0;
    static final int POISON = 1;
    static final int HELD = 2;
    static final int FROZEN = 3;
    static final int CONFUSED = 4;
    static final int WEAKENED = 5;
    static final int CONTROLLED = 6;
    static final int KINDS = 7;
    static final int NO_ORDERS = 1 << HELD | 1 << FROZEN | 1 << CONTROLLED;
    static final ResourceLocation HOLD = RaidDenPlus.id("megafight_held");

    private final Fighter trainer;
    private final long[] until = new long[KINDS];
    private final double[] hurts = new double[2];
    private final double[] floor = new double[2];
    private final int[] every = new int[2];
    private final long[] next = new long[2];
    double muddled;
    double share = 1;

    TrainerAils(Fighter trainer) {
        this.trainer = trainer;
    }

    boolean has(int kind, long now) {
        return now < until[kind];
    }

    boolean held(long now) {
        return has(HELD, now) || has(FROZEN, now);
    }

    boolean noOrders(long now) {
        return (bits(now) & NO_ORDERS) != 0;
    }

    void end(int kind, long now) {
        until[kind] = Math.min(until[kind], now);
    }

    boolean noHealing(long now) {
        return has(BURN, now) || has(POISON, now);
    }

    int bits(long now) {
        int out = 0;
        for (int i = 0; i < KINDS; i++) {
            if (has(i, now)) out |= 1 << i;
        }
        return out;
    }

    void dot(int kind, long now, int ticks, double damage, int each, double least) {
        if (!has(kind, now)) next[kind] = now + each;
        until[kind] = now + ticks;
        hurts[kind] = damage;
        every[kind] = each;
        floor[kind] = least;
    }

    void hold(int kind, @Nullable ServerPlayer p, long now, int ticks) {
        until[kind] = Math.max(until[kind], now + ticks);
        still(p, true);
    }

    void muddle(long now, int ticks, double chance) {
        until[CONFUSED] = now + ticks;
        muddled = chance;
    }

    void weaken(long now, int ticks, double left) {
        until[WEAKENED] = now + ticks;
        share = left;
    }

    void control(long now, int ticks) {
        until[CONTROLLED] = now + ticks;
    }

    double share(long now) {
        return has(WEAKENED, now) ? share : 1;
    }

    double tick(@Nullable ServerPlayer p, long now) {
        if (until[HELD] > 0 || until[FROZEN] > 0) {
            if (!held(now)) {
                until[HELD] = until[FROZEN] = 0;
                still(p, false);
            }
        }
        double out = 0;
        for (int k = BURN; k <= POISON; k++) {
            if (!has(k, now) && now != until[k] || until[k] == 0 || now < next[k]) continue;
            next[k] = now + every[k];
            out += Math.min(hurts[k], Math.max(0, trainer.trainerHp - out - floor[k]));
        }
        return out;
    }

    void clear(@Nullable ServerPlayer p) {
        Arrays.fill(until, 0);
        still(p, false);
    }

    private static void still(@Nullable ServerPlayer p, boolean on) {
        if (p == null) return;
        for (var what : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
            AttributeInstance a = p.getAttribute(what);
            if (a == null) continue;
            if (on) {
                a.addOrUpdateTransientModifier(new AttributeModifier(HOLD, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            } else {
                a.removeModifier(HOLD);
            }
        }
    }

    static boolean held(Player p) {
        AttributeInstance a = p.getAttribute(Attributes.MOVEMENT_SPEED);
        return a != null && a.hasModifier(HOLD);
    }
}
