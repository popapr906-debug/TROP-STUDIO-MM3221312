package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: сохранить новое описание профиля. */
public record C2SProfileUpdatePacket(String description) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(description, 200);
    }

    public static C2SProfileUpdatePacket decode(FriendlyByteBuf buf) {
        return new C2SProfileUpdatePacket(buf.readUtf(200));
    }
}
