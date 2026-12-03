import { useEffect, useState } from "preact/hooks";
import type { ComponentType, FunctionComponent } from "preact";
import { note } from "../state/journal";

/**
 * A screen loaded as its own chunk. The first start parses far less code on slow TVs; the chunk is fetched in the
 * background a few seconds after the start (`preloadViews`), so a person never waits for it, and if it is still
 * missing the place stays empty for a moment instead of blocking the screen.
 */
export type LazyView<P> = FunctionComponent<P> & { preload: () => void };

export function lazyView<P>(load: () => Promise<ComponentType<P>>): LazyView<P> {
  let loaded: ComponentType<P> | null = null;
  let pending: Promise<void> | null = null;
  let tries = 0;
  const start = (): Promise<void> => {
    if (!pending) {
      pending = load().then(
        (c) => { loaded = c; },
        (e: unknown) => {
          // Into the journal, so a screen that never opens on some TV says why; the next attempt fetches it anew.
          note("view", `screen not loaded: ${e instanceof Error ? e.message : String(e)}`);
          pending = null;
          if (++tries >= 3) { tries = 0; return undefined; }
          return new Promise<void>((r) => setTimeout(r, 2000)).then(start);
        },
      );
    }
    return pending;
  };
  const View = ((props: P) => {
    const [, bump] = useState(0);
    useEffect(() => {
      if (loaded) return;
      let live = true;
      void start().then(() => { if (live) bump((n) => n + 1); });
      return () => { live = false; };
    }, []);
    const C = loaded;
    return C ? <C {...(props as P & object)} /> : null;
  }) as LazyView<P>;
  View.preload = () => { void start(); };
  return View;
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
