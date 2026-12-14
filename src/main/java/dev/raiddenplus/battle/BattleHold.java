package dev.raiddenplus.battle;

import dev.raiddenplus.RaidDenPlus;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Holds a player still for a battle. lock takes their walking speed and jump strength to nothing with a transient modifier (LOCK, which
 * their client sees too; a relog clears it), and unlock gives them back. A locked player can't jump, isn't pushed by entities,
 * explosions or water and takes no knockback (JumpLockMixin, BattlePushMixin, BattlePlayerMixin), and keeps their own FOV
 * (BattleFovMixin). The raids hold each player on their spot this way for the whole raid (compat.SvRaidIntro, SvRaidTimer, SvRaidWin).
 */
public final class BattleHold {
    public static final ResourceLocation LOCK = RaidDenPlus.id("battle_hold");
    private static final List<Holder<Attribute>> HELD = List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH);

    private BattleHold() {
    }

    /** A player held for a battle (lock's modifier on their speed, which their client has too). */
    public static boolean locked(Entity entity) {
        if (!(entity instanceof Player player)) return false;
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(LOCK);
    }

    /** Stops walking and jumping until unlock. The modifier is transient, so a relog clears it too. */
    public static void lock(ServerPlayer player) {
        for (Holder<Attribute> attribute : HELD) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null && !instance.hasModifier(LOCK))
                instance.addOrUpdateTransientModifier(new AttributeModifier(LOCK, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        if (player.isSprinting()) player.setSprinting(false);
    }

    public static void unlock(ServerPlayer player) {
        for (Holder<Attribute> attribute : HELD) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null) instance.removeModifier(LOCK);
        }
    }
}
