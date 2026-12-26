import { useEffect, useMemo, useRef, useState } from "preact/hooks";
import type { Channel } from "@skmate/core";
import { loadHistory, saveHistory } from "./history";
import { claim, findSeen, forgetPlaylist, loadOwners, recentSeen, saveOwners, unwatched, watched, type Seen } from "./seen";

/** The recently watched channels of the open playlist ([open], "" with none); [playlists]: how many there are. */
export function useHistory(channels: readonly Channel[], open: string, playlists: number, loaded: boolean, limit: number) {
  const [seen, setSeen] = useState<Seen>(() => ({ keys: loadHistory(), of: loadOwners() }));
  const put = (f: (s: Seen) => Seen) => setSeen((s) => { const next = f(s); if (next !== s) { saveHistory(next.keys); saveOwners(next.of); } return next; });
  const now = useRef({ channels, open });
  now.current = { channels, open };
  useEffect(() => { if (loaded && open && channels.length > 0) put((s) => claim(s, channels, open, playlists)); }, [loaded, channels, open, playlists]);
  const recents = useMemo(() => { const all = recentSeen(channels, open, seen); return limit > 0 ? all.slice(0, limit) : all; }, [channels, open, seen, limit]);
  const last = seen.keys[0];
  return {
    recents,
    /** Whether anything was watched, and the channel watched last when it is here. */
    any: last !== undefined,
    last: (): Channel | undefined => (last === undefined ? undefined : findSeen(channels, open, last, seen.of[last])),
    push: (c: Channel, of = now.current.open) => put((s) => watched(s, c, of)),
    remove: (c: Channel) => put((s) => unwatched(s, now.current.channels, now.current.open, c)),
    clear: () => put(() => ({ keys: [], of: {} })),
    forget: (id: string, left: number) => put((s) => forgetPlaylist(s, now.current.channels, now.current.open, id, left)),
  };
}
