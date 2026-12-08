# Contributing

## Быстрый старт

1. Установите **JDK 21+** (для текущей сборки используется JDK 25), Git.
2. Клонируйте репозиторий и откройте папку `EuRoLux-MultiAccount`.
3. Проверка окружения:
   ```powershell
   .\scripts\check-env.ps1
   ```
4. Сборка/тесты (из корня):
   ```powershell
   $env:JAVA_HOME="$env:TEMP\jdk25\out\jdk-25.0.5.1+2"   # пример для этой машины
   .\gradlew.bat :core:test --console=plain --no-daemon
   .\gradlew.bat check --console=plain --no-daemon
   ```

## Окружение

- Проект **Windows-first**: IPC построен на Windows named pipes, целевая платформа — Windows 10/11 x64.
- Общее требование — **JDK 21+**. Текущая сборка (Loom 1.19) проверяется на JDK 25.
- На машине мейнтейнера JDK 25 установлен локально, путь может отличаться от вашего:
  ```powershell
  $env:JAVA_HOME="$env:TEMP\jdk25\out\jdk-25.0.5.1+2"
  ```
  Если у вас JDK установлен в другое место, укажите свой путь к корню JDK 25 (или JDK 21+).

## Структура

- `core/` — протокол, IPC, общие модели (без зависимостей на Minecraft/JavaFX).
- `desktop/` — JavaFX-приложение.
- `fabric-mod/` — Fabric-клиентский мод (Minecraft 1.21.11).
- `docs/` — архитектура, протокол, ADR, roadmap, security.

## Правила

- Java toolchain: **21** (см. `gradle.properties` / `build.gradle`).
- Не коммитьте секреты: токены, refresh token, `session.json`, логи с персональными данными.
- Предпочитайте маленькие PR с понятным описанием и шагами проверки.
- Перед PR запускайте `.\gradlew.bat check` (или минимум `:core:test`).
- Для изменений протокола обновляйте `docs/protocol.md` и при необходимости ADR.

## Ветки / PR

- `main` — стабильная ветка.
- Фичи: `feat/<short-name>`, фиксы: `fix/<short-name>`.
- В PR укажите: что изменено, как проверить, риски/ограничения.