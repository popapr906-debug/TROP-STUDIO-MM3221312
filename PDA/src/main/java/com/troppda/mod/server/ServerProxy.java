package com.troppda.mod.server;

import com.troppda.mod.CommonProxy;
import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.network.ProxySyncHandler;
import net.minecraftforge.common.MinecraftForge;

/**
 * Серверный прокси (выделенный сервер; в singleplayer создаётся ТОЛЬКО
 * на логической стороне dedicated-сервера внутри клиента — клиентские
 * классы сюда не попадают благодаря DistExecutor'у).
 *
 * Инициализация БД и менеджеров намеренно отложена до
 * ServerAboutToStartEvent (ServerLifecycle): в момент загрузки мода
 * мира ещё нет, а путь к SQLite-файлу может зависеть от папки мира.
 */
public class ServerProxy extends CommonProxy {

    @Override
    public void setup() {
        MinecraftForge.EVENT_BUS.register(new ServerLifecycle());
        MinecraftForge.EVENT_BUS.register(new ServerPlayerEvents());

        // Регистрируем приём сообщений плагин-канала BungeeCord/Velocity.
        // В standalone-режиме обработчик просто не будет вызываться.
        ProxySyncHandler.register();

        TroppdaConstants.LOG.info("Серверная часть TROPPDA активна");
    }
}
