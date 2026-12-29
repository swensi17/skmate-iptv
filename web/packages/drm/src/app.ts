import { actionOf, RARE, type Action } from "./actions";
import { makeBar } from "./bar";
import { ALL, FAV, RECENT, type DrmChannel, type DrmData, type DrmHost, type DrmNow, type DrmProgramme } from "./contract";
import { el, flag, show, text } from "./dom";
import { emOf } from "./fit";
import { keyName, makeKeys, type KeyName } from "./keys";
import type { Ctx, Page } from "./page";
import { followRows, makePrefs } from "./prefs";
import { makeScreen } from "./screen";
import { channelMenu, favour } from "./screens/channel";
import { categoriesPage, categoryOf, channelAt, channelsPage, homeOf, indexIn, searchPage, sizeOf } from "./screens/channels";
import { guidePage } from "./screens/guide";
import { menuPage, playlistsPage, tracksPage } from "./screens/menu";
import { programmePage } from "./screens/programme";
import { settingsPage } from "./screens/settings";
import { clampMoment, DIGIT_SEEK, heldStep, LIVE_EDGE_MS, SEEK_REST_MS } from "./seek";
import { wordsFor } from "./strings";
import { look } from "./theme";

const DIGITS_MS = 1600;
const NOTE_MS = 3500;
const EXIT_MS = 2500;
const ABOUT_MS = 1500;
/** The Samsung keyboard's own Done and Cancel. */
const IME_DONE = 65376, IME_CANCEL = 65385;

export interface DrmApp {
  /** A key by its name, for an app that reads the remote itself. */
  key(name: KeyName, down: boolean, repeat: boolean): void;
  /** Something of the app stands over the design: the keys are not the design's. */
  suspend(on: boolean): void;
  stop(): void;
}

/** Puts the design into [parent] and runs it on [host]. */
export function mount(parent: HTMLElement, host: DrmHost, listen = true): DrmApp {
  const words = wordsFor(host.language());
  const prefs = makePrefs(host);
  const sheet = el("", document.head as unknown as HTMLElement, "style");
  const root = el("drm", parent);
  root.setAttribute("data-drm", "");
  // The places are the same in every language; the words in them go their own way.
  root.setAttribute("dir", "ltr");
  const before = el("d-safe a", root), behind = el("d-safe b", root);
  const room = el("d-room", root);
  const bar = makeBar(room);
  const digits = el("d-digits", room);
  const note = el("d-note", room);
  note.setAttribute("dir", "auto");
  show(digits, false); show(note, false);
  let stopped = false;
  let suspended = false;
  /** Pages under the open one, with the row each was left on. */
  let under: Array<{ page: Page; at: number }> = [];
  let barTill = 0;
  let story = false;
  let typed = "";
  let wind: { to: number; repeats: number } | null = null;
  let list: { id: string; items: readonly DrmProgramme[] } | null = null;
  let backAt = 0;
  /** The first list was opened by Back: the next Back is on the way out. */
  let leaving = false;
  let started = false;
  /** What played when the first channel was tried under an open list: Back from the list returns to it. */
  let origin: { id: string; category: string; at: number | null } | null = null;
  /** The list the design opened with, not touched yet: a channel the app starts by itself takes its place. */
  let fresh = false;
  let playing: string | null = null;
  const timers: Record<string, ReturnType<typeof setTimeout> | undefined> = {};

  const fail = (e: unknown): void => {
    if (stopped) return;
    const m = e instanceof Error ? `${e.name}: ${e.message}` : String(e);
    app.stop();
    host.failed(m);
  };
  /** Everything that comes from outside runs through here: a fault takes the viewer back to the ordinary design. */
  const safe = <A extends unknown[]>(f: (...a: A) => void) => (...a: A): void => { if (stopped) return; try { f(...a); } catch (e) { fail(e); } };
  const after = (name: string, ms: number, f: () => void): void => { clearTimeout(timers[name]); timers[name] = setTimeout(safe(f), ms); };
  const drop = (name: string): void => clearTimeout(timers[name]);

  // ---- The places of the channels, worked out once a list.
  let data: DrmData = host.data();
  let places: Record<string, number> | null = null;
  const place = (id: string | null): number => {
    if (id === null) return -1;
    if (!places) { const m: Record<string, number> = {}; data.channels.forEach((c, i) => { m[`$${c.id}`] = i; }); places = m; }
    const i = places[`$${id}`];
    return i === undefined ? -1 : i;
  };
  const current = (): DrmChannel | undefined => data.channels[place(host.play().id)];

  /** Over a list a message stands in the line of keys and a number in the heading: neither covers a row. */
  const aside = (): void => {
    const over = !!screen.page;
    flag(note, "over", over); flag(digits, "over", over);
    const a = over ? screen.across : null, edge = 0.8 * parseFloat(root.style.fontSize);
    note.style.left = a ? `${a.x - edge}px` : ""; note.style.width = a ? `${a.w + 2 * edge}px` : "";
    digits.style.right = a ? `${(root.clientWidth || 1920) - a.x - a.w + 5.6 * edge * 1.25}px` : "";
    note.style.height = over ? `${screen.foot + Math.round(0.3 * parseFloat(root.style.fontSize))}px` : "";
  };
  const say = (words1: string): void => { text(note, words1); aside(); show(note, !!words1); if (words1) after("note", NOTE_MS, () => show(note, false)); };

  // ---- The picture's info.
  const winding = (): boolean => wind !== null;
  const drawBar = (): void => {
    const p = host.play(), c = current();
    const moment = wind ? wind.to : host.moment();
    let guide: DrmNow | undefined = c ? host.now(c.id) : undefined;
    let play = p;
    if (wind && list && c && list.id === c.id) {
      // The programme the winding has reached, not the one on the picture.
      const at = list.items.filter((x) => x.start <= moment && moment < x.stop)[0] || null;
      play = Object.assign({}, p, { archive: at });
      if (!at) guide = undefined;
    }
    const cat = homeOf(ctx, p.category, p.id);
    const i = c ? indexIn(ctx, cat, c.id) : -1;
    bar.draw({
      num: i >= 0 ? String(i + 1) : "", name: c ? c.name : "", logo: c && prefs.get().logos ? c.logo || "" : "", play, guide, moment, winding: winding(),
      state: wind ? "" : p.phase === "failed" ? p.error || words.failed : p.phase === "loading" ? words.loading : p.paused ? words.pause : "",
    });
  };
  const barOn = (): boolean => !screen.page && (barTill > Date.now() || winding() || story);
  const paintBar = (): void => { const on = barOn(); bar.show(on); if (on) drawBar(); };
  const showBar = (ms: number = prefs.get().info * 1000): void => {
    barTill = Date.now() + ms;
    paintBar();
    after("bar", ms + 30, paintBar);
  };
  const tellStory = (on: boolean): void => {
    story = on;
    const c = current();
    if (on && c && !screen.page) host.picture(null, true);
    if (!on || !c) { story = false; bar.story(null); paintBar(); return; }
    const n = host.now(c.id);
    const p = host.play().archive || (n ? n.now : null);
    paintBar();
    if (!p) { bar.story(words.noGuide); return; }
    const id = c.id;
    let known = false;
    bar.story("");
    // The app answers only when it has something: silence is said in words, not left as a bare title.
    after("about", ABOUT_MS, () => { if (story && !known && host.play().id === id) bar.story(words.noAbout); });
    host.details(id, p, safe((d) => { if (story && d.text && host.play().id === id) { known = true; bar.story(d.text); } }));
  };
  const hideBar = (): void => { barTill = 0; if (story && !screen.page) host.picture(null, false); story = false; bar.story(null); paintBar(); };

  // ---- Pages.
  const screen = makeScreen(room, words, {
    ok: safe((i) => { if (screen.page) screen.page.ok(i); }),
    hint: safe((k) => press(k, false)),
    shown: safe((a, b) => { const p = screen.page; if (p && p.ids) host.want(p.ids(a, b)); }),
    picture: (box, open) => host.picture(box, open), weak: !!host.weak,
  });
  const open = (page: Page, at?: number): void => { if (wind) applyWind(); if (!screen.page) hideBar(); screen.open(page, at); aside(); paintBar(); };
  const ctx: Ctx = {
    host, prefs, words, place, note: say,
    open(page) { if (screen.page) under.push({ page: screen.page, at: screen.at }); open(page); },
    swap: (page) => open(page),
    back(name, at) {
      const u = under.pop();
      if (!u) { ctx.toPicture(); return; }
      screen.open(u.page, at !== undefined ? at : u.at); aside();
      if (name) screen.expect(name);
    },
    tryOut(id, category) {
      const p = host.play();
      if (p.id === id && !p.archive && p.phase !== "failed" && p.phase !== "idle") return false;
      if (!origin && p.id !== null) origin = { id: p.id, category: p.category, at: p.archive ? host.moment() : null };
      host.open(id, category);
      return true;
    },
    toPicture() { leaving = false; origin = null; under = []; screen.close(); aside(); showBar(); },
    redraw: (page, name) => screen.arrive(page || null, name || ""),
    row: () => screen.at,
    restyle() { style(); fitNow(); screen.hints(); },
    run: (a) => run(a),
  };
  const style = (): void => { sheet.textContent = look(prefs.get()); };
  /** The window, less what a phone's notch and home line take, with the letters as large as the app's. */
  const fitNow = (): void => {
    const follow = host.rows ? followRows(prefs.get(), host.rows()) : null;
    if (follow) prefs.set(follow);
    const l = before.offsetWidth, t = before.offsetHeight, r = behind.offsetWidth, b = behind.offsetHeight;
    const w = (root.clientWidth || 1920) - l - r, h = (root.clientHeight || 1080) - t - b, scale = host.text ? host.text() : 1;
    const s = room.style, em = emOf(w, h, scale);
    s.left = `${l}px`; s.top = `${t}px`; s.right = `${r}px`; s.bottom = `${b}px`;
    root.style.fontSize = `${em}px`;
    flag(room, "tall", h > w); flag(room, "inset", l + t + r + b > 0);
    screen.fit(prefs.get(), w, h, scale, l, t, host.window ? host.window() : 0);
    // Read from the sofa: a quarter larger than the lists' letters where the screen is wide enough.
    const plain = emOf(w, h, scale * Math.max(0.6, Math.min(1.5, host.popup ? host.popup() : 1)));
    bar.fit(w > h ? Math.max(plain, Math.min(plain * 1.25, w / 34, h / 20)) : plain);
    aside();
  };
  /** Back from the list the channels were tried under. */
  const goHome = (): void => {
    const o = origin, p = host.play();
    ctx.toPicture();
    if (!o || (o.id === p.id && !p.archive === (o.at === null))) return;
    if (o.at === null || !host.openAt(o.id, o.at, true)) host.open(o.id, o.category);
  };
  /** A list opened by a key: over the picture it is the first page, over a page it takes its place. */
  const show1 = (page: Page): void => { leaving = false; under = []; open(page); };

  // ---- What the keys do.
  const step = (d: number): void => {
    const p = host.play(), cat = homeOf(ctx, p.category, p.id);
    const n = sizeOf(ctx, cat);
    if (n === 0) { say(words.empty); return; }
    const at = indexIn(ctx, cat, p.id);
    const next = channelAt(ctx, cat, at < 0 ? 0 : (at + d + n) % n);
    if (next) host.open(next.id, cat.key);
  };
  const applyWind = (): void => {
    drop("wind");
    const w = wind, c = current();
    wind = null;
    if (!w || !c) return;
    if (w.to >= Date.now() - LIVE_EDGE_MS) { if (host.play().archive) host.live(); } else if (!host.openAt(c.id, w.to, true)) say(words.noArchive);
    showBar();
  };
  const windBy = (seconds: number, held: boolean): void => {
    const c = current();
    if (!c) return;
    if (c.days <= 0) { say(words.noArchive); return; }
    if (!list || list.id !== c.id) { const id = c.id; list = { id, items: [] }; host.day(id, safe((items) => { list = { id, items }; if (wind) paintBar(); })); }
    const repeats = held && wind ? wind.repeats + 1 : 0;
    wind = { to: clampMoment((wind ? wind.to : host.moment()) + heldStep(seconds, repeats) * 1000, Date.now(), c.days), repeats };
    paintBar();
    after("wind", SEEK_REST_MS, applyWind);
  };
  const channelPage = (records: boolean): void => { const c = current(); if (c) show1(programmePage(ctx, c, records)); else say(words.empty); };
  const run = (a: Action, held = false): void => {
    const p = host.play();
    switch (a) {
      case "none": return;
      case "list": show1(channelsPage(ctx, homeOf(ctx, p.category, p.id).key)); return;
      case "all": show1(channelsPage(ctx, ALL)); return;
      case "guide": show1(guidePage(ctx, homeOf(ctx, p.category, p.id).key)); return;
      case "search": if (host.search) host.search(); else show1(searchPage(ctx)); return;
      case "chMenu": { const x = current(); if (x) ctx.open(channelMenu(ctx, x, homeOf(ctx, p.category, x.id).key)); return; }
      case "categories": show1(categoriesPage(ctx, p.category)); return;
      case "favorites": show1(channelsPage(ctx, FAV)); return;
      case "recents": show1(channelsPage(ctx, RECENT)); return;
      case "programme": channelPage(false); return;
      case "records": channelPage(true); return;
      case "menu": show1(menuPage(ctx)); return;
      case "playlists": ctx.open(playlistsPage(ctx)); return;
      case "settings": ctx.open(settingsPage(ctx)); return;
      // It was a line of the settings alone, and people looked for it on the remote (#5764).
      case "mini": {
        const on = prefs.get().picture !== "window";
        prefs.set({ picture: on ? "window" : "full" });
        ctx.restyle();
        show1(channelsPage(ctx, homeOf(ctx, p.category, p.id).key));
        say(`${words.mini}: ${on ? words.on : words.off}`);
        return;
      }
      case "audio": case "subs": ctx.open(tracksPage(ctx, a)); return;
      default:
    }
    // The rest works on the picture: an open page gives way to it.
    if (screen.page) ctx.toPicture();
    const c = current();
    switch (a) {
      case "info": if (story) hideBar(); else tellStory(true); return;
      case "lastChannel": {
        const recent = categoryOf(ctx, RECENT);
        if (recent.key !== RECENT || sizeOf(ctx, recent) === 0) { say(words.empty); return; }
        for (let i = 0; i < Math.min(2, sizeOf(ctx, recent)); i++) { const x = channelAt(ctx, recent, i); if (x && x.id !== p.id) { host.open(x.id, homeOf(ctx, p.category, x.id).key); return; } }
        say(words.empty);
        return;
      }
      case "addFav": if (c) favour(ctx, c); return;
      case "pause": host.pause(!p.paused); showBar(p.paused ? undefined : 3600000); return;
      case "restart": if (p.archive) host.live(); else host.restart(); showBar(); return;
      case "aspect": host.zoom(safe(say)); return;
      case "back1": windBy(-60, held); return;
      case "ahead1": windBy(60, held); return;
      case "chNext": step(1); return;
      case "chPrev": step(-1); return;
      default:
    }
  };

  // ---- Digits: a channel by its number in the open list.
  const tune = (): void => {
    drop("digits");
    const n = Number(typed);
    typed = "";
    show(digits, false);
    if (!n) return;
    if (screen.page) { screen.jump(n - 1); return; }
    const p = host.play(), cat = homeOf(ctx, p.category, p.id);
    const c = n <= sizeOf(ctx, cat) ? channelAt(ctx, cat, n - 1) : undefined;
    if (c) host.open(c.id, cat.key); else say(`${n}: ${words.empty}`);
  };
  const digit = (d: string): void => {
    typed = (typed + d).slice(-5);
    if (typed === "0") { typed = ""; return; }
    text(digits, typed);
    aside();
    show(digits, true);
    after("digits", DIGITS_MS, tune);
  };

  const leaveOrAsk = (): void => {
    if (Date.now() - backAt < EXIT_MS) { host.exit(); return; }
    backAt = Date.now();
    say(words.pressBack);
  };
  const back = (): void => {
    if (typed) { typed = ""; drop("digits"); show(digits, false); return; }
    if (wind) { wind = null; drop("wind"); hideBar(); return; }
    if (screen.telling) { screen.describe(false); return; }
    if (screen.page) {
      // Nothing plays under the first list: Back there is on the way out.
      if (under.length === 0 && host.play().phase === "idle") leaveOrAsk();
      else if (under.length === 0 && origin) goHome();
      else if (under.length === 0 && leaving) { leaving = false; screen.close(); aside(); leaveOrAsk(); }
      else ctx.back();
      return;
    }
    if (backAt && Date.now() - backAt < EXIT_MS) { leaveOrAsk(); return; }
    // An error's words stay up for good: Back goes past them.
    if (story || (barTill > Date.now() && host.play().phase !== "failed")) { hideBar(); return; }
    if (host.play().archive) { host.live(); showBar(); return; }
    // From the picture Back leads to the list over it; Back once more closes the list and asks about leaving.
    run("list");
    leaving = true;
  };

  const onPage = (page: Page, k: KeyName, held: boolean): void => {
    const s = prefs.get(), i = screen.at;
    if (screen.telling) {
      if (k === "up" || k === "chUp") { screen.leafWords(-1); return; }
      if (k === "down" || k === "chDown") { screen.leafWords(1); return; }
      if (held) return;
      const same = k === "ok" || k === "left" || k === "right" || actionOf(s.keys, k) === "info";
      screen.describe(false);
      if (same) return;
    }
    if (page.carry && (k === "up" || k === "down" || k === "chUp" || k === "chDown")) {
      const by = k === "up" || k === "down" ? 1 : screen.lines;
      page.carry(k === "up" || k === "chUp" ? -by : by, held);
      return;
    }
    if (page.carry && k !== "ok") return;
    if (page.own && page.own.key(k, held)) return;
    if (page.typed && k === "up" && i <= 0 && !held) { screen.type(true); return; }
    if (page.top && k === "up" && i <= 0 && !held) { page.top(); return; }
    if (k === "up" || k === "down") { screen.move(k === "up" ? -1 : 1, held); return; }
    if (k === "ok") { if (typed) tune(); else page.ok(i); return; }
    if (k === "chUp" || k === "rewind" || k === "prev") { screen.leaf(-1); return; }
    if (k === "chDown" || k === "forward" || k === "next") { screen.leaf(1); return; }
    if (k === "left" || k === "right") {
      if (page.plain !== true && s.arrows === "page") { screen.leaf(k === "left" ? -1 : 1); return; }
      if (held) return;
      if (k === "left" && page.left) page.left(i); else if (k === "right" && page.right) page.right(i);
      return;
    }
    if (held) return;
    if (k >= "0" && k <= "9") { if (!page.plain) digit(k); return; }
    const a = actionOf(s.keys, k);
    if (a === "info" && !page.plain) { screen.describe(true); return; }
    if (page.act && page.act(a, i)) return;
    if (a === "chNext" || a === "chPrev" || a === "info" || a === "back1" || a === "ahead1") return;
    run(a);
  };
  const press = (k: KeyName, held: boolean): void => {
    fresh = false;
    if (!held && RARE.indexOf(k) >= 0 && prefs.get().seen.indexOf(k) < 0) { prefs.set({ seen: prefs.get().seen.concat([k]) }); screen.hints(); }
    if (k === "back") { back(); return; }
    backAt = 0;
    const page = screen.page;
    if (page) { onPage(page, k, held); return; }
    const p = host.play();
    if (wind && k === "ok") { applyWind(); return; }
    if (k === "ok" && typed) { tune(); return; }
    if (p.archive) {
      if (k === "left" || k === "right") { windBy(k === "left" ? -15 : 15, held); return; }
      if (k === "up" || k === "down") { windBy(k === "up" ? 60 : -60, held); return; }
      if (DIGIT_SEEK[k] !== undefined) { windBy(DIGIT_SEEK[k] as number, held); return; }
      if (k === "0") { run("pause"); return; }
      if (k === "8") { host.live(); showBar(); return; }
      if (k === "2" || k === "5") {
        const to = k === "2" ? (host.moment() - p.archive.start > 15000 ? p.archive.start : p.archive.start - 1000) : p.archive.stop + 1000;
        wind = { to, repeats: 0 };
        applyWind();
        return;
      }
    }
    if (k === "ok" && p.phase === "idle") { run("list"); return; }
    if (k >= "0" && k <= "9") { if (!held) digit(k); return; }
    const a = actionOf(prefs.get().keys, k);
    if (held && a !== "chNext" && a !== "chPrev" && a !== "back1" && a !== "ahead1") return;
    run(a, held);
  };
  const frame = (cb: () => void): void => { (window.requestAnimationFrame || ((f: () => void) => setTimeout(f, 16)))(() => { setTimeout(cb, 0); }); };
  const keys = makeKeys({
    press: safe(press),
    hold: safe((k) => {
      // The one way to the settings no choice of buttons can close.
      if (k === "back") { if (typed) { typed = ""; drop("digits"); show(digits, false); } wind = null; drop("wind"); show1(settingsPage(ctx)); return; }
      const page = screen.page, a = actionOf(prefs.get().keys, "okHold");
      if (page && page.carry) page.ok(screen.at);
      else if (page && page.hold) page.hold(screen.at);
      else if (page && !page.plain) { if (!page.act || !page.act(a, screen.at)) run(a); }
      else if (page) { if (!page.act || !page.act("chMenu", screen.at)) page.ok(screen.at); }
      else run(a);
    }),
  }, frame);

  // ---- What the app tells.
  const sync = (): void => {
    const p = host.play();
    flag(root, "on", p.id !== null && p.phase === "playing");
    if (p.id !== null && fresh) { fresh = false; under = []; screen.close(); }
    if (p.id !== playing) { playing = p.id; if (screen.page && prefs.get().stay) screen.refresh(); wind = null; if (story && !screen.page) host.picture(null, false); story = false; bar.story(null); if (p.id && !screen.page) showBar(); if (p.id) host.want([p.id]); }
    // An error stays on the screen until something is done about it.
    if (p.phase === "failed" || p.paused) barTill = Date.now() + 3600000; else if (barTill > Date.now() + 60000) barTill = Date.now() + prefs.get().info * 1000;
    paintBar();
  };
  const begin = (): void => {
    if (started || data.channels.length === 0 || data.loading) return;
    started = true;
    if (host.play().id !== null) return;
    const last = host.last();
    if (last && place(last.id) >= 0) { host.open(last.id, homeOf(ctx, last.category, last.id).key); ctx.toPicture(); }
  };
  const off = host.on(safe((what) => {
    if (what === "data") {
      data = host.data();
      places = null;
      screen.reload();
      begin();
      paintBar();
    } else if (what === "look") {
      fitNow();
    } else if (what === "guide") {
      after("guide", 60, () => { screen.refresh(); paintBar(); });
    } else sync();
  }));

  const onKey = (down: boolean) => (e: KeyboardEvent): void => {
    if (suspended || stopped) return;
    if (screen.typing) {
      // The keyboard's keys are its own; what ends the typing leaves the arrows to the list.
      e.stopImmediatePropagation();
      const c = e.keyCode, name = c === 8 ? null : keyName(e);
      if (down && (name === "ok" || name === "back" || name === "up" || name === "down" || c === IME_DONE || c === IME_CANCEL)) { e.preventDefault(); screen.type(false); if (name === "back" && screen.count === 0) back(); }
      return;
    }
    const k = keyName(e);
    if (!k) return;
    e.preventDefault();
    e.stopImmediatePropagation();
    if (down) keys.down(k, e.repeat); else keys.up(k);
  };
  const kd = onKey(true), ku = onKey(false);
  const fit = safe(fitNow);
  const wheel = (e: WheelEvent): void => { if (suspended || !screen.page) return; if (screen.telling) screen.leafWords(e.deltaY > 0 ? 1 : -1); else screen.move(e.deltaY > 0 ? 3 : -3, true); };
  root.addEventListener("click", safe((e: MouseEvent) => { if (!suspended && !screen.page && e.target instanceof Node && root.contains(e.target)) run("list"); }));
  root.addEventListener("wheel", safe(wheel) as (e: WheelEvent) => void);
  if (listen) { window.addEventListener("keydown", kd, true); window.addEventListener("keyup", ku, true); }
  window.addEventListener("resize", fit);
  // The app's letters may load after the design is drawn, and they are wider than the ones it was measured with.
  const fonts = (document as unknown as { fonts?: Partial<EventTarget> }).fonts;
  if (fonts && fonts.addEventListener) fonts.addEventListener("loadingdone", fit);
  let beat = 0;
  const ticker = setInterval(safe(() => {
    if (document.hidden) return;
    screen.tick();
    if (barOn()) { if (host.play().archive || winding()) drawBar(); else bar.tick(); }
    if (++beat % 30 === 0) { screen.refresh(); paintBar(); }
  }), 1000);

  const app: DrmApp = {
    key: (k, down, repeat) => { if (suspended || stopped) return; if (down) keys.down(k, repeat); else keys.up(k); },
    suspend(on) { if (on === suspended) return; suspended = on; keys.reset(); },
    stop() {
      if (stopped) return;
      stopped = true;
      off();
      clearInterval(ticker);
      Object.keys(timers).forEach(drop);
      keys.reset();
      screen.stop();
      window.removeEventListener("keydown", kd, true); window.removeEventListener("keyup", ku, true); window.removeEventListener("resize", fit);
      if (fonts && fonts.removeEventListener) fonts.removeEventListener("loadingdone", fit);
      if (root.parentNode) root.parentNode.removeChild(root);
      if (sheet.parentNode) sheet.parentNode.removeChild(sheet);
    },
  };
  safe(() => {
    style();
    fitNow();
    if (host.play().id === null) { show1(channelsPage(ctx, ALL)); fresh = true; }
    // Back for a key pressed over the picture: that key is on its way, and nothing may stand before it.
    else if (host.again) { playing = host.play().id; host.want([playing as string]); }
    sync();
    begin();
    host.ready();
  })();
  return app;
}
