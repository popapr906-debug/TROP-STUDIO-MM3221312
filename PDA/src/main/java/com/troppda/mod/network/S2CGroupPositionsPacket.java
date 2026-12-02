package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Сервер -> клиент: свежие позиции участников группы.
 * Клиент складывает их в ClientDataCache.POSITIONS и обновляет
 * маркеры Xaero's Minimap / World Map (XaeroIntegration).
 */
public record S2CGroupPositionsPacket(List<Pos> positions) {

    public record Pos(UUID uuid, int x, int y, int z) { }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(positions.size());
        for (Pos p : positions) {
            buf.writeUUID(p.uuid());
            buf.writeVarInt(p.x());
            buf.writeVarInt(p.y());
            buf.writeVarInt(p.z());
        }
    }

    public static S2CGroupPositionsPacket decode(FriendlyByteBuf buf) {
        int size = Math.min(buf.readVarInt(), 3);
        List<Pos> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(new Pos(buf.readUUID(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
        }
        return new S2CGroupPositionsPacket(list);
    }
}
