import { createContext } from "preact";
import { GuideData } from "@skmate/epg";
import type { LogoSource } from "./settings";

/** The guide and the current minute: rows read what is on now from here, without every screen passing it down. */
export const GuideContext = createContext<{ data: GuideData; now: number; /** Settings › Channel logo source. */ logos?: LogoSource; /** Goes up when kept logo pictures were read (logoPictures.ts). */ pictures?: number }>({ data: new GuideData(), now: 0 });
