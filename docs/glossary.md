# Глоссарий EuRoLux MultiAccount

Краткие технические термины проекта. Термины пишутся на русском, технические названия —
на английском.

## Основные термины

| Термин | Определение |
| --- | --- |
| **Account** | Аккаунт Minecraft Services / Microsoft; идентификатор игрока, хранится per-account (директория аккаунта, token store). |
| **Session** | Сессия запуска: `<gameDir>/.eurolux/session.json` (nonce, pid, accountId) + `HelloAck.sessionId`. Per-launch состояние. |
| **GameDir** | Директория установленной Minecraft для конкретного аккаунта. |
| **Refresh token** | Refresh token OAuth2 (scope `offline_access`) для Minecraft Services; хранится в DPAPI-шифрованном виде (`token.dat` / keychain); access token — в памяти процесса. |
| **Entitlements** | Проверка entitlements (доступных/квот) на стороне Minecraft Services (XSTS / Minecraft Services). |

## IPC / управление

| Термин | Определение |
| --- | --- |
| **Leader** | Leader (лидер) — клиент, которому desktop отправляет команды (в режимах Broadcast/Hybrid — источник команды). |
| **Follower** | Follower (подчинённый) — клиент, получающий команды (в режиме Broadcast/Hybrid); в Independent команды применяются только к выбранному клиенту. |
| **Broadcast** | Broadcast — режим отправки команды: Independent / Broadcast / Hybrid (см. ADR-0004). |
| **Command** | Семантическая команда (`command`): список actions (move / look / attack / use / stop) + `commandId`. |
| **Heartbeat** | Heartbeat — периодическое сообщение `mod → desktop` (`monotonicMillis`, `tick`); потеря → watchdog → emergency stop. |
| **Emergency stop** | Emergency stop (аварийная остановка) — `stop{emergency: true}` от desktop; сброс continuous actions; watchdog при потере heartbeat. |

## Протокол / действия

| Термин | Определение |
| --- | --- |
| **Nonce** | Per-launch одноразовый nonce, создаётся desktop в `session.json`, проверяется mod в `Hello` и после reconnect. |
| **Edge-trigger** | Edge-trigger — срабатывание по событию: одна команда = одна атака/использование; hold-режим не поддерживается. |
| **Tile** | Tile (плитка) — UI-элемент: карточка клиента в MultiView (JavaFX `TilePane`). |

## Термины вроде «action» / «state»

- **Action** — действие: move / look / attack / use / stop (sealed interface + records).
- **State** — состояние клиента, передаваемое `mod → desktop`: tick, player (yaw/pitch/health/server), screen, fps.

## Словарь терминов по безопасности

- **DPAPI** — Data Protection API (Windows), используется для шифрования refresh token.
- **ACL** — Access Control List — для named pipe (local user).
- **Rate limit** — ограничение частоты inbound command (20 раз/сек на клиент).
- **Backoff** — экспоненциальный/линейный retry delay (mod reconnect).

(См. также: `docs/security.md`, `docs/glossary`...)
```

Hmm, the last line is awkward; let me finalize when writing.

Now write files via write tool. Then edit protocol.md.</think>Now let me write the remaining two new docs and polish the protocol doc:<tool_call>write<arg_key>content</arg_key><arg_value># Глоссарий EuRoLux MultiAccount

Краткие технические термины проекта. Термины раскрываются на русском, технические имена
и названия типов — на английском.

## Основные термины

| Термин | Определение |
| --- | --- |
| **Account** | Аккаунт Minecraft Services / Microsoft; идентификатор игрока, хранится per-account (директория аккаунта, token store). |
| **Session** | Сессия запуска: `<gameDir>/.eurolux/session.json` (nonce, pid, accountId) + `HelloAck.sessionId`. Per-launch состояние. |
| **GameDir** | Директория установленной Minecraft для конкретного аккаунта. |
| **Refresh token** | Refresh token OAuth2 (scope `offline_access`) для Minecraft Services; хранится в DPAPI-шифрованном виде (`token.dat` / OS keychain); access token — только в памяти процесса. |
| **Entitlements** | Проверка entitlements (доступных/квот) на стороне Minecraft Services (XSTS / Minecraft Services). |

## IPC и управление

| Термин | Определение |
| --- | --- |
| **Leader** | Leader (лидер) — клиент, которому desktop отправляет команды (в режимах Broadcast / Hybrid — источник команды). |
| **Follower** | Follower (подчинённый) — клиент, получающий команды (в режиме Broadcast / Hybrid). |
| **Broadcast** | Broadcast — режим отправки команды: Independent / Broadcast / Hybrid (см. ADR-0004). |
| **Command** | Семантическая команда (`command`): `commandId` + список actions (move / look / attack / use / stop). |
| **Heartbeat** | Heartbeat — сообщение `mod → desktop` (`monotonicMillis`, `tick`); потеря → watchdog → emergency stop. |
| **Emergency stop** | Emergency stop (аварийная остановка) — `stop{emergency: true}` от desktop; сброс continuous actions; watchdog при потере heartbeat. |

## Протокол и действия

| Термин | Определение |
| --- | --- |
| **Nonce** | Per-launch одноразовый nonce, создаётся desktop в `session.json`, проверяется mod в `Hello` и после reconnect. |
| **Edge-trigger** | Edge-trigger — срабатывание по событию: одна команда = одна атака / одно use; hold-режим не поддерживается. |
| **Tile** | Tile (плитка) — UI-элемент: карточка клиента в MultiView (JavaFX `TilePane`). |
| **Action** | Action — действие: move / look / attack / use / stop (sealed interface + records). |
| **State** | State — состояние клиента, передаваемое `mod → desktop`: tick, player (yaw / pitch / health / server), screen, fps. |

## Безопасность

| Термин | Определение |
| --- | --- |
| **DPAPI** | Data Protection API (Windows) — шифрование refresh token. |
| **ACL** | Access Control List — для named pipe (local user). |
| **Rate limit** | Ограничение частоты inbound command (20 раз/сек на клиент, leader → followers). |
| **Backoff** | Задержка повторной попытки (mod reconnect / emergency stop recovery). |
