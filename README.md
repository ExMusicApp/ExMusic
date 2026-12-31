# ExMusic

Неофициальный музыкальный клиент для Android: Яндекс Музыка, VK Музыка, SoundCloud и Spotify в одном приложении. Kotlin, Jetpack Compose, Material 3 Expressive.

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-M3%20Expressive-4285F4?logo=jetpackcompose&logoColor=white)
![Version](https://img.shields.io/badge/версия-1.4.0B-orange)

[Релизы](https://github.com/exmusicapp/exmusic/releases) · [Telegram](https://t.me/ExMusicApp) · [Сайт](https://exmusicapp.github.io)


> Проект не связан с Яндексом, VK, SoundCloud и Spotify и не одобрен ими. Приложение использует в том числе недокументированные API: они могут измениться, а их использование может нарушать условия сервисов. Используйте на свой риск.

## Возможности

**Сервисы**
- Несколько аккаунтов разных сервисов и переключение между ними.
- Яндекс Музыка: «Моя волна», коллекция, подкасты, колонки Яндекса, «Распаковка 2026». Полные треки доступны при подписке Плюс.
- VK Музыка: VK Микс, плейлисты, альбомы, артисты, поиск, высокое качество (HLS).
- SoundCloud: вход по OAuth, волна ExWave, встроенный обход блокировки.
- Spotify: вход через страницу сайта; звук подбирается из SoundCloud, поэтому совпадения бывают не для всех треков.

**Плеер**
- Фоновое воспроизведение, уведомление, виджет, предзагрузка треков.
- Кроссфейд, эквалайзер, караоке (приглушение голоса).
- Синхронизированные тексты из нескольких источников.
- Трансляция на DLNA-устройства.
- Скачивание, офлайн-режим, файлы с устройства.

**Интерфейс**
- Стили: Material, Glass, Мираж и UWP.
- Редактор интерфейса прямо на экране, темы, динамические цвета, AMOLED, иконки приложения.
- Языки: русский, английский, белорусский.

**Дополнительно**
- Распознавание музыки (в том числе из плитки быстрых настроек).
- Управление шумоподавлением Bluetooth-наушников.
- Lua-плагины.
- Проверка обновлений через GitHub Releases, ветки Stable и Beta.

## Сборка

Нужны JDK 17 и Android SDK (проще всего поставить Android Studio). При первой сборке Gradle скачает зависимости.

1. Клонируйте репозиторий.
2. Скопируйте `local.properties.example` в `local.properties` и впишите ключи.
3. Соберите:

```bash
./gradlew :app:assembleDebug      # app/build/outputs/apk/debug/
./gradlew :app:assembleRelease    # app/build/outputs/apk/release/
```

На Windows можно запустить `build.bat`: он соберёт release и напишет лог в `build-log.txt`.

### Ключи

Ключи сервисов в репозиторий не входят. Gradle берёт их из `local.properties`, параметров `-P` или переменных окружения с теми же именами.

| Имя | Для чего |
|-----|----------|
| `YANDEX_CLIENT_ID` | вход в Яндекс Музыку |
| `YANDEX_CLIENT_SECRET` | вход в Яндекс Музыку |
| `YANDEX_PASSPORT_CLIENT_ID` | колонки Яндекса |
| `YANDEX_PASSPORT_CLIENT_SECRET` | колонки Яндекса |
| `YANDEX_FILE_SIGN_KEY` | подпись запросов аудио |
| `YANDEX_LYRICS_SIGN_KEY` | подпись запросов текстов |
| `SOUNDCLOUD_CLIENT_ID` | ваше приложение SoundCloud |
| `SOUNDCLOUD_CLIENT_SECRET` | ваше приложение SoundCloud |
| `VK_CLIENT_SECRET` | вход в VK через «официальный» клиент |

Для SoundCloud добавьте в настройках своего приложения Redirect URI `ymusicm3e://soundcloud`.

Для подписи release добавьте в `local.properties` параметры `storeFile`, `storePassword`, `keyAlias`, `keyPassword`. Без них APK соберётся неподписанным.

## Структура

```
app/src/main/java/app/ymusic/m3e/
  App.kt, MainActivity.kt   запуск, плеер, приём ссылок
  AppViewModel.kt           состояние и очередь
  data/                     API сервисов, авторизация, хранилища, плагины
  player/                   сервис воспроизведения, кроссфейд, эквалайзер, караоке
  dlna/                     трансляция на DLNA
  recognition/              распознавание музыки
  widget/                   виджет
  ui/                       экраны и стили
app/src/main/java/uwu/realness/gitveu/   протоколы Bluetooth-наушников
app/src/main/res/raw/translations.tsv    переводы: русский, английский, белорусский
```

Токены аккаунтов хранятся на устройстве в зашифрованном хранилище.

## Обход блокировки SoundCloud

Настройки → Музыка → «Обход блокировки SoundCloud». Действует только на `soundcloud.com` и `sndcdn.com`.

- **Встроенный обход** — локальный HTTP-прокси на `127.0.0.1` (случайный порт, защищён паролем и белым списком хостов): адреса берутся через DoH, первый пакет TLS-рукопожатия дробится (`TlsSplit`), приём подбирается автоматически: приёмы пробуются «гонкой» (`raceHello`, новый каждые 600 мс на отдельном соединении, побеждает первый ответивший), поэтому запрос не ждёт сумму таймаутов неудачных.
  Приёмы: дробление TCP-пакетов, раскладка по TLS-записям, мелкое дробление, **disorder** (первый кусок уходит с TTL=1 и доходит позже; `Os.setsockopt` через `ParcelFileDescriptor`), **OOB** (срочный байт между частями имени), без дробления. В авторежиме перебор идёт по кругу, рабочий приём запоминается отдельно для сайта/API и для CDN (`sndcdn.com`); если за запрос ничего не подошло, следующий начинает с неопробованного. Если DoH недоступен, адреса берутся обычным DNS по UDP у публичных серверов, затем из устаревшего кэша.
- **ByeByeDPI** (`data/ByeDpiLink.kt`, раздел «ByeByeDPI» на странице обхода) — ExMusic сам подбирает стратегии для [ByeByeDPI](https://github.com/romanvht/ByeByeDPI): по очереди запускает его через `ToggleActivity` (extra `strategy` = командная строка ciadpi, `only_start`) с кандидатами из его же списка проверки (`proxytest_strategies.list`) и после каждого перезапуска открывает через его SOCKS5 `127.0.0.1:1080` API и CDN SoundCloud (`ScProxy.quickCheck`, апстрим подменяется временно через `ScProxy.withUpstream`). Рабочей считается стратегия, с которой открылись все адреса; ищется до трёх, быстрейшая первой, список хранится в настройках. Кнопка «Использовать ByeByeDPI» недоступна, пока стратегий нет; по нажатию выбранная стратегия вставляется в ByeByeDPI, а «Свой прокси» настраивается на SOCKS5 `127.0.0.1:1080`. В ByeByeDPI должен быть включён режим «Командная строка» (по умолчанию включён). Для локального прокси имя хоста заранее разрешается через DoH и уходит в SOCKS5 как IP, поэтому подменённый DNS провайдера не мешает.
- **Свой прокси** — HTTP CONNECT или SOCKS5 (логин/пароль), можно вставить ссылкой `socks5://user:pass@host:port`, `http://host:port`, `t.me/socks?…`.

Код: `data/ScProxy.kt` (сервер, upstream, выбор прокси для OkHttp), `ScDoh.kt`, `TlsSplit.kt`, `ScProxySettings.kt`, `ui/ScProxyPage.kt`.
Подключён к общему клиенту `App.http` (API, плеер ExoPlayer, предзагрузка), `SoundCloudAuth`, `DownloadStore`, `ImageSaver`, обложкам Coil и виджету.

## Плагины

Плагин — один файл `.exm`: обычный ZIP-архив с манифестом и Lua-скриптами. Устанавливается из «Настройки → Плагины» или открытием файла `.exm` в приложении.

### Структура файла `.exm`

```
plugin.exm (ZIP)
├── manifest.json     обязательно
├── main.lua          главный скрипт (имя задаётся в манифесте)
├── *.lua             другие модули (подключаются через require)
└── icon.png          необязательно (png / jpg / webp, до 512 КБ)
```

### Структура `manifest.json`

```json
{
  "id": "",
  "name": "",
  "version": "",
  "author": "",
  "description": "",
  "api": 3,
  "icon": "icon.png",
  "contributes": {
    "lua": { "main": "main.lua" },
    "settings": [],
    "settings_entry": {},
    "hooks": [],
    "streams": { "hosts": [] },
    "unsafe_java": false
  }
}
```

| Поле | Описание |
|------|----------|
| `id` | обязательно, 3–64 символа: латиница, цифры, `.`, `-`, `_`. Одинаковый `id` — обновление плагина |
| `name`, `version` | обязательны (имя до 60 символов, версия до 24) |
| `author`, `description` | необязательны |
| `api` | версия API (сейчас `3`); плагин для более нового API не установится |
| `icon` | имя файла иконки внутри архива |
| `contributes.lua.main` | обязательно: главный Lua-скрипт (до 512 КБ) |
| `contributes.settings` | необязательно: настройки плагина (до 30), рисует приложение |
| `contributes.settings_entry` | необязательно: свой пункт плагина в главных Настройках |
| `contributes.hooks` | необязательно: хуки (`id`, `title`, `summary`), до 8 |
| `contributes.streams.hosts` | необязательно: серверы для подмены звука (имена вида `example.com`), до 8 |
| `contributes.unsafe_java` | необязательно: `true`, если плагину нужен Java-код из Lua (отключаемая песочница) |

### Ограничения

Файл до 20 МБ, до 256 записей в архиве, манифест до 128 КБ, имена файлов без `..` и `\`.

## Лицензия

[BSD 3-Clause](LICENSE). Шрифты распространяются по собственной лицензии (SIL OFL 1.1).
