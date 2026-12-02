package com.troppda.mod.server.manager;

import com.google.gson.JsonObject;
import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.database.DatabaseManager;
import com.troppda.mod.database.ProfileDao;
import com.troppda.mod.network.PacketHandler;
import com.troppda.mod.network.ProxySyncHandler;
import com.troppda.mod.network.S2CProfileSyncPacket;
import com.troppda.mod.server.cache.DataCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.UUID;

/**
 * ProfileManager — работа с таблицей troppda_profiles (ник, описание).
 * Все записи — асинхронные (отдельный поток БД), тик не блокируется.
 */
public final class ProfileManager {

    private static final ProfileManager INSTANCE = new ProfileManager();
    public static ProfileManager get() { return INSTANCE; }
    private ProfileManager() { }

    /** Создаёт строку профиля при первом входе игрока (идемпотентно). */
    public void ensureProfile(UUID uuid, String name) {
        if (DataCache.profile(uuid) != null) {
            // Ник мог смениться (смена ника аккаунта) — держим индекс свежим.
            DataCache.putProfile(uuid, name, DataCache.profile(uuid).description());
            return;
        }
        DataCache.putProfile(uuid, name, "");
        DatabaseManager.async(() -> ProfileDao.upsertIfAbsent(uuid, name, ""));
    }

    /**
     * Смена описания (вызывается из C2SProfileUpdatePacket).
     * Порядок: валидация -> кэш -> БД (async) -> рассылка.
     */
    public void setDescription(UUID uuid, String name, String description) {
        String trimmed = description == null ? "" : description.trim();
        if (trimmed.length() > TroppdaConstants.MAX_DESCRIPTION_LENGTH) {
            trimmed = trimmed.substring(0, TroppdaConstants.MAX_DESCRIPTION_LENGTH);
        }
        final String desc = trimmed;

        DataCache.putProfile(uuid, name, desc);                       // 1. кэш
        DatabaseManager.async(() -> ProfileDao.upsert(uuid, name, desc)); // 2. БД

        // 3. Другим серверам сети (если режим network) — они обновят свой кэш.
        JsonObject json = new JsonObject();
        json.addProperty("uuid", uuid.toString());
        json.addProperty("name", name);
        json.addProperty("description", desc);
        ProxySyncHandler.send(ProxySyncHandler.Type.PROFILE_UPDATE, json);
    }

    /** Описание игрока для чужих списков (друзья показывают его в ПДА). */
    public String descriptionOf(UUID uuid) {
        DataCache.Profile p = DataCache.profile(uuid);
        return p == null ? "" : p.description();
    }

    /** Полная отправка профиля владельцу (при логине и по C2SRequestSync). */
    public void pushProfileTo(ServerPlayer player) {
        UUID uuid = player.getUUID();
        DataCache.Profile p = DataCache.profile(uuid);
        String desc = p == null ? "" : p.description();
        PacketHandler.CHANNEL.send(PacketHandler.target(player),
                new S2CProfileSyncPacket(uuid, player.getGameProfile().getName(), desc));
    }

    /**
     * Применить обновление профиля, ПРИШЕДШЕЕ С ДРУГОГО СЕРВЕРА сети
     * (плагин-канал). Повторно НЕ пересылаем — только кэш + БД.
     */
    public void applyRemoteProfileUpdate(UUID uuid, String name, String description) {
        DataCache.putProfile(uuid, name, description);
        DatabaseManager.async(() -> ProfileDao.upsert(uuid, name, description));

        // Если владелец онлайн ЗДЕСЬ — обновим его ПДА.
        ServerPlayer owner = ServerLifecycleHooks.getCurrentServer() == null ? null
                : ServerLifecycleHooks.getCurrentServer().getPlayerList().getPlayer(uuid);
        if (owner != null) pushProfileTo(owner);
    }
}
