package dev.raiddenplus.megafight;

import net.minecraft.client.KeyMapping;

import java.util.Arrays;

public final class MegaFightKeys {
    public static final int LOCK = 4;
    public static final int DODGE = 5;
    public static final int SWITCH = 6;
    public static final int MEGA = 7;
    public static final int ITEMS = 8;
    public static final int NEXT_POKEMON = 9;
    public static final int PREVIOUS_POKEMON = 10;
    public static KeyMapping[] keys = new KeyMapping[0];

    private MegaFightKeys() {}

    public static boolean isMegaFightKey(KeyMapping mapping) { return Arrays.asList(keys).contains(mapping); }
}
