# Архитектура EuRoLux MultiAccount

## Сводка

```
+---------------------------+        IPC (named pipe)         +---------------------------+
|  EuRoLux Desktop (JavaFX)| <----------------------------> |  Fabric Mod (Minecraft)  |
|  - accounts list          |   Hello / State / Command /   |  - pipe client            |
|  - launch / broadcast     |   CommandAck / Error / Stop   |  - semantic actions       |
|  - emergency stop         |   Heartbeat                   |  - rate limit / edge trig |
|  - session store (DPAPI) |                               |                           |
+---------------------------+                               +---------------------------+
```

## Потоки

1. **Desktop** создаёт per-account session (`session.json` с nonce, gameDir).
2. Desktop создаёт named pipe server (`\\.\pipe\eurolux\<accountId>`) и слушает.
3. Mod (клиент Minecraft) подключается, отправляет `Hello`, получает `HelloAck`.
4. Mod → Desktop: `State` (по правилам), `Heartbeat`.
5. Desktop → Mod: `Command` (семантические действия), `Stop` (emergency).
6. Mod → Desktop: `CommandAck`, `Error`.

## Потоки данных / потоки

- **IPC reader** (mod): blocking read loop; парсит frame → message.
- **IPC writer** (mod): очередь command; дренаж в tick клиента через `MinecraftClient.execute`.
- **IPC reader** (desktop): reader thread → state store → UI binding (JavaFX via Platform.runLater).
- **IPC writer** (desktop): очередь команд → writer thread.

## Состояния

- `STOP` (emergency) → сброс действий у всех клиентов; повторный `start` — новый lifecycle.
- `Error` → desktop ставит статус, mod (или desktop) выполняет retry/reconnect.

## Потери связи

- Heartbeat таймаут → watchdog → `STOP` + reconnect.
- Socket error → mod retry с backoff; desktop — cleanup server instances.

## Безопасность (кратко)

- nonce per launch, ACL pipe (local user), refresh token в DPAPI, access token в памяти.
- См. `docs/security.md`.

## Наблюдаемость

- Логи mod: подключение, disconnect, ошибки, rate limit.
- Метрики: FPS, задержки, ошибки.
