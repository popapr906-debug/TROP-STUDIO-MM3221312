package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: добавить игрока в друзья (по нику). */
public record C2SFriendAddPacket(String name) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(name, 16);
    }

    public static C2SFriendAddPacket decode(FriendlyByteBuf buf) {
        return new C2SFriendAddPacket(buf.readUtf(16));
    }
}
