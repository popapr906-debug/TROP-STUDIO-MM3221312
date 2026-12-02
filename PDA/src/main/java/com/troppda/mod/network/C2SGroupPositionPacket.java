package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

/**
 * Клиент -> сервер: текущая позиция (отправляется раз в секунду,
 * только пока игрок в группе — см. ClientProxy).
 * Сервер ретранслирует позиции участникам через S2CGroupPositionsPacket,
 * клиенты рисуют маркеры на Xaero-картах. В БД позиции НЕ пишутся.
 */
public record C2SGroupPositionPacket(int x, int y, int z) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(x);
        buf.writeVarInt(y);
        buf.writeVarInt(z);
    }

    public static C2SGroupPositionPacket decode(FriendlyByteBuf buf) {
        return new C2SGroupPositionPacket(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }
}
