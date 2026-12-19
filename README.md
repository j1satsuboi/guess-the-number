# Guess the Number Online

Многопользовательская Android-игра: 2–8 игроков угадывают число от 1 до 100. Раунд длится 60 секунд.

Стек: Java 21, Spring Boot, Netty, H2, JWT, Maven, Android SDK, Gradle.

## Запуск серверов

Требуются Java 21 и Maven. Из корня проекта:

```bash
bash scripts/init-env.sh
mvn clean package
```

Подключите MacBook и телефон к одной Wi-Fi сети (можно использовать точку доступа телефона).

Первый терминал:

```bash
WEB_BIND=0.0.0.0 bash scripts/start-web.sh
```

Второй терминал:

```bash
GAME_BIND=0.0.0.0 bash scripts/start-game.sh
```

REST API — 8080, TCP — 9000. Проверка: `curl --noproxy '*' http://127.0.0.1:8080/health`.

## Сборка APK

Откройте `android-client` в Android Studio (SDK 35). Для телефона в локальной сети:

```bash
cd android-client
./gradlew assembleDebug -PserverHost="$(ipconfig getifaddr en0)"
```

Для эмулятора: `./gradlew assembleDebug` (адрес 10.0.2.2).

APK: `app/build/outputs/apk/debug/app-debug.apk`.

Установите APK на два устройства или используйте клонирование приложения. Зарегистрируйте два аккаунта и нажмите «Найти игру». Адрес сервера задаётся при сборке, внутри приложения вводить его не нужно. Если IP MacBook изменится, пересоберите APK. Локальный debug-режим используйте только для тестирования в доверенной сети.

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
- `deploy` — Nginx и systemd для VPS.

Для публичного запуска настройте HTTPS/TLS на VPS и соберите APK с доменом сервера (`-PserverHost=домен -PserverTls=true`). Активные матчи хранятся в памяти игрового сервера; результаты — в H2.