import type { Action } from "./actions";
import type { DrmHost } from "./contract";
import type { KeyName } from "./keys";
import type { Row } from "./list";
import type { PrefsStore } from "./prefs";
import type { Words } from "./strings";

/** The words beside the list, about the row the cursor rests on. */
export interface Side { title: string; time?: string; text?: string; poster?: string; next?: string[] }
/** [keys] are drawn as the remote's buttons; a click on the hint presses the first. */
export interface Hint { keys: Array<KeyName | "okHold">; text: string }

/** One list on the screen. The frame around it (screen.ts) is one and the same for all: a page only says what is in it. */
export interface Page {
  title(): string;
  count(): number;
  /** Where the cursor stands when the page opens. */
  start(): number;
  /** Said when there is nothing in it. */
  empty(): string;
  /** Its rows have logos. */
  logos?: boolean;
  /** Its rows begin with a mark. */
  icons?: boolean;
  /** No column of numbers. */
  plain?: boolean;
  /** The page this one belongs to, named before the title. */
  over?: string;
  /** Rows of two lines, what is chosen under the name; true for a heading, which the cursor passes over. */
  heading?(i: number): boolean;
  /** A row of the usual height that only divides (a day): the cursor passes over it too. */
  divider?(i: number): boolean;
  fill(i: number, row: Row): void;
  side(i: number, put: (s: Side) => void): void;
  hints(): Hint[];
  ok(i: number): void;
  hold?(i: number): void;
  left?(i: number): void;
  right?(i: number): void;
  /** One ▲ from its first row, where a round to the last row would hide the way to the search and the guide. */
  top?(): void;
  /** A key's job done the page's own way; false leaves it to the design. */
  act?(a: Action, i: number): boolean;
  /** Channels whose programmes the rows show. */
  ids?(from: number, to: number): string[];
  /** The row's lasting name, and where it is now: the cursor stays on it when the list changes under it. */
  nameOf?(i: number): string;
  find?(name: string): number;
  /** The row is in the hand: the arrows move it, not the cursor. */
  carry?(d: number, held: boolean): void;
  /** Words are typed over the list. */
  typed?(text: string): void;
  /** A page that is not a list draws itself in the whole room between the heading and the keys. */
  own?: {
    fit(parent: HTMLElement, room: Room, em: number): void;
    /** False: the key is not its own. */
    key(k: KeyName, held: boolean): boolean;
    refresh(): void;
    close(): void;
  };
}
export interface Room { x: number; y: number; w: number; h: number }

/** What pages use of the design. */
export interface Ctx {
  host: DrmHost;
  prefs: PrefsStore;
  words: Words;
  /** Another page over this one. */
  open(page: Page): void;
  /** In place of this one. */
  swap(page: Page): void;
  /** To the page under this one; with [name] its cursor stands on that row, expected at [at]. */
  back(name?: string, at?: number): void;
  toPicture(): void;
  /** The channel plays under the list, which stays; Back from it returns the channel it was opened over. False when it plays already. */
  tryOut(id: string, category: string): boolean;
  note(text: string): void;
  /** The page's rows changed. */
  redraw(page?: Page, name?: string): void;
  /** The row the cursor is on. */
  row(): number;
  /** The look or the rows' size changed. */
  restyle(): void;
  run(a: Action): void;
  /** The place of a channel in the whole list; -1 when it is gone. */
  place(id: string | null): number;
}
