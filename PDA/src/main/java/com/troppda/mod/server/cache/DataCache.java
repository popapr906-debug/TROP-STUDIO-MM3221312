package com.troppda.mod.server.cache;

import com.troppda.mod.database.FriendDao;
import com.troppda.mod.database.GroupDao;
import com.troppda.mod.database.ProfileDao;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Серверный кэш "БД в памяти".
 *
 * Правила:
 *  - чтение  -> всегда из кэша (никогда не блокирует игровой тик);
 *  - запись  -> сначала кэш, затем асинхронная запись в БД (DatabaseManager.async)
 *               и рассылка по сети (ProxySyncHandler);
 *  - при старте кэш прогревается из БД (warmUp).
 */
public final class DataCache {

    public record Profile(UUID uuid, String name, String description) { }

    /** uuid -> профиль. */
    private static final Map<UUID, Profile> PROFILES = new ConcurrentHashMap<>();
    /** имя(нижний регистр) -> uuid. Для поиска "по нику" из ПДА. */
    private static final Map<String, UUID> NAME_INDEX = new ConcurrentHashMap<>();
    /** uuid -> множество uuid'ов его друзей. */
    private static final Map<UUID, Set<UUID>> FRIENDS = new ConcurrentHashMap<>();
    /** uuid -> id группы, в которой игрок состоит. */
    private static final Map<UUID, Integer> GROUP_OF = new ConcurrentHashMap<>();
    /** id группы -> её состав. */
    private static final Map<Integer, GroupEntry> GROUPS = new ConcurrentHashMap<>();

    /** Состав группы (ровно по ТЗ: лидер + 2 слота). */
    public static final class GroupEntry {
        public final int id;
        public volatile UUID leader;
        public volatile UUID member1;   // null = свободно
        public volatile UUID member2;   // null = свободно

        public GroupEntry(int id, UUID leader, UUID member1, UUID member2) {
            this.id = id; this.leader = leader; this.member1 = member1; this.member2 = member2;
        }

        public boolean contains(UUID uuid) {
            return leader.equals(uuid) || uuid.equals(member1) || uuid.equals(member2);
        }

        public int size() {
            return 1 + (member1 != null ? 1 : 0) + (member2 != null ? 1 : 0);
        }

        public boolean hasFreeSlot() { return member1 == null || member2 == null; }
    }

    private DataCache() { }

    // ═══════════════ прогрев из БД (один раз при старте сервера) ═══════════════

    public static CompletableFuture<Void> warmUp() {
        return CompletableFuture.runAsync(() -> {
            ProfileDao.findAll().forEach(p -> {
                PROFILES.put(p.uuid(), p);
                NAME_INDEX.put(p.name().toLowerCase(), p.uuid());
            });
            FriendDao.findAll().forEach(row ->
                    FRIENDS.computeIfAbsent(row.owner(), k -> new CopyOnWriteArraySet<>())
                            .add(row.friend()));
            GroupDao.findAll().forEach(g -> {
                GROUPS.put(g.id, g);
                GROUP_OF.put(g.leader, g.id);
                if (g.member1 != null) GROUP_OF.put(g.member1, g.id);
                if (g.member2 != null) GROUP_OF.put(g.member2, g.id);
            });
        }, com.troppda.mod.database.DatabaseManager.executor());
    }

    // ════════════════ доступ (для менеджеров; только серверный поток/async) ════════════════

    public static Profile profile(UUID uuid) { return PROFILES.get(uuid); }
    public static UUID uuidByName(String name) { return NAME_INDEX.get(name.toLowerCase()); }

    public static void putProfile(UUID uuid, String name, String description) {
        Profile old = PROFILES.get(uuid);
        if (old != null) NAME_INDEX.remove(old.name().toLowerCase());
        PROFILES.put(uuid, new Profile(uuid, name, description));
        NAME_INDEX.put(name.toLowerCase(), uuid);
    }

    public static Set<UUID> friendsOf(UUID uuid) {
        return FRIENDS.computeIfAbsent(uuid, k -> new CopyOnWriteArraySet<>());
    }

    public static void addFriendship(UUID owner, UUID friend) { friendsOf(owner).add(friend); }
    public static void removeFriendship(UUID owner, UUID friend) {
        Set<UUID> set = FRIENDS.get(owner);
        if (set != null) set.remove(friend);
    }

    public static Integer groupIdOf(UUID uuid) { return GROUP_OF.get(uuid); }
    public static GroupEntry group(int id) { return GROUPS.get(id); }
    public static GroupEntry groupOf(UUID uuid) {
        Integer id = GROUP_OF.get(uuid);
        return id == null ? null : GROUPS.get(id);
    }

    public static void putGroup(GroupEntry entry) {
        GROUPS.put(entry.id, entry);
        GROUP_OF.put(entry.leader, entry.id);
        if (entry.member1 != null) GROUP_OF.put(entry.member1, entry.id);
        if (entry.member2 != null) GROUP_OF.put(entry.member2, entry.id);
    }

    public static void removeGroup(int id) {
        GroupEntry entry = GROUPS.remove(id);
        if (entry == null) return;
        GROUP_OF.remove(entry.leader, id);
        if (entry.member1 != null) GROUP_OF.remove(entry.member1, id);
        if (entry.member2 != null) GROUP_OF.remove(entry.member2, id);
    }

    public static void unlinkFromGroup(UUID uuid) { GROUP_OF.remove(uuid); }

    // ── статистика для логов ──
    public static int profileCount() { return PROFILES.size(); }
    public static int friendshipCount() { return FRIENDS.values().stream().mapToInt(Set::size).sum(); }
    public static int groupCount() { return GROUPS.size(); }

    public static void clear() {
        PROFILES.clear(); NAME_INDEX.clear(); FRIENDS.clear();
        GROUPS.clear(); GROUP_OF.clear();
    }
}
