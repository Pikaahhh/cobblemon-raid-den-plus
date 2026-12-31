package dev.raiddenplus.battle;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;

import java.util.List;

public final class BattleHold {
    private static final ResourceLocation LOCK_ID = RaidDenPlus.id("battle_hold");
    private static final List<Holder<Attribute>> LOCKED_ATTRIBUTES = List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH);

    public static boolean isLocked(Entity entity) {
        if (!(entity instanceof Player player)) return false;
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(LOCK_ID);
    }

    public static void lock(ServerPlayer player) {
        for (Holder<Attribute> attribute : LOCKED_ATTRIBUTES) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null && !instance.hasModifier(LOCK_ID)) {
                instance.addOrUpdateTransientModifier(new AttributeModifier(LOCK_ID, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
        if (player.isSprinting()) player.setSprinting(false);
    }

    public static void unlock(ServerPlayer player) {
        for (Holder<Attribute> attribute : LOCKED_ATTRIBUTES) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null) instance.removeModifier(LOCK_ID);
        }
    }
}
