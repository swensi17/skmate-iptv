import { useEffect, useState } from "preact/hooks";
import { addReminder, due, removeReminder, type Reminder } from "@skmate/core";
import { scoped } from "./scope";

const KEY = "skmate.reminders.v1";
/** How often the clock is looked at: a reminder comes up within this of its moment. */
const TICK_MS = 10_000;

function loadAll(): Reminder[] {
  try {
    const raw = JSON.parse(localStorage.getItem(scoped(KEY)) ?? "[]") as unknown;
    return Array.isArray(raw) ? (raw as Reminder[]).filter((r) => r && typeof r.channel === "string" && typeof r.start === "number") : [];
  } catch {
    return [];
  }
}

function saveAll(list: readonly Reminder[]): void {
  try { localStorage.setItem(scoped(KEY), JSON.stringify(list)); } catch { /* the reminder lives until the app closes */ }
}

const sameQueue = (a: readonly Reminder[], b: readonly Reminder[]): boolean =>
  a.length === b.length && a.every((r, i) => r === b[i] || (r.channel === b[i]?.channel && r.start === b[i]?.start));

/** The profile's programme reminders, and the ones whose moment has come (the start-time prompt's queue). */
export function useReminders() {
  const [list, setList] = useState<Reminder[]>(loadAll);
  // The queue changes only when a moment comes: the clock is looked at every 10 seconds, but the app draws again only
  // when what is due changed (a new time each tick redrew the whole app every 10 seconds, the player and lists too).
  // No reminders, no clock.
  const [dueNow, setDue] = useState<Reminder[]>(() => due(list, Date.now()));
  useEffect(() => {
    const check = () => setDue((old) => { const next = due(list, Date.now()); return sameQueue(old, next) ? old : next; });
    check();
    if (list.length === 0) return;
    const id = setInterval(check, TICK_MS);
    return () => clearInterval(id);
  }, [list]);
  const update = (next: Reminder[]) => { saveAll(next); setList(next); };
  return {
    list,
    due: dueNow,
    add: (r: Reminder) => update(addReminder(list, r, Date.now())),
    remove: (p: Pick<Reminder, "channel" | "start">) => update(removeReminder(list, p)),
    /** A playlist was deleted: its reminders go with it. */
    forget: (playlist: string) => { if (list.some((r) => r.of === playlist)) update(list.filter((r) => r.of !== playlist)); },
    has: (channel: string, start: number) => list.some((r) => r.channel === channel && r.start === start),
  };
}
