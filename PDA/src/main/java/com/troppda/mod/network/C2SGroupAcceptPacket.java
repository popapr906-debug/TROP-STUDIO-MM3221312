package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: принять pending-приглашение (сервер сам знает, какое). */
public record C2SGroupAcceptPacket() {

    public void encode(FriendlyByteBuf buf) { }

    public static C2SGroupAcceptPacket decode(FriendlyByteBuf buf) {
        return new C2SGroupAcceptPacket();
    }
}
