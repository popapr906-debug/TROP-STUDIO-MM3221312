package com.troppda.mod.client;

import com.google.gson.JsonObject;
import com.troppda.mod.client.xaero.XaeroIntegration;
import com.troppda.mod.network.*;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Все S2C-пакеты сходятся сюда. Логика одинаковая:
 *  1. обновить ClientDataCache;
 *  2. запушить изменение в WebView (window.troppdaPush);
 *  3. для позиций — дополнительно обновить маркеры Xaero.
 */
public final class ClientPacketHandler {

    private ClientPacketHandler() { }

    public static void onProfileSync(S2CProfileSyncPacket pkt, Supplier<NetworkEvent.Context> sup) {
        sup.get().enqueueWork(() -> {
            ClientDataCache.selfUuid = pkt.uuid().toString();
            ClientDataCache.selfName = pkt.name();
            ClientDataCache.selfDescription = pkt.description();
            JsonObject json = new JsonObject();
            json.addProperty("description", pkt.description());
            PdaBridge.push("profile", json);
        });
        sup.get().setPacketHandled(true);
    }

    public static void onFriendList(S2CFriendListPacket pkt, Supplier<NetworkEvent.Context> sup) {
        sup.get().enqueueWork(() -> {
            ClientDataCache.FRIENDS.clear();
            pkt.friends().forEach(e -> ClientDataCache.FRIENDS.add(
                    new ClientDataCache.Friend(e.uuid(), e.name(), e.description(), e.online())));
            PdaBridge.push("friends", new JsonObject()); // JS перечитает getStateJson()
        });
        sup.get().setPacketHandled(true);
    }

    public static void onGroupStatus(S2CGroupStatusPacket pkt, Supplier<NetworkEvent.Context> sup) {
        sup.get().enqueueWork(() -> {
            ClientDataCache.inGroup = pkt.inGroup();
            ClientDataCache.groupId = pkt.groupId();
            ClientDataCache.leaderUuid = pkt.leaderUuid();
            ClientDataCache.leaderName = pkt.leaderName();
            ClientDataCache.MEMBERS.clear();
            pkt.members().forEach(m -> ClientDataCache.MEMBERS.add(
                    new ClientDataCache.Member(m.uuid(), m.name(), m.online())));
            ClientDataCache.hasInvite = pkt.hasInvite();
            ClientDataCache.inviterName = pkt.inviterName();

            if (!pkt.inGroup()) {
                ClientDataCache.POSITIONS.clear();
                XaeroIntegration.clearGroupWaypoints();   // вышли — маркеры долой
            }
            PdaBridge.push("group", new JsonObject());
        });
        sup.get().setPacketHandled(true);
    }

    public static void onPresenceUpdate(S2CPresenceUpdatePacket pkt, Supplier<NetworkEvent.Context> sup) {
        sup.get().enqueueWork(() -> {
            // Точечно обновляем онлайн-флаг у друзей и членов группы.
            String uuid = pkt.uuid().toString();
            for (int i = 0; i < ClientDataCache.FRIENDS.size(); i++) {
                ClientDataCache.Friend f = ClientDataCache.FRIENDS.get(i);
                if (f.uuid().equals(uuid)) {
                    ClientDataCache.FRIENDS.set(i,
                            new ClientDataCache.Friend(f.uuid(), f.name(), f.description(), pkt.online()));
                }
            }
            for (int i = 0; i < ClientDataCache.MEMBERS.size(); i++) {
                ClientDataCache.Member m = ClientDataCache.MEMBERS.get(i);
                if (m.uuid().equals(uuid)) {
                    ClientDataCache.MEMBERS.set(i,
                            new ClientDataCache.Member(m.uuid(), m.name(), pkt.online()));
                }
            }
            JsonObject json = new JsonObject();
            json.addProperty("uuid", uuid);
            json.addProperty("online", pkt.online());
            PdaBridge.push("presence", json);
        });
        sup.get().setPacketHandled(true);
    }

    public static void onGroupPositions(S2CGroupPositionsPacket pkt, Supplier<NetworkEvent.Context> sup) {
        sup.get().enqueueWork(() -> {
            ClientDataCache.POSITIONS.clear();
            for (S2CGroupPositionsPacket.Pos p : pkt.positions()) {
                ClientDataCache.POSITIONS.put(p.uuid(), new int[]{p.x(), p.y(), p.z()});
            }
            // Реал-тайм маркеры на Xaero's Minimap / World Map (рефлексия).
            XaeroIntegration.updateGroupWaypoints();
        });
        sup.get().setPacketHandled(true);
    }
}
