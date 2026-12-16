package dev.raiddenplus;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** The client's side of {@link Packets}. */
public final class PacketsClient {
    private PacketsClient() {
    }

    /** Whether the server takes this payload (it has the mod). */
    public static boolean canSend(CustomPacketPayload.Type<?> type) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(type);
    }
}
