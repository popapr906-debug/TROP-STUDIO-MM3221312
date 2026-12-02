package com.troppda.mod.server;

import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.config.TroppdaConfig;
import com.troppda.mod.database.DatabaseManager;
import com.troppda.mod.server.cache.DataCache;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Жизненный цикл серверной части.
 *
 *  ServerAboutToStartEvent:
 *    1. старт пула HikariCP (параметры из config/troppda/troppda.json);
 *    2. создание/миграция схемы (CREATE TABLE IF NOT EXISTS);
 *    3. прогрев кэша: все профили/друзья/группы читаются из БД в память —
 *       дальше игровой тик работает ТОЛЬКО с кэшем, БД пишется асинхронно.
 *
 *  ServerStoppedEvent:
 *    сброс кэша и закрытие пула (важно для integrated server'а, который
 *    стартует/останавливается при каждом заходе в мир).
 */
public class ServerLifecycle {

    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent event) {
        TroppdaConfig cfg = TroppdaConfig.get();
        TroppdaConstants.LOG.info("Поднимаю БД: {} (режим: {})", cfg.database.url, cfg.mode);

        DatabaseManager.init(cfg.database);

        // Прогрев кэша. Запускаем асинхронно: сервер стартует сразу,
        // а первые синхронизации игроков произойдут после логина,
        // когда кэш уже готов (менеджеры дожидаются future'и загрузки).
        DataCache.warmUp().whenComplete((v, err) -> {
            if (err != null) {
                TroppdaConstants.LOG.error("Ошибка прогрева кэша TROPPDA", err);
            } else {
                TroppdaConstants.LOG.info("Кэш TROPPDA готов: {} профилей, {} дружб, {} групп",
                        DataCache.profileCount(), DataCache.friendshipCount(), DataCache.groupCount());
            }
        });

        if (cfg.isNetworkMode()) {
            TroppdaConstants.LOG.info("Сетевой режим: плагин-канал '{}' активен", cfg.network.channelName);
        } else {
            TroppdaConstants.LOG.info("Автономный режим: синхронизация в пределах одного сервера");
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        DataCache.clear();
        PresenceTracker.clear();
        DatabaseManager.shutdown();
        TroppdaConstants.LOG.info("TROPPDA: сервер остановлен, ресурсы освобождены");
    }
}
