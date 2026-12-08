# EuRoLux MultiAccount

**EuRoLux MultiAccount** — десктопное JavaFX-приложение для Windows, которое управляет
несколькими аккаунтами Minecraft (клиент-мод **Fabric**, игра **Minecraft 1.21.11**) и
позволяет вести их как один «мультиаккаунт»: несколько клиентов с разных аккаунтов, режимы
Independent / Broadcast / Hybrid, единый UI управления.

Проект находится в стадии разработки **этапа 0–2**: каркас Gradle-модулей, протокол IPC,
транспорт Windows named pipe. Протокол, framing и named pipe уже реализованы в `core` и покрыты
тестами; desktop и fabric-mod пока в виде каркаса. Полноценный продукт ещё не готов.

## Что входит в архитектуру

- **core** — платформенно-независимая часть: модель сообщений протокола (UTF-8 JSON,
  длина-префикс 4 байта LE + payload, максимум 1 MiB), named-pipe транспорт для Windows.
- **desktop** — JavaFX UI: список аккаунтов, запуск клиентов, broadcast, emergency stop,
  отображение состояния (state/fps) через IPC.
- **fabric-mod** — клиентский Fabric-мод: подключение к named pipe, семантические действия
  (move / look / attack / use / stop), edge-trigger для attack/use, heartbeat, rate limit.

## Текущий статус

| Этап | Содержание | Статус |
| --- | --- | --- |
| 0 | Проверка версий Minecraft/Fabric + PoC named pipe между двумя Java-процессами | **Код/тесты PoC готовы локально**: протокол, frame codec и Win32 named pipe реализованы, `:core:test` зелёный; round-trip desktop↔mod ещё не подтверждён |
| 1 | Каркас Gradle-модулей core/desktop/fabric-mod, Java 21, JavaFX, Loom, JUnit, CI | **Каркас есть**: desktop — JavaFX-scaffold, fabric-mod — scaffold мода; полный `check` пока не зелёный |
| 2 | Протокол IPC (сообщения, framing, действия) + unit/integration тесты | **Реализован в `core`** (unit-тесты зелёные); runtime-склейка desktop/mod — в процессе |
| 3 | OAuth (MSA → Xbox Live → XSTS → Minecraft Services) + refresh token в DPAPI | Не начат |
| 4 | Лаунчер: version manifest, Fabric profile, SHA1, gameDir на аккаунт | Не начат |
| 5 | Запуск клиентов, IPC сессии, state/fps | **В процессе** (только каркас): desktop — `IpcService`-заготовка; fabric-mod читает `session.json` и подключается к pipe, e2e не проверен |
| 6 | Семантические команды, broadcast, rate limit | Не начат |
| 7 | UI MultiView, broadcast control, emergency stop | Не начат |
| 8 | «Один экран»: нативный тайлинг окон / WGC / fallback | Не начат (решать позже) |
| 9 | Профили Performance / Balanced / Quality | Не начат |
| 10 | Тесты E2E, performance/soak, CI на Windows | В процессе (пока только unit-тесты `core`/`desktop`) |
| 11 | Поставка (личная сборка / установщик) | Не начат |

## Требования

- Windows 10/11 x64 (named pipe IPC), 64-bit JDK 21+ (для сборки — JDK 25 с Loom 1.19).
- Рекомендуемый объём ОЗУ: от 32 ГБ для 10–15 клиентов (с запасом под JVM/launcher).

## Сборка и тесты

```powershell
# из корня проекта
.\scripts\build.ps1                 # ./gradlew build
.\scripts\build.ps1 test            # ./gradlew test
.\scripts\check-env.ps1             # проверка окружения (Windows, JDK, RAM)
```

CI: `.github/workflows/ci.yml` — Windows runner, JDK 25, `./gradlew check`.

## Проверка

```powershell
# JDK 25, используемый локально на машине мейнтейнера (путь может отличаться)
$env:JAVA_HOME="$env:TEMP\jdk25\out\jdk-25.0.5.1+2"

# протокол, framing и Win32 named pipe (транспорт)
.\gradlew.bat :core:test --console=plain --no-daemon

# JavaFX-каркас desktop
.\gradlew.bat :desktop:test --console=plain --no-daemon
```

`:core:test` — зелёный. Полный `.\gradlew.bat check` (включая сборку мода и CI-набор) пока
не является зелёной проверкой: fabric-mod находится в стадии scaffold.

## Структура

```
core/        com.eurolux.core.protocol.*  — модель сообщений и codec
            com.eurolux.core.pipe.*      — Transport, FrameCodec, win/* (JNA named pipe)
desktop/    com.eurolux.desktop.*        — JavaFX UI, IpcService
fabric-mod/ com.eurolux.fabric.*        — клиентский мод
docs/       архитектура, протокол, ADR, roadmap, security, glossary
scripts/    build.ps1, check-env.ps1
```

## Дизайн-решения (ADR)

- `docs/adr/0001-ipc-named-pipes.md` — IPC: Windows named pipes (MVP), fallback обсуждался.
- `docs/adr/0002-authentication.md` — OAuth: PKCE loopback (рекомендация) + device code fallback.
- `docs/adr/0003-window-embedding.md` — «одно окно»: нативный тайлинг первым (MVP).
- `docs/adr/0004-broadcast-semantics.md` — Independent / Broadcast / Hybrid.
- `docs/security.md` — threat model и mitigations.
- `docs/glossary.md` — термины.

## Что не входит в MVP

- Полноценный ввод в каждом тайле (нативный тайлинг).
- Windows Graphics Capture / SetParent.
- Установщик для сторонних пользователей.

## Лицензия

Внутренний проект. Лицензия уточняется.
