# Stage B2 — projection safety decision / решение по безопасной проекции

Дата / Date: 2026-11-30 (Asia/Yekaterinburg). Ветка / Branch: `codex/stageb2`.

## Итог / Outcome

- **Проекция в ленту не выпускается.** Удалённые снимки остаются только в существующем экране «Удалённые в этом чате»; уже загруженное сообщение может оставаться помеченным до закрытия чата, как и сейчас. Перезаход и перезапуск не восстанавливают снимок в ленту.
- **No timeline projection is shipped.** Snapshots remain in the existing “Deleted in this chat” screen; an already-loaded message may remain marked until the chat closes, as before. Reopening the chat or app does not restore a snapshot to the timeline.
- Это допустимый безопасный исход задачи: в текущей архитектуре общего списка не удалось гарантировать независимость проекции от пагинации, прочтений, сетевых metadata-запросов и действий над сообщениями. Ветка содержит только аудит/решение; производственный код, SQL-схема и настройки не менялись.
- This is the task’s safe fallback: the current shared-list architecture cannot guarantee isolation from pagination, read state, metadata requests, and message actions. This branch records the audit and decision only; production code, SQL schema, and settings are unchanged.
- Переключатель «Возвращать удалённые в ленту» и `isIceDeletedProjection` **не добавлялись**. Следовательно, не заявляются функциональность, сортировка, UI-индикатор «удалено», локальный просмотр media или проверки интеграции проекции.
- The “Restore deleted messages to timeline” switch and `isIceDeletedProjection` were **not added**. Projection behavior, ordering, deleted indicator, local media viewing, and projection integration tests are not claimed.

## Исходные данные / Inputs

- Прочитаны `NIGHT_LOG_5.md`, `NIGHT_LOG_3.md`, `FEATURES_LOG.md`. В NIGHT5 уже описан риск общего адаптера; актуальные точки повторно проверены в текущем исходнике.
- Read `NIGHT_LOG_5.md`, `NIGHT_LOG_3.md`, and `FEATURES_LOG.md`. The shared-adapter risk documented in NIGHT5 was rechecked against the current source.
- Снимки читаются из `icegram_deleted_messages` по `account_id` и `dialog_id`; сохраняются дата/время удаления, отправитель, текст, `media_type` и `media_path`. Полного сериализованного `TLRPC.Message` в этой таблице нет. Восстановление снимка в штатный `messages_v2` не используется.
- Snapshots are read from `icegram_deleted_messages` by `account_id` and `dialog_id`; stored fields include message/deletion time, sender, text, `media_type`, and `media_path`. This table has no serialized `TLRPC.Message` blob. Snapshots are not restored to `messages_v2`.
- Нынешняя политика захвата уже отсекает локальное удаление, secret/ephemeral/TTL и исключённые диалоги; экран архива изолирован от ленты. Новая политика проекции, индекс `(accountId, dialogId, date)`, лимит проекции и topic-aware merge отсутствуют.
- Existing capture policy excludes local deletes, secret/ephemeral/TTL messages, and excluded dialogs; the archive screen is separate from the timeline. No projection policy, `(accountId, dialogId, date)` index, projection limit, or topic-aware merge exists.

## Аудит потребителей / Consumer audit

Флагового элемента сейчас не существует, поэтому текущий код **не проверяет** `isIceDeletedProjection`. Проектор не подключён и не передаёт снимки перечисленным потребителям. Решение для каждой группы ниже — не внедрять элемент в общий список до отдельной изоляции и тестов; отсутствие флага не трактуется как безопасный пропуск.

No flag-bearing element exists, so current code does **not** check `isIceDeletedProjection`. No projector feeds snapshots to the consumers below. The decision for each group is to keep snapshots out of the shared list until separate isolation and tests exist; absence of a flag is not treated as safe filtering.

| Место / Place | Проверка / Finding | Решение / Decision |
|---|---|---|
| `messages`, `messageObjects`, adapter row positions (`ChatActivity.java:40626`, `:40713`) | `updateRowsInternal()` counts every list entry; no projection guard. | Не вставлять. Нужна отдельная экранная модель и соответствие UI/real positions. / Do not insert; requires a separate display model and UI-to-real position mapping. |
| `checkScrollForLoad`, `messagesByDays`, `loading`, `endReached` (`ChatActivity.java:15232`) | Load threshold uses adapter item count/visible positions; paging branch also depends on day groups. No flag guard. | Любая вставка может изменить момент/ветку загрузки при неизменных курсорах. / An insertion can alter load timing/branch while cursors remain unchanged. |
| `minMessageId`, `maxMessageId`, `forwardEndReached`, date boundaries | These real-message cursors drive forward/backward `loadMessages`; no projection guard. | Не смешивать projection IDs/dates с курсорами. / Keep projection IDs/dates out of cursors. |
| `messagesDict`, `first_unread_id`, `scrollToMessageId` and jump/links | Lookup and scrolling use separate real-message dictionaries plus adapter positions; no projection guard. | Ссылки, быстрый переход, unread-opening require a coordinated projection index; not implemented. |
| `getLatestIncomingMessageId`, visibility and read candidates (`ChatActivity.java:17486`, `:28959`) | Visible objects and latest incoming ID feed read/interact paths; thread/monoforum has additional candidates. No projection guard. | Не включать элемент: риск изменения read ID/кандидатов. / Exclude entries; read IDs/candidates could change. |
| `readHistory`, `markAsRead`, `readMessageContents`, Ghost Mode | Ghost interaction uses `getLatestIncomingMessageId`; projection is not explicitly filtered at read-candidate construction. | Нельзя доказать «ни одного запроса прочтения»; не подключать. / Cannot prove zero read requests; do not connect. |
| Typing/online and other interaction effects | No projection-specific filtering or integration exists. | Нет projection code path; не заявлять проверку призрака для проекции. / No projection path; do not claim projection Ghost validation. |
| `ChatMessagesMetadataController` reactions/extended media/stories | `checkMessages()` may issue network requests for IDs from visible objects; no projection guard. | Сериализованные снимки нельзя отдавать этому контроллеру. / Do not pass snapshots to this controller. |
| Send, forward, reply, edit, reaction, pin, poll, bot buttons | Shared `MessageObject` action/menu paths have no projection action policy. | Запретить не реализовано; цитата/ответ и меню не доказаны безопасными. / Restrictions are not implemented; reply quotes and menus are unverified. |
| Selection, copy, sharing, multi-select | Selection and share/forward paths resolve IDs through ordinary dictionaries/groups; no projection guard. | Не допускать снимок в selection/action model; copy-only UX не реализован. / Keep snapshots out of selection/action models; copy-only UX is not implemented. |
| Chat search, links, pinned-message navigation | Search is separately loaded; local projection is not indexed or reconciled with search/navigation. | Не обещать поиск/открытие по ссылке для снимка. / Do not claim snapshot search or link navigation. |
| Albums/grouped messages, days/date separators | Groups, day buckets, row positions, and date headers are derived from ordinary message collections; no projection guard. | Не менять группировку/порядок без отдельного merge layer. / Do not alter grouping/order without a dedicated merge layer. |
| Media viewer and local cache | Archive fields provide only cached path/type, not a full message/media object; no projection viewer exists. | Нет сетевой загрузки; локальный viewer для проекции не заявляется. / No network loading; no projection viewer is claimed. |
| Down indicator, unread/mention counters | UI positions and counts derive from ordinary adapter/list state; no projection guard. | Не смешивать с UI/read counters; отдельная проверка нужна. / Keep projections out of UI/read counters; dedicated tests are required. |
| Forums/topics/comments, merged dialogs, multiple accounts | Snapshot lookup is account/dialog scoped, but no projection topic/merge reconciliation or UI index exists. | Не проецировать в forum/topic/comments; не доказана корректность даже по `dialogId`. / Do not project into forums/topics/comments; `dialogId` alone is not proven sufficient. |

## Проверки / Verification

- Установлено по исходнику: `ChatActivityAdapter.updateRowsInternal()` прибавляет `messages.size()` к числу строк; `checkScrollForLoad()` использует `getItemCount()`, видимые позиции и `messagesByDays`; `updateMessagesVisiblePart()` передаёт видимые сообщения в metadata-проверки; ghost read-interaction получает `getLatestIncomingMessageId()`.
- Source-verified: `ChatActivityAdapter.updateRowsInternal()` adds `messages.size()` to the row count; `checkScrollForLoad()` uses `getItemCount()`, visible positions, and `messagesByDays`; `updateMessagesVisiblePart()` feeds visible messages to metadata checks; Ghost read interaction receives `getLatestIncomingMessageId()`.
- Локально PASS: `sh Tools/icegram/test-policy.sh` (20,418 policy checks + deleted-message policy); `python3 Tools/icegram/test-deleted-archive.py`; `python3 Tools/icegram/test-history.py`; `python3 Tools/icegram/test-ghost.py` (68 policy checks); `python3 Tools/icegram/check-source.py` (7,552 checks, 1,774 XML).
- Local PASS: `sh Tools/icegram/test-policy.sh` (20,418 policy checks plus deleted-message policy); `python3 Tools/icegram/test-deleted-archive.py`; `python3 Tools/icegram/test-history.py`; `python3 Tools/icegram/test-ghost.py` (68 policy checks); `python3 Tools/icegram/check-source.py` (7,552 checks, 1,774 XML).
- Эти проверки относятся к существующим политикам/архиву/Ghost Mode; они не являются тестами проекции. Android-устройство и `adb` недоступны; на устройстве ничего не проверено.
- These checks cover existing policies/archive/Ghost Mode, not projection integration. No Android device or `adb` is available; no device test was performed.

## Ручной чеклист / Manual checklist (pending)

- [ ] Включить «Помечать удалённые сообщения», открыть существующий чат-снимок: он доступен только в «Удалённые в этом чате», лента ведёт себя как до Stage B2. / Enable deleted-message marking and open a saved snapshot: it remains only in the archive; timeline behavior matches pre-Stage-B2.
- [ ] Перезапустить приложение и повторно войти в чат: не заявлять возврат в ленту; проверить, что архивный снимок сохранился. / Restart and reopen the chat: no timeline restoration is expected; verify the archive snapshot remains.
- [ ] Проверить существующий путь удаления/очистки архива: удаляются только выбранные локальные снимки, штатная история/сообщения и уведомления не изменяются. / Verify existing archive removal/clear actions affect only selected local snapshots, not regular messages/history/notifications.
- [ ] Форум/topic, secret/TTL, Ghost Mode, пагинация на верхнем/нижнем краях: Stage B2-проекции нет; проверять только отсутствие регрессии существующего поведения. / Forums/topics, secret/TTL, Ghost Mode, and both paging edges: no Stage B2 projection exists; check only for regressions in existing behavior.

## Коммиты, CI и артефакт / Commits, CI, and artifact

- Коммит аудита / Audit commit: pending.
- SHA исходника, собранного CI / CI source SHA: pending.
- Запуски `icegram-build.yml` для этой работы / Workflow runs for this task: 0/6; pending.
- APK в `~/storage/shared/Download/IceGram-stageb2-arm64-<id>.apk` / APK path: pending; не перезаписывать существующие файлы / never overwrite existing files.
- Размер / Size: pending. SHA-256: pending. Устройство / Device test: not performed.
- Коммиты и push только в `codex/stageb2`, без force-push; `NIGHT_LOG_5.md` и `XRAY_LOG.md` не включать. / Commit and push only to `codex/stageb2`, no force-push; exclude `NIGHT_LOG_5.md` and `XRAY_LOG.md`.
# Реализация Stage B2 — 30 ноября 2026

Этот раздел заменяет прежнее решение об отказе, сохранённое ниже как исторический аудит.
Работа продолжается в codex/stageb2 от 659650d2; исходные изменения NIGHT_LOG_5.md и XRAY_LOG.md не включаются в коммиты.
Прочитаны NIGHT_LOG_5.md, NIGHT_LOG_3.md, FEATURES_LOG.md; найдено хранение icegram_deleted_messages без полного TL blob.
Решение: аддитивное расширение существующего архива; единый UI-проектор с отдельными каноническими и экранными позициями.
Реальные messages/messagesDict/messagesByDays и курсоры не заполняются проекциями. В основной адаптер передаётся объединённая история MessageObject.
Пагинация и переходы используют явное отображение позиций. Сетевые действия защищаются флагом isIceDeletedProjection.
CI: 0/6. Проверки Android-устройства не выполнялись; ADB отсутствует.

## Этап 1: хранение, настройка, единый слой

- Версия собственной аддитивной миграции 183→184: nullable tl_blob + tl_layer в существующем icegram_deleted_messages. Старые строки/схемы Telegram не переписываются. Индекс account_id/dialog_id/message_date/mid.
- Capture сохраняет исходный TL-buffer до штатного удаления. Обычный архив и его API совместимы.
- DeletedMessageProjection: ограниченная фоновая выборка, TL-десериализация, fallback старых снимков, изоляция account/dialog, UI-слияние, даты, отдельные альбомы, преобразование позиций, поколение callback и освобождение ссылок.
- DeletedTimelineMerge: независимый проверяемый алгоритм date+ID/дедупликация/диапазон/лимит 200. Внешние края включаются только при реальном endReached/forwardEndReached.
- Настройка default OFF, зависит от пометки удалённых. MessageObject получает явный флаг и ссылку на локальный снимок.
- Интеграция адаптера и защиты потребителей — следующий этап; реализация пока не объявляется завершённой.
Окружение: rg отсутствует (grep/find); git требует --ignore-submodules=all из-за исходно повреждённого media/.git.
Встроенный wrapper apply_patch указывает на несуществующий codex.bin; используется настоящий codex.bin с --codex-run-as-apply-patch через функцию apply_patch, без обхода механизма патчей.
