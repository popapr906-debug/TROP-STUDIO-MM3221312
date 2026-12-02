package com.troppda.mod.database;

import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.config.TroppdaConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * DatabaseManager — единая точка доступа к БД.
 *
 *  - HikariCP-пул (размер из конфига) — соединения переиспользуются;
 *  - ВСЕ запросы мода выполняются на отдельном потоке "troppda-db"
 *    (DatabaseManager.async) — серверный тик никогда не ждёт БД;
 *  - схема создаётся при старте (CREATE TABLE IF NOT EXISTS),
 *    диалект (MySQL/SQLite) определяется автоматически по метаданным.
 */
public final class DatabaseManager {

    private static HikariDataSource dataSource;
    private static ExecutorService executor;

    private DatabaseManager() { }

    public static synchronized void init(TroppdaConfig.DatabaseCfg cfg) {
        shutdown(); // на случай рестарта integrated server'а

        HikariConfig hc = new HikariConfig();
        hc.setPoolName("troppda-pool");
        hc.setJdbcUrl(cfg.url);
        hc.setMaximumPoolSize(Math.max(1, cfg.poolSize));
        hc.setMinimumIdle(1);
        hc.setConnectionTimeout(5_000);
        hc.setMaxLifetime(600_000);

        boolean sqlite = cfg.url.startsWith("jdbc:sqlite");
        if (!sqlite) {
            // Для MySQL полезно задать драйвер и таймзону явно.
            hc.setDriverClassName(cfg.driver.isBlank()
                    ? "com.mysql.cj.jdbc.Driver" : cfg.driver);
            hc.setUsername(cfg.username);
            hc.setPassword(cfg.password);
            hc.addDataSourceProperty("cachePrepStmts", "true");
            hc.addDataSourceProperty("useServerPrepStmts", "true");
        } else {
            hc.setDriverClassName("org.sqlite.JDBC");
            // SQLite: одно активное соединение на запись.
            hc.setMaximumPoolSize(1);
            // JDBC-драйвер SQLite НЕ создаёт родительские каталоги файла базы —
            // делаем это сами, чтобы база гарантированно легла в
            // %server_home%/config/PDA/database.db (или куда указывает url).
            ensureSqliteDir(cfg.url);
        }

        dataSource = new HikariDataSource(hc);
        executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "troppda-db");
            t.setDaemon(true);
            return t;
        });

        initSchema(sqlite);
        TroppdaConstants.LOG.info("БД готова: {} (пул: {})", cfg.url, hc.getMaximumPoolSize());
    }

    /** Создаёт каталоги для файла SQLite-базы, если их ещё нет. */
    private static void ensureSqliteDir(String url) {
        try {
            String path = url.substring("jdbc:sqlite:".length());
            Path parent = Paths.get(path).toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
        } catch (Exception e) {
            TroppdaConstants.LOG.warn("Не удалось создать каталог для файла БД: {}", e.toString());
        }
    }

    /** DDL для обеих диалектов (см. docs/schema.sql). */
    private static void initSchema(boolean sqlite) {
        String autoInc = sqlite ? "INTEGER PRIMARY KEY AUTOINCREMENT" : "INT NOT NULL AUTO_INCREMENT";
        String pkId = sqlite ? "" : ", PRIMARY KEY (id)";
        String engine = sqlite ? "" : " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

        String[] ddl = {
            "CREATE TABLE IF NOT EXISTS troppda_profiles ("
                + "uuid CHAR(36) NOT NULL PRIMARY KEY,"
                + "name VARCHAR(16) NOT NULL,"
                + "description VARCHAR(200) NOT NULL DEFAULT '',"
                + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)" + engine,

            "CREATE TABLE IF NOT EXISTS troppda_friends ("
                + "owner_uuid CHAR(36) NOT NULL,"
                + "friend_uuid CHAR(36) NOT NULL,"
                + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                + "PRIMARY KEY (owner_uuid, friend_uuid))" + engine,

            "CREATE TABLE IF NOT EXISTS troppda_groups ("
                + "id " + autoInc + ","
                + "leader CHAR(36) NOT NULL,"
                + "member1 CHAR(36) NULL,"
                + "member2 CHAR(36) NULL,"
                + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP" + pkId + ")" + engine,

            "CREATE TABLE IF NOT EXISTS troppda_invites ("
                + "group_id INT NOT NULL,"
                + "target_uuid CHAR(36) NOT NULL,"
                + "inviter_uuid CHAR(36) NOT NULL,"
                + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                + "PRIMARY KEY (group_id, target_uuid))" + engine,
        };

        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            for (String sql : ddl) s.executeUpdate(sql);
            if (!sqlite) {
                // Индексы (в SQLite первичных ключей достаточно для наших объёмов).
                try {
                    s.executeUpdate("CREATE INDEX idx_troppda_profiles_name ON troppda_profiles (name)");
                    s.executeUpdate("CREATE INDEX idx_troppda_friends_friend ON troppda_friends (friend_uuid)");
                    s.executeUpdate("CREATE UNIQUE INDEX uq_troppda_groups_leader ON troppda_groups (leader)");
                    s.executeUpdate("CREATE INDEX idx_troppda_invites_target ON troppda_invites (target_uuid)");
                } catch (SQLException alreadyExists) {
                    // индексы уже были — штатная ситуация при повторном старте
                }
            }
        } catch (SQLException e) {
            TroppdaConstants.LOG.error("Не удалось создать схему TROPPDA", e);
        }
    }

    public static Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    /** Потокобезопасный executor БД (один поток = нет гонок записи в SQLite). */
    public static ExecutorService executor() {
        return executor;
    }

    /**
     * Главный помощник менеджеров: любое обращение к БД оборачивается так:
     *   DatabaseManager.async(() -> ProfileDao.upsert(...));
     */
    public static CompletableFuture<Void> async(Runnable dbWork) {
        return CompletableFuture.runAsync(dbWork, executor)
                .exceptionally(err -> {
                    TroppdaConstants.LOG.error("Ошибка запроса к БД TROPPDA", err);
                    return null;
                });
    }

    public static synchronized void shutdown() {
        if (executor != null) {
            executor.shutdown();
            executor = null;
        }
        if (dataSource != null) {
            dataSource.close();
            dataSource = null;
            TroppdaConstants.LOG.info("Пул troppda-pool закрыт");
        }
    }
}
