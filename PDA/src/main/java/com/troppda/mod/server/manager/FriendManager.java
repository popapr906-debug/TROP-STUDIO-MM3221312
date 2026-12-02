package com.troppda.mod.server.manager;

import com.google.gson.JsonObject;
import com.troppda.mod.database.DatabaseManager;
import com.troppda.mod.database.FriendDao;
import com.troppda.mod.network.PacketHandler;
import com.troppda.mod.network.ProxySyncHandler;
import com.troppda.mod.network.S2CFriendListPacket;
import com.troppda.mod.server.PresenceTracker;
import com.troppda.mod.server.cache.DataCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * FriendManager — таблица troppda_friends (owner_uuid, friend_uuid).
 * Дружба направленная: "я добавил его". Список в ПДА показывает
 * ник, описание друга и его онлайн-статус (PresenceTracker).
 */
public final class FriendManager {

    private static final FriendManager INSTANCE = new FriendManager();
    public static FriendManager get() { return INSTANCE; }
    private FriendManager() { }

    /** Добавить друга по нику (C2SFriendAddPacket). */
    public void addFriend(UUID ownerUuid, String targetName) {
        UUID targetUuid = DataCache.uuidByName(targetName);
        if (targetUuid == null) {
            TroppdaSay.warnOwner(ownerUuid, "Игрок " + targetName + " не найден");
            return;
        }
        if (targetUuid.equals(ownerUuid)) {
            TroppdaSay.warnOwner(ownerUuid, "Нельзя добавить самого себя");
            return;
        }
        if (DataCache.friendsOf(ownerUuid).contains(targetUuid)) {
            TroppdaSay.warnOwner(ownerUuid, targetName + " уже в друзьях");
            return;
        }

        DataCache.addFriendship(ownerUuid, targetUuid);                       // кэш
        DatabaseManager.async(() -> FriendDao.insert(ownerUuid, targetUuid)); // БД

        JsonObject json = new JsonObject();
        json.addProperty("owner", ownerUuid.toString());
        json.addProperty("friend", targetUuid.toString());
        ProxySyncHandler.send(ProxySyncHandler.Type.FRIEND_ADD, json);        // сеть

        // Пересобираем список владельца (и друга — вдруг взаимно).
        refresh(ownerUuid);
        refresh(targetUuid);
    }

    /** Удалить друга (C2SFriendRemovePacket). */
    public void removeFriend(UUID ownerUuid, String targetName) {
        UUID targetUuid = DataCache.uuidByName(targetName);
        if (targetUuid == null) return;

        DataCache.removeFriendship(ownerUuid, targetUuid);
        DatabaseManager.async(() -> FriendDao.delete(ownerUuid, targetUuid));

        JsonObject json = new JsonObject();
        json.addProperty("owner", ownerUuid.toString());
        json.addProperty("friend", targetUuid.toString());
        ProxySyncHandler.send(ProxySyncHandler.Type.FRIEND_REMOVE, json);

        refresh(ownerUuid);
    }

    /** Обновлёние с другого сервера сети — только кэш+БД, без обратной рассылки. */
    public void applyRemoteFriendAdd(UUID owner, UUID friend) {
        DataCache.addFriendship(owner, friend);
        DatabaseManager.async(() -> FriendDao.insert(owner, friend));
        refresh(owner);
    }

    public void applyRemoteFriendRemove(UUID owner, UUID friend) {
        DataCache.removeFriendship(owner, friend);
        DatabaseManager.async(() -> FriendDao.delete(owner, friend));
        refresh(owner);
    }

    /** Сборка и отправка полного списка друзей игроку (если он онлайн здесь). */
    public void refresh(UUID uuid) {
        ServerPlayer player = playerOf(uuid);
        if (player != null) pushFriendListTo(player);
    }

    /** Полный список друзей со статусами (при логине / по запросу). */
    public void pushFriendListTo(ServerPlayer player) {
        List<S2CFriendListPacket.Entry> entries = new ArrayList<>();
        for (UUID friendUuid : DataCache.friendsOf(player.getUUID())) {
            DataCache.Profile fp = DataCache.profile(friendUuid);
            String name = fp == null ? "?" : fp.name();
            String desc = fp == null ? "" : fp.description();
            boolean online = PresenceTracker.isOnline(friendUuid);
            entries.add(new S2CFriendListPacket.Entry(friendUuid.toString(), name, desc, online));
        }
        PacketHandler.CHANNEL.send(PacketHandler.target(player), new S2CFriendListPacket(entries));
    }

    private static ServerPlayer playerOf(UUID uuid) {
        var server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.getPlayerList().getPlayer(uuid);
    }
}
