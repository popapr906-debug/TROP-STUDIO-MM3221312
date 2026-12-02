package com.troppda.mod.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Состояние ПДА на клиенте. Обновляется ТОЛЬКО из S2C-пакетов
 * (ClientPacketHandler) и читается PdaBridge'ом для моментальной
 * отрисовки вкладок без лишних запросов к серверу.
 */
public final class ClientDataCache {

    public record Friend(String uuid, String name, String description, boolean online) { }
    public record Member(String uuid, String name, boolean online) { }

    // ── профиль ──
    public static volatile String selfUuid = "";
    public static volatile String selfName = "";
    public static volatile String selfDescription = "";

    // ── друзья ──
    public static final List<Friend> FRIENDS = new CopyOnWriteArrayList<>();

    // ── группа ──
    public static volatile boolean inGroup;
    public static volatile int groupId = -1;
    public static volatile String leaderUuid = "";
    public static volatile String leaderName = "";
    public static final List<Member> MEMBERS = new CopyOnWriteArrayList<>();
    public static volatile boolean hasInvite;
    public static volatile String inviterName = "";

    // ── позиции участников группы (для Xaero-маркеров) ──
    public static final Map<UUID, int[]> POSITIONS = new ConcurrentHashMap<>();

    private ClientDataCache() { }

    public static boolean hasGroup() { return inGroup; }

    public static boolean isLeader() {
        return inGroup && selfUuid.equals(leaderUuid);
    }

    public static void clear() {
        FRIENDS.clear(); MEMBERS.clear(); POSITIONS.clear();
        inGroup = false; groupId = -1; hasInvite = false;
    }

    // ══════════ сериализация в JSON для JavaScript-моста ══════════

    public static JsonObject profileJson() {
        JsonObject p = new JsonObject();
        p.addProperty("uuid", selfUuid);
        p.addProperty("name", selfName.isEmpty()
                ? Minecraft.getInstance().getUser().getName() : selfName);
        p.addProperty("description", selfDescription);
        p.addProperty("maxDescription", 200);
        return p;
    }

    public static JsonArray friendsJson() {
        JsonArray arr = new JsonArray();
        for (Friend f : FRIENDS) {
            JsonObject o = new JsonObject();
            o.addProperty("uuid", f.uuid());
            o.addProperty("name", f.name());
            o.addProperty("description", f.description());
            o.addProperty("online", f.online());
            arr.add(o);
        }
        return arr;
    }

    public static JsonObject groupJson() {
        JsonObject g = new JsonObject();
        g.addProperty("inGroup", inGroup);
        g.addProperty("groupId", groupId);
        g.addProperty("isLeader", isLeader());
        g.addProperty("leaderName", leaderName);
        g.addProperty("maxMembers", 3);
        JsonArray members = new JsonArray();
        for (Member m : MEMBERS) {
            JsonObject o = new JsonObject();
            o.addProperty("uuid", m.uuid());
            o.addProperty("name", m.name());
            o.addProperty("online", m.online());
            members.add(o);
        }
        g.add("members", members);
        g.addProperty("hasInvite", hasInvite);
        g.addProperty("inviterName", inviterName);
        return g;
    }

    public static JsonObject positionsJson() {
        JsonObject p = new JsonObject();
        POSITIONS.forEach((uuid, xyz) -> {
            JsonArray a = new JsonArray();
            a.add(xyz[0]); a.add(xyz[1]); a.add(xyz[2]);
            p.add(uuid.toString(), a);
        });
        return p;
    }
}
