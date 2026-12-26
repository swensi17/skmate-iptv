/** The few page helpers the design needs; nothing newer than a 2015 TV knows. */
export function el(cls: string, parent?: HTMLElement, tag = "div"): HTMLElement {
  const e = document.createElement(tag);
  e.className = cls;
  if (parent) parent.appendChild(e);
  return e;
}

/** Writes only what changed: a write costs a layout even when the words are the same. */
export function text(e: HTMLElement, value: string): void {
  const had = e as HTMLElement & { drmText?: string };
  if (had.drmText === value) return;
  had.drmText = value;
  e.textContent = value;
}

export function show(e: HTMLElement, on: boolean): void {
  const v = on ? "" : "none";
  if (e.style.display !== v) e.style.display = v;
}

export function flag(e: HTMLElement, cls: string, on: boolean): void {
  if (on) e.classList.add(cls); else e.classList.remove(cls);
}

export const two = (n: number): string => (n < 10 ? `0${n}` : String(n));

export function clock(ms: number, seconds = false): string {
  const d = new Date(ms);
  return `${two(d.getHours())}:${two(d.getMinutes())}${seconds ? `:${two(d.getSeconds())}` : ""}`;
}

export function day(ms: number): string {
  const d = new Date(ms);
  return `${two(d.getDate())}.${two(d.getMonth() + 1)}`;
}

export const share = (t: number, from: number, to: number): number => Math.max(0, Math.min(1, (t - from) / Math.max(1, to - from)));
