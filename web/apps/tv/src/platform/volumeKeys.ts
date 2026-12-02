/** The remote's volume up / down and mute: the TV changes the sound itself, the app must not treat them as a key of its own. */
const NAMES = new Set(["AudioVolumeUp", "AudioVolumeDown", "AudioVolumeMute", "VolumeUp", "VolumeDown", "VolumeMute"]);
/** Tizen and webOS remotes: 447 volume up, 448 volume down, 449 mute. */
const CODES = new Set([447, 448, 449]);

export function isVolumeKey(e: { key?: string; keyCode?: number }): boolean {
  return (!!e.key && NAMES.has(e.key)) || (e.keyCode !== undefined && CODES.has(e.keyCode));
}
