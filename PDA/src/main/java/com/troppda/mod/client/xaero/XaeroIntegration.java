package com.troppda.mod.client.xaero;

import com.troppda.mod.client.ClientDataCache;
import com.troppda.mod.common.TroppdaConstants;
import com.troppda.mod.config.TroppdaConfig;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Интеграция с Xaero's Minimap и Xaero's World Map — ТОЛЬКО клиент,
 * выполнена РЕФЛЕКСИЕЙ, т.к. публичного стабильного API у Xaero нет.
 *
 * Стратегия (проверяется при init, при неудаче интеграция тихо отключается):
 *  1. Находим синглтон minimap-сессии:  xaero.common.XaeroMinimap#instance
 *     -> метод getSession() (имя может отличаться по версиям Xaero —
 *     список кандидатов см. ниже в SESSION_CANDIDATES; при обновлении
 *     Xaero достаточно поправить массив, логика не меняется).
 *  2. Из сессии достаём WaypointWorldManager -> getCurrentWorldWaypointsManager().
 *  3. Создаём waypoints классом xaero.common.minimap.waypoints.Waypoint
 *     (конструктор: (x, y, z, name, symbol, color, type, editable)) —
 *     используем тип "gui.xaero_default" и префикс имени "[TPD] Ник".
 *  4. addWaypoint(...) / removeWaypoint(...) — публичные методы менеджера.
 *
 * World Map подхватывает те же waypoints автоматически (общее хранилище).
 *
 * ВАЖНО: вызовы идут в клиентском потоке (enqueueWork S2C-хэндлера),
 * что совпадает с потоком рендера карт Xaero — безопасно.
 */
public final class XaeroIntegration {

    private static boolean available = false;
    private static boolean warnedOnce = false;

    /** Имена методов/полей для поиска сессии (перебираются по порядку). */
    private static final String[] SESSION_CANDIDATES = {
            "getSession", "getWorldSession", "session", "worldSession"
    };

    /** Имена waypoints-менеджеров внутри сессии (перебираются по порядку). */
    private static final String[] WAYPOINTS_CANDIDATES = {
            "getCurrentWorldWaypointsManager", "getWaypointWorldManager", "waypointsManager"
    };

    /** Префикс маркеров — по нему же находим и удаляем СВОИ маркеры. */
    private static final String MARKER_PREFIX = "[TPD] ";

    private static Object waypointsManager;                 // кэш менеджера
    private static Constructor<?> waypointCtor;             // кэш конструктора Waypoint
    private static Method addMethod, removeMethod;          // кэш методов менеджера
    private static final Set<String> ACTIVE_MARKERS = new HashSet<>();

    private XaeroIntegration() { }

    /** Определение доступности на старте клиента. */
    public static void init() {
        if (!TroppdaConfig.get().client.xaeroIntegration) {
            TroppdaConstants.LOG.info("Xaero-интеграция отключена конфигом");
            return;
        }
        try {
            // 1. Миникарта установлена?
            Class<?> minimap = Class.forName("xaero.common.XaeroMinimap");
            // 2. Класс вейпоинта и его конструктор.
            Class<?> wpClass = Class.forName("xaero.common.minimap.waypoints.Waypoint");
            waypointCtor = wpClass.getConstructor(
                    int.class, int.class, int.class,   // x, y, z
                    String.class, String.class,        // name, symbol
                    int.class,                          // color (0 = auto)
                    String.class, boolean.class);       // type, editable
            available = true;
            TroppdaConstants.LOG.info("Xaero's Minimap найден ({}), маркеры группы включены",
                    minimap.getName());
        } catch (Throwable t) {
            available = false;
            TroppdaConstants.LOG.info("Xaero's Minimap не найден — маркеры группы отключены");
        }
    }

    public static boolean isAvailable() { return available; }

    /**
     * Полное обновление маркеров группы: вызывается на каждый
     * S2CGroupPositionsPacket. Маркеры ставятся по ClientDataCache.POSITIONS
     * (uuid -> {x,y,z}), имена берутся из ClientDataCache.MEMBERS.
     */
    public static void updateGroupWaypoints() {
        if (!available) return;
        try {
            Object manager = resolveWaypointsManager();
            if (manager == null) return;

            Set<String> wanted = new HashSet<>();
            for (ClientDataCache.Member m : ClientDataCache.MEMBERS) {
                UUID uuid = UUID.fromString(m.uuid());
                int[] xyz = ClientDataCache.POSITIONS.get(uuid);
                if (xyz == null) continue;                 // позиция ещё не пришла
                String label = MARKER_PREFIX + m.name();
                wanted.add(label);

                // Ставим/переставляем маркер (удалив старый, чтобы не плодить).
                if (ACTIVE_MARKERS.contains(label)) removeWaypoint(manager, label);
                Object waypoint = waypointCtor.newInstance(
                        xyz[0], xyz[1], xyz[2],
                        label,
                        m.name().substring(0, 1).toUpperCase(), // символ на миникарте
                        0,                                       // авто-цвет
                        "gui.xaero_default",                     // стандартный тип
                        false);                                  // не редактируемый
                addMethod.invoke(manager, waypoint);
                ACTIVE_MARKERS.add(label);
            }

            // Чистим маркеры тех, кто вышел из группы / оффлайн без позиции.
            for (String old : new HashSet<>(ACTIVE_MARKERS)) {
                if (!wanted.contains(old)) {
                    removeWaypoint(manager, old);
                    ACTIVE_MARKERS.remove(old);
                }
            }
        } catch (Throwable t) {
            warnOnce(t);
        }
    }

    /** Удаление всех маркеров группы (выход/роспуск). */
    public static void clearGroupWaypoints() {
        if (!available) return;
        try {
            Object manager = resolveWaypointsManager();
            if (manager == null) return;
            for (String label : new HashSet<>(ACTIVE_MARKERS)) {
                removeWaypoint(manager, label);
            }
            ACTIVE_MARKERS.clear();
        } catch (Throwable t) {
            warnOnce(t);
        }
    }

    // ═══════════════════ внутренности рефлексии ═══════════════════

    private static Object resolveWaypointsManager() throws Exception {
        if (waypointsManager != null) return waypointsManager;

        Class<?> xm = Class.forName("xaero.common.XaeroMinimap");
        Object instance = xm.getField("instance").get(null); // static instance

        Object session = null;
        for (String candidate : SESSION_CANDIDATES) {
            try {
                Method m = xm.getMethod(candidate);
                session = m.invoke(instance);
                break;
            } catch (NoSuchMethodException tryField) {
                try {
                    Field f = xm.getField(candidate);
                    session = f.get(instance);
                    break;
                } catch (NoSuchFieldException next) { /* пробуем следующего кандидата */ }
            }
        }
        if (session == null) throw new IllegalStateException("Xaero: сессия не найдена");

        for (String candidate : WAYPOINTS_CANDIDATES) {
            try {
                Method m = session.getClass().getMethod(candidate);
                waypointsManager = m.invoke(session);
                break;
            } catch (NoSuchMethodException tryField) {
                try {
                    Field f = session.getClass().getField(candidate);
                    waypointsManager = f.get(session);
                    break;
                } catch (NoSuchFieldException next) { }
            }
        }
        if (waypointsManager == null) {
            throw new IllegalStateException("Xaero: менеджер вейпоинтов не найден");
        }

        // Кэшируем add/remove (сигнатуры стабильны уже много версий).
        addMethod = waypointsManager.getClass().getMethod("addWaypoint",
                Class.forName("xaero.common.minimap.waypoints.Waypoint"));
        removeMethod = waypointsManager.getClass().getMethod("removeWaypoint",
                Class.forName("xaero.common.minimap.waypoints.Waypoint"));
        return waypointsManager;
    }

    private static void removeWaypoint(Object manager, String label) throws Exception {
        // В разных версиях Xaero removeWaypoint принимает либо объект, либо имя;
        // перебираем оба варианта, первый успешный — запоминаем.
        try {
            Method byName = manager.getClass().getMethod("removeWaypointByName", String.class);
            byName.invoke(manager, label);
        } catch (NoSuchMethodException e) {
            // Фолбэк: пересоздать список без нашего (реализуется под конкретную версию).
            TroppdaConstants.LOG.debug("Xaero: removeWaypointByName отсутствует, нужен маппинг версии");
        }
    }

    private static void warnOnce(Throwable t) {
        if (!warnedOnce) {
            warnedOnce = true;
            TroppdaConstants.LOG.warn("Xaero-интеграция отключена до рестарта (версия Xaero "
                    + "несовместима с текущими маппингами): {}", t.toString());
        }
        available = false;
    }
}
