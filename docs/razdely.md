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
| Окно и дизайн | `desktop-ui` | `ui/WEB`, `ui/build.mjs`, `ui/patches/0001-ekrany.patch`, `ui/bridge/window.js`, `app/src/window.rs`, `app/icons`, `docs/okno.md` |
| Плеер | `desktop-player` | `crates/player`, `app/src/player.rs`, `ui/bridge/player.js`, `ui/patches/0001-ekrany.patch`, `tools/mpv-windows.sh`, `docs/pleer.md` |
| Данные и сборка | `desktop-data` | `crates/data`, `app/src/data.rs`, `ui/bridge/data.js`, `ui/patches/0001-ekrany.patch`, `packaging`, `.github/workflows/desktop-paket.yml`, `docs/dannye.md` |

Новые команды страницы регистрируются в `app/src/main.rs`, зависимости в `Cargo.toml`: это делает основа по просьбе.

## Договор страницы и программы

- **Плеер.** Страница вызывает `player_ask` с одним из `Ask`, ответы приходят в `window.skmateMpv.hear` как `Event`. Номер `id` растёт с каждым открытием, события со старым номером страница пропускает.
- **Место картинки.** Доли ширины страницы, поэтому масштаб экрана не важен.
- **Сеть.** `fetch` на чужие адреса уходит в схему `net`: CORS не мешает, нужные провайдеру заголовки доходят.
- **Окно.** `window.skmateDesktop`, договор описан в `web/apps/tv/src/state/desktop.ts` ветки `lg-tizen`.

## Правила

- Адреса с паролями в журнал не попадают: `journal::note` оставляет от адреса только имя сервера.
- К провайдеру одно подключение: новый канал открывается после закрытия прежнего.
- Папка `data` или файл `portable` рядом с программой включает режим без установки: всё хранится в `data`.

## Подтянуть из lg-tizen

- Правки ПК лежат в ветке `desktop-ekrany` (она стоит на `lg-tizen`). Поднять основу: влить в неё `lg-tizen`, записать новый коммит в `ui/WEB`, а `git diff <коммит> desktop-ekrany` в `ui/patches/0001-ekrany.patch`.
