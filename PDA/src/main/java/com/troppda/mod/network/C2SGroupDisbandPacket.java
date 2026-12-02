package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: распустить группу (валидация "только лидер" — на сервере). */
public record C2SGroupDisbandPacket() {

    public void encode(FriendlyByteBuf buf) { }

    public static C2SGroupDisbandPacket decode(FriendlyByteBuf buf) {
        return new C2SGroupDisbandPacket();
    }
}
