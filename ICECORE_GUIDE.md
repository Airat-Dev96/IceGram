# ICECORE — нативная подсистема IceGram

Intelligent Connectivity & Background Engine. Все новые настройки по умолчанию выключены. Путь: **Настройки IceGram → ICECORE**; интерфейсные фильтры — на отдельной странице **Интерфейс и очистка**. Сброс затрагивает только отдельное хранилище `icecore`, не аккаунты, историю, прокси и параметры Telegram.

## Архитектура и реальные границы

- `IcecoreMessaging` и `IcecoreQueue` меняют диспетчеризацию запросов на существующей Telegram stageQueue, а не транспорт или протокол. Текст → ответы/реакции → необходимые для отправки операции → медиа → история. FIFO по аккаунту/чату сильнее приоритета; секретные отправки консервативно сериализованы на аккаунт. Восемь задач за проход; уже выполняющаяся задача не прерывается. Отмена requestToken, GUID и очистка аккаунта также удаляют ожидающие задачи.
- Штатные optimistic UI, random_id, storage/resend и серверная сверка остаются в SendMessagesHelper/Telegram. ICECORE не повторяет отправленные RPC и не обещает отправку без интернета. Приоритет не ускоряет физический канал или уже начатое декодирование.
- `IcecoreEngine` получает события lifecycle и памяти: Foreground / Background / Idle / Heavy Load / Low Memory / Returning. Гейты стоят перед необязательной загрузкой истории/изображений; базовая синхронизация и push не блокируются. Очистка image memory cache только под давлением памяти в фоне. Постоянных сервисов, новых wake-lock, точных будильников и собственной push-системы нет.
- `IcecoreConnectivity` наблюдает аккаунты и не меняет глобальный маршрут, пока хотя бы один активный аккаунт подключён. После 12 секунд устойчивой ошибки — нативный Telegram handshake через существующий Xray SOCKS, затем настроенные пользователем MTProto-прокси. Cooldown 60 секунд, не более трёх попыток на эпизод; ручной выбор приостанавливает автоматизацию. Старый Xray ladder уступает управление ICECORE, когда оно включено.
- Xray работает внутри IceGram как локальный SOCKS, а не второй VPNService. Сторонний VPN не выключается; его профили ICECORE не переключает. Проверки используют реальный Telegram transport, а не ICMP. Нативная API проверки возвращает успех/время либо общий failure; точная TLS-причина, если API её не сообщает, не выдумывается.
- `IcecoreDirectNetwork` выбирает validated INTERNET + NOT_VPN Android Network без VPN-транспорта. Все HTTPS-переходы подписки выполняются через Network.openConnection: DNS и сокеты привязаны к выбранной сети. TLS не ослабляется. При отсутствии сети или запрете ОС — ошибка без скрытого отката через VPN. Опция выключена по умолчанию и предупреждает о раскрытии реального IP сервису подписки. Always-on/Lockdown не изменяются.
- Proxy Intelligence: максимум восемь пользовательских кандидатов за проход, последовательные проверки, 10-секундный timeout и ограничение частоты. После timeout незавершённый native check сохраняет занятый слот до callback, чтобы не плодить конкурирующие проверки. Health/time/stability хранятся без адресов и паролей под SHA-256 идентификаторами; просроченные проверки — Unknown. Это ограниченный обзор, а не бесконечное тестирование всех серверов.
- Монитор работает только при открытой странице: RAM/PSS/Java/native heap, отменяемый асинхронный cache summary, состояния активных аккаунтов, маршрут, opaque ID Xray, скрытые credentials MTProto, последняя отметка подключения, in-memory native outgoing count, dispatch queue и health. Период обновления 2 секунды. In-memory count не выдаётся за полный размер дисковой offline-очереди.

## Плагины и лицензии

- `forward_date.plugin` изучен как описание поведения. Независимая Java-реализация читает **fwd_from.date**, применяет locale/timezone и секунды, не мутирует TL и сохраняет имя/переход к источнику. Код без явной лицензии не копируется.
- `forwards.plugin`: бинарный DEX не загружается и не копируется. Проверен доступный Java-исходник загрузчика/функции; IceGram уже содержит нативный forwards layout. Его активация расширена отдельной ICECORE-настройкой; используются реальные `messageOwner.forwards`, views flag и штатное обновление альбомов/счётчиков, без дополнительных запросов. Неизвестное/нулевое значение не рисуется как доступная статистика.
- `litegram.plugin`: независимые нативные фильтры в существующих классах UI, не внешний модуль и не перенос obfuscated DEX. MIT notice: `TMessagesProj/src/main/assets/icecore/LiteGram-MIT.txt`, Copyright (c) 2026 repinek; доступен из настроек. Приоритет обязательных и серверных ограничений сохраняется: никаких Premium-прав фильтры не выдают.
- Скрываемые native rows не выделяют позиции; menu cells используют GONE с сохранением исходной visibility; карточки сообщений — нулевая высота без изменения серверных объектов. Настройки сохраняются сразу. Уже созданные emoji/editor/profile панели следует закрыть и открыть заново, что указано в описаниях. Горячее обновление существующих ячеек использует revision/updateInterfaces. Перезапуск процесса не требуется для параметров движка; визуальную полноту и отсутствие отступов надо проверить на устройстве.

## Настройки

| Код | Категория | Переключатель (по умолчанию выкл.) |
| --- | --- | --- |
| `LIGHT_BACKGROUND` | Background | Лёгкий фоновый режим |
| `ADAPTIVE_MEMORY` | Background | Адаптивное управление памятью |
| `SMART_HISTORY` | Background | Умная загрузка тяжёлых чатов |
| `FAST_RETURN` | Background | Быстрое восстановление интерфейса |
| `PRIORITY_SEND` | Sending | Приоритет отправки сообщений |
| `OPTIMIZED_QUEUE` | Sending | Оптимизированная очередь |
| `RESUME_SEND` | Sending | Быстрое восстановление отправки |
| `AUTO_XRAY` | Connection | Автовыбор рабочего Xray-профиля |
| `AUTO_MTPROTO` | Connection | Автопереключение MTProto-прокси |
| `CHECK_CONNECTION` | Connection | Проверка соединения Telegram |
| `REMEMBER_ROUTE` | Connection | Запоминать рабочий маршрут |
| `AUTO_RECONNECT` | Connection | Автовосстановление соединения |
| `AUTO_CHECK_PROXY` | Proxies | Автоматически проверять прокси |
| `AUTO_SUBSCRIPTIONS` | Proxies | Обновление подписок |
| `DIRECT_SUBSCRIPTIONS` | Proxies | Обновлять подписки напрямую, в обход VPN |
| `SORT_PROXIES` | Proxies | Сортировать по скорости и стабильности |
| `FORWARD_DATE` | Extensions | Показывать дату вместо «Переслано от» |
| `FORWARDS_COUNTER` | Extensions | Показывать количество пересылок |
| `HIDE_PREMIUM_ROW` | Paid | Скрыть Строку Telegram Premium |
| `HIDE_STARS_ROW` | Paid | Скрыть Строку Stars |
| `HIDE_WALLET` | Paid | Скрыть Wallet |
| `HIDE_BUSINESS` | Paid | Скрыть Бизнес-элементы |
| `HIDE_SEND_GIFT` | Paid | Скрыть Отправку подарков |
| `HIDE_PREMIUM_BADGE` | Paid | Скрыть Premium Badge |
| `HIDE_BOOST_BADGE` | Paid | Скрыть Boost Badge |
| `HIDE_PREMIUM_SUGGESTIONS` | Paid | Скрыть Premium Suggestions |
| `HIDE_PREMIUM_SEARCH` | Paid | Скрыть Premium Search |
| `HIDE_PREMIUM_EMOJI_KEYBOARD` | Paid | Скрыть Premium Emoji Keyboard |
| `HIDE_PREMIUM_EMOJI_REACTIONS` | Paid | Скрыть Premium Emoji Reactions |
| `HIDE_PREMIUM_STICKERS` | Paid | Скрыть Premium Stickers |
| `HIDE_STARS_RATING` | Paid | Скрыть Рейтинг Stars |
| `HIDE_PROFILE_BALANCE` | Profile | Скрыть Баланс профиля |
| `HIDE_PROFILE_MUSIC` | Profile | Скрыть Музыку профиля |
| `HIDE_STORIES_TAB` | Profile | Скрыть Stories Tab |
| `HIDE_GIFTS_TAB` | Profile | Скрыть Gifts Tab |
| `HIDE_PROFILE_STORIES` | Profile | Скрыть Кнопку Stories |
| `HIDE_PROFILE_GIFT` | Profile | Скрыть Кнопку Gifts |
| `HIDE_PROFILE_STREAM` | Profile | Скрыть Кнопку Live Stream |
| `HIDE_EDITOR_GIFTS` | Profile | Скрыть Подарки редактора профиля |
| `HIDE_PINNED_GIFTS` | Profile | Скрыть Закреплённые подарки |
| `HIDE_PROFILE_BACKGROUND` | Profile | Скрыть Декоративные фоны |
| `HIDE_PROFILE_EMOJI` | Profile | Скрыть Emoji-фон |
| `HIDE_COLLECTIBLE_STATUS` | Profile | Скрыть Дополнительные значки профиля |
| `HIDE_BOT_VERIFICATION` | Profile | Скрыть Верификацию ботов |
| `HIDE_GIFT_CARDS` | Chat | Скрыть Карточки подарков |
| `HIDE_GIVEAWAY_CARDS` | Chat | Скрыть Карточки розыгрышей |
| `HIDE_TRANSFER_CARDS` | Chat | Скрыть Карточки переводов |
| `HIDE_STAR_REACTION` | Chat | Скрыть Star Reaction |
| `HIDE_SPONSORED` | Chat | Скрыть Рекламные блоки |
| `HIDE_CHAT_GIFT` | Chat | Скрыть Кнопку подарков в чате |
| `HIDE_ACTION_REPORT` | Chat | Скрыть Действие «Пожаловаться» |
| `HIDE_ACTION_CLEAR` | Chat | Скрыть Действие «Очистить историю» |
| `HIDE_STORIES` | Stories | Скрыть Stories |
| `HIDE_COMMUNITIES` | Stories | Скрыть Карточки сообществ |
| `HIDE_COMMUNITY_CARDS` | Stories | Скрыть карточки сообществ |
| `HIDE_COMMUNITY_BADGES` | Stories | Скрыть Значки сообществ |
| `HIDE_BOOST_GROUP` | Menus | Скрыть Boost Group |
| `HIDE_LIVE_STREAM` | Menus | Скрыть Live Stream в меню |
| `HIDE_ARCHIVED_STORIES` | Menus | Скрыть Archived Stories |
| `HIDE_ADD_SHORTCUT` | Menus | Скрыть Add Shortcut |
| `HIDE_GREETING` | Menus | Скрыть Greeting Button |
| `HIDE_HELP` | Menus | Скрыть Строки помощи |
| `HIDE_DRAWER_CONTACTS` | Menus | Скрыть Контакты в боковой панели |
| `HIDE_DRAWER_CALLS` | Menus | Скрыть Звонки в боковой панели |
| `HIDE_DRAWER_SAVED` | Menus | Скрыть Избранное в боковой панели |
| `HIDE_AI_BUTTON` | Additional | Скрыть AI Button |
| `HIDE_AI_SUMMARIZE` | Additional | Скрыть AI Summarize |
| `HIDE_TODO` | Additional | Скрыть Todo Button |
| `HIDE_ARTICLES` | Additional | Скрыть Articles Editor |
| `SIMPLE_ARTICLES` | Additional | Упростить Articles Editor |
| `HIDE_EMOJI_SEARCH` | Additional | Скрыть Поиск эмодзи |
| `HIDE_GROUP_STICKERS` | Additional | Скрыть Групповые стикеры |

## Проверки и ограничения подтверждения

`python3 Tools/icegram/test-icecore.py` компилирует реальные Java-классы ICECORE, а не их пересказ, с детерминированными Android/transport doubles. Проверяются настройки/default OFF/persistence/reset, приоритет и FIFO, отмена token/GUID/account, отсутствие повторного dispatch, recovery/cooldown/лимит, multi-account, Xray → MTProto, manual override, timeout/параллелизм, secret-safe health, direct network/нет сети/запрет ОС, оригинальная дата/секунды/rebind, карточки, копирование sticker-list и lifecycle. Отдельные source assertions привязывают все переключатели к native consumers, ресурсам и safety/push/license границам.

Существующие тесты архивов/проекции/STAGE B2, истории, ghost, ultra-economy, gifts, статистики, cache, sponsor, localization, Xray и APK-политик не удаляются и не ослабляются. Новая проверка включена в штатный CI. JVM fixtures не подтверждают реальную доставку Telegram, работу Android VPN Lockdown, геометрию всех экранов, производительность на устройстве или FCM.

## Galaxy S25 Ultra — ручной чеклист (НЕ выполнен агентом)

- [ ] Установить подписанный arm64 APK поверх текущего IceGram; убедиться, что аккаунты, локальная история, ghost и STAGE B2 сохранены.
- [ ] Проверить все новые настройки default OFF; включение/выключение каждого фильтра независимо, сохранение после выгрузки процесса, ICECORE-only reset.
- [ ] Тяжёлый чат/история/крупные фото: текст, ответы, реакции, затем media; порядок в чате и двух аккаунтах; отмена ожидающего сообщения; выключение приоритетов при занятой очереди.
- [ ] Авиарежим → отправка → возврат сети: штатный offline status и восстановление без дублей; не требовать мгновенной отправки без сети.
- [ ] Рабочий текущий маршрут не меняется; краткий разрыв не вызывает переключение; длительный сбой → реальный handshake Xray → MTProto; отсутствие рабочих профилей, cooldown, ручной override во время проверки.
- [ ] Внешний VPN остаётся включён; локальный SOCKS доступен; несколько аккаунтов не конкурируют за глобальный маршрут.
- [ ] Direct subscriptions: предупреждение об IP; разрешённый прямой доступ, отсутствующая underlying-сеть, Always-on + Block connections without VPN. Проверить фактический маршрут средствами своего сервера/Android, не сторонним API.
- [ ] Получение push при свёрнутом приложении, экране блокировки и длительном idle; FCM token refresh, два аккаунта, нет дублей, Notification Channels, Android 13+ runtime permission.
- [ ] Возвращение из фона, low-memory, прокрутка/видимые картинки после grace; отсутствие постоянного foreground notification или необычной фоновой активности.
- [ ] Forward date: обычные/медиа/альбом/компактный header, оригинальное время с секундами и правильной зоной, переход к источнику, смена языка, recycled cell без fwd_from.
- [ ] Реальные forwards вместе с views/reactions, обновление счётчика, отсутствие недоступного счётчика, альбомы.
- [ ] Каждый UI-фильтр в настройках/профиле/боковой панели/меню/emoji/stickers/reactions/stories/community/editor: оставшиеся кнопки на правильных местах, нет пустых промежутков; заново открыть ранее созданную панель.
- [ ] Монитор: обновление только на видимой странице, реальные RAM/cache/route/account values, отсутствие адресов/секретов в UI и логах.

CI run, final SHA, APK path/size/SHA-256 и подпись фиксируются в release-отчёте после фактической успешной сборки; до этого APK не объявляется готовым.
