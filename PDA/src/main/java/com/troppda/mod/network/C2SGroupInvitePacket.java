package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/** Клиент -> сервер: лидер приглашает игрока (по нику) в свою группу. */
public record C2SGroupInvitePacket(String name) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(name, 16);
    }

    public static C2SGroupInvitePacket decode(FriendlyByteBuf buf) {
        return new C2SGroupInvitePacket(buf.readUtf(16));
    }
}
