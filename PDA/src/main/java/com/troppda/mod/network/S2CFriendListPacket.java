package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/** Сервер -> клиент: полный список друзей (ник, описание, онлайн-статус). */
public record S2CFriendListPacket(List<Entry> friends) {

    public record Entry(String uuid, String name, String description, boolean online) { }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(friends.size());
        for (Entry e : friends) {
            buf.writeUtf(e.uuid(), 36);
            buf.writeUtf(e.name(), 16);
            buf.writeUtf(e.description(), 200);
            buf.writeBoolean(e.online());
        }
    }

    public static S2CFriendListPacket decode(FriendlyByteBuf buf) {
        int size = Math.min(buf.readVarInt(), 4096); // защита от мусорных пакетов
        List<Entry> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            list.add(new Entry(buf.readUtf(36), buf.readUtf(16), buf.readUtf(200), buf.readBoolean()));
        }
        return new S2CFriendListPacket(list);
    }
}
