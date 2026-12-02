package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: отклонить pending-приглашение. */
public record C2SGroupDeclinePacket() {

    public void encode(FriendlyByteBuf buf) { }

    public static C2SGroupDeclinePacket decode(FriendlyByteBuf buf) {
        return new C2SGroupDeclinePacket();
    }
}
