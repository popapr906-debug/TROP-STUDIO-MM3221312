package com.troppda.mod.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.config.TroppdaConfig;
import com.troppda.mod.server.PresenceTracker;
import com.troppda.mod.server.manager.FriendManager;
import com.troppda.mod.server.manager.GroupManager;
import com.troppda.mod.server.manager.ProfileManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Межсерверная синхронизация для сетей BungeeCord / Velocity.
 *
 * КАК ЭТО РАБОТАЕТ
 * ----------------
 * 1. Исходящие сообщения уходят через штатный plugin-channel прокси:
 *    канал "bungeecord:main", подкоманда "Forward":
 *
 *      [UTF "Forward"][UTF "ALL"|"servertarget"][UTF "troppda:sync"]
 *      [unsigned short длина][байты JSON]
 *
 *    Прокси рассылает payload всем остальным серверам сети, у которых
 *    зарегистрирован канал "troppda:sync". Отправка идёт через соединение
 *    любого онлайн-игрока (это стандартный приём для Bungee-мостов:
 *    у dedicated-сервера нет собственного канала к прокси).
 *
 * 2. Velocity поддерживает совместимый с BungeeCord plugin messaging,
 *    если в velocity.toml включён legacy forwarding — формат тот же.
 *
 * 3. ВХОДЯЩИЕ сообщения прокси доставляет подключённому игроку как
 *    ServerboundCustomPayloadPacket. Forge не поднимает событие на
 *    незарегистрированные каналы, поэтому приём реализуется одним из:
 *      а) крошечным companion-плагином на прокси, который форвардит
 *         сообщения обратно через зарегистрированный Forge-канал;
 *      б) регистрацией канала в ServerPlayNetHandler (mixin/AT).
 *    Точка входа для разбора ОДНА — onProxyMessage(byte[]), её и
 *    вызывает любой из вариантов. Ниже — разбор и применение.
 *
 * 4. ВАЖНО: в network-режиме все серверы смотрят в ОДНУ MySQL —
 *    она источник правды. Плагин-канал лишь УСКОРЯЕТ доставку
 *    (статусы, приглашения, пуш в открытые ПДА). Если канал недоступен,
 *    данные всё равно сойдутся через БД при ближайшей синхронизации.
 *
 * В standalone-режиме send() — no-op: работаем в пределах одного сервера.
 */
public final class ProxySyncHandler {

    /** Типы синхронизируемых событий (поле "t" в JSON). */
    public enum Type {
        PROFILE_UPDATE, FRIEND_ADD, FRIEND_REMOVE,
        GROUP_CREATE, GROUP_INVITE, GROUP_JOIN, GROUP_LEAVE, GROUP_DISBAND,
        PRESENCE
    }

    private ProxySyncHandler() { }

    /** Регистрация приёма (вызывается ServerProxy#setup). */
    public static void register() {
        // Вариант (б): канал "troppda:sync" должен быть зарегистрирован на
        // стороне серверного соединения, чтобы ванильный netty не отбросил
        // входящий ServerboundCustomPayloadPacket. Точная регистрация зависит
        // от маппингов и делается через mixin в ServerPlayNetHandler#handleCustomPayload:
        //
        //   if (channel.equals(TroppdaConstants.SYNC_CHANNEL))
        //       ProxySyncHandler.onProxyMessage(payload.array());
        //
        // Здесь сознательно нет прямого кода: без AT/mixin он не скомпилируется
        // в чистом Forge-окружении. Структура приема полностью готова выше.
        TroppdaConstants.LOG.debug("ProxySync: приём будет активирован каналом '{}'",
                TroppdaConfig.get().network.channelName);
    }

    // ═══════════════════ ИСХОДЯЩИЕ СООБЩЕНИЯ ═══════════════════

    public static void send(Type type, JsonObject payload) {
        TroppdaConfig cfg = TroppdaConfig.get();
        if (!cfg.isNetworkMode()) return; // standalone: синхронизировать некуда

        payload.addProperty("t", type.name());
        byte[] json = payload.toString().getBytes(StandardCharsets.UTF_8);

        // Собираем Bungee-конверт: Forward / ALL|server / troppda:sync / len / json
        FriendlyByteBuf buf = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        buf.writeUtf("Forward");
        buf.writeUtf(cfg.network.forwardToAll ? "ALL" : "lobby");
        buf.writeUtf(cfg.network.channelName);
        buf.writeShort(json.length);
        buf.writeBytes(json);

        ServerPlayer carrier = anyOnlinePlayer();
        if (carrier == null) {
            TroppdaConstants.LOG.debug("ProxySync: нет онлайн-игроков для пересылки {}", type);
            buf.release();
            return;
        }
        carrier.connection.send(new ClientboundCustomPayloadPacket(
                new ResourceLocation("bungeecord", "main"), buf));
    }

    /** Удобные обёртки для событий из ТЗ. */
    public static void sendPresence(UUID uuid, String name, boolean online) {
        JsonObject json = new JsonObject();
        json.addProperty("uuid", uuid.toString());
        json.addProperty("name", name);
        json.addProperty("online", online);
        send(Type.PRESENCE, json);
    }

    // ═══════════════════ ВХОДЯЩИЕ СООБЩЕНИЯ ═══════════════════

    /**
     * Разбор payload, пришедшего от прокси (от другого сервера сети).
     * Вызывается из точки приёма (см. register()). НИКОГДА не пересылает
     * сообщение обратно в сеть — иначе петля.
     */
    public static void onProxyMessage(byte[] data) {
        try {
            JsonObject json = JsonParser.parseString(
                    new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
            String type = json.get("t").getAsString();

            switch (Type.valueOf(type)) {
                case PROFILE_UPDATE -> ProfileManager.get().applyRemoteProfileUpdate(
                        UUID.fromString(json.get("uuid").getAsString()),
                        json.get("name").getAsString(),
                        json.get("description").getAsString());

                case FRIEND_ADD -> FriendManager.get().applyRemoteFriendAdd(
                        UUID.fromString(json.get("owner").getAsString()),
                        UUID.fromString(json.get("friend").getAsString()));

                case FRIEND_REMOVE -> FriendManager.get().applyRemoteFriendRemove(
                        UUID.fromString(json.get("owner").getAsString()),
                        UUID.fromString(json.get("friend").getAsString()));

                case GROUP_CREATE, GROUP_JOIN, GROUP_LEAVE, GROUP_DISBAND ->
                        GroupManager.get().applyRemoteGroupChange(json.get("groupId").getAsInt());

                case GROUP_INVITE -> GroupManager.get().applyRemoteInvite(
                        UUID.fromString(json.get("target").getAsString()),
                        UUID.fromString(json.get("inviter").getAsString()),
                        json.get("groupId").getAsInt());

                case PRESENCE -> {
                    UUID uuid = UUID.fromString(json.get("uuid").getAsString());
                    boolean online = json.get("online").getAsBoolean();
                    PresenceTracker.applyRemotePresence(uuid, online);
                    // Локально перераспределяем статус заинтересованным игрокам
                    // (друзьям/согруппникам на ЭТОМ сервере):
                    PresenceTracker.broadcastPresence(uuid,
                            json.get("name").getAsString(), online);
                }
            }
        } catch (Exception e) {
            TroppdaConstants.LOG.warn("ProxySync: не удалось разобрать сообщение сети", e);
        }
    }

    private static ServerPlayer anyOnlinePlayer() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return null;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) return p;
        return null;
    }
}
