package com.troppda.mod.server;

import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.network.ProxySyncHandler;
import com.troppda.mod.server.manager.FriendManager;
import com.troppda.mod.server.manager.GroupManager;
import com.troppda.mod.server.manager.ProfileManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.UUID;

/**
 * События входа/выхода игроков (ТЗ: PlayerJoinEvent / PlayerQuitEvent —
 * в Forge им соответствуют PlayerLoggedInEvent / PlayerLoggedOutEvent).
 *
 * При входе:
 *   1. профиль игрока создаётся в БД, если его нет (первый заход);
 *   2. игроку отправляется ПОЛНАЯ синхронизация (профиль, друзья+статусы,
 *      группа, приглашение, позиции участников группы);
 *   3. статус "онлайн" рассылается всем, кому игрок интересен
 *      (друзьям и согруппникам на этом сервере) + другим серверам сети.
 *
 * При выходе — зеркально, статус "оффлайн".
 */
public class ServerPlayerEvents {

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        UUID uuid = player.getUUID();
        String name = player.getGameProfile().getName();

        // 1. Гарантируем существование профиля (асинхронно в БД).
        ProfileManager.get().ensureProfile(uuid, name);

        // 2. Полная синхронизация клиента (кэш к этому моменту прогрет:
        //    менеджеры дожидаются warmUp-фьючи внутри своих методов).
        ProfileManager.get().pushProfileTo(player);
        FriendManager.get().pushFriendListTo(player);
        GroupManager.get().pushGroupTo(player);

        // 3. Отмечаем онлайн и разгоняем статус.
        PresenceTracker.markOnline(uuid, name);
        PresenceTracker.broadcastPresence(uuid, name, true);
        ProxySyncHandler.sendPresence(uuid, name, true);

        TroppdaConstants.LOG.debug("Синхронизирован игрок {}", name);
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        UUID uuid = player.getUUID();
        String name = player.getGameProfile().getName();

        PresenceTracker.markOffline(uuid);
        PresenceTracker.broadcastPresence(uuid, name, false);
        ProxySyncHandler.sendPresence(uuid, name, false);
    }
}
