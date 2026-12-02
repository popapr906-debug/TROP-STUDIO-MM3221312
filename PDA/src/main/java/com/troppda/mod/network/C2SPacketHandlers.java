package com.troppda.mod.network;

import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.server.PresenceTracker;
import com.troppda.mod.server.cache.DataCache;
import com.troppda.mod.server.manager.FriendManager;
import com.troppda.mod.server.manager.GroupManager;
import com.troppda.mod.server.manager.ProfileManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Серверные обработчики C2S-пакетов.
 * consumerMainThread уже гарантирует исполнение в серверном потоке,
 * поэтому здесь можно безопасно трогать кэш; тяжёлые БД-операции
 * менеджеры уносят в поток troppda-db сами.
 */
final class C2SProfileUpdatePacketHandler {
    static void handle(C2SProfileUpdatePacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player == null) return;
        if (pkt.description().length() > TroppdaConstants.MAX_DESCRIPTION_LENGTH) return; // антиспам
        ProfileManager.get().setDescription(
                player.getUUID(), player.getGameProfile().getName(), pkt.description());
        ProfileManager.get().pushProfileTo(player); // мгновенное подтверждение клиенту
    }
}

final class C2SFriendPacketHandlers {
    static void handleAdd(C2SFriendAddPacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player == null) return;
        FriendManager.get().addFriend(player.getUUID(), pkt.name());
    }

    static void handleRemove(C2SFriendRemovePacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player == null) return;
        FriendManager.get().removeFriend(player.getUUID(), pkt.name());
    }
}

final class C2SGroupPacketHandlers {
    static void handleCreate(C2SGroupCreatePacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player != null) GroupManager.get().createGroup(player.getUUID());
    }

    static void handleInvite(C2SGroupInvitePacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player != null) GroupManager.get().invite(player.getUUID(), pkt.name());
    }

    static void handleAccept(C2SGroupAcceptPacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player != null) GroupManager.get().acceptInvite(player.getUUID());
    }

    static void handleDecline(C2SGroupDeclinePacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player != null) GroupManager.get().declineInvite(player.getUUID());
    }

    static void handleLeave(C2SGroupLeavePacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player != null) GroupManager.get().leaveGroup(player.getUUID());
    }

    static void handleDisband(C2SGroupDisbandPacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player != null) GroupManager.get().disbandGroup(player.getUUID());
    }

    /** Позиция участника группы (раз в секунду) — только если реально в группе. */
    static void handlePosition(C2SGroupPositionPacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player == null) return;
        DataCache.GroupEntry group = DataCache.groupOf(player.getUUID());
        if (group == null) return; // не в группе — игнорируем (анти-спам)
        PresenceTracker.setPosition(player.getUUID(), new BlockPos(pkt.x(), pkt.y(), pkt.z()));
        PresenceTracker.relayPositions(group, player.getUUID());
    }
}

final class C2SRequestSyncPacketHandler {
    /** Полная ресинхронизация ПДА (кнопка "обновить" на клиенте). */
    static void handle(C2SRequestSyncPacket pkt, Supplier<NetworkEvent.Context> sup) {
        ServerPlayer player = sup.get().getSender();
        if (player == null) return;
        ProfileManager.get().pushProfileTo(player);
        FriendManager.get().pushFriendListTo(player);
        GroupManager.get().pushGroupTo(player);
    }
}
