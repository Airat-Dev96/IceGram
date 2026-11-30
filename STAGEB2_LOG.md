# STAGE B2 — восстановление удалённых в основной ленте

Дата: 30 ноября 2026, Asia/Yekaterinburg. Ветка: `codex/stageb2`. Исходный SHA: `659650d207c1e5da9a5eb073ef1caf4fc14ef650`.
Этот журнал заменяет прежний audit-only отказ. Цель текущей работы — реализация, автоматические проверки и APK.

## Окружение и ограничения

- Прочитаны `NIGHT_LOG_5.md`, `NIGHT_LOG_3.md`, `FEATURES_LOG.md`; исследованы capture/update/TL/архив, ChatActivity, MessageObject и потребители адаптера.
- Исходные незакоммиченные `NIGHT_LOG_5.md` и `XRAY_LOG.md` не меняются этой работой и не включаются в коммиты.
- Повреждённый `TMessagesProj_Modules/media/.git` не исправляется; Git работает с `--ignore-submodules=all`.
- `rg` отсутствует: используются grep/find. Wrapper apply_patch указывает на отсутствующий codex.bin; патчи применяются настоящим установленным codex.bin через `--codex-run-as-apply-patch` (функция apply_patch), без записи кода в обход патчей.
- Секреты, ключи, подпись, штатные таблицы/протокол Telegram не изменяются. Push только `HEAD:codex/stageb2`, без force; каждый коммит `[skip ci]`.
- ADB/Android SDK локально отсутствуют; Android-устройство не проверялось. Не выдавать JVM/SQL/CI за device tests.
- До текущей работы уже существовал успешный audit-only run `46454015433` для `659650d2`: он НЕ проверяет реализацию ниже и не входит в новые 6 dispatch.

## Этап 1 — хранение и единый слой

Коммиты: `a1b5f48b` (план), `f2dd78f9` (хранение/проектор).

- Аддитивная миграция 183→184 расширяет только существующий `icegram_deleted_messages`: nullable `tl_blob`, `tl_layer`, индекс `(account_id, dialog_id, message_date DESC, mid DESC)`. Старые снимки и отдельные экраны архива сохраняются.
- До штатного удаления capture сохраняет полный исходный TL-buffer, текст/подпись/отправителя/тип/существующий путь. Синтетических строк в `messages_v2`/`dialogs` нет.
- Настройка «Возвращать удалённые в ленту»: OFF по умолчанию, disabled без «Помечать удалённые сообщения», проверяется при createView/onResume без перезапуска приложения.
- `org.icegram.messenger.DeletedMessageProjection` — единственный владелец загрузки, десериализации, кеша MessageObject, объединения, дней, групп, дедупликации, преобразования позиций и lifecycle.
- `DeletedTimelineMerge` — чистый алгоритм сортировки по дате/ID и включения снимков только в реально загруженный диапазон, с открытием внешних краёв лишь при штатных endReached/forwardEndReached. Лимит 200 на выборку и экземпляр чата.
- Выборка и TL/проверка файлов выполняются на storageQueue; UI получает готовый пакет. Поколение запросов, client user ID и close() защищают смену аккаунта/закрытие/устаревшие callbacks. MessageObject повторно используется по id снимка.
- Полный TL сохраняет тип/подпись/автора/альбом. Старый/повреждённый/неподдерживаемый blob: текстовый/media-type fallback с локальным путём. Secret/TTL/исключения/неоднозначные forums/topics/comments/merged/search/scheduled исключены.

## Этап 2 — интеграция и безопасность

- Основной `ChatActivityAdapter.getMessages()` возвращает реальный объединённый экранный список `iceTimelineMessages`, не отдельный архив. Стандартные ChatMessageCell отображают полноценные MessageObject с `isIceDeletedProjection`.
- Канонические `ChatActivity.messages`, `messagesDict`, `messagesByDays`, входящие `messArr/messageObjects` и реальные album maps не заполняются проекциями. Реальная загрузка/удаление остаётся штатной; текущий внешний delete при включении проекции заменяет удалённый реальный объект снимком из БД.
- Экранные позиции и реальные позиции разделены через `positionForMessageIndex`/`realAdapterPosition`. checkScrollForLoad получает реальные координаты, существующие min/max ID/date, loading/endReached/forwardEndReached не переписываются.
- Полные обновления адаптера в режиме проекции сохраняют реальный видимый якорь либо нижний край; гранулярные реальные notify не нарушают экранную модель. Разделители дат создаются/переиспользуются в едином слое.
- Альбомы проекций рассчитываются отдельно; localGroupId помещён в отдельное пространство, чтобы выделение/действия реального альбома никогда не включали снимок. При частичном удалении снимки и оставшиеся реальные части намеренно не смешиваются в сетевую группу.
- Ссылка/быстрый переход к загруженной проекции использует локальный find и экранную позицию; непрочитанный разделитель сохраняет реальный якорь. Сохраняемый native scroll anchor не получает deleted ID.
- Время содержит «⊘ Удалено», пузырь слегка приглушён; локальные фото/видео/документы используют исходный тип, отсутствующие файлы имеют медиа-заглушку с подписью недоступности.
- `DeletedProjectionActions` даёт только копирование, информацию, локальный viewer и удаление ровно снимка `(account, dialog, snapshotId)`. Локальный viewer не использует серверный PhotoViewer/MediaController и не создаёт read/typing/online.
- FileLoader/DownloadController/ImageReceiver/ImageLoader запрещают сетевые загрузки и streaming проекций; cache-only наследуется дочерними ImageReceiver. Animated status/custom-emoji/dice загрузки отключены для снимков. Автор отображается по локальным данным, аватар — инициалы.

## Полный аудит потребителей

Потребитель | Проверка флага | Принятое решение
--- | --- | ---
Основная лента, adapter IDs/types/binding | getMessages/iceTimelineMessages; флаг на MessageObject | Полноценные штатные ячейки, стабильные отрицательные UI IDs; не SQL-сообщения
messages / messArr / messageObjects | Проектор не вставляет в канонические коллекции | Сеть, storage, notifications продолжают получать только реальные объекты
messagesDict / repliesMessagesDict | Не пополняются проекциями; find() проверяет флаг | Дедупликация отдельно; локальные переходы не подменяют реальное разрешение ID
messagesByDays / messagesByDaysSorted | Не пополняются; dates принадлежат проектору | Даты восстанавливаются только в экранном списке
min/max ID/date / endReached / loading / forwardEndReached | Нет присваиваний в проекторе; преобразование realAdapterPosition | Каноническая пагинация/границы не изменены
first_unread / входящие unread / счётчики упоминаний | isUnread/isContentUnread=false; visible-part skip | Снимки не кандидаты прочтения, не меняют счётчики
getLatestIncomingMessageId / read-on-send / ghost interaction | Явный !isIceDeletedProjection + канонический messages | Последнее настоящее входящее, независимо от нижнего снимка
readMessageContents / readHistory / history-read | visible-part skip; markMessageContentAsRead guard | Ни один projected ID не передаётся в чтение; штатная Ghost policy сохранена
setTyping / online / призрак | UI-проектор и local-actions не имеют сетевых вызовов; action entry guards | Открытие/тап снимка не создаёт активности
Отправка / повторная отправка / reply-to-top | SendMessagesHelper.sendMessage guards до и после plugin hook | Проекции/ответы на них не отправляются
Ответ / цитата / двойной тап / swipe | showFieldPanel, getMessageType, performMessageAction, collectSwipeActions | Запрет действий над снимком; real reply preview и локальный jump остаются рабочими
Пересылка / отправка выделенных | canForwardMessage, sendMessage(list), addToSelectedMessages | Запрет, включая обход UI; проекция не попадает в selected IDs
Редактирование / время / медиа | MessageObject canEdit*; обе editMessage | Запрет до сетевых запросов
Реакции / теги / платные реакции | canSetReaction; didPressReaction; sendReaction | Запрет UI и отправки
Закрепление / штатное удаление | fillMessageMenu/getMessageType/canDeleteMessage | Не предлагаются; локальное «Убрать из истории» не вызывает Telegram delete
Поиск / search-results / filtered adapter | Проекции отсутствуют в серверных словарях/индексе; filtered использует штатный список | Серверный поиск не расширяется deleted IDs, возврат к ленте сохраняет позиции
Выделение / multiselect / drag-selection | processRowSelect/addToSelectedMessages/startMultiselect | Нельзя выбрать для сетевых массовых операций
Копирование | DeletedProjectionActions.show проверяет флаг | Разрешено только локальное копирование текста/подписи
Информация / убрать из истории | DeletedProjectionActions.show + snapshot key | Информация из снимка; удаляется только соответствующая архивная строка
Фото / видео / GIF / документы / аудио | didPressImage; PhotoViewer/MediaController guards | Открываются только локальные файлы отдельным local viewer; отсутствующие не скачиваются
Плейлисты / autoplay / stream | playMessage/setPlaylist/canStreamVideo; FileLoader | В стандартных плейлистах только реальные; снимки не стримятся
Альбомы / grouped messages | getValidGroupedMessage + isIceDeletedProjection; отдельные groups | Раскладка сохранённых снимков без включения в реальные selected/network группы
Опросы / результаты / боты | didPressVoteButtons/sendVote; didPressBotButton/sendCallback; touch interception | Только отображение сохранённого состояния, без голосования/кнопок
Metadata: реакции / stories / extended media | ChatMessagesMetadataController.checkMessages skip | Нет repoll/reload deleted IDs
Просмотры канала | MessagesController.addToViewsQueue guard | Не увеличиваются серверные views
Перевод / summary | TranslateController.isTranslatable/checkTranslation guards | Проекция не запрашивает перевод/summary и не пишет custom params
Медиа-кеш / HTTP / thumbnails / avatar / dice / status emoji | FileLoader/DownloadController flags; ImageReceiver cache-only; cell guards | Только кеш/локальные пути; нет восстановления через сеть
Прокрутка / down indicator / saved anchor | Реальные курсоры и position mapping; onPause skip flag | Счётчики/next load не зависят от projected ID, anchor не отправляет deleted ID при reopen
Быстрый jump / deep link / дата | find(flag)/display positions; native ID bounds реальны | Локальный переход к восстановленному объекту, существующие real jumps не подменяются
Секреты / TTL / forum / topics / comments / merged dialogs | allowed + eligibility + TL TTL/forum checks | Неоднозначные/эфемерные контексты исключены целиком
Несколько аккаунтов / logout / lifecycle | account/dialog SQL; client user ID callback; generation/close | Нет переиспользования экземпляра/ответа другого аккаунта
Скриншот/экспорт отображения | Реальный public messages не расширен; ячейки только UI | Стандартные публичные потребители канонической истории не получают снимки

Внешние потребители ChatActivityAdapter.getMessages найдены grep по Java/Kotlin: единственный внешний — ChatMessagesMetadataController (защищён); музыкальный playlist внутри ChatActivity переведён на канонический список и защищён дополнительно в MediaController.

## Проверки и выявленные ошибки

- До интеграции: test-deleted-archive, test-history, test-ghost PASS; после интеграции сохранены.
- Локально обнаружены и исправлены: stableId здесь int, не long; локализация Info отсутствует в RU (добавлен собственный ключ); первый UltraEconomy guard должен оставаться первым (новый guard расположен после него); display-index search transition не нуждается в повторном преобразовании.
- Повторные test-ultra-economy, test-localization, check-source: PASS (7586 structural checks / 1774 XML на этом промежуточном этапе). Финальный полный прогон и новые projection-тесты ещё впереди.
- Проекция не объявляется проверенной до новых тестов и CI. Текущие CI dispatch: **0/6**.

## Ручной чеклист — НЕ выполнен

- [ ] Установить stageb2 поверх текущей версии; старые снимки/настройки/аккаунты сохранены.
- [ ] Проверить default OFF и disabled без «Помечать удалённые сообщения»; включить обе настройки, заново открыть чат.
- [ ] Собеседник удаляет «у всех»: исходный текст/подпись остаются с «⊘ Удалено», пузырь приглушён.
- [ ] Закрыть чат, открыть снова; полностью выгрузить приложение и запустить — снимок возвращается в основную ленту.
- [ ] Между реальными сообщениями, самое старое/новое, несколько подряд, разные дни, равные даты/разные ID — правильные места/разделители без дублей.
- [ ] Долистать вверх/вниз до границ подгруженной истории, подгружать обе стороны; реальные min/max/последнее входящее и down indicator корректны.
- [ ] Открыть на непрочитанном, по reply/цитате и ссылке; реальный reply на удалённое не падает, jump не создаёт deleted ID в сетевой пагинации.
- [ ] Фото/видео/документы/аудио/стикеры/альбомы с локальным файлом; удалить файл — заглушка без скачивания. Старый снимок без blob также отображается.
- [ ] Копирование/информация/локальный viewer/«Убрать из истории» работают; ответ/forward/edit/reactions/pin/multiselect/vote/bot buttons недоступны, оригиналы не изменяются.
- [ ] Призрак ON: мониторинг сети не показывает новых readHistory/readMessageContents/setTyping/online при восстановлении/тапе/скролле снимков.
- [ ] Непрочитанные/mentions/views/уведомления не увеличиваются; последнее deleted не становится последним реальным сообщением.
- [ ] Выключить переключатель и переоткрыть чат без перезапуска: исходное поведение; включить — снимки снова появляются.
- [ ] Secret/TTL/excluded/forum/topic/comments/merged — не проецируются; обычные чаты/каналы корректны.
- [ ] Два аккаунта, два диалога, logout/login, быстро закрыть чат при фоновой загрузке — нет смешивания/дублей/устаревшего callback.
- [ ] Сравнить открытие/скролл/память/батарею с OFF на устройстве; проверить 200+ снимков и отсутствующий кеш.

## CI / APK / финальные сведения

Завершение реализации, итоговый список файлов/коммитов/SHA, номера запусков/результаты, размер и SHA-256 APK будут дописаны после финальных проверок. Нельзя выдавать старый audit-only APK за новую функцию.

## Продолжение сессии — 1 декабря 2026, Asia/Yekaterinburg

### Этап 3 — завершение тестов и повторный аудит

- Фактически проверены origin `Airat-Dev96/IceGram`, ветка `codex/stageb2`, локальный HEAD `61e55e47f8d645513b25ff44bf9a76bf26a7aace`. GitHub перед продолжением оставался на `659650d207c1e5da9a5eb073ef1caf4fc14ef650`. Новых B2 CI до этой сессии не было: **0/6**.
- Сохранены все незакоммиченные изменения предыдущей сессии: новые regression/JVM tests, `DeletedTimelinePositions`, emoji-защиты и подключение тестов к обоим workflow. `NIGHT_LOG_5.md` и `XRAY_LOG.md` не редактируются и не включаются в коммит.
- Завершён исполняемый JVM-тест production merge/policy/positions: **851 672 проверки**, 600 детерминированных случайных наборов × 4 сочетания границ, дата/ID, дедупликация, сохранность реальных объектов, лимит 200, маркеры, пустая история, повторное открытие, identity mapping, мутация реального списка между перестроениями.
- SQLite-тест выполняет SQL из production-кода: additive migration, старые строки без blob, TL blob/layer, account/dialog isolation, индекс и лимит 200. Снимки читаются после закрытия/нового соединения SQLite и восстанавливаются в двух новых JVM с одинаковым результатом. Контрольные строки `messages_v2`/`dialogs`, включая last_mid/unread_count, остаются неизменными. Это не Android process/device test.
- Повторный аудит всех `messagesStartRow` и внешних потребителей нашёл пропущенные позиции: окончание scroll-анимации, unread anchor при updateRow, voice transcription, animated-emoji notification, wallpaper action cells. Исправлены точечно: canonical→display mapping либо фактический display list; отсутствующий scroll target больше не подменяется нулевой строкой. Добавлены regression assertions.
- Укреплены обе прямые ветки mention-read (переход в action mode и attachment ячейки), помимо уже обнулённых unread/media_unread/mentioned и основных read/view guards. Снимки не меняют счётчики и не вызывают markMentionMessageAsRead.
- Дополнительные emoji-защиты: пропуск AnimatedEmojiSpan для projected ChatMessageCell, обнуление reply emoji/sticker, запрет MessageObject.loadAnimatedEmojiDocument для проекций. Всего **52 проверяемых метода** границы action/read/media/metadata; дополнительно проверяются storage/UI isolation и lifecycle.
- Доступный исходный `message.attachPath` теперь сохраняется при capture и учитывается при восстановлении перед поиском стандартного кеша: локальный файл из TL-снимка не теряется из-за другого cache path. Сетевой fallback не добавлен.
- Полный локальный прогон PASS: test-policy.sh; cache; gifts/details/native-sheet; deleted-archive; deleted-projection; statistics; ghost; history; sponsor; ultra-economy; localization; check-source; apk fixtures; xray --java. Исходный полный прогон: 7 588 structural checks, 1 774 XML; после последних точечных изменений отдельно повторены projection/archive/ghost/history/ultra-economy — PASS. Логи: `build/stageb2/local-tests.log` (локальный ignored output).
- Android compilation/R8/native packaging/signature будут подтверждены только новым CI. Ручной чеклист выше остаётся НЕ выполненным; физическое устройство/ADB не использовались.

### Этап 4 — CI и выпуск

- Разрешён только push `HEAD:codex/stageb2`, без force; никаких секретов/подписи не меняли.
- Команда dispatch: `gh workflow run icegram-build.yml --ref codex/stageb2 -f abi=arm64 -f r8_diagnostics_only=false`.
- Счётчик перед первым dispatch: **0/6**. SHA, run ID, результат и параметры фактического APK дописываются по результату, а не по старой audit-only сборке.
