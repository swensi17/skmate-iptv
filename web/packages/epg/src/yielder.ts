/*
 * Background guide work (a download of tens of megabytes, reading the stored guide) shares the TV's one thread with
 * the remote. It runs in slices: a slice ends after SLICE_MS of work and the thread is given back, and while keys are
 * being pressed it waits until they stop, so a press is never queued behind guide work.
 */

/** Work done before the thread is given back: short enough that a key press waits at most this long. */
const SLICE_MS = 8;
/** The same on a touch device (the compact layout): a finger's frame is 16 ms and its CPU is slow, so slices are shorter... */
const LEAN_SLICE_MS = 4;
/** ...and after each slice the thread rests this many times as long, so background work takes at most a third of it. */
const LEAN_REST = 2;
const LEAN_REST_MAX_MS = 40;
/** A finger's tap starts a screen change that takes a second on the tablet (a player, a preview): guide work waits that long. */
const LEAN_QUIET_MS = 1200;

/** The Android app's phones and tablets (data-layout set by installLayout); a TV keeps the original pace. */
function lean(): boolean {
  return typeof document !== "undefined" && document.documentElement?.getAttribute("data-layout") === "compact";
}
const sliceMs = (): number => (lean() ? LEAN_SLICE_MS : SLICE_MS);
const quietMs = (): number => (lean() ? LEAN_QUIET_MS : QUIET_MS);
/** After a key press, background work waits this long for the next one before it goes on. */
const QUIET_MS = 200;

const clock = (): number => (typeof performance !== "undefined" ? performance.now() : Date.now());

let lastInput = -Infinity;
let sliceStart = clock();

if (typeof document !== "undefined" && typeof document.addEventListener === "function") {
  const touch = () => { lastInput = clock(); };
  for (const type of ["keydown", "keyup", "wheel", "pointerdown", "touchstart", "touchmove"]) {
    try { document.addEventListener(type, touch, { capture: true, passive: true }); } catch { /* an engine without options */ }
  }
}

/**
 * A task with no delay: in a browser through a MessageChannel (a nested setTimeout(0) is held back 4 ms, which over
 * thousands of slices of a big guide added up to more waiting than working); elsewhere (tests, Node) setTimeout.
 */
const post: (f: () => void) => void = (() => {
  if (typeof document === "undefined" || typeof MessageChannel === "undefined") return (f) => { setTimeout(f, 0); };
  const queue: Array<() => void> = [];
  const channel = new MessageChannel();
  channel.port1.onmessage = () => { const f = queue.shift(); if (f) f(); };
  return (f) => { queue.push(f); channel.port2.postMessage(0); };
})();

const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

/** Gives the thread back now (a key press, a frame), and waits while the remote is in use. */
export async function yieldNow(): Promise<void> {
  const worked = clock() - sliceStart;
  await new Promise<void>((resolve) => post(resolve));
  if (worked > 1 && lean()) await sleep(Math.min(worked * LEAN_REST, LEAN_REST_MAX_MS));
  while (clock() - lastInput < quietMs()) await sleep(quietMs() - (clock() - lastInput) + 1);
  sliceStart = clock();
}

/** Gives the thread back when the current slice of work has run long enough; otherwise goes straight on. */
export function breathe(): Promise<void> | void {
  if (clock() - sliceStart < sliceMs() && clock() - lastInput >= quietMs()) return undefined;
  return yieldNow();
}

/** Milliseconds since the last key, touch or wheel (large before the first one). */
export function sinceInput(): number { return clock() - lastInput; }

/**
 * Runs [fn] once the screen has been left alone for [quiet] ms (compact only: a TV, where a press is a few ms of work,
 * runs it at once). A finger's tap starts a screen change that takes a second on the tablet; a guide redraw (every row
 * reads the guide) scheduled by a timer must not land in the middle of it. Returns the function that cancels it.
 */
export function whenQuiet(fn: () => void, quiet = 2000): () => void {
  if (!lean()) { fn(); return () => undefined; }
  let id: ReturnType<typeof setTimeout> | undefined;
  let gone = false;
  const check = () => {
    if (gone) return;
    const wait = quiet - sinceInput();
    if (wait <= 0) { fn(); return; }
    id = setTimeout(check, wait + 20);
  };
  check();
  return () => { gone = true; clearTimeout(id); };
}

/** Tests: a key was pressed now. */
export function noteInput(at: number = clock()): void { lastInput = at; }
