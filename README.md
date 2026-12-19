# Guess the Number Online

Многопользовательская Android-игра: сервер загадывает число от 1 до 100, игроки соревнуются (2–8 человек). Раунд длится 60 секунд.

Стек: Java 21, Spring Boot, Netty, H2, JWT, Maven, Android SDK, Gradle.

## Запуск серверов

Требуются Java 21 и Maven. В корне проекта:

```bash
bash scripts/init-env.sh
mvn clean package
```

Первый терминал:

```bash
bash scripts/start-web.sh
```

Второй терминал:

```bash
bash scripts/start-game.sh
```

REST API — 8080, TCP — 9000. Проверка: `curl --noproxy '*' http://127.0.0.1:8080/health`.

## Android

Открыть папку `android-client` в Android Studio (SDK 35), запустить два эмулятора.

Настройки клиента: адрес 10.0.2.2, REST 8080, TCP 9000, TLS выключен (только локальная разработка).

Сборка APK:

```bash
cd android-client
./gradlew assembleDebug
```

Файл: `app/build/outputs/apk/debug/app-debug.apk`.

## Тестирование

При запущенных обоих серверах:

```bash
NO_PROXY=127.0.0.1,localhost no_proxy=127.0.0.1,localhost python3 scripts/smoke_test.py
NO_PROXY=127.0.0.1,localhost no_proxy=127.0.0.1,localhost python3 scripts/load_test.py --count 50
```

## Структура

- `common` — общие классы и JWT.
- `web-server` — REST API, авторизация, H2, рейтинг.
- `game-server` — Netty, комнаты и игровая логика.
- `android-client` — мобильное приложение.
- `scripts` — запуск и тесты.
- `deploy` — конфигурации Nginx и systemd для VPS.

Для публичного запуска необходимы HTTPS и TLS. Активные матчи хранятся в памяти игрового сервера; результаты — в H2.