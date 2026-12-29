import { SOUND_OF_APP, soundLanguage } from "@skmate/player";

/**
 * Settings › Preferred audio language, for whatever plays: the player, the preview, a film, a tile, SkMate Lite. Kept
 * here and not passed through every screen, as the language of the app is.
 */
let setting: string = SOUND_OF_APP;
const told = new Set<() => void>();

/** Said while the app is drawn, before any screen opens a stream. */
export function setSoundSetting(v: string): void { setting = v; }
/** It (or the app's language) has changed: what plays now is looked at again. */
export function soundSettingChanged(): void { told.forEach((f) => f()); }
/** Calls [f] at such a change; returns the way to stop. */
export function onSoundSetting(f: () => void): () => void { told.add(f); return () => { told.delete(f); }; }

/** The language the sound is looked for in now, "" for whatever the stream begins with. */
export const soundWanted = (): string => soundLanguage(setting, (typeof document !== "undefined" && document.documentElement?.lang) || "");
