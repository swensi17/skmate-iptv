# SkMate IPTV для Windows и Linux

Тот же плеер и те же экраны, что на телевизоре, в своём окне. Сеть, данные, видео и окно на Rust, картинку показывает libmpv.

- [Почему такая основа и какие у неё числа](docs/osnova.md)
- [Как устроено и кто за что отвечает](docs/razdely.md)

## Сборка

Нужны Rust, Node 22 и на Linux пакеты из шага «Библиотеки» в [desktop.yml](.github/workflows/desktop.yml).

```bash
node ui/build.mjs                       # экраны из ветки lg-tizen и правки из ui/patches
bash tools/mpv-windows.sh target/release # только Windows: libmpv-2.dll рядом с программой
cargo build --release -p skmate-iptv
node tools/dev.mjs <папка web>          # окно с живыми экранами, правки видны сразу
```

Без установки: положите рядом с `skmate-iptv.exe` пустой файл `portable`, и все данные будут храниться в папке `data` рядом с программой.

Лицензия GPL-3.0.
