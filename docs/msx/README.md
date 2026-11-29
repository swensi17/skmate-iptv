# SkMate IPTV в Media Station X (бета)

[English](README.en.md)

SkMate IPTV работает в [Media Station X](https://msx.benzac.de/info/) (MSX). Это бесплатное приложение-оболочка, которое есть на большинстве телевизоров и приставок: Samsung Tizen, LG webOS, Android TV, Google TV, Fire TV, Apple TV, Hisense VIDAA, Philips, Panasonic, Xbox, PlayStation и в обычном браузере. Через MSX SkMate можно открыть на телевизоре без режима разработчика, без установки файлов и без подписи пакетов.

Видео: как подключить за 15 секунд, [skmate-msx.mp4](skmate-msx.mp4).

<p align="center"><img src="skmate-msx.gif" width="800"></p>

## Как подключить

1. Установите Media Station X из магазина приложений телевизора (Google Play, LG Content Store, Samsung Apps и др.).
2. Откройте MSX, зайдите в Settings, затем Start Parameter, затем Setup.
3. Введите адрес `skmate.uz` и нажмите галочку.
4. MSX покажет «SkMate IPTV» с номером версии. Нажмите Yes.
5. В меню выберите плитку skmate. Откроется SkMate IPTV: добавьте свой плейлист M3U, Xtream Codes или Stalker, как в приложении.

Адрес вводится один раз. Дальше MSX при каждом запуске сразу открывает меню SkMate.

<table><tr><td align="center"><img src="step-1.jpg" width="220"><br><sub>1. Settings, Start Parameter, Setup</sub></td><td align="center"><img src="step-2.jpg" width="220"><br><sub>2. Адрес skmate.uz</sub></td><td align="center"><img src="step-3.jpg" width="220"><br><sub>3. SkMate IPTV найден, Yes</sub></td><td align="center"><img src="step-4.jpg" width="220"><br><sub>4. Плитка skmate</sub></td></tr></table>

## Как выглядит внутри

<table><tr><td align="center"><img src="inside-1.jpg" width="220"><br><sub>Список каналов</sub></td><td align="center"><img src="inside-2.jpg" width="220"><br><sub>Плеер и меню</sub></td><td align="center"><img src="inside-3.jpg" width="220"><br><sub>Плейлист SkMate</sub></td><td align="center"><img src="inside-4.jpg" width="220"><br><sub>Канал на весь экран</sub></td></tr></table>

## Как это устроено

- По адресу `skmate.uz` лежит файл `msx/start.json`. MSX читает его и загружает меню `msx/menu.json`.
- Плитка skmate открывает веб-версию SkMate (`skmate.uz/?msx=1`). Это та же программа, что и [версия для Samsung и LG](https://github.com/swensi17/skmate-tv): тот же список каналов, телегид, архив, поиск и плеер.
- Веб-версия обновляется на сервере. Когда выходит новая версия SkMate, MSX сразу открывает её, ничего переустанавливать не нужно.
- Плейлисты, избранное и настройки хранятся только на этом телевизоре. SkMate не собирает личные данные и не показывает рекламу.
- Каналов в SkMate нет. Это плеер: вы добавляете свои источники.

## Что учесть

- Поддержка MSX в бете. На некоторых устройствах интерфейс может работать медленнее, чем в отдельном приложении. Мы улучшаем это в каждом выпуске.
- Если телевизор поддерживает установку файлов, отдельное приложение работает быстрее: [Android TV, Google TV, Fire TV](https://github.com/swensi17/skmate-iptv/releases/latest), [Samsung и LG](https://github.com/swensi17/skmate-tv/releases/latest).

## Вопросы

Новости: [канал @skmates](https://t.me/skmates), вопросы: [чат @skmatetv](https://t.me/skmatetv).
