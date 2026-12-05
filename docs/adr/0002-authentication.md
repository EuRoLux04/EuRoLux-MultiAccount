# ADR-0002: Аутентификация Microsoft OAuth

- **Status:** Accepted (решение по primary flow уточняется с владельцем продукта)
- **Date:** 2026-12-03

## Контекст

Необходимо получить access/refresh token для Minecraft Services (MSA → Xbox Live → XSTS →
Minecraft Services) из публичного клиента (без client secret).

## Решение

- Primary: **authorization code + PKCE + loopback redirect** (рекомендуется для десктопа:
  без ручного ввода кода, refresh token получается штатно).
- Fallback: **device code flow** (если loopback блокируется).
- `offline_access` scope для выдачи refresh token.
- Refresh token: только в DPAPI-шифрованном виде (`<accountDir>/token.dat` или keychain).
- Access token: только в памяти процесса, не в `session.json`.
- Пароли пользователей не сохраняются и не передаются.

## Последствия

- Требуется Azure app registration (public client) или новый registration.
- Entitlements проверка на стороне Minecraft Services.
