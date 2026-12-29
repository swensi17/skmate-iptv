import { afterEach, describe, expect, it, vi } from "vitest";
import {
  chooseSound, isAside, ItemPrefsStore, languageInName, languageMatches, lastingKey, NativeEngine, onlyLanguage, SoundChoice, soundLanguage, trackLanguage, type Source, type TrackOption,
} from "./index";

const tr = (id: number, lang: string, label = "", selected = id === 0): TrackOption => ({ id, lang, label, selected });

describe("the sound that begins by itself", () => {
  const film = [tr(0, "eng"), tr(1, "rus"), tr(2, "ukr")];
  it("the track picked by hand goes before the language", () => {
    expect(chooseSound(film, { audio: "ukr" }, "ru")?.id).toBe(2);
    expect(chooseSound(film, { audio: "en" }, "ru")).toBeNull(); // it plays already
    expect(chooseSound(film, { audio: "fra" }, "ru")?.id).toBe(1); // not in this stream: the language's turn
  });
  it("the language, however it is written; without it nothing is touched", () => {
    for (const l of ["ru", "rus", "ru-RU", "RU"]) expect(chooseSound(film, null, l)?.id).toBe(1);
    expect(chooseSound(film, null, "de")).toBeNull();
    expect(chooseSound(film, null, "")).toBeNull();
    expect(chooseSound(film, null, "eng")).toBeNull();
    expect(chooseSound([tr(0, "eng")], null, "ru")).toBeNull();
  });
  it("a track that only names itself", () => {
    expect(chooseSound([tr(0, "", "English"), tr(1, "", "Русский (дубляж)")], null, "ru")?.id).toBe(1);
    expect(chooseSound([tr(0, "und", "Track 1 - [English]"), tr(1, "und", "Track 2 - [Russian]")], null, "ru")?.id).toBe(1);
    expect(chooseSound([tr(0, "eng"), tr(1, "Рус")], null, "ru")?.id).toBe(1);
  });
  it("a described picture and a commentary are not chosen, and are left for the plain track", () => {
    expect(chooseSound([tr(0, "eng"), tr(1, "rus", "Тифлокомментарий"), tr(2, "rus")], null, "ru")?.id).toBe(2);
    expect(chooseSound([tr(0, "rus", "Комментарии режиссёра"), tr(1, "rus", "Дубляж")], null, "ru")?.id).toBe(1);
    expect(chooseSound([tr(0, "eng"), { ...tr(1, "rus"), aside: true }], null, "ru")).toBeNull();
    expect(chooseSound([tr(0, "eng"), tr(1, "rus", "Тифлокомментарий")], { audio: "rus", audioName: "Тифлокомментарий" }, "ru")?.id).toBe(1); // picked by hand
    expect(["Audio Description", "English AD", "Director's commentary"].every((l) => isAside(tr(0, "eng", l)))).toBe(true);
    expect(["Radio", "Дубляж", "Stereo", "Adaptive"].some((l) => isAside(tr(0, "eng", l)))).toBe(false);
  });
  it("two of one language: the one that was picked", () => {
    const two = [tr(0, "eng"), tr(1, "rus", "Дубляж"), tr(2, "rus", "LostFilm")];
    expect(chooseSound(two, { audio: "rus", audioName: "LostFilm", audioAt: 2, audioOf: 3 }, "ru")?.id).toBe(2);
    const plain = [tr(0, "eng"), tr(1, "rus"), tr(2, "rus")];
    expect(chooseSound(plain, { audio: "rus", audioAt: 2, audioOf: 3 }, "ru")?.id).toBe(2);
    expect(chooseSound(plain, { audio: "rus", audioAt: 2, audioOf: 5 }, "ru")?.id).toBe(1); // another episode
    // "Stereo" of another language is another track.
    expect(chooseSound([tr(0, "eng", "Stereo"), tr(1, "rus", "5.1")], { audio: "rus", audioName: "Stereo" }, "")?.id).toBe(1);
  });
  it("tracks with no word on them: the same place among as many", () => {
    const bare = [tr(0, ""), tr(1, ""), tr(2, "")];
    expect(chooseSound(bare, { audioAt: 2, audioOf: 3 }, "ru")?.id).toBe(2);
    expect(chooseSound(bare.slice(0, 2), { audioAt: 2, audioOf: 3 }, "ru")).toBeNull();
    expect(chooseSound(film, { audioAt: 2, audioOf: 3 }, "ru")?.id).toBe(1);
  });
  it("the setting", () => {
    expect([soundLanguage("app", "ru"), soundLanguage("stream", "ru"), soundLanguage("deu", "ru")]).toEqual(["ru", "", "deu"]);
  });
});

describe("the languages of the app in every code (ISO 639-1, 639-2 T and B)", () => {
  const codes: Record<string, string> = {
    ru: "ru rus ru-RU ru_RU", en: "en eng en-GB en-US", uz: "uz uzb uzn uz-Latn", tg: "tg tgk", kk: "kk kaz kk-KZ", ky: "ky kir", de: "de deu ger de-AT", fr: "fr fra fre fr-CA", es: "es spa es-419",
    it: "it ita", pt: "pt por pt-BR", nl: "nl nld dut", sv: "sv swe", da: "da dan", nb: "nb nob no nor nn nno", pl: "pl pol", cs: "cs ces cze", hu: "hu hun", tr: "tr tur", eu: "eu eus baq", ar: "ar ara ar-EG arb",
    hi: "hi hin", bn: "bn ben", ml: "ml mal", ja: "ja jpn", ko: "ko kor", "zh-CN": "zh zho chi cmn zh-Hans", "zh-TW": "zh zho chi zh-Hant-TW",
  };
  it.each(Object.keys(codes))("%s", (app) => {
    for (const c of (codes[app] as string).split(" ")) expect(languageMatches(app, c), c).toBe(true);
    const others = Object.keys(codes).filter((x) => x.slice(0, 2) !== app.slice(0, 2));
    for (const o of others) expect(languageMatches(app, o), o).toBe(false);
  });
  it("a name in itself, in English and in Russian", () => {
    const named: Record<string, string> = {
      rus: "Русский|Russian|Рус|RUS|рус.|Русский 5.1", eng: "English|Английский|Eng|Англ", ukr: "Українська|Украинский|Ukr", deu: "Deutsch|German|Немецкий", kaz: "Қазақша|Казахский|Kaz", uzb: "Oʻzbekcha|Узбекский|Uzbek",
      tgk: "Тоҷикӣ|Таджикский", kir: "Кыргызча|Киргизский", zho: "中文|简体中文|Chinese", jpn: "日本語|Japanese", ara: "العربية|Arabic", nor: "Norsk bokmål|Norwegian", ces: "Čeština|Czech", tur: "Türkçe|Turkish",
    };
    for (const id of Object.keys(named)) for (const n of (named[id] as string).split("|")) expect(languageInName(n), n).toBe(id);
    expect(["RU", "ru-RU", "en", "[EN]"].map(languageInName)).toEqual(["rus", "rus", "eng", "eng"]);
    expect(["Dolby Digital", "Дубляж", "Stereo", "de luxe edition", "constructor", ""].map(languageInName)).toEqual(["", "", "", "", "", ""]);
  });
  it("the tag before the name; a word in the place of the tag", () => {
    expect(trackLanguage({ lang: "eng", label: "Русский" })).toBe("eng");
    expect(trackLanguage({ lang: "Russian", label: "" })).toBe("rus");
    expect(trackLanguage({ lang: "(null)", label: "Рус" })).toBe("rus");
  });
  it("a name that says the language alone", () => {
    expect(["Русский", "rus", "Track 2 - [English]", "RU"].map(onlyLanguage)).toEqual([true, true, true, true]);
    expect(["Русский дубляж", "LostFilm"].map(onlyLanguage)).toEqual([false, false]);
    expect(["SoundHandler", "Apple Sound Media Handler", "GPAC ISO Audio Handler", "Core Media Audio"].every(onlyLanguage)).toBe(true);
  });
});

describe("a list that comes piece by piece", () => {
  it("is asked anew as the tracks come, and left alone once one is picked by hand", () => {
    const c = new SoundChoice(null, "ru");
    expect(c.next([tr(0, "eng")])).toBeNull();
    expect(c.next([tr(0, ""), tr(1, "")])).toBeNull();
    expect(c.next([tr(0, "eng"), tr(1, "rus")])?.id).toBe(1);
    c.byHand();
    expect(c.next([tr(0, "eng"), tr(1, "rus")])).toBeNull();
  });
  it("does not fight with a TV that goes back", () => {
    const c = new SoundChoice(null, "ru");
    const picks = Array.from({ length: 20 }, () => c.next([tr(0, "eng"), tr(1, "rus")])).filter(Boolean);
    expect(picks.length).toBe(3);
    expect(c.next([tr(0, "eng"), tr(1, "rus")], true)?.id).toBe(1);
  });
});

describe("the choice kept for a channel (#935)", () => {
  const store = (data: Map<string, string>) => new ItemPrefsStore(() => ({ getItem: (k) => data.get(k) ?? null, setItem: (k, v) => { data.set(k, v); } }));
  it("holds after a restart and a new token in the address", () => {
    const data = new Map<string, string>();
    store(data).rememberAudio("Кино|http://a.tv/7/index.m3u8?token=aaa&e=1766999999", "rus", "Дубляж", 1, 2);
    expect(store(data).get("Кино|http://a.tv/7/index.m3u8?token=bbb&e=1767999999")).toMatchObject({ audio: "rus", audioName: "Дубляж", audioAt: 1, audioOf: 2 });
    expect(store(data).get("Кино HD|http://a.tv/7/index.m3u8?token=bbb")).toBeNull();
    expect(store(data).get("Кино|http://a.tv/8/index.m3u8?token=bbb")).toBeNull();
  });
  it("a token in the path; a stream's own number stays", () => {
    expect(lastingKey("Кино|http://a.tv/s/9f8e7d6c5b4a39281706f5e4/7/index.m3u8")).toBe(lastingKey("Кино|http://a.tv/s/1a2b3c4d5e6f708192a3b4c5/7/index.m3u8"));
    expect(lastingKey("Кино|http://a.tv/play?id=7&token=x")).toBe("Кино|http://a.tv/play?id=7");
    expect(lastingKey("kino-tv")).toBe("kino-tv");
    expect(lastingKey("p1:movie:123")).toBe("p1:movie:123");
  });
  it("reads what was written before 2.9.28, and one choice takes the place of the other whole", () => {
    const old = "Кино|http://a.tv/7.ts?token=aaa";
    const data = new Map([["skmate.itemPrefs.v1", JSON.stringify({ [old]: { audio: "eng", audioName: "Stereo", zoom: "crop", at: 1 } })]]);
    expect(store(data).get(old)?.audio).toBe("eng");
    store(data).rememberAudio(old, "", "", 2, 5);
    const now = store(data).get(old);
    expect(now).toMatchObject({ zoom: "crop", audioAt: 2, audioOf: 5 });
    expect(now?.audio ?? now?.audioName).toBeUndefined();
    expect(Object.keys(JSON.parse(data.get("skmate.itemPrefs.v1") as string) as object)).toHaveLength(1);
  });
});

describe("the TV's own player (webOS audioTracks) begins with it", () => {
  afterEach(() => { vi.restoreAllMocks(); });
  it("switches as the tracks are listed, before it plays, and listens no more after", async () => {
    const list = Object.assign(new EventTarget(), { length: 0 }) as unknown as EventTarget & Record<number, { language: string; label: string; enabled: boolean }> & { length: number };
    const video = Object.assign(new EventTarget(), { audioTracks: list, play: () => Promise.resolve(), removeAttribute() { /* */ }, load() { /* */ } }) as unknown as HTMLVideoElement;
    const c = new SoundChoice(null, "ru");
    const source: Source = { url: "http://a.tv/7.ts", sound: (x) => c.next(x) };
    const started = new NativeEngine().start(video, source);
    const add = (language: string, enabled: boolean) => { list[list.length] = { language, label: "", enabled }; list.length++; list.dispatchEvent(new Event("addtrack")); };
    add("eng", true);
    add("rus", false);
    expect([list[0]?.enabled, list[1]?.enabled]).toEqual([false, true]);
    video.dispatchEvent(new Event("playing"));
    await started;
    const asked = vi.spyOn(c, "next");
    list.dispatchEvent(new Event("addtrack"));
    expect(asked).not.toHaveBeenCalled();
  });
});
