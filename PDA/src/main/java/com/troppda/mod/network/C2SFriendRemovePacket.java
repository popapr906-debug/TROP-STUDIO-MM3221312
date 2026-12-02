package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: удалить игрока из друзей (по нику). */
public record C2SFriendRemovePacket(String name) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(name, 16);
    }

    public static C2SFriendRemovePacket decode(FriendlyByteBuf buf) {
        return new C2SFriendRemovePacket(buf.readUtf(16));
    }
}
