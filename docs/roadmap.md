# Дорожная карта EuRoLux MultiAccount

## Сводка

Roadmap по этапам 0–11. Каждая стадия имеет deliverables и exit criteria. Статус ниже
сверен с текущим состоянием репозитория (docs + код, локальные прогоны тестов).

## Этапы

### Stage 0 — PoC named pipe + проверка версий — **Готово**

- **Deliverables**: JNA named pipe client/server в `core` (`com.eurolux.core.pipe.win`,
  `Transport`, `FrameCodec`, `NamedPipe*`), PoC между двумя Java-процессами.
- **Exit criteria**: успешный round-trip frame между desktop-процессом и mod-процессом;
  ограничения framing (≤ 1 MiB) и codec покрыты тестами; workaround JNA + JDK 25 валиден.
- **Сейчас**: транспорт, framing и codec реализованы; round-trip desktop↔mod покрыт
  `core`-тестами и `desktop`-интеграционным `IpcServiceTest` (Hello/nonce, State, ошибка nonce).

### Stage 1 — Gradle scaffold — **Готово**

- **Deliverables**: модули `core` / `desktop` / `fabric-mod`, Java 21, JavaFX, Loom 1.19,
  JUnit, CI (`.github/workflows/ci.yml`).
- **Exit criteria**: `./gradlew check` green на Windows runner (JDK 25).
- **Сейчас**: `.\gradlew.bat check` зелёный локально; собран `eurolux-fabric-mod-0.1.0.jar`
  с вложенными `core`, Gson и JNA.

### Stage 2 — IPC protocol — **Готово**

- **Deliverables**: модель сообщений (`Hello`, `HelloAck`, `State`, `Command`, `CommandAck`,
  `Error`, `Stop`, `Heartbeat`), codec (UTF-8 JSON + framing), actions (move/look/attack/use/stop).
- **Exit criteria**: round-trip всех message type'ов, error paths (`BAD_MESSAGE` и др.).
- **Сейчас**: модель, codec и framing реализованы, round-trip покрыт unit-тестами; desktop и
  mod обрабатывают сообщения в runtime, включая nonce-проверку, heartbeat и `CommandAck`.

### Stage 3 — OAuth + refresh token в DPAPI — **Не начат**

- **Deliverables**: auth flow (MSA → Xbox Live → XSTS → Minecraft Services), PKCE + loopback,
  device code fallback, scope `offline_access`, DPAPI token store, entitlements check.
- **Exit criteria**: refresh token в DPAPI-шифрованном виде; flow покрыт тестами.
- **Блокер**: нужен Azure public client ID.

### Stage 4 — Лаунчер — **Готово для локальной установки**

- **Deliverables**: version manifest, Fabric profile, SHA1, per-account `gameDir`.
- **Сейчас**: `LauncherConfig`, `VersionResolver` (inheritsFrom, Maven-layout, rules, classifier
  natives, аргументы), `ClientLauncher` (per-account instance, `mods`, Fabric API, `options.txt`,
  лог, exit handler). Используется готовая установка TLauncher/Fabric; SHA1-проверки и докачка
  файлов остаются на потом.

### Stage 5 — Запуск клиентов + IPC session/state/fps — **Готово**

- **Deliverables**: desktop создаёт per-account session, запуск клиентов, подключение через
  named pipe, получение `State`/`fps`.
- **Сейчас**: `IpcService` поднимает pipe-сервер на аккаунт, проверяет nonce и PID; мод
  отправляет `State` раз в секунду; UI показывает сервер, fps и HP, а также реальный PID.
  Живой запуск проверяется opt-in тестом `LiveClientSmokeTest`.

### Stage 6 — Семантические команды, broadcast, rate limit — **Частично**

- **Deliverables**: мод-исполнитель действий, edge-trigger, rate limit (20 cmd/s), budget,
  emergency stop.
- **Сейчас**: move/look/attack/use/stop, attack/use — one-tick edge-trigger, лимит 20 команд/с
  и `CommandAck`; массовая отправка команд (broadcast) в UI ещё не подключена.

### Stage 7 — UI MultiView, broadcast control, emergency stop — **Частично**

- **Deliverables**: JavaFX UI: tiles, broadcast toggle, emergency stop button.
- **Сейчас**: аккаунты из стора, добавление/импорт, тайлы, запуск выбранных/всех, остановка,
  аварийный STOP; broadcast — переключатель без отправки команд.

### Stage 8 — «Один экран»: нативный тайлинг / WGC / fallback — **Не начат** (решать позже).

### Stage 9 — Профили производительности — **Не начат**

### Stage 10 — E2E, performance/soak, CI на Windows — **В процессе**

- **Deliverables**: E2E сценарии, soak-тесты, performance.
- **Exit criteria**: стабильный CI run, замеры.

### Stage 11 — Поставка — **Не начат**

- **Deliverables**: личная сборка / установщик.

## Текущая реальность и соответствие

- **Protocol + framing + named pipe**: реализованы в `core` (`protocol`, `pipe`, `pipe.win`);
  `:core:test` зелёный локально.
- **Desktop**: JavaFX-scaffold (`EuRoLuxApp`, `AccountRow`), `IpcService` — заготовка;
  session/IPC wiring в процессе.
- **Fabric-mod**: scaffold — entrypoint (`EuRoLuxMod`), чтение `session.json` (`SessionInfo`),
  pipe client (`EuRoLuxClient`), `InputBridge` (move/look/stop; attack/use пока stub);
  end-to-end не проверен.
- **Auth / лаунчер / MultiView**: не начаты (stage 3, 4, 7).
- Полный `./gradlew check` пока не зелёный.

## Приоритеты

1. Подтвердить Stage 0: round-trip frame между реальными desktop- и mod-процессами.
2. Довести Stage 1: зелёный `./gradlew check` (сборка fabric-mod, CI).
3. Stage 2/5: runtime-склейка IPC (desktop pipe server ↔ mod pipe client).
4. Stage 3+ — последовательное внедрение.
