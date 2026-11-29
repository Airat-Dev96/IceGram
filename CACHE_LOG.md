# Память и загрузка — 2026-11-29

## Границы

- Ветка `codex/cache` от `codex/xray2`; исходный SHA `f64a865a160b20fc95ddb4699c5d6e29c61de4a2`. Из-за ранее повреждённого gitfile подмодуля применены `git branch codex/cache codex/xray2` и `git symbolic-ref HEAD refs/heads/codex/cache` при одинаковом дереве. Чужие `NIGHT_LOG_5.md`, `XRAY_LOG.md` не менять и не коммитить.
- Прочитан `XRAY2_LOG.md`. Push только `codex/cache`, без force, коммиты с `[skip ci]`. Секреты, подпись, лицензии не менять. До 6 dispatch CI, до 3 исправлений одной ошибки. Пока dispatch **0/6**. ADB нет; результатов устройства, плавности и батареи нет.
- Штатный apply_patch в PATH не работает: symlink обёртки ищет отсутствующий arm64/codex.bin рядом с временным symlink. Используется тот же установленный patch engine через реальный путь codex и `--codex-run-as-apply-patch`.

## Шаг 0. Инвентаризация до изменения кода

- `DownloadController`: mobile/Wi-Fi/roaming пресеты, маски contacts/private/group/channel, размеры и типы photo/audio/video/document. Пять message-aware входов: `canDownloadMedia(MessageObject)`, два `canDownloadMediaType`, два `canDownloadMedia(TLRPC.Message, ...)`; результат 2 означает предзагрузку. Бездиалоговый `canDownloadMedia(int, long)` не даёт безопасно определить чат.
- `MessagesStorage.putMessagesInternal` проверяет `canDownloadMedia(TLRPC.Message)` до новой записи в download_queue. `processDownloadObjects` получает урезанные `DownloadObject` без исходного сообщения/упоминания/reply. Старую очередь нельзя фильтровать по строке parent с потерей этих исключений.
- `ChatMessageCell` спрашивает те же message-aware проверки для изображений, видео/GIF и части link-preview. Некоторые thumbnail/sticker/image-receiver пути обходят эту проверку. Глобальный перехват `FileLoader.loadFile` затронул бы явные тапы, аватары и служебные загрузки и не подходит.
- Предзагрузка видео использует preset.preloadVideo и результат 2; музыка отдельно — `canDownloadNextTrack`/`MediaController`. Пользовательские network/power пресеты сохраняются.
- Аналог KeepMediaHelper здесь — `CacheByChatsController`: сроки private/group/channel/story, исключения, `lookupFiles` через `FilePathDatabase`, `getDaysInSeconds`.
- `AutoDeleteMediaTask` уже очищает по возрасту, затем по размеру с сортировкой последнего использования; использует `Utilities.cacheClearQueue`, `Utilities.getLastUsageFileTime`, `usingFilePaths`. Второй параллельный удалятель не нужен.
- `CacheControlActivity`: фоновый подсчёт, категории, per-dialog метаданные, предварительный выбор/расчёт и ручная очистка, штатные исключения «Хранить медиа». cleanupFolders/getDirectorySize — private; публичного API безопасного плана с отчётом нет.
- `FilesMigrationService` переносит legacy external media, это не механизм очистки; его не запускать и не расширять фоновыми службами.
- Существенное ограничение: `paths_by_dialog_id(path TEXT PRIMARY KEY, dialog_id, message_id, message_type)` хранит **одну** привязку пути; REPLACE затирает предыдущую. Отсутствие Saved Messages в этой записи не доказывает отсутствие того же файла в Избранном. usingFilePaths покрывает upload/recording, но не все открытые изображения, playback и download.
- Компактный кэш: `IcegramConfig.isCompactCacheEnabled` + `ImageCachePolicy` уменьшают **RAM LRU** bitmap/wallpaper/lottie в ImageLoader. Это не дисковая политика. Семантику не менять.

## Решения

- Проверки умной предзагрузки fail-open при незагруженном состоянии, отсутствии записи, неизвестном закреплении или сомнении в исключении. Никаких сетевых запросов.
- Консервативно защищать любой reply и любое входящее voice: нельзя всегда установить адресата без дополнительного чтения сообщений. Открытый чат и явные тапы не блокировать.
- Расширенную **разрушающую автоочистку не включать**, пока нет общей синхронизированной защиты скачивания/просмотра/playback и многозначной привязки файлов к сообщениям во всех аккаунтах. Это разрешённый пользователем безопасный отказ от части задачи, а не готовая автоочистка. Не создавать фиктивный Worker, вызывающий небезопасный штатный удалятель, расписание, уведомления или ложный отчёт об освобождении. Штатную очистку не менять.
- На экране честно отличать умную предзагрузку от штатного управления кэшем; неподдержанную автоочистку не выдавать за работающую.

## Проверки и сборки

Будут дополнены фактическими результатами, SHA и номерами run. Успешная Android-сборка этой ветки пока не заявляется.

### Задача 1 — умная предзагрузка

- SmartMediaPolicy и SmartMediaController: по умолчанию включено, порог 30 дней, варианты 7/14/30/60. Нет записи = активен; начальный grace равен порогу. Повторное включение начинает новый grace. Часы назад, неизвестный диалог, ошибка хранения — fail-open.
- SharedPreferences изолированы по account slot + user ID; открытия по dialog ID. Все чтения/commit на DispatchQueue с THREAD_PRIORITY_BACKGROUND. Обновление не чаще 5 минут, общий commit накопленных открытий через 30 секунд. Потеря несохранённой активности при убийстве процесса возможна; неизвестные записи не ограничиваются.
- 5 message-aware входов DownloadController, пресеты не меняются. Защищены Избранное, ordinary/archive/folder pins, исключения, видимый ChatActivity, исходящие/отправляемые, упоминания, все replies и voice (два последних исключения консервативно шире минимально запрошенных).
- ChatActivity сообщает об открытии до отображения медиа, onResume/onPause/destroy; параллельные фрагменты имеют раздельные токены. Снимок закреплений читается на UI, неизменяем; уведомления объединяются на 1 с, до обновления ограничения снимаются.
- Прямой FileLoader и явные тапы не перехватываются. Покрываются только пути через DownloadController. Старая download_queue, прямые thumbnail/sticker запросы и музыка next-track не фильтруются: без явного контекста ручного/автоматического запроса это небезопасно. Полное подавление любых превью/стикеров не заявляется.
- `python3 Tools/icegram/test-cache.py`: 62 assertions чистой политики + 35 controller assertions с Android doubles. Grace/no record/границы/clock rollback, pinned/folder pins/Saved/exceptions/voice/reply/mention/outgoing/visible, аккаунты, re-enable, fail-open записи, пакетность/троттлинг и запрет preference IO на UI в double. Это JVM, не устройство.
- Source audit: 5 ворот; в новом коде нет network/foreground/wake-lock/exact alarms. Тест добавлен в существующий ручной build workflow.
- Среда: `git diff --check` без ignore-submodules падает из-за исходно повреждённого media/.git; далее проверки diff явно используют `--ignore-submodules=all`.
