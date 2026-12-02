package com.troppda.mod.server;

import com.troppda.mod.network.S2CGroupPositionsPacket;
import com.troppda.mod.network.S2CPresenceUpdatePacket;
import com.troppda.mod.network.PacketHandler;
import com.troppda.mod.server.cache.DataCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Трекер присутствия.
 *
 *  - LOCAL_ONLINE — игроки ЭТОГО сервера (обновляется событиями login/logout);
 *  - REMOTE_ONLINE — игроки ДРУГИХ серверов сети (приходит через плагин-канал
 *    troppda:sync от ProxySyncHandler);
 *  - POSITIONS — позиции участников групп в памяти (в БД не пишем: они
 *    эфемерны и обновляются раз в секунду C2SGroupPositionPacket'ом).
 *
 * isOnline(uuid) = local || remote — используется при сборке списков
 * друзей/группы для клиента и при ретрансляции позиций.
 */
public final class PresenceTracker {

    private static final Set<UUID> LOCAL_ONLINE = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> REMOTE_ONLINE = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, BlockPos> POSITIONS = new ConcurrentHashMap<>();

    private PresenceTracker() { }

    public static void markOnline(UUID uuid, String name) {
        LOCAL_ONLINE.add(uuid);
        REMOTE_ONLINE.remove(uuid);
    }

    public static void markOffline(UUID uuid) {
        LOCAL_ONLINE.remove(uuid);
        POSITIONS.remove(uuid);
    }

    /** Пришло из плагин-канала: игрок онлайн/оффлайн на ДРУГОМ сервере сети. */
    public static void applyRemotePresence(UUID uuid, boolean online) {
        if (LOCAL_ONLINE.contains(uuid)) return; // локальный авторитетнее
        if (online) REMOTE_ONLINE.add(uuid); else REMOTE_ONLINE.remove(uuid);
        if (!online) POSITIONS.remove(uuid);
    }

    public static boolean isOnline(UUID uuid) {
        return LOCAL_ONLINE.contains(uuid) || REMOTE_ONLINE.contains(uuid);
    }

    public static boolean isLocal(UUID uuid) { return LOCAL_ONLINE.contains(uuid); }

    // ═══════════ позиции участников групп (для Xaero-маркеров) ═══════════

    public static void setPosition(UUID uuid, BlockPos pos) {
        POSITIONS.put(uuid, pos);
    }

    public static BlockPos position(UUID uuid) { return POSITIONS.get(uuid); }

    /** Отправить позиции всех участников группы её членам на ЭТОМ сервере. */
    public static void relayPositions(DataCache.GroupEntry group, UUID changedBy) {
        List<S2CGroupPositionsPacket.Pos> list = new ArrayList<>();
        collect(group.leader, list);
        collect(group.member1, list);
        collect(group.member2, list);
        S2CGroupPositionsPacket packet = new S2CGroupPositionsPacket(list);

        for (ServerPlayer p : onlineMembers(group)) {
            PacketHandler.CHANNEL.send(PacketHandler.target(p), packet);
        }
    }

    private static void collect(UUID uuid, List<S2CGroupPositionsPacket.Pos> out) {
        if (uuid == null) return;
        BlockPos pos = POSITIONS.get(uuid);
        if (pos != null) out.add(new S2CGroupPositionsPacket.Pos(uuid, pos.getX(), pos.getY(), pos.getZ()));
    }

    // ═══════════ рассылка смены статуса ═══════════

    /**
     * S2CPresenceUpdate получают только те, кому игрок интересен:
     * его друзья и согруппники (онлайн на этом сервере).
     * Остальные не спамим — списки они получат при собственном логине.
     */
    public static void broadcastPresence(UUID uuid, String name, boolean online) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        S2CPresenceUpdatePacket packet = new S2CPresenceUpdatePacket(uuid, name, online);

        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            UUID viewerId = viewer.getUUID();
            if (viewerId.equals(uuid)) continue;
            boolean interested = DataCache.friendsOf(viewerId).contains(uuid);
            if (!interested) {
                DataCache.GroupEntry group = DataCache.groupOf(viewerId);
                interested = group != null && group.contains(uuid);
            }
            if (interested) {
                PacketHandler.CHANNEL.send(PacketHandler.target(viewer), packet);
            }
        }
    }

    private static List<ServerPlayer> onlineMembers(DataCache.GroupEntry group) {
        List<ServerPlayer> out = new ArrayList<>();
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return out;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (group.contains(p.getUUID())) out.add(p);
        }
        return out;
    }

    public static void clear() {
        LOCAL_ONLINE.clear();
        REMOTE_ONLINE.clear();
        POSITIONS.clear();
    }
}
