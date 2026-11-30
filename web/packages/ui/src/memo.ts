import { createElement, type Component, type FunctionComponent } from "preact";

/*
 * Memoised components without preact/compat. Importing compat (only for memo and createPortal) put a hook on every
 * element the app ever creates (its props walked and lower-cased on each render): on an old TV that was a share of
 * every key press. createPortal comes from preact itself; these two are all the app used compat for.
 */

const same = (a: Record<string, unknown>, b: Record<string, unknown>, loose: boolean): boolean => {
  for (const k in a) {
    const x = a[k], y = b[k];
    if (x === y) continue;
    // [loose]: a handler is a handler, a new arrow function each render is not a change (see memoRow).
    if (loose && typeof x === "function" && typeof y === "function") continue;
    return false;
  }
  for (const k in b) if (!(k in a)) return false;
  return true;
};

/** React's memo: the component draws again only when a prop changed (compared one by one, like React). */
export function memo<P extends object>(c: FunctionComponent<P>): FunctionComponent<P> {
  function Memoed(this: Component<P>, props: P) {
    this.shouldComponentUpdate = (next: P) => !same(this.props as Record<string, unknown>, next as Record<string, unknown>, false);
    return createElement(c, props);
  }
  Memoed.displayName = `Memo(${c.displayName || c.name})`;
  return Memoed as unknown as FunctionComponent<P>;
}

type Latest<P> = Component<P> & { latest: P; calls: Record<string, (...a: unknown[]) => unknown> };

/**
 * A row of a long list: drawn again only when its data changed, not because its parent made new arrow functions for
 * it. The handlers it gets are stable stand-ins that call the newest ones the parent passed, so a skipped render
 * never leaves a row calling yesterday's handler. Contexts the row reads still redraw it as usual.
 */
export function memoRow<P extends object>(c: FunctionComponent<P>): FunctionComponent<P> {
  function Row(this: Latest<P>, props: P) {
    this.latest = props;
    if (!this.calls) this.calls = {};
    this.shouldComponentUpdate = (next: P) => {
      this.latest = next;
      return !same(this.props as Record<string, unknown>, next as Record<string, unknown>, true);
    };
    const out: Record<string, unknown> = {};
    const given = props as Record<string, unknown>;
    for (const k in given) {
      const v = given[k];
      if (typeof v !== "function") { out[k] = v; continue; }
      let call = this.calls[k];
      if (!call) call = this.calls[k] = (...a: unknown[]) => (this.latest as Record<string, (...a: unknown[]) => unknown>)[k]?.(...a);
      out[k] = call;
    }
    return createElement(c, out as P);
  }
  Row.displayName = `Row(${c.displayName || c.name})`;
  return Row as unknown as FunctionComponent<P>;
}
