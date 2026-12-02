package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** Сервер -> клиент: профиль владельца ПДА. */
public record S2CProfileSyncPacket(UUID uuid, String name, String description) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(uuid);
        buf.writeUtf(name, 16);
        buf.writeUtf(description, 200);
    }

    public static S2CProfileSyncPacket decode(FriendlyByteBuf buf) {
        return new S2CProfileSyncPacket(buf.readUUID(), buf.readUtf(16), buf.readUtf(200));
    }
}
