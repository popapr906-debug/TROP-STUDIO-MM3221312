package com.troppda.mod.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.troppda.mod.common.TroppdaConstants;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Конфигурация мода. Файл: config/troppda/troppda.json (создаётся автоматически
 * с дефолтами при первом запуске — и на клиенте, и на сервере).
 *
 * Режимы работы:
 *  - "standalone" — одиночный сервер: SQLite, синхронизация только в пределах сервера;
 *  - "network"    — сеть за BungeeCord/Velocity: MySQL (общая на всю сеть) +
 *                   плагин-канал troppda:sync для мгновенного разгона обновлений.
 */
public final class TroppdaConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static TroppdaConfig instance;

    // ─────────────────────── поля (сохраняются в JSON) ───────────────────────

    /** "standalone" или "network". */
    public String mode = "standalone";

    public DatabaseCfg database = new DatabaseCfg();
    public NetworkCfg network = new NetworkCfg();
    public ClientCfg client = new ClientCfg();

    public static final class DatabaseCfg {
        /** org.sqlite.JDBC — для одиночного сервера, com.mysql.cj.jdbc.Driver — для сети. */
        public String driver = "org.sqlite.JDBC";
        /** По умолчанию: %server_home%/config/PDA/database.db (путь относителен корня сервера). */
        public String url = "jdbc:sqlite:config/PDA/database.db";
        public String username = "";
        public String password = "";
        /** Размер пула HikariCP. */
        public int poolSize = 5;
    }

    public static final class NetworkCfg {
        /** Имя плагин-канала для межсерверной синхронизации. */
        public String channelName = TroppdaConstants.SYNC_CHANNEL;
        /** true — рассылать обновления ВСЕМ серверам сети (Forward/ALL). */
        public boolean forwardToAll = true;
        /** Хост/порт внешнего моста синхронизации (резервный канал, см. ProxySyncHandler). */
        public String bridgeHost = "";
        public int bridgePort = 0;
    }

    public static final class ClientCfg {
        /** Интеграция с Xaero's Minimap / World Map (только клиент). */
        public boolean xaeroIntegration = true;
        /** Период обновления кадра WebView ПДА, мс (рекомендуется 50 = 20 FPS). */
        public long pdaRefreshMs = 50;
    }

    // ─────────────────────────── загрузка / сохранение ───────────────────────

    public static void load() {
        Path dir = FMLPaths.CONFIGDIR.get().resolve("troppda");
        Path file = dir.resolve("troppda.json");
        try {
            Files.createDirectories(dir);
            if (Files.exists(file)) {
                String json = Files.readString(file, StandardCharsets.UTF_8);
                TroppdaConfig parsed = GSON.fromJson(json, TroppdaConfig.class);
                instance = parsed != null ? parsed : new TroppdaConfig();
                TroppdaConstants.LOG.info("Конфиг загружен: {} (mode={})", file, instance.mode);
            } else {
                instance = new TroppdaConfig();
                save(); // фиксируем дефолты на диске
                TroppdaConstants.LOG.info("Создан конфиг по умолчанию: {}", file);
            }
            instance.validate();
        } catch (IOException e) {
            TroppdaConstants.LOG.error("Не удалось прочитать конфиг, используем дефолты", e);
            instance = new TroppdaConfig();
        }
    }

    public static void save() {
        if (instance == null) return;
        Path file = FMLPaths.CONFIGDIR.get().resolve("troppda").resolve("troppda.json");
        try {
            Files.writeString(file, GSON.toJson(instance), StandardCharsets.UTF_8);
        } catch (IOException e) {
            TroppdaConstants.LOG.error("Не удалось сохранить конфиг", e);
        }
    }

    public static TroppdaConfig get() {
        if (instance == null) load();
        return instance;
    }

    public boolean isNetworkMode() {
        return "network".equalsIgnoreCase(mode);
    }

    private void validate() {
        if (database.poolSize < 1) database.poolSize = 5;
        if (client.pdaRefreshMs < 16) client.pdaRefreshMs = 50;
        if (!isNetworkMode() && !"standalone".equalsIgnoreCase(mode)) {
            TroppdaConstants.LOG.warn("Неизвестный режим '{}', переключаюсь на standalone", mode);
            mode = "standalone";
        }
    }
}
