# EuRoLux MultiAccount

**EuRoLux MultiAccount** — десктопное JavaFX-приложение для Windows, которое управляет
несколькими аккаунтами Minecraft (клиент-мод **Fabric**, игра **Minecraft 1.21.11**) и
позволяет вести их как один «мультиаккаунт»: несколько клиентов с разных аккаунтов, режимы
Independent / Broadcast / Hybrid, единый UI управления.

Проект находится в стадии разработки **этапов 0–5**: протокол IPC, транспорт Windows named pipe,
рабочий лаунчер и вертикальный срез «запуск клиента → подключение мода → state/fps → остановка».
OAuth/DPAPI, broadcast и нативный тайлинг ещё впереди. Полноценный продукт пока не готов.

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
| 0 | Проверка версий Minecraft/Fabric + PoC named pipe между двумя Java-процессами | **Готово локально**: протокол, frame codec и Win32 named pipe реализованы; round-trip desktop↔mod покрыт интеграционным тестом `IpcServiceTest` |
| 1 | Каркас Gradle-модулей core/desktop/fabric-mod, Java 21, JavaFX, Loom, JUnit, CI | **Готово**: полный `.\gradlew.bat check` зелёный на JDK 25 |
| 2 | Протокол IPC (сообщения, framing, действия) + unit/integration тесты | **Готово**: модель, codec и runtime-обработка сообщений в desktop и mod |
| 3 | OAuth (MSA → Xbox Live → XSTS → Minecraft Services) + refresh token в DPAPI | Не начат (нужен Azure public client ID) |
| 4 | Лаунчер: version manifest, Fabric profile, SHA1, gameDir на аккаунт | **Готово для локальной установки**: Maven-библиотеки, rules, нативы, аргументы, per-account instance; SHA1-проверки и докачка — позже |
| 5 | Запуск клиентов, IPC сессии, state/fps | **Готово**: запуск Java 21-клиента, pipe-сервер на аккаунт, State 1 Гц, PID/fps в UI |
| 6 | Семантические команды, broadcast, rate limit | **Частично**: move/look/attack/use/stop, edge-trigger attack/use, rate limit 20 cmd/s, `CommandAck`; broadcast-UI — заглушка |
| 7 | UI MultiView, broadcast control, emergency stop | **Частично**: аккаунты из стора, тайлы, запуск/остановка, emergency stop; broadcast-команд пока нет |
| 8 | «Один экран»: нативный тайлинг окон / WGC / fallback | Не начат (MVP — нативный тайлинг) |
| 9 | Профили Performance / Balanced / Quality | Не начат |
| 10 | Тесты E2E, performance/soak, CI на Windows | **В процессе**: unit/интеграционные тесты зелёные, живой запуск клиента — opt-in smoke |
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

# всё: core + desktop + fabric-mod
.\gradlew.bat check --console=plain --no-daemon

# живой E2E: запускает реальный клиент, ждёт подключения мода и state
.\gradlew.bat :fabric-mod:build :desktop:test `
  --tests "com.eurolux.desktop.LiveClientSmokeTest" `
  "-Deurolux.live=true" `
  "-Deurolux.java=C:\Program Files\Java\jdk-21.0.10"
```

`.\gradlew.bat check` — зелёный локально. `LiveClientSmokeTest` по умолчанию пропускается:
он открывает окно Minecraft и требует полную локальную установку Fabric.

### Настройки лаунчера

При первом запуске desktop создаёт `%APPDATA%\EuRoLux\config.json` и автоматически находит
ближайшую полную установку Fabric (TLauncher или `.minecraft`), jar мода и Java. Аккаунты
хранятся в `%APPDATA%\EuRoLux\accounts.json`, каждый клиент получает изолированный каталог
`%APPDATA%\EuRoLux\instances\<accountId>` (свои `mods`, `options.txt`, `.eurolux/session.json`).
Пароли и токены не сохраняются: сейчас поддерживаются offline-профили и импорт plain-аккаунтов
из TLauncher.

## Структура

```
core/        com.eurolux.core.protocol.*  — модель сообщений и codec
            com.eurolux.core.pipe.*      — Transport, FrameCodec, win/* (JNA named pipe)
desktop/    com.eurolux.desktop.account  — AccountProfile, AccountStore
            com.eurolux.desktop.launch   — LauncherConfig, VersionResolver, ClientLauncher
            com.eurolux.desktop.ipc      — IpcService (pipe-сервер на аккаунт)
            com.eurolux.desktop.session  — session.json + nonce
            com.eurolux.desktop.ui       — AccountRow
fabric-mod/ com.eurolux.fabric.*        — клиентский мод (pipe client, InputBridge, state)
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
