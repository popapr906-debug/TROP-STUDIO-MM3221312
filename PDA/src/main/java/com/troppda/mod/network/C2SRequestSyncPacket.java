package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: пришлите всё заново (профиль, друзья, группа). */
public record C2SRequestSyncPacket() {

    public void encode(FriendlyByteBuf buf) { }

    public static C2SRequestSyncPacket decode(FriendlyByteBuf buf) {
        return new C2SRequestSyncPacket();
    }
}
