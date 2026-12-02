package com.troppda.mod.common;

import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Общие константы, доступные и клиенту, и серверу. */
public final class TroppdaConstants {

    private TroppdaConstants() { }

    public static final String MODID = "troppda";
    public static final String VERSION = "1.0.0";
    public static final String MC_VERSION = "1.20.1";
    public static final String FORGE_VERSION = "47.4.0";

    /** Версия сетевого протокола SimpleChannel (рукопожатие клиент<->сервер). */
    public static final String PROTOCOL_VERSION = "1";

    /** Максимальная длина описания профиля (ТЗ: до 200 символов). */
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    /** Максимум участников группы: лидер + 2. */
    public static final int GROUP_MAX_MEMBERS = 3;

    /** Имя плагин-канала BungeeCord/Velocity для межсерверной синхронизации. */
    public static final String SYNC_CHANNEL = "troppda:sync";

    /** Имя подканала BungeeCord, через который прокси гоняет plugin messages. */
    public static final String BUNGEE_CHANNEL = "bungeecord:main";

    public static final Logger LOG = LogManager.getLogger("Troppda");

    public static ResourceLocation rl(String path) {
        return new ResourceLocation(MODID, path);
    }
}
