package com.troppda.mod;

/**
 * Базовый прокси. Наследники:
 *  - ClientProxy (клиентская сторона / одиночная игра);
 *  - ServerProxy (выделенный сервер, в т.ч. за BungeeCord/Velocity).
 */
public abstract class CommonProxy {

    /** Вызывается один раз из конструктора TroppdaMod после загрузки конфига и сети. */
    public abstract void setup();
}
