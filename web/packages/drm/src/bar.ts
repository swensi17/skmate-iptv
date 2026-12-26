import type { DrmNow, DrmPlay, DrmProgramme } from "./contract";
import { clock, day, el, flag, share, show, text } from "./dom";
import { makeTicker } from "./ticker";

/** A story is read, not glanced at: about eleven letters a second. */
const NEWS_PACE = 3.6;

export interface BarView {
  num: string; name: string; logo: string;
  play: DrmPlay;
  guide: DrmNow | undefined;
  /** The moment on the picture, or the one being wound to. */
  moment: number;
  winding: boolean;
  /** Said in place of the programme: loading, an error, a pause. */
  state: string;
}

/** The channel's info along the foot of the picture, and its story as a news line under it. */
export function makeBar(root: HTMLElement) {
  const box = el("d-bar", root);
  const logo = el("d-b-logo", box);
  const main = el("d-b-main", box);
  const head = el("d-b-name", main);
  const num = el("", head, "span");
  const name = el("", head, "b");
  const line = el("d-b-line", main);
  const done = el("", line, "b");
  const at = el("", line, "i");
  const now = el("d-b-row", main);
  const nowText = el("", now, "b");
  const left = el("", now, "span");
  const next = el("d-b-row", main);
  const nextText = el("", next, "b");
  const long = el("", next, "span");
  const right = el("d-b-right", box);
  const time = el("", right);
  const size = el("d-b-size", right);
  const story = el("d-story", main);
  story.setAttribute("dir", "auto");
  const news = makeTicker(story, NEWS_PACE);
  [name, nowText, nextText].forEach((x) => x.setAttribute("dir", "auto"));
  const lines = [name, nowText, nextText].map((x) => makeTicker(x));
  const say = (i: number, words: string): void => { const l = lines[i] as (typeof lines)[0]; text(l.inner, words); l.run(words); };
  const quiet = (): void => { news.stop(); show(story, false); flag(box, "tells", false); };
  show(box, false); quiet();
  let src = "";
  const minutes = (ms: number): string => String(Math.max(0, Math.round(ms / 60000)));
  return {
    show(on: boolean): void { show(box, on); if (!on) { quiet(); lines.forEach((l) => l.stop()); } },
    fit(size1: number): void { box.style.fontSize = `${size1}px`; },
    /** One line under the programme that goes past to its last word; empty until the words come, null puts it away. */
    story(words: string | null): void {
      if (words === null) { quiet(); return; }
      const line1 = words.replace(/\s+/g, " ").trim();
      show(story, true); flag(box, "tells", true); text(news.inner, line1); news.run(line1);
    },
    tick(): void { text(time, clock(Date.now(), true)); },
    draw(v: BarView): void {
      if (v.logo !== src) { src = v.logo; logo.style.backgroundImage = src ? `url("${src.replace(/["\\\n]/g, encodeURIComponent)}")` : "none"; }
      text(num, v.num); say(0, v.name);
      const past = v.play.archive;
      const p: DrmProgramme | null = past || (v.guide ? v.guide.now : null);
      const after = past ? null : v.guide ? v.guide.next : null;
      flag(line, "wind", v.winding);
      show(at, v.winding || !!past);
      const place = p ? share(v.moment, p.start, p.stop) : 0;
      done.style.width = `${Math.round(place * 1000) / 10}%`;
      at.style.left = `${Math.round(place * 1000) / 10}%`;
      say(1, v.state || (p ? `${clock(p.start)}  ${p.title}` : ""));
      flag(now, "long", v.winding || !!past);
      text(left, v.winding || past ? `${day(v.moment)} ${clock(v.moment, true)}` : p ? `+${minutes(p.stop - v.moment)}` : "");
      say(2, after ? `${clock(after.start)}  ${after.title}` : "");
      text(long, after ? minutes(after.stop - after.start) : "");
      text(size, v.play.size || "");
      text(time, clock(Date.now(), true));
    },
  };
}
export type Bar = ReturnType<typeof makeBar>;
