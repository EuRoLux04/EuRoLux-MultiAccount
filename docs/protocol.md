# EuRoLux IPC Protocol

Протокол обмена сообщениями между **desktop**-приложением (server/контроллер) и
**fabric-mod** (client), поверх **named pipe** `\\.\pipe\eurolux\<accountId>` на Windows.

## Общие свойства

| Свойство | Значение |
| --- | --- |
| Формат | UTF-8 JSON, объект с полем `type` |
| Framing | 4 байта длины (little-endian uint32) + payload |
| Максимальный размер frame | 1 MiB (payload ≤ 1 MiB) |
| Назначение | Desktop → Mod и Mod → Desktop |
| Версия протокола | `PROTOCOL_VERSION = 1` (в `Message`) |

## Сообщения

### Hello / HelloAck

**Mod → Desktop** (`hello`):

```json
{
  "type": "hello",
  "accountId": "acc-1",
  "pid": 4242,
  "nonce": "per-launch-nonce",
  "modVersion": "0.1.0"
}
```

**Desktop → Mod** (`hello_ack`):

```json
{
  "type": "hello_ack",
  "sessionId": "session-1",
  "heartbeatSeconds": 15,
  "maxMessageBytes": 1048576
}
```

- `nonce` — per-launch значение, созданное desktop в `<gameDir>/.eurolux/session.json`
  (плюс PID и accountId); mod проверяет его при старте и после reconnect.
- Access token к Minecraft Services не передаётся через pipe; мод использует свой refresh token.

### State

**Mod → Desktop** (`state`) — периодический статус (например, 5 Гц или по heartbeat):

```json
{
  "type": "state",
  "tick": 12345,
  "player": { "yaw": 90.5, "pitch": -12.25, "health": 20.0, "server": "mc.example.org" },
  "screen": "in_game",
  "fps": 144
}
```

Поля:
- `tick` — номер игрового тика клиента;
- `player.yaw / player.pitch` — углы обзора (рад, нормализовано к диапазону);
- `player.health` — нормализованное здоровье (0..20 или 0 = неизвестно);
- `player.server` — имя сервера (пустая строка = LAN / singleplayer);
- `screen` — текущий экран клиента (`in_game`, `chat`, `inventory`, ...);
- `fps` — FPS клиента, если известны.

### Command / CommandAck

**Desktop → Mod** (`command`):

```json
{
  "type": "command",
  "commandId": 7,
  "actions": [
    { "type": "move", "forward": 1.0, "strafe": -0.5, "jump": true, "sneak": false, "sprint": true },
    { "type": "look", "dyaw": 45.0, "dpitch": -30.0 },
    { "type": "attack" },
    { "type": "use" }
  ]
}
```

**Mod → Desktop** (`command_ack`):

```json
{
  "type": "command_ack",
  "commandId": 7,
  "accepted": true,
  "appliedActions": 2,
  "reason": ""
}
```

### Error

**Mod → Desktop** (`error`):

```json
{
  "type": "error",
  "code": "RATE_LIMITED",
  "message": "command budget exceeded"
}
```

`ErrorCode`: `BAD_MESSAGE`, `UNAUTHORIZED`, `VERSION_MISMATCH`, `RATE_LIMITED`, `INTERNAL`.

### Stop

**Desktop → Mod** (`stop`):

```json
{
  "type": "stop",
  "emergency": false,
  "reason": "user requested"
}
```

`emergency: true` — жёсткая остановка всех действий (в т.ч. непрерывных движения/смотрения).

### Heartbeat

**Mod → Desktop** (`heartbeat`):

```json
{
  "type": "heartbeat",
  "monotonicMillis": 1733000000000,
  "tick": 12345
}
```

Desktop следит за потерей heartbeat'ов (таймаут configurable, по умолчанию 30 с) как сигналом
проблемы с клиентом/лидером.

## Семантические действия

| Действие | Поля | Edge-trigger |
| --- | --- | --- |
| `move` | forward, strafe, jump, sneak, sprint | нет (командный) |
| `look` | dyaw, dpitch | нет (командный) |
| `attack` | — | **да**: одна команда = одна атака (по умолчанию + левый клик; hold-режим не поддерживается) |
| `use` | — | **да**: одна команда = одно use (аналог + правый клик) |
| `stop` | — | сброс движения/смотка |

`CommandMessage.actions` — список до `MAX_ACTIONS_PER_COMMAND` (32) действий; пустой список —
ошибка (`BAD_MESSAGE`).

## Rate limit и anti-abuse

- Один inbound command — максимум 20 раз/сек на клиент (лидер → followers).
- Бюджет на действия (move/look) — ограничение по времени и числу действий в команде.
- Attack/use — edge-trigger: повторная «hold»-команда игнорируется, пока не получен stop/new action.

## Версионирование

- `PROTOCOL_VERSION = 1`.
- При несовместимости mod↔desktop: mod отправляет `VERSION_MISMATCH` и ждёт обновления.
