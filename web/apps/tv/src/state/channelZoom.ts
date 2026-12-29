import type { Channel } from "@skmate/core";
import { defaultZoom, itemPrefs, type ZoomMode } from "@skmate/player";
import { channelKey } from "./favorites";
import { historyKey } from "./history";
import type { Settings } from "./settings";

/**
 * The picture's shape on a channel: the one picked on it, else the one of the settings. Kept by this very channel: its
 * tvg-id is shared by the HD, SD and +2 copies and at some providers by a whole group, so "Stretch" on one channel
 * stretched the others and a choice on one of them took it away again (#6138). What was kept by the tvg-id still counts.
 */
export const channelZoom = (c: Channel, s: Pick<Settings, "zoomMode" | "aspect">): ZoomMode =>
  itemPrefs.get(historyKey(c))?.zoom ?? itemPrefs.get(channelKey(c))?.zoom ?? defaultZoom(s.zoomMode, s.aspect);
export const keepChannelZoom = (c: Channel, z: ZoomMode): void => itemPrefs.rememberZoom(historyKey(c), z);
