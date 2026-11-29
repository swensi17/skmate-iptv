# SkMate IPTV in Media Station X (beta)

[Русский](README.md)

SkMate IPTV runs inside [Media Station X](https://msx.benzac.de/info/) (MSX), a free app shell available on most TVs and boxes: Samsung Tizen, LG webOS, Android TV, Google TV, Fire TV, Apple TV, Hisense VIDAA, Philips, Panasonic, Xbox, PlayStation and any web browser. With MSX you can open SkMate on a TV without developer mode, without installing files and without signing packages.

Video, setup in 15 seconds: [skmate-msx.mp4](skmate-msx.mp4).

<p align="center"><img src="skmate-msx.gif" width="800"></p>

## Setup

1. Install Media Station X from your TV's app store (Google Play, LG Content Store, Samsung Apps and others).
2. Open MSX, go to Settings, then Start Parameter, then Setup.
3. Enter `skmate.uz` and press the check mark.
4. MSX shows "SkMate IPTV" with its version. Press Yes.
5. Pick the skmate tile in the menu. SkMate IPTV opens: add your M3U, Xtream Codes or Stalker playlist as in the app.

You enter the address once. After that MSX opens the SkMate menu on every start.

<table><tr><td align="center"><img src="step-1.jpg" width="220"><br><sub>1. Settings, Start Parameter, Setup</sub></td><td align="center"><img src="step-2.jpg" width="220"><br><sub>2. Address skmate.uz</sub></td><td align="center"><img src="step-3.jpg" width="220"><br><sub>3. SkMate IPTV found, Yes</sub></td><td align="center"><img src="step-4.jpg" width="220"><br><sub>4. The skmate tile</sub></td></tr></table>

## How it looks inside

<table><tr><td align="center"><img src="inside-1.jpg" width="220"><br><sub>Channel list</sub></td><td align="center"><img src="inside-2.jpg" width="220"><br><sub>Player and menu</sub></td><td align="center"><img src="inside-3.jpg" width="220"><br><sub>SkMate playlist</sub></td><td align="center"><img src="inside-4.jpg" width="220"><br><sub>Full-screen channel</sub></td></tr></table>

## How it works

- `skmate.uz` serves `msx/start.json`; MSX reads it and loads the menu `msx/menu.json`.
- The skmate tile opens the SkMate web app (`skmate.uz/?msx=1`), the same program as the [Samsung and LG version](https://github.com/swensi17/skmate-tv): the same channel list, TV guide, catch-up, search and player.
- The web app is updated on the server. When a new SkMate version ships, MSX opens it right away, nothing to reinstall.
- Playlists, favourites and settings stay on the TV. SkMate collects no personal data and shows no ads.
- SkMate has no channels of its own. It is a player for your own sources.

## Notes

- MSX support is in beta. On some devices the interface may be slower than the standalone app; each release improves it.
- If your TV can install files, the standalone app is faster: [Android TV, Google TV, Fire TV](https://github.com/swensi17/skmate-iptv/releases/latest), [Samsung and LG](https://github.com/swensi17/skmate-tv/releases/latest).

## Contact

News: [@skmates channel](https://t.me/skmates), questions: [@skmatetv chat](https://t.me/skmatetv).
