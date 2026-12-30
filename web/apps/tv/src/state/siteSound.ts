/*
 * The sound of a film in a site's frame. A film slow to open is begun hushed, in case the browser refuses the sound
 * without a press; on a TV every film is slow, so all of them stayed silent (#6380, #6385). Here the sound is given back
 * as soon as the picture runs. A browser that does refuse stops the film at that: it goes on hushed, and the next press
 * of any key, which the browser counts, gives the sound.
 */

/** A film stopped, or found still silent, this soon after the sound was asked for: it was refused. */
export const REFUSED_MS = 2_000;
/** A stop this short is the site's own (a step along the film), not a refusal. */
export const HOLD_MS = 600;
const PRESSES = 3;

export interface SoundOf {
  loud: () => void;
  hush: () => void;
  play: () => void;
  /** What the viewer sees: silent or not, and whether the TV waits for a press to give the sound. */
  show: (muted: boolean, waits: boolean) => void;
}

/** Silent by the viewer's own button: the next film and episode begin so too, until the app is closed. */
let wish = false;

export function siteSound(o: SoundOf) {
  let begun = false, quiet = false, hushed = false, askedOnce = false, waits = false, presses = 0, asked = 0, over = false;
  let heard: boolean | null = null;
  let look: ReturnType<typeof setTimeout> | undefined, hold: ReturnType<typeof setTimeout> | undefined;
  const say = () => o.show(quiet, waits);
  const refuse = () => {
    clearTimeout(look); clearTimeout(hold); hold = undefined;
    asked = 0; quiet = true; waits = presses < PRESSES;
    o.hush(); o.play(); say();
  };
  const give = () => {
    asked = Date.now(); heard = null; quiet = false; waits = false;
    o.loud(); say();
    clearTimeout(look);
    look = setTimeout(() => { asked = 0; if (heard) refuse(); }, REFUSED_MS);
  };
  const silence = () => { clearTimeout(look); asked = 0; quiet = true; waits = false; o.hush(); say(); };
  return {
    /** Slow to open: silent for now. */
    late: () => { hushed = true; quiet = true; o.hush(); o.play(); say(); },
    /** The picture runs. */
    begin: () => {
      if (begun || over) return;
      begun = true;
      if (wish) silence(); else if (quiet) give();
    },
    /** The site says whether it is silent. */
    heard: (silent: boolean) => {
      heard = silent;
      if (asked) return; // the answer is looked at when its time is up: the first words may still be the old ones
      quiet = silent;
      // Silent of its own accord (it keeps that from the last time): the sound is asked for once, then the viewer decides.
      if (silent && !wish && !waits && !hushed && !askedOnce) { askedOnce = true; if (begun) { give(); return; } o.loud(); }
      say();
    },
    /** The site stopped the film, and nobody asked it to. True: it may be the sound refused, the stop is not told yet. */
    stopped: (tell: () => void): boolean => {
      if (!asked || Date.now() - asked > REFUSED_MS) return false;
      clearTimeout(hold);
      hold = setTimeout(() => { hold = undefined; if (asked) refuse(); else tell(); }, HOLD_MS);
      clearTimeout(look);
      return true;
    },
    goesOn: () => {
      if (hold === undefined) return;
      clearTimeout(hold); hold = undefined;
      look = setTimeout(() => { asked = 0; if (heard) refuse(); }, REFUSED_MS);
    },
    /** A key or a touch, anything but the sound's own button. */
    pressed: () => { if (waits && begun && !wish) { presses++; give(); } },
    /** The viewer's own button. */
    set: (off: boolean) => { wish = off; askedOnce = true; if (off) silence(); else give(); },
    end: () => { over = true; clearTimeout(look); clearTimeout(hold); },
  };
}
