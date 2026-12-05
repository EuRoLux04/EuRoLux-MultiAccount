# ADR-0001: IPC transport — Windows named pipes

- **Status:** Accepted (MVP)
- **Date:** 2026-12-03

## Контекст

Desktop-приложение и Fabric-мод должны обмениваться сообщениями в локальной сети/на одной
машине. Требования: низкая latency, framing с длиной, максимальный размер сообщения,
handshake по nonce, reconnect.

## Решение

Использовать **Windows named pipes** (`\\.\pipe\eurolux\<accountId>`) через JNA.

## Альтернативы

1. Windows named pipes (выбрано для MVP).
2. localhost TCP + nonce/session identifier из `session.json` (fallback).
3. stdio/other.

## Последствия

- JNA — обязательная зависимость core.
- Windows-only; для MVP это целевое окружение.
- Известная проблема на текущей версии JNA + JDK 25: комбинация флагов
  `PIPE_ACCESS_DUPLEX | PIPE_REJECT_REMOTE_CLIENTS` приводит к `ERROR_INVALID_PARAMETER`
  (проверено экспериментально); в production-пути используется валидная комбинация
  `PIPE_ACCESS_DUPLEX | PIPE_WAIT | PIPE_UNLIMITED_INSTANCES`.

## Решения по миграции

- При необходимости — замена на TCP fallback без изменения протокола.
