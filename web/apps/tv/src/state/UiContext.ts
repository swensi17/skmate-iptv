import { createContext } from "preact";

/** How the lists look, from the viewer's settings: read by every row, so no screen has to pass it down. */
/** [lang]: the language on screen (see App), so rows that skip redraws still follow a change of language. */
export interface UiLook { rowH: number; logos: boolean; numbers: boolean; program: boolean; lang?: string; /** The number on the logo's corner, not in a column of its own. */ onLogo?: boolean }
export const UiContext = createContext<UiLook>({ rowH: 84, logos: true, numbers: true, program: true });
