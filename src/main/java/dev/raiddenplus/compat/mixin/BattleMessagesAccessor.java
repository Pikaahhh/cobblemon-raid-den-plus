package dev.raiddenplus.compat.mixin;

import com.cobblemon.mod.common.client.battle.ClientBattleMessageQueue;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The lines a client battle has had, for RaidKeptBattle. */
@Mixin(value = ClientBattleMessageQueue.class, remap = false)
public interface BattleMessagesAccessor {
    @Accessor("messages")
    List<FormattedCharSequence> raid_den_plus$messages();
}
