# PrivateGram for Android

Android-клиент для [PrivateGram](https://privategram.duckdns.org) на базе Telegram for Android `v13.1.1` (MTProto API layer 232).

- Скачать APK: [privategram.duckdns.org/apk/PrivateGram.apk](https://privategram.duckdns.org/apk/PrivateGram.apk) или во вкладке [Releases](https://github.com/vederl/PrivateGram-Android/releases)
- Сайт и документация плагинов/ботов: [privategram.duckdns.org](https://privategram.duckdns.org)
- Канал: [@privategram_officiall](https://t.me/privategram_officiall)
- Поддержка: [@vederl](https://t.me/vederl)

## Возможности

- **Работа без VPN:** основное подключение идёт по FakeTLS (`0xee`) на порт `443` с автоматическим резервом на `2398` (см. `ConnectionsManager.cpp`).
- **Оформление:** встроенные прозрачные темы **MawGram Glass** и **MawGram Clear**, переключение стиля интерфейса (`M3 Expressive`, обычный или классический), настройка карточки профиля/кошелька и снежинок в `PrivateGramSettingsActivity`.
- **Плагины (`.marp`, `.plugin`, `.pgplug`):** встроенный Python-движок Margelet со слоем совместимости для плагинов exteraGram (`base_plugin`, `plugin_settings`, `mandre_lib`, PyPI-зависимости) и сохранением настроек между перезапусками.
- **ИИ-редактор и плеер:** встроенный `AIEditorAlert` (работает через серверный OctavAPI) и музыкальный плеер.
- **Автообновление в приложении:** `PrivateGramUpdater` проверяет `https://privategram.duckdns.org/apk/version.json`, скачивает APK с прогресс-баром и сразу открывает системный установщик Android.

## Сборка

Локальная сборка через Gradle (требуется JDK 17+, Android SDK `compileSdk 36`, `build-tools 36.0.0`, NDK `27.2.12479018`, минимум Android 6.0 / API 23):

```bash
./gradlew :TMessagesProj_App:assembleAfatDebug
```

CI-конфигурация находится в [.github/workflows/build-apk.yml](.github/workflows/build-apk.yml).

## Лицензия

Основано на [Telegram for Android](https://github.com/DrKLO/Telegram) — распространяется по лицензии **GNU GPL v2 or later** ([LICENSE](LICENSE)).
