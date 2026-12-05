# Безопасность EuRoLux MultiAccount

## Сводка

Документ описывает threat model и меры безопасности системы **EuRoLux MultiAccount** —
десктопного JavaFX-приложения (`desktop`) и Fabric-мода (`fabric-mod`), взаимодействующих
по локальному **named pipe** (`\\.\pipe\eurolux\<accountId>`).

Цель: локальная защита учётных данных Minecraft-аккаунта, целостность control plane
(семантические действия) и возможность мгновенной остановки управления.

## Область применения

- Windows 10/11 x64, один локальный пользователь (single-user desktop app).
- IPC-канал — только межпроцессный, локальный (named pipe); удалённые клиенты отклоняются.
- Не входит в scope: защита ОС, физическая безопасность, мобильность, аудит ОС-уровня.

## Threat model

### 1. Локальный злоумышленник (local attacker)

Активность: доступ к тому же пользователю Windows или malware, выполняющийся от этого
пользователя.

| Угроза | Пример | Митигация |
| --- | --- | --- |
| Чтение session-файла | доступ к `<gameDir>/.eurolux/session.json` (nonce, pid, accountId) | nonce per launch; мод валидирует `Hello` и после reconnect |
| Подмена в IPC | спуф `Hello` / чтение команд через pipe | pipe ACL (local user), nonce, `HelloAck.sessionId` |
| Доступ к token store | чтение/извлечение refresh token | DPAPI-шифрование (`<accountDir>/token.dat` или OS keychain) |

### 2. Злоумышленный сервер / IPC-контрагент (malicious server)

В текущей архитектуре команды идут только в направлении **Desktop → Mod** (control plane).
Minecraft-сервер находится ниже слоя Fabric mod и не инициирует команды через IPC.

Тем не менее мод является исполнителем действий, поэтому payload action'ов валидируется
(см. «Input validation» ниже) и сервер не может внедрить произвольные команды.

### 3. Кража токена (token theft)

- **Refresh token**: только в DPAPI-шифрованном виде (`<accountDir>/token.dat` или OS keychain),
  scope `offline_access`. Пароли пользователей не сохраняются и не передаются.
- **Access token**: только в памяти процесса, не хранится в `session.json` и не передаётся через pipe.

- Residual risk: DPAPI user-scope защищает от посторонних пользователей, но не от malware того
  же пользователя; access token в памяти подвержен извлечению через memory forensics.

### 4. Командная инъекция (command injection)

- Команды — структурированные JSON frames (UTF-8, framing 4 байта LE + payload, ≤ 1 MiB),
  а не строки shell / argv. Секреты и управляющие данные в command line не передаются.
- Actions — sealed records с валидацией:
  - `MoveAction`: finite значения, диапазон [-1, 1];
  - `LookAction`: finite значения, |dyaw| ≤ 180, |dpitch| ≤ 180;
  - `AttackAction` / `UseAction` / `StopAction` — unit actions;
  - `CommandMessage`: от 1 до `MAX_ACTIONS_PER_COMMAND` (32) действий, пустой список — ошибка.
- Неизвестный `type` → `ProtocolException`; коды ошибок: `BAD_MESSAGE`, `UNAUTHORIZED`,
  `VERSION_MISMATCH`, `RATE_LIMITED`, `INTERNAL`.

- Вывод: OS-level command injection в этой системе невозможен (нет shell/argv-интерфейса);
  residual risk — семантический abuse (move/look spam) через rate limits / budgets.

## Митигации

| # | Митигация | Детали |
| --- | --- | --- |
| 1 | **DPAPI refresh token** | Refresh token хранится в DPAPI-шифрованном виде (`<accountDir>/token.dat` или keychain); scope `offline_access`. Access token — только в памяти процесса, не в `session.json`, не через pipe. |
| 2 | **Nonce** | Per-launch nonce в `<gameDir>/.eurolux/session.json`; `Hello` содержит `nonce` + `pid`, мод проверяет nonce при старте и после reconnect; `HelloAck.sessionId` привязывает сессию. |
| 3 | **Pipe ACL (local user)** | Named pipe `\\.\pipe\eurolux\<accountId>`; сервер создаётся через JNA `CreateNamedPipe` с security attributes; ADR-0001 (MVP + fallback); `PIPE_REJECT_REMOTE_CLIENTS` — целевая комбинация (см. workaround в ADR-0001 при JNA + JDK 25). |
| 4 | **No secrets in command line** | Команды передаются JSON frames по pipe; токены/сессионные данные в command line не попадают. |
| 5 | **Input validation** | Record-валидация в codec (`Hello`, `HelloAck`, `StateMessage`, `CommandMessage`, `StopMessage`, `HeartbeatMessage` и др.); frame ≤ 1 MiB; message ≤ 1 MiB; type discriminator; error codes. |
| 6 | **Rate limits** | Один inbound command — максимум 20 раз/сек на клиент (leader → followers); бюджет на move/look; edge-trigger для attack/use. |
| 7 | **Emergency stop** | Desktop → Mod: `stop{emergency: true}`; watchdog по heartbeat timeout (`heartbeatSeconds` ∈ [1, 120]); heartbeat loss → `STOP`. |

## Что НЕ защищено

- **Same-user malware**: keyloggers, process injection, memory scraping, извлечение DPAPI user-scope
  — вне текущего threat model; требует ОС/физического уровня защиты.
- **Access token в памяти**: нет удалённого revoke; извлечение через memory forensics возможно.
- **Pipe ACL**: сервер в текущей реализации создаётся с дефолтным security descriptor
  (`SECURITY_ATTRIBUTES.lpSecurityDescriptor = null`) — фиксация явного local-user DACL —
  open item (см. ADR-0001, roadmap).
- **session.json**: nonce в открытом виде; контроль filesystem permissions.
- **Named pipe**: локальный канал без шифрования; защита ограничена local user.
- **Emergency stop**: cooperative (требует живости desktop); watchdog зависит от работоспособности mod.

## Residual risks / open questions

- Auth flow (Microsoft OAuth, ADR-0002) пока не реализован — token-митигации forward-looking.
- Key rotation / token revocation после внедрения auth.
- Конфиденциальность frames (pipe — byte stream, локальный уровень).
