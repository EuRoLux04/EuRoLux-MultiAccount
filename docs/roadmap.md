# Дорожная карта EuRoLux MultiAccount

## Сводка

Roadmap по этапам 0–11. Каждая стадия имеет deliverables и exit criteria. Статус ниже
сверен с текущим состоянием репозитория (docs + код, локальные прогоны тестов).

## Этапы

### Stage 0 — PoC named pipe + проверка версий — **В процессе** (код и тесты есть)

- **Deliverables**: JNA named pipe client/server в `core` (`com.eurolux.core.pipe.win`,
  `Transport`, `FrameCodec`, `NamedPipe*`), PoC между двумя Java-процессами.
- **Exit criteria**: успешный round-trip frame между desktop-процессом и mod-процессом;
  ограничения framing (≤ 1 MiB) и codec покрыты тестами; workaround JNA + JDK 25 валиден.
- **Сейчас**: транспорт, framing и codec реализованы; транспортные/unit-тесты входят в
  `:core:test` и проходят локально. Round-trip именно между desktop- и mod-процессами
  (exit criterion) ещё не подтверждён.

### Stage 1 — Gradle scaffold — **В процессе** (каркас есть)

- **Deliverables**: модули `core` / `desktop` / `fabric-mod`, Java 21, JavaFX, Loom 1.19,
  JUnit, CI (`.github/workflows/ci.yml`).
- **Exit criteria**: `./gradlew check` green на Windows runner (JDK 25).
- **Сейчас**: `core` и `desktop` (JavaFX-scaffold) собираются; `fabric-mod` — scaffold
  (entrypoint, чтение `session.json`, pipe client, `InputBridge`-заготовка). Полный
  `./gradlew check` пока не зелёный.

### Stage 2 — IPC protocol — **В процессе** (реализован в `core`)

- **Deliverables**: модель сообщений (`Hello`, `HelloAck`, `State`, `Command`, `CommandAck`,
  `Error`, `Stop`, `Heartbeat`), codec (UTF-8 JSON + framing), actions (move/look/attack/use/stop).
- **Exit criteria**: round-trip всех message type'ов, error paths (`BAD_MESSAGE` и др.).
- **Сейчас**: модель, codec и framing реализованы, round-trip покрыт unit-тестами. Runtime-обработка
  сообщений в desktop/mod ещё не склеена.

### Stage 3 — OAuth + refresh token в DPAPI — **Не начат**

- **Deliverables**: auth flow (MSA → Xbox Live → XSTS → Minecraft Services), PKCE + loopback,
  device code fallback, scope `offline_access`, DPAPI token store, entitlements check.
- **Exit criteria**: refresh token в DPAPI-шифрованном виде; flow покрыт тестами.

### Stage 4 — Лаунчер — **Не начат**

- **Deliverables**: version manifest, Fabric profile, SHA1, per-account `gameDir`.

### Stage 5 — Запуск клиентов + IPC session/state/fps — **В процессе** (только каркас)

- **Deliverables**: desktop создаёт per-account session, запуск клиентов, подключение через
  named pipe, получение `State`/`fps`.
- **Сейчас**: desktop `IpcService` — заготовка с TODO (создание pipe-серверов ещё не начато);
  fabric-mod читает `session.json` и подключается к pipe, но e2e-сценарий не проверен.

### Stage 6 — Семантические команды, broadcast, rate limit — **Не начат**

- **Deliverables**: мод-исполнитель действий, edge-trigger, rate limit (20 cmd/s), budget,
  emergency stop.

### Stage 7 — UI MultiView, broadcast control, emergency stop — **Не начат**

- **Deliverables**: JavaFX UI: tiles, broadcast toggle, emergency stop button.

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
