package com.troppda.mod.server.manager;

import com.google.gson.JsonObject;
import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.database.DatabaseManager;
import com.troppda.mod.database.GroupDao;
import com.troppda.mod.network.PacketHandler;
import com.troppda.mod.network.ProxySyncHandler;
import com.troppda.mod.network.S2CGroupStatusPacket;
import com.troppda.mod.server.PresenceTracker;
import com.troppda.mod.server.cache.DataCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * GroupManager — таблица troppda_groups (leader, member1, member2)
 * и troppda_invites (pending-приглашения).
 *
 * Правила (по ТЗ):
 *  - максимум 3 участника: лидер + 2;
 *  - приглашает только лидер (по нику);
 *  - приглашённый принимает/отклоняет из ПДА;
 *  - выйти может любой участник; выход лидера = роспуск;
 *  - распустить группу может только лидер.
 *
 * После каждой мутации всем затронутым онлайн-игрокам этого сервера
 * отправляется свежий S2CGroupStatusPacket, а в сеть — событие
 * через плагин-канал (GROUP_* типы ProxySyncHandler).
 */
public final class GroupManager {

    private static final GroupManager INSTANCE = new GroupManager();
    public static GroupManager get() { return INSTANCE; }
    private GroupManager() { }

    // ═══════════════════ создание ═══════════════════

    public void createGroup(UUID leaderUuid) {
        if (DataCache.groupOf(leaderUuid) != null) {
            TroppdaSay.warnOwner(leaderUuid, "Вы уже состоите в группе");
            return;
        }
        // Синхронно создаём строку в БД на db-потоке, id нужен сразу.
        // Используем join() вне серверного потока: метод вызывается из
        // enqueueWork сетевого хэндлера -> уходим в async-цепочку.
        DatabaseManager.async(() -> {
            int id = GroupDao.insert(leaderUuid);
            DataCache.putGroup(new DataCache.GroupEntry(id, leaderUuid, null, null));
            JsonObject json = new JsonObject();
            json.addProperty("groupId", id);
            json.addProperty("leader", leaderUuid.toString());
            ProxySyncHandler.send(ProxySyncHandler.Type.GROUP_CREATE, json);
            pushGroupToUuid(leaderUuid);
            TroppdaSay.info(leaderUuid, "Группа #" + id + " создана. Пригласите до 2 игроков.");
        });
    }

    // ═══════════════════ приглашение ═══════════════════

    public void invite(UUID leaderUuid, String targetName) {
        DataCache.GroupEntry group = DataCache.groupOf(leaderUuid);
        if (group == null || !group.leader.equals(leaderUuid)) {
            TroppdaSay.warnOwner(leaderUuid, "Приглашать может только лидер группы");
            return;
        }
        if (!group.hasFreeSlot()) {
            TroppdaSay.warnOwner(leaderUuid, "Группа заполнена (максимум 3)");
            return;
        }
        UUID target = DataCache.uuidByName(targetName);
        if (target == null) {
            TroppdaSay.warnOwner(leaderUuid, "Игрок " + targetName + " не найден");
            return;
        }
        if (group.contains(target)) {
            TroppdaSay.warnOwner(leaderUuid, targetName + " уже в группе");
            return;
        }
        if (DataCache.groupOf(target) != null) {
            TroppdaSay.warnOwner(leaderUuid, targetName + " уже состоит в другой группе");
            return;
        }

        DatabaseManager.async(() -> GroupDao.insertInvite(group.id, target, leaderUuid));

        // Если цель на ЭТОМ сервере — её ПДА сразу покажет приглашение.
        // Если на другом — событие GROUP_INVITE уйдёт плагин-каналом,
        // и тот сервер доставит приглашение локально.
        JsonObject json = new JsonObject();
        json.addProperty("groupId", group.id);
        json.addProperty("target", target.toString());
        json.addProperty("inviter", leaderUuid.toString());
        ProxySyncHandler.send(ProxySyncHandler.Type.GROUP_INVITE, json);
        pushGroupToUuid(target);
    }

    // ═══════════════════ принятие / отказ ═══════════════════

    public void acceptInvite(UUID uuid) {
        DatabaseManager.async(() -> {
            GroupDao.Invite invite = GroupDao.findLatestInvite(uuid);
            if (invite == null) {
                TroppdaSay.warnOwner(uuid, "Приглашений нет");
                return;
            }
            DataCache.GroupEntry group = DataCache.group(invite.groupId());
            if (group == null || !group.hasFreeSlot() || DataCache.groupOf(uuid) != null) {
                GroupDao.deleteInvite(invite.groupId(), uuid);
                TroppdaSay.warnOwner(uuid, "Приглашение устарело");
                pushGroupToUuid(uuid);
                return;
            }
            // Занимаем первый свободный слот.
            if (group.member1 == null) group.member1 = uuid; else group.member2 = uuid;
            GroupDao.setMember(group.id, group.member1, group.member2);
            GroupDao.deleteInvite(invite.groupId(), uuid);
            DataCache.putGroup(group);

            JsonObject json = new JsonObject();
            json.addProperty("groupId", group.id);
            json.addProperty("member", uuid.toString());
            ProxySyncHandler.send(ProxySyncHandler.Type.GROUP_JOIN, json);

            pushGroupToAll(group);
        });
    }

    public void declineInvite(UUID uuid) {
        DatabaseManager.async(() -> {
            GroupDao.Invite invite = GroupDao.findLatestInvite(uuid);
            if (invite != null) GroupDao.deleteInvite(invite.groupId(), uuid);
            pushGroupToUuid(uuid);
        });
    }

    // ═══════════════════ выход / роспуск ═══════════════════

    public void leaveGroup(UUID uuid) {
        DatabaseManager.async(() -> {
            DataCache.GroupEntry group = DataCache.groupOf(uuid);
            if (group == null) return;

            if (group.leader.equals(uuid)) {
                // Выход лидера по ТЗ = роспуск группы.
                disbandInternal(group);
                return;
            }
            if (uuid.equals(group.member1)) group.member1 = null;
            else if (uuid.equals(group.member2)) group.member2 = null;
            GroupDao.setMember(group.id, group.member1, group.member2);
            DataCache.unlinkFromGroup(uuid);

            JsonObject json = new JsonObject();
            json.addProperty("groupId", group.id);
            json.addProperty("member", uuid.toString());
            ProxySyncHandler.send(ProxySyncHandler.Type.GROUP_LEAVE, json);

            pushGroupToUuid(uuid);      // бывшему участнику — пустая группа
            pushGroupToAll(group);      // оставшимся — обновлённый состав
        });
    }

    public void disbandGroup(UUID leaderUuid) {
        DatabaseManager.async(() -> {
            DataCache.GroupEntry group = DataCache.groupOf(leaderUuid);
            if (group == null || !group.leader.equals(leaderUuid)) {
                TroppdaSay.warnOwner(leaderUuid, "Распустить группу может только лидер");
                return;
            }
            disbandInternal(group);
        });
    }

    private void disbandInternal(DataCache.GroupEntry group) {
        GroupDao.delete(group.id);                    // + cascade инвайтов
        List<UUID> affected = new ArrayList<>();
        affected.add(group.leader);
        if (group.member1 != null) affected.add(group.member1);
        if (group.member2 != null) affected.add(group.member2);
        DataCache.removeGroup(group.id);

        JsonObject json = new JsonObject();
        json.addProperty("groupId", group.id);
        json.addProperty("leader", group.leader.toString());
        ProxySyncHandler.send(ProxySyncHandler.Type.GROUP_DISBAND, json);

        for (UUID member : affected) {
            pushGroupToUuid(member);                  // всем — пустая группа
            TroppdaSay.info(member, "Группа #" + group.id + " распущена");
        }
    }

    // ═══════════════════ синхронизация клиентов ═══════════════════

    /** Отправить статус группы игроку (логин / запрос / мутация). */
    public void pushGroupTo(ServerPlayer player) {
        pushGroupToUuid(player.getUUID());
    }

    private void pushGroupToUuid(UUID uuid) {
        ServerPlayer player = playerOf(uuid);
        if (player == null) return;

        DataCache.GroupEntry group = DataCache.groupOf(uuid);
        GroupDao.Invite invite = PresenceTracker.isLocal(uuid)
                ? GroupDao.findLatestInvite(uuid) : null;   // инвайты читаем из БД

        if (group == null) {
            boolean hasInvite = invite != null;
            String inviterName = hasInvite ? nameOf(invite.inviterUuid()) : "";
            PacketHandler.CHANNEL.send(PacketHandler.target(player),
                    S2CGroupStatusPacket.empty(hasInvite, inviterName));
            return;
        }

        List<S2CGroupStatusPacket.Member> members = new ArrayList<>();
        addMember(members, group.leader);
        addMember(members, group.member1);
        addMember(members, group.member2);

        boolean hasInvite = invite != null && invite.groupId() != group.id;
        String inviterName = hasInvite ? nameOf(invite.inviterUuid()) : "";

        PacketHandler.CHANNEL.send(PacketHandler.target(player), new S2CGroupStatusPacket(
                true, group.id, group.leader.toString(), nameOf(group.leader),
                members, hasInvite, inviterName));
    }

    private void pushGroupToAll(DataCache.GroupEntry group) {
        pushGroupToUuid(group.leader);
        if (group.member1 != null) pushGroupToUuid(group.member1);
        if (group.member2 != null) pushGroupToUuid(group.member2);
    }

    private void addMember(List<S2CGroupStatusPacket.Member> list, UUID uuid) {
        if (uuid == null) return;
        list.add(new S2CGroupStatusPacket.Member(
                uuid.toString(), nameOf(uuid), PresenceTracker.isOnline(uuid)));
    }

    private String nameOf(UUID uuid) {
        DataCache.Profile p = DataCache.profile(uuid);
        return p == null ? "?" : p.name();
    }

    private static ServerPlayer playerOf(UUID uuid) {
        var server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.getPlayerList().getPlayer(uuid);
    }

    // ═══════════════ применение событий с других серверов сети ═══════════

    /** Обновление состава группы, пришедшее плагин-каналом. */
    public void applyRemoteGroupChange(int groupId) {
        // Источник правды — общая БД: перечитываем группу из неё,
        // обновляем кэш и пушим всем локальным участникам.
        DatabaseManager.async(() -> {
            DataCache.GroupEntry fresh = GroupDao.findById(groupId);
            // Сначала чистим старые привязки
            DataCache.GroupEntry old = DataCache.group(groupId);
            if (old != null) DataCache.removeGroup(groupId);
            if (fresh == null) {
                if (old != null) {
                    pushGroupToUuid(old.leader);
                    if (old.member1 != null) pushGroupToUuid(old.member1);
                    if (old.member2 != null) pushGroupToUuid(old.member2);
                }
                return;
            }
            DataCache.putGroup(fresh);
            pushGroupToUuid(fresh.leader);
            if (fresh.member1 != null) pushGroupToUuid(fresh.member1);
            if (fresh.member2 != null) pushGroupToUuid(fresh.member2);
        });
    }

    /** Доставка приглашения игроку, который онлайн на ЭТОМ сервере. */
    public void applyRemoteInvite(UUID target, UUID inviter, int groupId) {
        pushGroupToUuid(target);
        TroppdaSay.info(target, nameOf(inviter) + " приглашает вас в группу #" + groupId);
    }
}
