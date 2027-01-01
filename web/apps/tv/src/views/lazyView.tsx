import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import type { ComponentType, FunctionComponent } from "preact";
import { loadTwice } from "@skmate/player";
import { Button, focusFirst, isBack } from "@skmate/ui";
import { t } from "../i18n";
import { offlineNow } from "../platform/oldTv";
import { note } from "../state/journal";
import { loadWords } from "./loadWords";
import { Ticks } from "./Spinner";
import "./lazyView.css";

/**
 * A screen loaded as its own chunk. The first start parses far less code on slow TVs; the chunk is fetched in the
 * background a few seconds after the start (`preloadViews`), so a person rarely waits for it. A chunk that did not come
 * is asked for once more; then the screen says so and offers to try again, it never stays empty.
 */
export type LazyView<P> = FunctionComponent<P> & { preload: () => void };

/** A quicker one is not announced: the spinner would only flash. */
const SLOW_MS = 700;

/**
 * Whether the app can be opened anew. A chunk of a version that is no longer on the site never comes: a reload brings the
 * new one. Without a line a reload would lose the app that still runs. A package on the TV is always at hand.
 */
export async function canReopen(page: Pick<Location, "protocol" | "href"> = location): Promise<boolean> {
  if (page.protocol === "file:") return true;
  try { return (await fetch(page.href.split("#")[0] as string, { cache: "no-store" })).ok; } catch { return false; }
}

const REOPENED = "skmate.reopened.v1";
const REOPEN_MOST = 2, REOPEN_SPAN_MS = 120_000;
const ASK_AGAIN_MS = 5_000;

/**
 * Whether the app may open itself anew for a part that did not come. An older engine (seen on Chrome 80) remembers a module
 * it once failed to fetch and never asks for it again, so only a new page gets it (MSX on Android TV). Twice in two
 * minutes at most, and never where that cannot be counted: a part that is broken for good must not reload for ever.
 */
export function mayReopen(now = Date.now(), store: Pick<Storage, "getItem" | "setItem"> | null = session()): boolean {
  if (!store) return false;
  try {
    const kept: unknown = JSON.parse(store.getItem(REOPENED) ?? "[]");
    const times = (Array.isArray(kept) ? kept : []).filter((at): at is number => typeof at === "number" && at <= now && now - at < REOPEN_SPAN_MS);
    if (times.length >= REOPEN_MOST) return false;
    store.setItem(REOPENED, JSON.stringify([...times, now]));
    return true;
  } catch { return false; }
}
function session(): Storage | null {
  try { return typeof sessionStorage === "undefined" ? null : sessionStorage; } catch { return null; }
}

export function lazyView<P>(load: () => Promise<ComponentType<P>>, wait?: number): LazyView<P> {
  let loaded: ComponentType<P> | null = null;
  let pending: Promise<boolean> | null = null;
  const start = (): Promise<boolean> => {
    if (!pending) {
      pending = loadTwice(load, wait).then(
        (c) => { loaded = c; return true; },
        (e: unknown) => {
          // Into the journal, so a screen that never opens on some TV says why; the next attempt fetches it anew.
          note("view", `screen not loaded: ${e instanceof Error ? e.message : String(e)}`);
          pending = null;
          return false;
        },
      );
    }
    return pending;
  };
  const View = ((props: P) => {
    const [, bump] = useState(0);
    const [state, setState] = useState<"quiet" | "slow" | "failed">("quiet");
    const live = useRef(true);
    const get = (again: boolean) => {
      const slow = setTimeout(() => { if (live.current && !loaded) setState("slow"); }, again ? 0 : SLOW_MS);
      void start().then(async (ok) => {
        clearTimeout(slow);
        if (!live.current) return;
        if (ok) { bump((n) => n + 1); return; }
        // Asked for by hand and still nothing: most likely a newer version is out. The app comes back to this place (state/place.ts).
        if (again && await canReopen()) { location.reload(); return; }
        if (!again && await canReopen() && live.current && mayReopen()) { location.reload(); return; }
        if (live.current) setState("failed");
      });
      return slow;
    };
    useEffect(() => {
      live.current = true;
      const slow = loaded ? undefined : get(false);
      return () => { live.current = false; clearTimeout(slow); };
    }, []);
    // Without a line the message stays; once the site answers, the app opens anew without a press.
    useEffect(() => {
      if (state !== "failed" || !offlineNow()) return;
      const ask = setInterval(() => { void canReopen().then((ok) => { if (ok && live.current && mayReopen()) location.reload(); }); }, ASK_AGAIN_MS);
      return () => clearInterval(ask);
    }, [state]);
    const C = loaded;
    if (C) return <C {...(props as P & object)} />;
    // The screens over the whole page take Back themselves: until one is here, Back closes its empty place.
    const over = props as { onExit?: () => void; onClose?: () => void; onCancel?: () => void; onFinish?: unknown };
    const close = over.onExit ?? over.onClose ?? over.onCancel;
    return <Missing failed={state === "failed"} slow={state === "slow"} onAgain={() => get(true)} onClose={close} over={!!close || !!over.onFinish} />;
  }) as LazyView<P>;
  View.preload = () => { void start(); };
  return View;
}

function Missing(p: { failed: boolean; slow: boolean; onAgain: () => void; onClose: (() => void) | undefined; /** Over the whole page: the keys stay in it. */ over: boolean }) {
  const box = useRef<HTMLDivElement>(null);
  const close = useRef(p.onClose);
  close.current = p.onClose;
  // Before it is painted: an OK pressed at the sight of the message is for its button.
  useLayoutEffect(() => { if (p.failed && box.current && !document.querySelector(".terms")) focusFirst(box.current); }, [p.failed]);
  useEffect(() => {
    const key = (e: KeyboardEvent) => {
      if (!close.current || !isBack(e)) return;
      e.preventDefault(); e.stopImmediatePropagation();
      close.current();
    };
    window.addEventListener("keydown", key, true);
    return () => window.removeEventListener("keydown", key, true);
  }, []);
  if (p.failed) return (
    <div class={p.over ? "view-lost over" : "view-lost"} role="alert" ref={box} {...(p.over ? { "data-modal": "" } : {})}>
      <p>{offlineNow() ? t("tbErrInternet") : loadWords().screen}</p>
      <Button id="view-again" text={t("playerRetry")} onClick={p.onAgain} />
    </div>
  );
  return p.slow ? <div class="loading" role="status"><Ticks /></div> : null;
}

/** Fetches the given screens one by one once the start has settled. */
export function preloadViews(views: Array<{ preload: () => void }>, after = 6000): void {
  let i = 0;
  const next = (): void => {
    const v = views[i++];
    if (!v) return;
    v.preload();
    setTimeout(next, 1500);
  };
  setTimeout(next, after);
}
