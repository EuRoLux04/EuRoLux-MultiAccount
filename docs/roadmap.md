# Дорожная карта EuRoLux MultiAccount

## Сводка

Roadmap по этапам 0–11. Каждая стадия имеет deliverables и exit criteria. Статус ниже
сводится с текущим состоянием репозитория (docs only; код-реализация — по этапам).

## Этапы

### Stage 0 — PoC named pipe + проверка версий — **В процессе**

- **Deliverables**: JNA named pipe client/server в `core` (`com.eurolux.core.pipe.win`,
  `Transport`, `FrameCodec`, `NamedPipe*`), PoC между двумя Java-процессами.
- **Exit criteria**: успешный round-trip frame между desktop-процессом и mod-процессом;
  ограничения framing (≤ 1 MiB) и codec покрыты тестами; workaround JNA + JDK 25 валиден.

### Stage 1 — Gradle scaffold — **В процессе**

- **Deliverables**: модули `core` / `desktop` / `fabric-mod`, Java 21, JavaFX, Loom 1.19,
  JUnit, CI (`.github/workflows/ci.yml`).
- **Exit criteria**: `./gradlew check` green на Windows runner (JDK 25).

### Stage 2 — IPC protocol — **В процессе**

- **Deliverables**: модель сообщений (`Hello`, `HelloAck`, `State`, `Command`, `CommandAck`,
  `Error`, `Stop`, `Heartbeat`), codec (UTF-8 JSON + framing), actions (move/look/attack/use/stop).
- **Exit criteria**: round-trip всех message type'ов, error paths (`BAD_MESSAGE` и др.).

### Stage 3 — OAuth + refresh token в DPAPI — **Не начат**

- **Deliverables**: auth flow (MSA → Xbox Live → XSTS → Minecraft Services), PKCE + loopback,
  device code fallback, scope `offline_access`, DPAPI token store, entitlements check.
- **Exit criteria**: refresh token в DPAPI-шифрованном виде; flow покрыт тестами.

### Stage 4 — Лаунчер — **Не начат**

- **Deliverables**: version manifest, Fabric profile, SHA1, per-account `gameDir`.

### Stage 5 — Запуск клиентов + IPC session/state/fps — **Не начат**

- **Deliverables**: desktop создаёт per-account session, запуск клиентов, подключение через
  named pipe, получение `State`/`fps`.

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

- **Named pipe PoC**: in progress (`core.pipe.win` + тесты; desktop/fabric-mod — заглушки/пусто).
- **Gradle scaffold**: in progress (модуль `fabric-mod` пока без исходников).
- **Auth**: не начат (stage 3).
- До завершения stage 2 — protocol layer готов как PoC-дизайн; runtime реализаций mod/desktop
  ещё нет.

## Приоритеты

1. Довести Stage 0 (PoC) до green.
2. Stage 1 (scaffold) — закрыть незавершённые модули.
3. Stage 2 (protocol) — runtime glue.
4. Stage 3+ — последовательное внедрение.
