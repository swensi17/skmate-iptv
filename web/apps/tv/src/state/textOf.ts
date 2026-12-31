import { bigGet, cacheGet, cacheOld, cachePut, fetchPlaylist, PlaylistError } from "./fetchPlaylist";
import { playlistOpener } from "./guideTransport";
import { desktop } from "./desktop";
import { during } from "../platform/smooth";
import { fileGet, isLocal } from "./localFiles";
import { isStalker, type PlaylistEntry } from "./playlists";

/** One playlist's text beside the open one's: the kept copy (unless [fresh]), its file, or its link ([read], [byHand] past the engine's disk); the copy if the link fails. */
export async function textOf(p: PlaylistEntry, fresh: boolean, byHand = false): Promise<{ text: string | null; read: boolean; failed?: boolean; empty?: boolean }> {
  const cached = cacheGet(p.id);
  if (cached && !fresh && !cacheOld(p.id)) return { text: cached, read: false };
  if (!fresh && !isLocal(p.url)) { const long = await bigGet(p.id); if (long !== null) return { text: long, read: false }; }
  const kept = async (why?: unknown) => ({ text: (await bigGet(p.id)) ?? cached, read: true, failed: true, empty: why instanceof PlaylistError && why.kind === "empty" });
  try {
    if (isLocal(p.url)) return { text: await fileGet(p.url), read: true };
    const address = isStalker(p.url) ? await (desktop()?.stalkerPlaylist(p.url) ?? Promise.resolve(null)) : p.url;
    if (!address) return await kept();
    const text = await during("download", fetchPlaylist(address, playlistOpener(byHand)));
    cachePut(p.id, text, text === cached && !cacheOld(p.id));
    return { text, read: true };
  } catch (e) { return await kept(e); }
}
