package com.troppda.mod.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.troppda.mod.client.fx.PdaFxRuntime;
import com.troppda.mod.network.*;

/**
 * ДВУСТОРОННИЙ мост JavaScript <-> Java (через JSObject).
 *
 * JS -> Java:  window.java.saveDescription("текст") и т.д.
 *              Все методы возвращают JSON-строку {ok:true/false, error?...}.
 * Java -> JS:  window.troppdaPush(type, json) — прилетает из ClientPacketHandler,
 *              когда сервер прислал S2C-пакет (профиль/друзья/группа/статусы).
 *
 * Экземпляр регистрируется как window.java в PdaFxRuntime#setBridge.
 */
public class PdaBridge {

    private static final Gson GSON = new Gson();
    private static PdaFxRuntime runtime;   // для push'ей из пакетных хэндлеров

    private final PdaFxRuntime fx;

    public PdaBridge(PdaFxRuntime fx) {
        this.fx = fx;
        runtime = fx;
    }

    // ═══════════════ методы, вызываемые из JavaScript ═══════════════

    public String ping() {
        return "{\"ok\":true,\"pong\":\"" + System.currentTimeMillis() + "\"}";
    }

    /** Снимок локального кэша клиента — мгновенная отрисовка вкладок. */
    public String getStateJson() {
        JsonObject root = new JsonObject();
        root.add("profile", ClientDataCache.profileJson());
        root.add("friends", ClientDataCache.friendsJson());
        root.add("group", ClientDataCache.groupJson());
        root.add("positions", ClientDataCache.positionsJson());
        return GSON.toJson(root);
    }

    // ── Профиль ──
    public String saveDescription(String description) {
        if (description == null || description.length() > 200) {
            return err("Описание не длиннее 200 символов");
        }
        PacketHandler.CHANNEL.sendToServer(new C2SProfileUpdatePacket(description));
        return ok();
    }

    // ── Друзья ──
    public String addFriend(String name) {
        if (name == null || name.isBlank() || name.length() > 16) return err("Некорректный ник");
        PacketHandler.CHANNEL.sendToServer(new C2SFriendAddPacket(name.trim()));
        return ok();
    }

    public String removeFriend(String name) {
        PacketHandler.CHANNEL.sendToServer(new C2SFriendRemovePacket(name));
        return ok();
    }

    // ── Группа ──
    public String createGroup() {
        PacketHandler.CHANNEL.sendToServer(new C2SGroupCreatePacket());
        return ok();
    }

    public String inviteToGroup(String name) {
        if (name == null || name.isBlank() || name.length() > 16) return err("Некорректный ник");
        PacketHandler.CHANNEL.sendToServer(new C2SGroupInvitePacket(name.trim()));
        return ok();
    }

    public String acceptInvite() {
        PacketHandler.CHANNEL.sendToServer(new C2SGroupAcceptPacket());
        return ok();
    }

    public String declineInvite() {
        PacketHandler.CHANNEL.sendToServer(new C2SGroupDeclinePacket());
        return ok();
    }

    public String leaveGroup() {
        PacketHandler.CHANNEL.sendToServer(new C2SGroupLeavePacket());
        return ok();
    }

    public String disbandGroup() {
        PacketHandler.CHANNEL.sendToServer(new C2SGroupDisbandPacket());
        return ok();
    }

    /** Явный запрос полной синхронизации (вкладка "обновить"). */
    public String requestSync() {
        PacketHandler.CHANNEL.sendToServer(new C2SRequestSyncPacket());
        return ok();
    }

    // ═══════════════ пуш Java -> JavaScript ═══════════════

    /** Вызывается хэндлерами S2C-пакетов на клиенте. */
    public static void push(String type, JsonObject json) {
        if (runtime != null) runtime.push(type, GSON.toJson(json));
    }

    // ── утилиты ──
    private static String ok() { return "{\"ok\":true}"; }
    private static String err(String message) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("error", message);
        return GSON.toJson(o);
    }
}
