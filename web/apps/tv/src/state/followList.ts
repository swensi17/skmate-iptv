import type { Channel } from "@skmate/core";

/**
 * [list] after the playlist it was cut from changed to [catalog] (a channel hidden, renamed, given a logo): the same
 * channels in the same order as they are now, the gone ones left out. The [playing] one always stays, with its own
 * address, so the picture is not opened again. Another playlist altogether (nothing of the list is there): as it was.
 */
export function followList(list: readonly Channel[], catalog: readonly Channel[], playing: Channel | null): readonly Channel[] {
  const now = new Map(catalog.map((c) => [c.id, c] as const));
  const out: Channel[] = [];
  let same = true, others = 0;
  for (const c of list) {
    const at = now.get(c.id);
    const mine = playing !== null && c.id === playing.id;
    if (at && !mine) others++;
    const next = mine ? (at && (at.name !== c.name || at.logo !== c.logo || at.logoPick !== c.logoPick) ? { ...at, url: c.url } : c) : at;
    if (next !== c) same = false;
    if (next) out.push(next);
  }
  return same || (others === 0 && list.length > 1) ? list : out;
}

/**
 * The channel that does not open, as the playlist has it now, when its address there is another one: a kept copy of the
 * playlist holds a token that ran out, and "Retry" asked for the same dead address again (404 after an update, #4851).
 */
export function freshAddress(failed: Channel, catalog: readonly Channel[]): Channel | null {
  const now = catalog.find((c) => c.id === failed.id);
  return now && now.url !== failed.url ? now : null;
}
