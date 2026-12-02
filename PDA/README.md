# TROPPDA — мод для Minecraft 1.20.1 (Forge 47.4.0, Java 17)

Карманный ПДА: профиль с описанием (до 200 символов), друзья со статусами,
группы до 3 человек с live-маркерами на Xaero's Minimap / World Map.

## Структура
- com.troppda.mod           — главный класс, прокси (Client/Server)
- com.troppda.mod.client    — KeyBinding "P", PdaScreen (JavaFX WebView),
                              PdaBridge (JSObject), XaeroIntegration (рефлексия)
- com.troppda.mod.server    — менеджеры (Profile/Friend/Group), кэш, presence
- com.troppda.mod.network   — SimpleChannel (16 пакетов) + ProxySyncHandler
                              (BungeeCord/Velocity, канал troppda:sync)
- com.troppda.mod.database  — HikariCP + JDBC DAO (MySQL / SQLite)
- com.troppda.mod.config    — config/troppda/troppda.json
- assets/troppda/pda/       — HTML+CSS+JS интерфейс ПДА

## Сборка
    ./gradlew build        # jar в build/libs (HikariCP зашейден)

## Конфиг
config/troppda/troppda.json: mode = standalone | network
(пример для сети — в docs/ этого архива и на странице проекта)
