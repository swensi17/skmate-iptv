/** The row the viewer last watched from, so the guide reopens on it (Android: `lastTunedChannelId`). */
export let lastTuned: string | null = null;
export function tunedTo(channelId: string): void { lastTuned = channelId; }
/** The guide asked for from the player opens on the channel being watched there (#3122). Here, so that asking does not bring the guide's own code. */
export const openGuideAt = tunedTo;
