package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: создать группу (отправитель становится лидером). */
public record C2SGroupCreatePacket() {

    public void encode(FriendlyByteBuf buf) { /* полей нет */ }

    public static C2SGroupCreatePacket decode(FriendlyByteBuf buf) {
        return new C2SGroupCreatePacket();
    }
}
