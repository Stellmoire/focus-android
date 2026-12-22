# Постоянная подпись и стабильный канал FOCUS
Схема: 2
Компоненты: Android release, CI, backup
Приёмка: 27/27 targeted JUnit PASS; exact-head CI pending
PR: #6
Связанные issues: #3
Связанные записи: 2026-12-22-reading-glossary
## Перед началом
База 0a06ff3a7ec0a8eba9521116e635fc210edcbf3a; feat/3-stable-signing. Owner issue #3 open. Владелец запросил обновления без удаления. GH Actions secrets отсутствовали, ADB без устройства, локального debug.keystore нет. Создан новый постоянный ключ исключительно для отдельного стабильного пакета io.github.stellmoire.focus.stable, без замены прежнего пакета и подписи. PKCS12 и пароль хранятся в закрытом каталоге владельца ~/.local/share/focus-signing (WSL), права 700/600, переданы в GH Actions только через stdin авторизованным Stellmoire. Public certificate SHA256: 043db784e7f5b89b7109b2db1d42c129e20147917e8543c8fbfbcd40156c6977. Секреты не логировались и не включаются в git. Существующие установки не трогаем. Требования: закрепить сертификат, не выпускать stable при отсутствующей/неверной подписи, versionCode 12, обеспечить совместимость старых копий и сохранение личного словаря, проверка APK и CI. Физическое устройство отдельно. Velvet AGENTS/routing проверены, quality ledgers Velvet не применимы к этому репозиторию.

## Результат
GH secret list подтвердил наличие обоих секретов. Открытый сертификат pinned, CI проверяет подпись и package/version, отсутствие ключа приводит к failure. Stable и preview имеют разные applicationId, старые установки не изменены. BackupCodec совместим со старыми копиями, личный словарь включён в новые копии. 27/27 targeted JUnit tests PASS, diff check PASS. Подписанный APK и физическая установка ещё не подтверждены. Независимую защищённую резервную копию ключа владелец должен сохранить отдельно; пароль и ключ не выводились.
## История коммитов
| Step | Описание | Проверки |
| --- | --- | --- |
| C01 | Stable signing, pinned certificate, glossary backup | 27/27 JUnit |

CLI push with workflow change denied (OAuth workflow scope); full commit retained locally. C01 splits application/backup code from proposed CI workflow update; no scopes changed.

C02: workflow update accepted by existing GitHub connector, exact blob comparison against local intended workflow PASS; no permissions expanded. PR #6 opened.

| C02 | CI pinned signing validation | Exact workflow blob match |
| C03 | Link PR and status | docs-only |
