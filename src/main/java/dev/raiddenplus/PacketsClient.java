package dev.raiddenplus;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The client side of {@link Packets}. */
public final class PacketsClient {
    private PacketsClient() {
    }

    /** Whether the server accepts the payload. False without the mod. */
    public static boolean canSend(CustomPacketPayload.Type<?> type) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(type);
    }
}
