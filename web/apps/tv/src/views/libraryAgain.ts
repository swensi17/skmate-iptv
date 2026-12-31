import { fetchRelease, releaseUrl } from "../state/updates";

/**
 * "Try again" after the player's library did not come. Where a newer version is out its old address never answers again,
 * and a package on the TV has nothing to ask over the line: there the app is opened anew. Else the channel is tried again.
 */
export async function libraryAgain(retry: () => void, page: Pick<Location, "protocol" | "href" | "reload"> = location, look: typeof fetchRelease = fetchRelease, me = __APP_BUILD__): Promise<void> {
  if (page.protocol === "file:") { page.reload(); return; }
  const there = await look(releaseUrl(page.href));
  if (there && there.build !== me) page.reload(); else retry();
}
