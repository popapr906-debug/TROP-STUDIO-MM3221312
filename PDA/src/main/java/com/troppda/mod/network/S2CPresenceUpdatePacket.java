package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Сервер -> клиент: игрок X стал онлайн/оффлайн.
 * Шлётся ТОЛЬКО друзьям и согруппникам (PresenceTracker.broadcastPresence) —
 * остальным статус не интересен и не спамит канал.
 */
public record S2CPresenceUpdatePacket(UUID uuid, String name, boolean online) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(uuid);
        buf.writeUtf(name, 16);
        buf.writeBoolean(online);
    }

    public static S2CPresenceUpdatePacket decode(FriendlyByteBuf buf) {
        return new S2CPresenceUpdatePacket(buf.readUUID(), buf.readUtf(16), buf.readBoolean());
    }
}
