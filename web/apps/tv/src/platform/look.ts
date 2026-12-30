import { detectPlatform } from "./index";
import { OLD_TV } from "./oldTv";

/**
 * How much is drawn on the screens (Settings › Appearance › Interface look, as Android DevicePerf). [weakDevice] is the
 * hardware, and nothing chosen changes it; [isLite] is the look: by the hardware, or as the viewer chose. The style
 * sheets read it from `data-look="lite"` / `"full"` on the page's root, which stands there before the first frame.
 */
export type Look = "auto" | "light" | "full";
export const LOOKS: readonly Look[] = ["auto", "light", "full"];

/** Kept beside the settings, not in them: a copy of the settings put on another TV must not bring this TV's look. */
export const LOOK_KEY = "skmate.look";

export interface Device { old: boolean; ua: string; memoryGb?: number | undefined; cores?: number | undefined }

const here = (): Device => {
  const n = (typeof navigator === "undefined" ? {} : navigator) as { userAgent?: string; deviceMemory?: number; hardwareConcurrency?: number };
  return { old: OLD_TV, ua: n.userAgent ?? "", memoryGb: n.deviceMemory, cores: n.hardwareConcurrency };
};

/** One of these is enough. What the browser does not tell is left out: no answer is not a weak answer. */
export function weakDevice(d: Device = here()): boolean {
  const chrome = Number(/Chrome\/(\d+)/.exec(d.ua)?.[1] ?? NaN);
  return d.old || chrome < 69 || (!!d.memoryGb && d.memoryGb <= 2) || (!!d.cores && d.cores <= 2);
}

export function chosenLook(): Look {
  try {
    const v = localStorage.getItem(LOOK_KEY) as Look | null;
    return v && LOOKS.indexOf(v) >= 0 ? v : "auto";
  } catch { return "auto"; }
}

/** Seen once the settings are applied again (state/settings.ts applyAll). */
export function pickLook(look: Look): void {
  try { localStorage.setItem(LOOK_KEY, look); } catch { /* the choice just does not persist */ }
}

export const isLite = (look: Look = chosenLook(), weak: boolean = weakDevice()): boolean => look === "light" || (look === "auto" && weak);

/**
 * Whether the small picture of the channels screen stops while the settings cover it: a weak device gets its decoder
 * back, elsewhere the sound goes on. Tizen 2.4 draws the picture through the settings, whatever look is chosen (#3394).
 */
export const channelStopsUnder = (lite: boolean = isLite(), seen: boolean = OLD_TV && detectPlatform() === "tizen"): boolean => lite || seen;

export function applyDeviceLook(root: HTMLElement = document.documentElement, lite: boolean = isLite()): void {
  const v = lite ? "lite" : "full";
  if (root.getAttribute("data-look") !== v) root.setAttribute("data-look", v);
}
