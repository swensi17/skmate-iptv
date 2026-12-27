# Как устроено и кто за что отвечает

```text
app              окно Tauri и команды страницы
crates/types     общие типы: договор со страницей и между частями
crates/player    libmpv: открыть, остановить, перемотать, звук, субтитры, место картинки
crates/data      сеть, плейлисты, телегид, база
ui/WEB           коммит ветки lg-tizen, из которого берутся экраны
ui/patches       правки поверх этих экранов
ui/bridge        скрипты, которые страница получает до своего кода
tools            проверка собранной программы и загрузка libmpv
```

## Кто что меняет

Чужие файлы не трогать. Нужна правка в чужой части или в общих типах: написать её хозяину.

| Направление | Ветка | Файлы |
|---|---|---|
| Основа | `desktop` | `Cargo.toml`, `crates/types`, `app/Cargo.toml`, `app/tauri.conf.json`, `app/src/main.rs`, `app/src/check.rs`, `ui/bridge/base.js`, `ui/bridge/check.js`, `tools/check.*`, `.github/workflows/desktop.yml`, `README.md`, `docs/osnova.md`, `docs/razdely.md` |
| Окно и дизайн | `desktop-ui` | `ui/WEB`, `ui/build.mjs`, `ui/patches/1*.patch`, `ui/bridge/window.js`, `app/src/window.rs`, `app/icons`, `docs/okno.md` |
| Плеер | `desktop-player` | `crates/player`, `app/src/player.rs`, `ui/bridge/player.js`, `ui/patches/0*.patch`, `tools/mpv-windows.sh`, `docs/pleer.md` |
| Данные и сборка | `desktop-data` | `crates/data`, `app/src/data.rs`, `ui/bridge/data.js`, `ui/patches/2*.patch`, `packaging`, `.github/workflows/desktop-paket.yml`, `docs/dannye.md` |

Новые команды страницы регистрируются в `app/src/main.rs`, зависимости в `Cargo.toml`: это делает основа по просьбе.

## Договор страницы и программы

- **Плеер.** Страница вызывает `player_ask` с одним из `Ask`, ответы приходят в `window.skmateMpv.hear` как `Event`. Номер `id` растёт с каждым открытием, события со старым номером страница пропускает.
- **Место картинки.** Доли ширины страницы, поэтому масштаб экрана не важен.
- **Сеть.** `fetch` на чужие адреса уходит в схему `net`: CORS не мешает, нужные провайдеру заголовки доходят.
- **Окно.** `window.skmateDesktop`, договор описан в `web/apps/tv/src/state/desktop.ts` ветки `lg-tizen`.

## Правила

- Адреса с паролями в журнал не попадают: `journal::note` оставляет от адреса только имя сервера.
- К провайдеру одно подключение: новый канал открывается после закрытия прежнего.
- Папка `data` рядом с программой включает режим без установки: всё хранится в ней.

## Подтянуть из lg-tizen

- Пустая полоса под последним пунктом меню настроек («Сменить профиль»). Чинится в общих экранах, ветка `dec27-web`. Здесь копию не править: когда правка попадёт в `lg-tizen`, поднять коммит в `ui/WEB`.
