import { createContext } from "preact";
import type { Channel } from "@skmate/core";

/** The recently watched channels, for the channel's own menu: take one off the list, or clear it (#4594). */
export interface RecentApi { has(c: Channel): boolean; remove(c: Channel): void; clear(): void; count: number }
export const RecentContext = createContext<RecentApi>({ has: () => false, remove: () => undefined, clear: () => undefined, count: 0 });
