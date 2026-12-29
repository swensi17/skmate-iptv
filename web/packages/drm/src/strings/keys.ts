/** The design's words, in the order every language of table.ts gives them. */
export const WORDS = [
  "channels", "category", "categories", "programme", "records", "menu", "close", "watch", "choose", "change",
  "favorites", "recents", "lastChannel", "addFav", "favDone", "unfavDone", "pause", "resume", "live", "restart",
  "audio", "subs", "aspect", "playlists", "settings", "allSettings", "skmate", "skmateAbout", "exit", "reload",
  "addPlaylist", "on", "off", "none", "empty", "loading", "noGuide", "noArchive", "failed", "min",
  "sec", "setLines", "setPicture", "pictureFull", "pictureWindow", "setDim", "setPalette", "setSide", "setLogos", "setProgramme",
  "setArrows", "arrowsGo", "arrowsPage", "setInfo", "setKeys", "keysReset", "back1", "ahead1", "chNext", "chPrev",
  "list", "info", "key_red", "key_green", "key_yellow", "key_blue", "key_left", "key_right", "key_up", "key_down", "pressBack", "about",
  "noAbout",
  "setNumbers", "all", "move", "save", "cancel", "hide", "hidden", "guide", "search", "key_okHold",
  "chMenu", "keepBack",
  "setAccent", "setCursor", "setSub", "curLight", "curSoft",
  "secLook", "secControl", "keyShort", "keyLong",
  "mini",
  "setOk", "okOpen", "okStay",
] as const;
/** Names written on the remote itself: the same in every language. */
export const MARKS = { key_ok: "OK", key_back: "BACK", key_info: "INFO", key_menu: "MENU", key_guide: "GUIDE", key_chUp: "CH+", key_chDown: "CH-", key_rewind: "REW", key_forward: "FF", key_stop: "STOP" };
export type WordKey = (typeof WORDS)[number] | keyof typeof MARKS;
export type Words = Record<WordKey, string>;
