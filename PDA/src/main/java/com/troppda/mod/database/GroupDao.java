package com.troppda.mod.database;

import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.server.cache.DataCache;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DAO групп. Группы хранятся ровно как в ТЗ: одна строка —
 * leader + member1 + member2 (NULL = свободный слот).
 * Плюс таблица troppda_invites для pending-приглашений.
 */
public final class GroupDao {

    public record Invite(int groupId, UUID targetUuid, UUID inviterUuid) { }

    private GroupDao() { }

    // ═══════════════ группы ═══════════════

    /** Создать группу; возвращает сгенерированный id. */
    public static int insert(UUID leader) {
        String sql = "INSERT INTO troppda_groups (leader, member1, member2) VALUES (?, NULL, NULL)";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, leader.toString());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return keys.getInt(1);
            }
        } catch (Exception e) {
            TroppdaConstants.LOG.error("GroupDao.insert", e);
        }
        return -1;
    }

    /** Обновить слоты участников (в т.ч. обнулить при выходе). */
    public static void setMember(int groupId, UUID member1, UUID member2) {
        String sql = "UPDATE troppda_groups SET member1 = ?, member2 = ? WHERE id = ?";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            setNullableUuid(ps, 1, member1);
            setNullableUuid(ps, 2, member2);
            ps.setInt(3, groupId);
            ps.executeUpdate();
        } catch (Exception e) {
            TroppdaConstants.LOG.error("GroupDao.setMember", e);
        }
    }

    /** Удалить группу и ВСЕ её инвайты (ручной cascade — переносимо). */
    public static void delete(int groupId) {
        try (Connection c = DatabaseManager.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM troppda_invites WHERE group_id = ?")) {
                ps.setInt(1, groupId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM troppda_groups WHERE id = ?")) {
                ps.setInt(1, groupId);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            TroppdaConstants.LOG.error("GroupDao.delete", e);
        }
    }

    public static DataCache.GroupEntry findById(int groupId) {
        String sql = "SELECT id, leader, member1, member2 FROM troppda_groups WHERE id = ?";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return readEntry(rs);
            }
        } catch (Exception e) {
            TroppdaConstants.LOG.error("GroupDao.findById", e);
        }
        return null;
    }

    /** Полная выборка — прогрев кэша. */
    public static List<DataCache.GroupEntry> findAll() {
        List<DataCache.GroupEntry> out = new ArrayList<>();
        String sql = "SELECT id, leader, member1, member2 FROM troppda_groups";
        try (Connection c = DatabaseManager.getConnection();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(readEntry(rs));
        } catch (Exception e) {
            TroppdaConstants.LOG.error("GroupDao.findAll", e);
        }
        return out;
    }

    private static DataCache.GroupEntry readEntry(ResultSet rs) throws java.sql.SQLException {
        return new DataCache.GroupEntry(
                rs.getInt("id"),
                UUID.fromString(rs.getString("leader")),
                nullableUuid(rs, "member1"),
                nullableUuid(rs, "member2"));
    }

    // ═══════════════ приглашения ═══════════════

    public static void insertInvite(int groupId, UUID target, UUID inviter) {
        String sql = "INSERT OR IGNORE INTO troppda_invites (group_id, target_uuid, inviter_uuid) "
                + "VALUES (?, ?, ?)";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, groupId);
            ps.setString(2, target.toString());
            ps.setString(3, inviter.toString());
            ps.executeUpdate();
        } catch (Exception e) {
            tryInviteMysql(groupId, target, inviter);
        }
    }

    private static void tryInviteMysql(int groupId, UUID target, UUID inviter) {
        String sql = "INSERT IGNORE INTO troppda_invites (group_id, target_uuid, inviter_uuid) VALUES (?, ?, ?)";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, groupId);
            ps.setString(2, target.toString());
            ps.setString(3, inviter.toString());
            ps.executeUpdate();
        } catch (Exception ex) {
            TroppdaConstants.LOG.error("GroupDao.insertInvite", ex);
        }
    }

    /** Последнее приглашение игрока (ПДА показывает его; принять/отклонить). */
    public static Invite findLatestInvite(UUID target) {
        String sql = "SELECT group_id, target_uuid, inviter_uuid FROM troppda_invites "
                + "WHERE target_uuid = ? ORDER BY created_at DESC LIMIT 1";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, target.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new Invite(rs.getInt("group_id"),
                            UUID.fromString(rs.getString("target_uuid")),
                            UUID.fromString(rs.getString("inviter_uuid")));
                }
            }
        } catch (Exception e) {
            TroppdaConstants.LOG.error("GroupDao.findLatestInvite", e);
        }
        return null;
    }

    public static void deleteInvite(int groupId, UUID target) {
        String sql = "DELETE FROM troppda_invites WHERE group_id = ? AND target_uuid = ?";
        try (Connection c = DatabaseManager.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, groupId);
            ps.setString(2, target.toString());
            ps.executeUpdate();
        } catch (Exception e) {
            TroppdaConstants.LOG.error("GroupDao.deleteInvite", e);
        }
    }

    // ── помощники NULL-безопасного UUID ──
    private static void setNullableUuid(PreparedStatement ps, int index, UUID uuid) throws java.sql.SQLException {
        if (uuid == null) ps.setNull(index, java.sql.Types.CHAR);
        else ps.setString(index, uuid.toString());
    }

    private static UUID nullableUuid(ResultSet rs, String column) throws java.sql.SQLException {
        String value = rs.getString(column);
        return value == null ? null : UUID.fromString(value);
    }
}
