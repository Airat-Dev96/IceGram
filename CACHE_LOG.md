# Память и загрузка — 2026-11-29

## Границы

- Ветка `codex/cache` от `codex/xray2`; исходный SHA `f64a865a160b20fc95ddb4699c5d6e29c61de4a2`. Из-за ранее повреждённого gitfile подмодуля применены `git branch codex/cache codex/xray2` и `git symbolic-ref HEAD refs/heads/codex/cache` при одинаковом дереве. Чужие `NIGHT_LOG_5.md`, `XRAY_LOG.md` не менять и не коммитить.
- Прочитан `XRAY2_LOG.md`. Push только `codex/cache`, без force, коммиты с `[skip ci]`. Секреты, подпись, лицензии не менять. До 6 dispatch CI, до 3 исправлений одной ошибки. Dispatch **1/6**: 46272915254. ADB нет; результатов устройства, плавности и батареи нет.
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

### Задача 2 — безопасный отказ от расширенной автоочистки

- Решение принято до написания разрушающего кода; откатывать файловые удаления/изменения механизма не потребовалось. Штатные AutoDeleteMediaTask, CacheByChatsController, FilesMigrationService и алгоритмы CacheControlActivity не меняются.
- Доказательства: FilePathDatabase создаёт paths_by_dialog_id с PRIMARY KEY(path) и пишет REPLACE (одна последняя привязка вместо всех сообщений). Lock-участники — FileUploadOperation, запись звука в MediaController, InstantCameraView; общей блокировки открытия/скачивания/playback нет. Проверка isLoadingFile по имени не закрывает гонку открытия после проверки и перед delete.
- При требовании «при любом сомнении пропускать» безопасный план через имеющиеся данные вынужден считать потенциально защищёнными все неоднозначные файлы. Запуск штатной очистки как нового Worker не исправил бы это и создал бы ложную гарантию сохранности.
- Поэтому **не реализованы** новые интервалы 12 ч/сутки/неделя, лимит 1/2/5/10 ГБ, сроки 7/30/90, категории автоочистки, отдельная защита Избранного, новый предварительный план, удаление, отчёт и уведомление. Нет нового расписания ни в обычном режиме, ни в ультраэкономии. Штатные пользовательские настройки хранения/ручной очистки остаются доступны.
- Не выдавать существующий счётчик размера за отчёт удаления. Тесты алгоритма выбора/освобождённых байт не подменять тестами фиктивного удалятеля; их нет, поскольку такой код намеренно не включён.
- Для последующего безопасного расширения нужны многозначный индекс ссылок (включая Saved/несколько аккаунтов), общий refcount/lease на чтение и download/upload, повторная проверка прямо под общей блокировкой и revalidation плана. Это отдельная миграция и изменение ядра, не безопасная локальная надстройка.
- SHA задачи 1: `ac96750c`. Её локальные JVM-проверки не подтверждают сборку APK или устройство.

### Совместимость предзагрузки при полном прогоне

- Существующий test-ultra-economy.py обнаружил, что его обязательный первый guard NO_AUTODOWNLOAD был сдвинут новым правилом. Исправление 1/3: новый guard перенесён после штатного ultra-guard во всех 5 входах. Тест не ослаблен; повторный полный прогон прошёл.
- В нормальном старте больше нет лишнего commit уже сохранённых настроек; пишется только первичная дата grace. Повреждённый список исключений выключает ограничения целиком (fail-open), а не теряет защиту чата. Добавлен неблокирующий callback готовности для UI.

### Задача 3 — экран «Память и загрузка»

- В «Настройки IceGram» добавлен экран с тумблером, порогами, периодом наблюдения и исключениями текущего аккаунта. Выбор чатов — штатный DialogsActivity, оформление как у остальных исключений IceGram; удаление исключения с подтверждением. Все новые строки ru/en, прямо описаны автозагрузка и неполное покрытие прямых preview/sticker путей.
- Текущий размер рассчитывается **существующим** CacheControlActivity.calculateTotalSize; его перегрузка с cancel-supplier понижает приоритет только своего задания, восстанавливает исходный в finally, даёт паузу 10 мс между штатными подсчётами каталогов и не публикует прерванную сумму. Нативный подсчёт внутри одного большого каталога не прерывается посередине. Старые вызовы без supplier сохраняют поведение/приоритет/отсутствие пауз.
- Кнопка штатного управления открывает оригинальные категории, «Хранить медиа» и ручной выбор/очистку. Алгоритмы удаления не менялись. В разделе автоочистки честное «недоступна», отчёта/нового расписания нет. Требуемые новый план очистки с подтверждением, фоновый отчёт и полный набор параметров автоочистки не реализованы по решению задачи 2.
- Дополнительно 34 JVM assertions на **извлечённом фактическом** коде перегрузки подсчёта с Android doubles: 15 штатных измерений/сумма, кэш, низкий приоритет/паузы, ранняя/межкаталожная отмена, отсутствие частичного результата, восстановление приоритета при исключении и неизменность старой перегрузки. Это не нативный тест файловой системы или Android UI.
- CACHE_LOG.md включён в существующий APK artifact. Секреты/signing/native-зависимости/лицензии не менялись.

### Полный локальный прогон до CI

Команды (в корне репозитория):

```sh
python3 Tools/icegram/test-cache.py
sh Tools/icegram/test-policy.sh
python3 Tools/icegram/test-ghost.py
python3 Tools/icegram/test-history.py
python3 Tools/icegram/test-sponsor.py
python3 Tools/icegram/test-ultra-economy.py
python3 Tools/icegram/check-source.py
python3 Tools/icegram/test-apk.py
python3 Tools/icegram/test-xray.py --java
git diff --check --ignore-submodules=all
```

Результат: PASS всех перечисленных команд. Cache 62+35+34 assertions; ImageCachePolicy 20418; Ghost 68 + integration guards; history/sponsor PASS; ultra snapshot 25 + source; source 7349 / XML 1774; APK-verifier unit 11; Xray JVM 42+185. Полный stdout — локальный build/icegram-cache/local-checks.log (не APK-артефакт). Android compilation/R8/упаковка ещё не подтверждены.

### Ручная проверка на отдельном устройстве — НЕ ВЫПОЛНЕНА

ADB здесь отсутствует. Следующие команды — инструкция, не полученные измерения. APK release может запрещать run-as; private du требует root на собственном тестовом устройстве. При отсутствии root использовать штатный экран категорий и записать его показания, не выдавать отказ доступа за нулевой размер.

```sh
PKG=org.icegram.messenger
adb shell dumpsys package "$PKG" | grep -E 'versionName|versionCode|dataDir'
adb shell dumpsys gfxinfo "$PKG" reset
adb shell dumpsys battery > cache-battery-before.txt
adb shell dumpsys batterystats --reset
adb shell dumpsys meminfo "$PKG" > cache-meminfo-before.txt
adb shell "su -c 'du -sk /data/user/0/org.icegram.messenger/cache'" > cache-private-before.txt
adb shell 'du -sk /sdcard/Android/data/org.icegram.messenger/cache /sdcard/Android/data/org.icegram.messenger/files' > cache-external-before.txt
# На устройстве: 60 секунд одинаково прокручивать один и тот же чат/список.
# Открыть Память и загрузка; обновить размер; уйти сразу и проверить отмену.
adb shell dumpsys gfxinfo "$PKG" framestats > cache-gfxinfo-after.txt
adb shell dumpsys meminfo "$PKG" > cache-meminfo-after.txt
adb shell dumpsys battery > cache-battery-after.txt
adb shell dumpsys batterystats "$PKG" > cache-batterystats-after.txt
adb shell "su -c 'du -sk /data/user/0/org.icegram.messenger/cache'" > cache-private-after.txt
adb shell 'du -sk /sdcard/Android/data/org.icegram.messenger/cache /sdcard/Android/data/org.icegram.messenger/files' > cache-external-after.txt
adb shell dumpsys jobscheduler > cache-jobs-after.txt
adb shell dumpsys alarm > cache-alarms-after.txt
adb shell dumpsys power > cache-power-after.txt
```

- Сравнивать до/после по одинаковой сети, яркости, частоте экрана и прогретому набору сообщений; jank/frame deadlines из gfxinfo и расход за одинаковый длительный интервал, не только заряд в процентах. Не делать выводов о батарее из одного короткого замера.
- Проверить ru/en, все пороги, сохранение после перезапуска, account isolation, добавить/убрать исключение, обычные/архивные/folder pins, Избранное, replies/mentions/voice, явный тап и открытый чат. В первые 7/14/30/60 дней реального включения ограничений быть не должно; для проверки зрелого состояния использовать только тестовую сборку/эмулятор и синтетические локальные данные, не менять системные часы основного аккаунта.
- Проверить неизменность штатных пресетов при выключенном тумблере. Умная проверка не отменяет более ранний ultra NO_AUTODOWNLOAD. При PIN snapshot pending/неизвестной записи поведение штатное.
- Убедиться, что нет нового cache Worker/службы/будильника; **штатные** Telegram/WorkManager задачи могут присутствовать. В ультраэкономии нет нового расписания очистки, потому что расширенная очистка не включена вообще. Не путать это с тестом реализованного расписания.
- Не ожидать отчёт удаления или освобождённые байты от нового экрана. Ручная очистка по-прежнему штатная; перед её проверкой иметь резервную копию уникальных локальных/неотправленных файлов. Новая гарантия защиты штатной очистки не заявляется.

### CI 1/6 — 46272915254

- Исходный SHA: `2af992c68d9dc7c0470455e83c32ffbe47c1da00`, запушен только в `codex/cache`.
- Dispatch: `gh workflow run icegram-build.yml --ref codex/cache -f abi=arm64 -f r8_diagnostics_only=false`.
- Ожидание: `gh run watch 46272915254 --exit-status --interval 60`; stdout локально build/icegram-cache/ci-watch-46272915254.log. При ошибке: `gh run view 46272915254 --log-failed`.
- **success** для `2af992c68d9dc7c0470455e83c32ffbe47c1da00`. `gh run watch 46272915254 --exit-status --interval 60` завершился с кодом 0. xray-core success; release success (29 мин 18 с): source/policy, Android release/Java/Kotlin/native/R8, actual APK/signing identity, packaged Xray bytes/classes/notices, upload и R8 consumer rules. Это проверка CI, не устройства. `--log-failed` не понадобился: failed шагов нет. Всего dispatch **1/6**, ошибок CI/повторных dispatch нет.
- Проверен существующий BackupAgent: его key/value helper включает только saved_tokens и saved_tokens_login; новые preferences в helper не добавлены. Поведение OS/OEM backup на устройстве не проверялось; manifest/backup agent не изменялись.

### Полученный APK

- Artifact: `icegram-full-arm64-37`, run **46272915254**, source SHA **2af992c68d9dc7c0470455e83c32ffbe47c1da00**.
- Скачивание: `gh run download 46272915254 --repo Airat-Dev96/IceGram -n icegram-full-arm64-37 -D build/icegram-cache/release-46272915254`.
- APK: `~/storage/shared/Download/IceGram-cache-arm64-46272915254.apk`.
- Размер: **96 804 559 байт**, **92.32 MiB**.
- SHA-256: **3e64da909a3e25bdcec3db19fcfcb84fb99b5633ef52d9a314cad2b93e201050**.
- Проверено локально: bytes/SHA-256/source_revision совпали с ICEGRAM_APK_VERIFICATION.json; source SHA присутствует в ICEGRAM_BUILD.txt; ZIP CRC всех entries корректен. `python3 Tools/icegram/test-xray.py --apk build/icegram-cache/release-46272915254/TMessagesProj/build/outputs/apk/fullArm64/release/icegram-full-arm64-v8a-20261129.apk` — PASS packaged core/bindings/services/licenses. Подпись v2 и identity проверены **CI**, не Android-установкой здесь.
- В Download создан новый файл через exclusive `open(..., "xb")`, без перезаписи. После копирования размер и SHA-256 проверены повторно. Локальная машинная квитанция: build/icegram-cache/artifact-46272915254.json.
- `device_tests_completed=false`. ADB/установки/измерений jank/батареи нет.

### Коммиты и финальная область проверки

| Этап | SHA |
| --- | --- |
| Инвентаризация | a9c69a54 |
| Умная предзагрузка | ac96750c |
| Безопасный отказ от расширенной автоочистки | 894532db |
| Native ultra precedence / fail-open | 3a0db94b |
| Экран, ru/en, штатный подсчёт и дополнительные тесты | 2af992c6 |

- Все коммиты с `[skip ci]`, push только `codex/cache`; без force. Лицензии, секреты, подпись, защищённые ветки и чужие изменения не менялись.
- После проверенного source SHA отдельным коммитом сохраняется **только этот журнал**. Он не пересобирается; успешный CI и APK относятся строго к указанному `2af992c6`, не к SHA последующего documentation-only коммита. Утверждения «финальный SHA целиком проверен CI» нет. Повторять 30-минутную native-сборку ради текста журнала и расходовать CI-бюджет не требуется.
- Итог намеренно частичный: предзагрузка покрывает штатные message-aware ворота, а не все прямые превью/стикеры; расширенная автоочистка с новой гарантией защиты/расписанием/отчётом не включена. Ограничения и безопасные причины указаны выше и в UI.
