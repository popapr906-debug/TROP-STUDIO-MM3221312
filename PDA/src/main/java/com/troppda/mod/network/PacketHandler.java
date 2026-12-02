package com.troppda.mod.network;

import com.troppda.mod.common.TroppdaConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Регистрация Forge-сети (SimpleChannel) между клиентом и СВОИМ сервером.
 * Межсерверный трафик (BungeeCord/Velocity) живёт отдельно — ProxySyncHandler.
 *
 * Канал: troppda:main, версия протокола "1" — при рукопожатии клиент и сервер
 * сверяют версии; при несовпадении игрок не сможет зайти (защита от рассинхрона).
 */
public final class PacketHandler {

    private static final String PROTOCOL = TroppdaConstants.PROTOCOL_VERSION;

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            TroppdaConstants.rl("main"),
            () -> PROTOCOL,
            PROTOCOL::equals,   // сервер принимает клиент ТОЛЬКО той же версии
            PROTOCOL::equals
    );

    private static int id = 0;

    private PacketHandler() { }

    public static void register() {
        // ═══════════ C2S (клиент -> сервер) ═══════════
        CHANNEL.messageBuilder(C2SProfileUpdatePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SProfileUpdatePacket::encode).decoder(C2SProfileUpdatePacket::decode)
                .consumerMainThread(C2SProfileUpdatePacketHandler::handle).add();
        CHANNEL.messageBuilder(C2SFriendAddPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SFriendAddPacket::encode).decoder(C2SFriendAddPacket::decode)
                .consumerMainThread(C2SFriendPacketHandlers::handleAdd).add();
        CHANNEL.messageBuilder(C2SFriendRemovePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SFriendRemovePacket::encode).decoder(C2SFriendRemovePacket::decode)
                .consumerMainThread(C2SFriendPacketHandlers::handleRemove).add();
        CHANNEL.messageBuilder(C2SGroupCreatePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGroupCreatePacket::encode).decoder(C2SGroupCreatePacket::decode)
                .consumerMainThread(C2SGroupPacketHandlers::handleCreate).add();
        CHANNEL.messageBuilder(C2SGroupInvitePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGroupInvitePacket::encode).decoder(C2SGroupInvitePacket::decode)
                .consumerMainThread(C2SGroupPacketHandlers::handleInvite).add();
        CHANNEL.messageBuilder(C2SGroupAcceptPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGroupAcceptPacket::encode).decoder(C2SGroupAcceptPacket::decode)
                .consumerMainThread(C2SGroupPacketHandlers::handleAccept).add();
        CHANNEL.messageBuilder(C2SGroupDeclinePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGroupDeclinePacket::encode).decoder(C2SGroupDeclinePacket::decode)
                .consumerMainThread(C2SGroupPacketHandlers::handleDecline).add();
        CHANNEL.messageBuilder(C2SGroupLeavePacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGroupLeavePacket::encode).decoder(C2SGroupLeavePacket::decode)
                .consumerMainThread(C2SGroupPacketHandlers::handleLeave).add();
        CHANNEL.messageBuilder(C2SGroupDisbandPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGroupDisbandPacket::encode).decoder(C2SGroupDisbandPacket::decode)
                .consumerMainThread(C2SGroupPacketHandlers::handleDisband).add();
        CHANNEL.messageBuilder(C2SGroupPositionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGroupPositionPacket::encode).decoder(C2SGroupPositionPacket::decode)
                .consumerMainThread(C2SGroupPacketHandlers::handlePosition).add();
        CHANNEL.messageBuilder(C2SRequestSyncPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SRequestSyncPacket::encode).decoder(C2SRequestSyncPacket::decode)
                .consumerMainThread(C2SRequestSyncPacketHandler::handle).add();

        // ═══════════ S2C (сервер -> клиент) ═══════════
        CHANNEL.messageBuilder(S2CProfileSyncPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CProfileSyncPacket::encode).decoder(S2CProfileSyncPacket::decode)
                .consumerMainThread(com.troppda.mod.client.ClientPacketHandler::onProfileSync).add();
        CHANNEL.messageBuilder(S2CFriendListPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CFriendListPacket::encode).decoder(S2CFriendListPacket::decode)
                .consumerMainThread(com.troppda.mod.client.ClientPacketHandler::onFriendList).add();
        CHANNEL.messageBuilder(S2CGroupStatusPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CGroupStatusPacket::encode).decoder(S2CGroupStatusPacket::decode)
                .consumerMainThread(com.troppda.mod.client.ClientPacketHandler::onGroupStatus).add();
        CHANNEL.messageBuilder(S2CPresenceUpdatePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CPresenceUpdatePacket::encode).decoder(S2CPresenceUpdatePacket::decode)
                .consumerMainThread(com.troppda.mod.client.ClientPacketHandler::onPresenceUpdate).add();
        CHANNEL.messageBuilder(S2CGroupPositionsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CGroupPositionsPacket::encode).decoder(S2CGroupPositionsPacket::decode)
                .consumerMainThread(com.troppda.mod.client.ClientPacketHandler::onGroupPositions).add();

        TroppdaConstants.LOG.info("Зарегистрировано {} пакетов на канале troppda:main", id);
    }

    /** Цель "конкретный игрок" для CHANNEL.send(...). */
    public static PacketDistributor.PacketTarget target(ServerPlayer player) {
        return PacketDistributor.PLAYER.with(() -> player);
    }
}
