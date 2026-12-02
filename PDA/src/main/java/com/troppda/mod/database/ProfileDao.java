package com.troppda.mod.database;

import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.server.cache.DataCache;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** DAO таблицы troppda_profiles (uuid, name, description). Чистый JDBC. */
public final class ProfileDao {

    private ProfileDao() { }

    /** Создать профиль только если его нет (первый заход игрока). */
    public static void upsertIfAbsent(UUID uuid, String name, String description) {
        String sql = "INSERT INTO troppda_profiles (uuid, name, description) "
                + "SELECT ?, ?, ? WHERE NOT EXISTS (SELECT 1 FROM troppda_profiles WHERE uuid = ?)";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, description);
            ps.setString(4, uuid.toString());
            ps.executeUpdate();
        } catch (Exception e) {
            TroppdaConstants.LOG.error("ProfileDao.upsertIfAbsent", e);
        }
    }

    /** Вставить или обновить (смена ника / описания). */
    public static void upsert(UUID uuid, String name, String description) {
        // ON DUPLICATE KEY UPDATE — MySQL; SQLite понимает его с 3.24+,
        // а универсальный REPLACE пересоздаёт строку — для нас приемлемо,
        // но используем диалект-зависимый вариант для сохранности updated_at.
        String sql = "INSERT INTO troppda_profiles (uuid, name, description) VALUES (?, ?, ?) "
                + "ON CONFLICT (uuid) DO UPDATE SET name = excluded.name, description = excluded.description";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, description);
            ps.executeUpdate();
        } catch (Exception e) {
            // Фолбэк для старого MySQL без upsert-синтаксиса.
            upsertLegacy(uuid, name, description);
        }
    }

    private static void upsertLegacy(UUID uuid, String name, String description) {
        String upd = "UPDATE troppda_profiles SET name = ?, description = ? WHERE uuid = ?";
        String ins = "INSERT IGNORE INTO troppda_profiles (uuid, name, description) VALUES (?, ?, ?)";
        try (Connection c = DatabaseManager.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement(upd)) {
                ps.setString(1, name);
                ps.setString(2, description);
                ps.setString(3, uuid.toString());
                if (ps.executeUpdate() == 0) {
                    try (PreparedStatement pi = c.prepareStatement(ins)) {
                        pi.setString(1, uuid.toString());
                        pi.setString(2, name);
                        pi.setString(3, description);
                        pi.executeUpdate();
                    }
                }
            }
        } catch (Exception e) {
            TroppdaConstants.LOG.error("ProfileDao.upsertLegacy", e);
        }
    }

    /** Полная выборка — прогрев кэша при старте сервера. */
    public static List<DataCache.Profile> findAll() {
        List<DataCache.Profile> out = new ArrayList<>();
        String sql = "SELECT uuid, name, description FROM troppda_profiles";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new DataCache.Profile(
                        UUID.fromString(rs.getString("uuid")),
                        rs.getString("name"),
                        rs.getString("description")));
            }
        } catch (Exception e) {
            TroppdaConstants.LOG.error("ProfileDao.findAll", e);
        }
        return out;
    }
}
