package com.troppda.mod;

import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.config.TroppdaConfig;
import com.troppda.mod.network.PacketHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;

/**
 * Главный класс мода TROPPDA.
 *
 * Мод работает на ОБЕИХ сторонах:
 *  - на клиенте  -> ClientProxy (KeyBinding "P", JavaFX WebView ПДА, Xaero-маркеры);
 *  - на сервере  -> ServerProxy (HikariCP + JDBC, менеджеры, BungeeCord/Velocity синхронизация).
 *
 * В одиночной игре (integrated server) ServerProxy поднимается внутри клиента,
 * поэтому весь функционал доступен и в singleplayer — БД при этом по умолчанию SQLite.
 */
@Mod(TroppdaConstants.MODID)
public class TroppdaMod {

    /** Экземпляр	side-прокси. Выбирается один раз при загрузке по физической стороне. */
    public static CommonProxy PROXY;

    public TroppdaMod() {
        // 1. Конфиг грузится ДО всего остального: от него зависит выбор драйвера БД,
        //    режим сети (standalone / network) и клиентские фичи (Xaero, частота ПДА).
        TroppdaConfig.load();

        // 2. Регистрируем все C2S/S2C пакеты на канале troppda:main (SimpleChannel).
        PacketHandler.register();

        // 3. Forge-шина для серверных событий (жизненный цикл, вход/выход игроков).
        MinecraftForge.EVENT_BUS.register(this);

        // 4. Разделяем клиентский и серверный код по физической стороне (Dist).
        //    unsafeRunForDist гарантирует, что классы с @OnlyIn(CLIENT) никогда
        //    не будут загружены на выделенном сервере (и наоборот).
        PROXY = DistExecutor.unsafeRunForDist(
                () -> com.troppda.mod.client.ClientProxy::new,
                () -> com.troppda.mod.server.ServerProxy::new
        );
        PROXY.setup();

        TroppdaConstants.LOG.info("TROPPDA {} загружен (MC {}, Forge {})",
                TroppdaConstants.VERSION, TroppdaConstants.MC_VERSION, TroppdaConstants.FORGE_VERSION);
    }
}
