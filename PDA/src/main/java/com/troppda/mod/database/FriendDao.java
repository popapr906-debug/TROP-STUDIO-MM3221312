package com.troppda.mod.database;

import com.troppda.mod.common.TroppdaConstants;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** DAO таблицы troppda_friends (owner_uuid, friend_uuid). */
public final class FriendDao {

    public record Row(UUID owner, UUID friend) { }

    private FriendDao() { }

    /** Добавить связь (идемпотентно: IGNORE глотает дубликаты). */
    public static void insert(UUID owner, UUID friend) {
        String sql = "INSERT OR IGNORE INTO troppda_friends (owner_uuid, friend_uuid) VALUES (?, ?)";
        // INSERT OR IGNORE — SQLite; для MySQL ниже фолбэк INSERT IGNORE.
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, owner.toString());
            ps.setString(2, friend.toString());
            ps.executeUpdate();
        } catch (Exception e) {
            tryInsertMysql(owner, friend);
        }
    }

    private static void tryInsertMysql(UUID owner, UUID friend) {
        String sql = "INSERT IGNORE INTO troppda_friends (owner_uuid, friend_uuid) VALUES (?, ?)";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, owner.toString());
            ps.setString(2, friend.toString());
            ps.executeUpdate();
        } catch (Exception ex) {
            TroppdaConstants.LOG.error("FriendDao.insert", ex);
        }
    }

    public static void delete(UUID owner, UUID friend) {
        String sql = "DELETE FROM troppda_friends WHERE owner_uuid = ? AND friend_uuid = ?";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, owner.toString());
            ps.setString(2, friend.toString());
            ps.executeUpdate();
        } catch (Exception e) {
            TroppdaConstants.LOG.error("FriendDao.delete", e);
        }
    }

    /** Полная выборка для прогрева кэша. */
    public static List<Row> findAll() {
        List<Row> out = new ArrayList<>();
        String sql = "SELECT owner_uuid, friend_uuid FROM troppda_friends";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new Row(
                        UUID.fromString(rs.getString("owner_uuid")),
                        UUID.fromString(rs.getString("friend_uuid"))));
            }
        } catch (Exception e) {
            TroppdaConstants.LOG.error("FriendDao.findAll", e);
        }
        return out;
    }
}
