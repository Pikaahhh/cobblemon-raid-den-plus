package dev.raiddenplus.megafight;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

final class TrainerStatuses {
    static final int BURN = 0;
    static final int POISON = 1;
    static final int HELD = 2;
    static final int FROZEN = 3;
    static final int CONFUSED = 4;
    static final int WEAKENED = 5;
    static final int CONTROLLED = 6;
    static final int KIND_COUNT = 7;
    static final int NO_ORDERS = 1 << HELD | 1 << FROZEN | 1 << CONTROLLED;
    static final ResourceLocation HOLD_MODIFIER = RaidDenPlus.id("megafight_held");

    private final Fighter trainer;
    static final int TRAPPED = 1 << KIND_COUNT;
    private final long[] activeUntil = new long[KIND_COUNT];
    private final double[] damage = new double[2];
    private final double[] minHp = new double[2];
    private final int[] repeatTicks = new int[2];
    private final long[] nextDamageAt = new long[2];
    double wrongMoveChance;
    double damageShare = 1;

    TrainerStatuses(Fighter trainer) { this.trainer = trainer; }
    boolean isActive(int kind, long now) { return now < activeUntil[kind]; }
    boolean isHeld(long now) { return isActive(HELD, now) || isActive(FROZEN, now); }
    boolean blocksOrders(long now) { return (getFlags(now) & NO_ORDERS) != 0; }
    void end(int kind, long now) { activeUntil[kind] = Math.min(activeUntil[kind], now); }
    boolean blocksHealing(long now) { return isActive(BURN, now) || isActive(POISON, now); }

    int getFlags(long now) {
        int flags = 0;
        for (int i = 0; i < KIND_COUNT; i++) if (isActive(i, now)) flags |= 1 << i;
        return flags;
    }

    void addDamageOverTime(int kind, long now, int ticks, double damagePerHit, int everyTicks, double lowestHp) {
        if (!isActive(kind, now)) nextDamageAt[kind] = now + everyTicks;
        activeUntil[kind] = now + ticks;
        damage[kind] = damagePerHit;
        repeatTicks[kind] = everyTicks;
        minHp[kind] = lowestHp;
    }

    void hold(int kind, @Nullable ServerPlayer player, long now, int ticks) {
        activeUntil[kind] = Math.max(activeUntil[kind], now + ticks);
        setHeld(player, true);
    }

    void confuse(long now, int ticks, double chance) {
        activeUntil[CONFUSED] = now + ticks;
        wrongMoveChance = chance;
    }

    void weaken(long now, int ticks, double shareLeft) {
        activeUntil[WEAKENED] = now + ticks;
        damageShare = shareLeft;
    }

    void control(long now, int ticks) { activeUntil[CONTROLLED] = now + ticks; }
    double getDamageShare(long now) {
        return isActive(WEAKENED, now) ? damageShare : 1;
    }

    double tick(@Nullable ServerPlayer player, long now) {
        if ((activeUntil[HELD] > 0 || activeUntil[FROZEN] > 0) && !isHeld(now)) {
            activeUntil[HELD] = activeUntil[FROZEN] = 0;
            setHeld(player, false);
        }
        double totalDamage = 0;
        for (int kind = BURN; kind <= POISON; kind++) {
            if (!isActive(kind, now) && now != activeUntil[kind] || activeUntil[kind] == 0 || now < nextDamageAt[kind]) continue;
            nextDamageAt[kind] = now + repeatTicks[kind];
            totalDamage += Math.min(damage[kind], Math.max(0, trainer.trainerHp - totalDamage - minHp[kind]));
        }
        return totalDamage;
    }

    void clear(@Nullable ServerPlayer player) {
        Arrays.fill(activeUntil, 0);
        setHeld(player, false);
    }

    private static void setHeld(@Nullable ServerPlayer player, boolean hold) {
        if (player == null) return;
        for (var heldAttribute : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
            AttributeInstance attribute = player.getAttribute(heldAttribute);
            if (attribute == null) continue;
            if (hold) {
                attribute.addOrUpdateTransientModifier(new AttributeModifier(HOLD_MODIFIER, -1,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            } else {
                attribute.removeModifier(HOLD_MODIFIER);
            }
        }
    }

    static boolean isHeld(Player player) {
        AttributeInstance attribute = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return attribute != null && attribute.hasModifier(HOLD_MODIFIER);
    }
}
