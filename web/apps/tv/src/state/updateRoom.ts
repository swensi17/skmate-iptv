/*
 * Room for an update on a TV that gives the app little of it (#5130): a build is 5 MB, the guide takes as much, and both
 * lie under one quota. The guide gives way, and until the build runs it keeps to memory: written again it would take the
 * room back before a fetch over a slow line, or one begun anew at the next start, gets to the end.
 */
const KEY = "skmate.ota.room";
const DAY = 86_400_000;
/** The guide goes back to the disk after this long whatever became of the update. */
const HELD_MS = 3 * DAY;
type Store = Pick<Storage, "getItem" | "setItem" | "removeItem">;

/** [build] found no room: the next starts leave it all of it. */
export function askRoom(build: number, now = Date.now(), store: Store = localStorage): void {
  try {
    const was = read(store);
    // The same build once more does not hold the guide off the disk for longer.
    store.setItem(KEY, JSON.stringify({ build, at: was && was.build === build ? was.at : now }));
  } catch { /* storage off */ }
}

function read(store: Store): { build: number; at: number } | null {
  try {
    const v = JSON.parse(store.getItem(KEY) ?? "null") as { build?: unknown; at?: unknown } | null;
    return v && typeof v.build === "number" && typeof v.at === "number" ? { build: v.build, at: v.at } : null;
  } catch { return null; }
}

/** Whether an update still waits for room; the note goes once it runs ([me]) or has waited long enough. */
export function roomHeld(me: number, now = Date.now(), store: Store = localStorage): boolean {
  const v = read(store);
  if (!v) return false;
  if (v.build > me && now >= v.at && now - v.at < HELD_MS) return true;
  // Waited in vain: kept as a note, so that the same build does not begin the three days anew.
  if (v.build <= me) { try { store.removeItem(KEY); } catch { /* storage off */ } }
  return false;
}

let leave: (() => Promise<void>) | null = null;
/** The guide on screen moves to memory before its store goes ([f]); the last one to say so is asked. */
export function onGuideLeaves(f: (() => Promise<void>) | null): void { leave = f; }

/** Takes the guide's store away; what is on screen stays. */
export async function dropGuideStore(timeoutMs = 20_000): Promise<void> {
  if (leave) await Promise.race([leave().catch(() => undefined), new Promise<void>((ok) => { setTimeout(ok, timeoutMs); })]);
  await new Promise<void>((done) => {
    const timer = setTimeout(done, 5000);
    const end = () => { clearTimeout(timer); done(); };
    // A connection still open steps aside when asked (kv.ts, onversionchange).
    try { const req = indexedDB.deleteDatabase("skmate-guide"); req.onsuccess = end; req.onerror = end; } catch { end(); }
  });
}
