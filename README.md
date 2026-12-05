<div align="center">

<img src="app/src/main/res/drawable-nodpi/ms_exmusic_logo.png" width="128" alt="ExMusic">

# ExMusic

**Неофициальный Android-клиент для Яндекс Музыки, VK Музыки и SoundCloud\
на Jetpack Compose и Material 3 Expressive**

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-M3%20Expressive-4285F4?logo=jetpackcompose&logoColor=white)
![Version](https://img.shields.io/badge/версия-1.3.5B-orange)

[Возможности](#возможности) · [Сервисы](#поддерживаемые-сервисы) · [Сборка](#сборка) · [Плагины](#плагины) · [Структура](#структура-проекта) · [Важно знать](#важно-знать)

</div>

---

## О проекте

ExMusic собирает несколько музыкальных сервисов в одном приложении с выразительным интерфейсом Material 3 Expressive: волнистый прогресс-бар, «перетекающие» формы кнопок, крупные скругления, динамические цвета. Можно держать сразу несколько аккаунтов, слушать офлайн, распознавать музыку, управлять колонкой Яндекса и наушниками по Bluetooth, а недостающее дописать Lua-плагином.

- **Пакет:** `org.exmusic.app` · **minSdk:** 26 (Android 8.0) · **targetSdk:** 36
- **Языки интерфейса:** русский, английский, белорусский
- **Проект неофициальный** и никак не связан с Яндексом, VK и SoundCloud

## Поддерживаемые сервисы

<table>
  <tr>
    <td align="center" width="140"><img src="app/src/main/res/drawable-nodpi/logo_yandex.png" width="64" alt="Яндекс Музыка"><br><b>Яндекс Музыка</b></td>
    <td align="center" width="140"><img src="app/src/main/res/drawable-nodpi/logo_vk.png" width="64" alt="VK Музыка"><br><b>VK Музыка</b></td>
    <td align="center" width="140"><img src="app/src/main/res/drawable-nodpi/logo_soundcloud.png" width="110" alt="SoundCloud"><br><b>SoundCloud</b></td>
  </tr>
  <tr>
    <td>Полный набор: волна, коллекция, плейлисты, чарт, подкасты, тексты, колонки, «Распаковка»</td>
    <td>Микс, лайки, плейлисты, альбомы, артисты, чарт, HLS высокого качества</td>
    <td>Поиск, плейлисты, профили, скачивание (если разрешил автор), обход блокировки</td>
  </tr>
</table>

Сервисы добавляются как отдельные аккаунты и переключаются в **Настройки → Аккаунты**. Токены каждого сервиса изолированы: Яндексу уходит только токен Яндекса, VK — только VK. Вход через Spotify пока помечен «В разработке».

## Возможности

### Музыка и библиотека

- **Моя волна** с настройками и дополнительными станциями (в том числе от плагинов).
- **Коллекция**: лайкнутые треки и альбомы, плейлисты (создание, переименование, удаление, публичность), история прослушивания.
- **Поиск** по трекам, исполнителям, альбомам и подкастам, история запросов.
- **Страницы исполнителей и альбомов**: все треки, все альбомы, новинки, чарт, подкасты.
- **Тексты песен**: синхронизированные по строкам, если такие нашлись. Источники: Яндекс Музыка, LRCLIB, Genius, KuGou, lyrics.ovh.
- **Файлы с устройства**: папка «С устройства» в плейлистах и отдельная группа в поиске (MediaStore).
- **Просмотр фото**: нажатие на аватар исполнителя или обложку альбома открывает фото на весь экран, несколько фото листаются, кнопка «Скачать» сохраняет в `Pictures/ExMusic`.
- **Ссылки** на Яндекс Музыку, SoundCloud и VK открываются прямо в приложении, а пункт «Поделиться → ExMusic» принимает ссылку из любого приложения.
- **«Поделиться» с QR-кодом**: ссылку на трек, альбом или плейлист можно показать как QR.
- **Распаковка 2026**: персональные итоги года Яндекс Музыки, нарисованные заново средствами Material 3 Expressive.

### Плеер

- **Media3 ExoPlayer + MediaSession**: фоновое воспроизведение, уведомление, экран блокировки.
- **Микс треков (кроссфейд)**: конец трека плавно затихает, следующий нарастает поверх. Работает для всех сервисов и файлов с устройства, длительность настраивается.
- **Предзагрузка** следующих треков очереди (по умолчанию 3 вперёд): ссылка на поток и первые байты звука готовы заранее, поэтому трек стартует мгновенно.
- **Эквалайзер** с пресетами.
- **Прогресс-бар**: волнистый (M3E) или обычный полоской Material 3.
- **Мини-плеер**: свайп по обложке влево и вправо переключает трек.
- **Виджет** на рабочий стол (три раскладки: обычная, верхняя, компактная) и **плитка быстрых настроек** для распознавания музыки.

### Скачивание и офлайн

- Скачивание треков с записью **тегов и обложки** в файл: mp3 (ID3v2.3), flac (Vorbis Comment + Picture), m4a (atoms `ilst`).
- **Офлайн-режим**: скачанные песни доступны без сети.
- Настройки скачивания зависят от типа сети (Wi-Fi или мобильная).
- **Кэш** со своей страницей в настройках: показывает размер (обложки, предзагруженный звук, тексты, QR) и очищает, не трогая скачанные песни, плейлисты и настройки.

### Распознавание музыки

- Слушает **микрофон** или **звук, который играет на самом устройстве** (запись через MediaProjection в foreground-сервисе).
- Запуск из приложения, плитки быстрых настроек или отдельной активности.
- История распознанных треков. Результат открывается в приложении или приходит уведомлением, если нет права «Поверх других приложений».

### Яндекс Станция и Connect

- **Яндекс Станция** в локальной сети находится по mDNS (`_yandexio._tcp`) и управляется по протоколу Glagol.
- **Connect**: список устройств аккаунта Яндекс Музыки (колонки, телевизоры, другие телефоны) для переключения воспроизведения.

### Bluetooth-наушники

В пакете `uwu.realness.gitveu` лежит модуль управления наушниками: заряд (левый, правый, кейс), шумоподавление и прозрачность, эквалайзер, игровой режим, жесты нажатий, поиск наушников. Реализованы собственные протоколы **13 семейств**:

| Бренд | Бренд | Бренд |
|-------|-------|-------|
| Samsung Galaxy Buds | Sony (MDR V1/V2) | Huawei / Honor (FreeBuds) |
| Xiaomi / Redmi Buds | Nothing Ear / CMF | Bose / Soundcore |
| Sennheiser, Jabra, JBL, Pixel Buds | Realme Buds | Apple AirPods и их копии (Airoha) |
| Google Fast Pair (заряд) | Logitech G733 / G435 (USB) | Edifier, SoundPEATS, QCY, Baseus, Moondrop |
| Marshall, 1MORE, EarFun, TOZO | | |

Протоколы собраны по открытым реверс-инжиниринговым проектам (kde-headphones, OpenFreebuds, GalaxyBudsClient, SonyHeadphonesClient, HeadsetControl и др.). Работоспособность зависит от конкретной модели и прошивки.

### Оформление и настройка интерфейса

- **Material 3 Expressive**: `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `LoadingIndicator`, формы `MaterialShapes`, акцентные стили шрифта.
- **Темы**: динамические цвета Material You, собственная палитра, **AMOLED** (чисто чёрный фон в тёмной теме), цвет из обложки трека.
- **Редактор интерфейса**: порядок, видимость и размер блоков на всех экранах, кнопки дока и плеера. Блоки переставляются перетаскиванием.
- **Свечение, матовое стекло и размытие** панели, форма иконок и элементов, шрифт (системный, Google Sans или из файла).
- **Приветствие** на главном экране с ником (по умолчанию выключено) для управления одной рукой.
- **Вибро-отклик** с настройкой интенсивности по типам действий.
- **Поиск по настройкам** и свайп-назад по всему приложению.
- **Обновление свайпом** (`PullToRefreshBox`) на главной, в поиске, плейлистах, альбомах, исполнителях и профиле.
- **Планшеты**: адаптивная раскладка, настройки встраиваются справа от профиля.

### Иконки приложения

Иконку можно сменить в **Настройки → Внешний вид → Иконка приложения**. Выбор применяется, когда приложение сворачивается, потому что на части прошивок смена «на лету» закрывает приложение.

<table>
  <tr>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/icon_preview_exmusic.png" width="84"><br><sub>ExMusic</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/icon_preview_indigo.png" width="84"><br><sub>Indigo</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/icon_preview_matcha.png" width="84"><br><sub>Matcha</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/icon_preview_bw.png" width="84"><br><sub>Black &amp; White</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/icon_preview_brown.png" width="84"><br><sub>Brown</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/icon_preview_notclaude.png" width="84"><br><sub>NotClaude</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/icon_preview_swear.png" width="84"><br><sub>Swear</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/icon_preview_limits.png" width="84"><br><sub>Limits</sub></td>
  </tr>
</table>

### Обход блокировки SoundCloud

**Настройки → Музыка → «Обход блокировки SoundCloud»**. Действует только на `soundcloud.com` и `sndcdn.com`.

- **Встроенный обход**: локальный HTTP-прокси на `127.0.0.1` (случайный порт, пароль, белый список хостов). Адреса берутся через DoH, а первый пакет TLS-рукопожатия дробится разными приёмами (TCP-фрагментация, раскладка по TLS-записям, disorder, OOB). Рабочий приём подбирается автоматически и запоминается.
- **ByeByeDPI**: ExMusic сам подбирает стратегии для [ByeByeDPI](https://github.com/romanvht/ByeByeDPI) и настраивает «Свой прокси» на его SOCKS5.
- **Свой прокси**: HTTP CONNECT или SOCKS5, можно вставить ссылкой `socks5://user:pass@host:port`, `http://host:port`, `t.me/socks?…`.

Подробности реализации: [docs/TECHNICAL_NOTES.md](docs/TECHNICAL_NOTES.md#обход-блокировки-soundcloud).

## Плагины

Плагин, это один файл `.exm` (обычный ZIP с манифестом и Lua-скриптами). Ставится из **Настройки → Плагины** или открытием файла `.exm` в приложении. Скрипты выполняются в песочнице LuaJ: нет `io`, `os.execute`, `debug`, `load`, `dofile`, `coroutine`. Доступно только то, что даёт приложение: `player`, `ui`, `storage`, `http`, `timer`, `events`, `wave`, `theme`, `json`, `app`. Весь Lua-код выполняется в отдельном фоновом потоке, а зависший скрипт останавливается по таймауту.

```
plugin.exm (ZIP)
├── manifest.json     обязательно
├── main.lua          главный скрипт (имя задаётся в манифесте)
├── *.lua             другие модули (подключаются через require)
└── icon.png          необязательно (png / jpg / webp, до 512 КБ)
```

```json
{
  "id": "my.plugin",
  "name": "Мой плагин",
  "version": "1.0",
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
| `id` | обязательно, 3–64 символа: латиница, цифры, `.`, `-`, `_`. Одинаковый `id` обновляет плагин |
| `name`, `version` | обязательны (имя до 60 символов, версия до 24) |
| `api` | версия API (сейчас `3`); плагин для более нового API не установится |
| `contributes.lua.main` | обязательно: главный Lua-скрипт (до 512 КБ) |
| `contributes.settings` | настройки плагина (до 30): `switch`, `slider`, `number`, `text`, `choice`, `color`, `button`, `section`, `info`. Рисует приложение, код плагина в интерфейс не попадает |
| `contributes.settings_entry` | свой пункт плагина в главных Настройках |
| `contributes.hooks` | хуки (`id`, `title`, `summary`), до 8 |
| `contributes.streams.hosts` | серверы для подмены звука (до 8) |
| `contributes.unsafe_java` | `true`, если плагину нужен Java-код из Lua (отключаемая песочница) |

**Лимиты:** файл до 20 МБ, до 256 записей в архиве, манифест до 128 КБ, имена файлов без `..` и `\`.

Примеры возможностей API: `events.on`, `hooks.on`, `theme.set_accent`, `wave.add_station`, `streams.play`, `ui.sheet`, `ui.settings_page`. Исходники: `data/Plugins.kt`, `data/LuaPlugins.kt`, `data/PluginStreams.kt`.

## Сборка

**Требования:** Android Studio (Ladybug или новее), JDK 17, Android SDK 36.

```bash
git clone https://github.com/ExMusicApp/ExMusic
cd ExMusic
./gradlew :app:assembleDebug
```

APK появится в `app/build/outputs/apk/debug/`.

**Подпись release.** Добавьте в `local.properties` (файл в `.gitignore`):

```properties
storeFile=...
storePassword=...
keyAlias=...
keyPassword=...
```

Без этих ключей `assembleRelease` соберёт неподписанный APK. Release собирается с R8 (`isMinifyEnabled`, `isShrinkResources`), без него Compose заметно медленнее.

**Стек:** Kotlin 2.1.20, AGP 8.9.1, Compose BOM 2025.09.01, Material 3 `1.5.0-alpha04` (Expressive API), Media3 1.8.0, OkHttp 4.12, Coil 3, LuaJ 3.0.1.

**Переводы.** Интерфейс исходно русский; английский и белорусский лежат в `app/src/main/res/raw/translations.tsv` (колонки: русский ⇥ английский ⇥ белорусский). Источник для файла: `tools/translations_data.py`. Строки без перевода остаются русскими.

## Структура проекта

```
app/src/main/java/app/ymusic/m3e/
  App.kt, MainActivity.kt   приложение, ExoPlayer, приём ссылок и OAuth-редиректов
  AppViewModel.kt           состояние, загрузка данных, очередь
  data/                     API сервисов, авторизация, хранилища, плагины, тексты, скачивание
  player/                   PlaybackService, предзагрузка, кроссфейд, эквалайзер
  recognition/              распознавание музыки
  widget/                   виджет плеера
  ui/                       тема (M3E) и экраны
app/src/main/java/uwu/realness/gitveu/
  protocol/                 протоколы наушников
  ble/                      подключение по Bluetooth
app/src/main/res/           ресурсы: иконки, изображения, шрифты, переводы
docs/TECHNICAL_NOTES.md     подробные технические заметки
tools/                      вспомогательные скрипты
```

Архитектура мультисервисности: интерфейс `MusicApi` и `MusicRouter` (`data/MusicProvider.kt`, `data/MusicRouter.kt`). Идентификаторы треков VK имеют вид `vk_<владелец>_<номер>`. Флаги возможностей сервиса (`ApiCaps`) скрывают кнопки, которых у сервиса нет.

## Важно знать

- **Официального публичного API у Яндекс Музыки нет.** Приложение использует недокументированные эндпоинты `api.music.yandex.net`, которые описаны сообществом (см. [MarshalX/yandex-music-api](https://github.com/MarshalX/yandex-music-api)). Они могут меняться без предупреждения.
- Полные треки Яндекс Музыки доступны только при активной подписке Плюс.
- VK: дизлайки хранятся только на устройстве, у плейлистов нет переключателя публичности, колонки (Connect) не поддерживаются.
- SoundCloud: скачивание работает, только если его разрешил автор трека.
- Версии с буквой `B` в конце (например, `1.3.5B`) считаются бета-версиями. Проверка обновлений идёт по релизам на GitHub.

## Разработчики и поддержка

<table>
  <tr>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/av_fernando.jpg" width="72"><br><b>fernando</b><br><sub>основатель</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/av_afgan.jpg" width="72"><br><b>AFGAN Store</b><br><sub>со-основатель</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/av_dani4xde.jpg" width="72"><br><b>dani4xde</b><br><sub>тестер</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/av_neojuii.jpg" width="72"><br><b>NeoJuii</b><br><sub>тестер</sub></td>
    <td align="center"><img src="app/src/main/res/drawable-nodpi/av_skovorodka.jpg" width="72"><br><b>skovorodka</b><br><sub>тестер</sub></td>
  </tr>
</table>

**Поддержали проект:** Внд.фф, Cat_Existen.

Ссылки: [Telegram](https://t.me/ExMusicApp) · [GitHub](https://github.com/ExMusicApp/) · [Сайт](https://exmusicapp.github.io)


## Отказ от ответственности

Проект неофициальный и не связан с Яндексом, VK, SoundCloud, Spotify, Samsung, Sony, Huawei, Apple и другими упомянутыми компаниями. Все товарные знаки и логотипы принадлежат их владельцам. Используйте приложение в соответствии с условиями сервисов и законами вашей страны.
