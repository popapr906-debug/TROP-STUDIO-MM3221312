package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: выйти из группы. Выход лидера трактуется как роспуск. */
public record C2SGroupLeavePacket() {

    public void encode(FriendlyByteBuf buf) { }

    public static C2SGroupLeavePacket decode(FriendlyByteBuf buf) {
        return new C2SGroupLeavePacket();
    }
}
