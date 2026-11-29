import { createContext } from "preact";
import type { Channel } from "@skmate/core";
import type { ChannelEdit, ChannelEdits } from "./channelEdits";

/** The viewer's own changes to channels (rename, logo, hide, guide), for every channel menu wherever it is opened. */
export interface EditsApi {
  edits: ChannelEdits;
  edit: (c: Channel, patch: ChannelEdit) => void;
  /** The hidden channels of this playlist, to show again. */
  hidden: readonly Channel[];
  /** All channels with a guide, to pick one whose guide another channel shows. */
  all: readonly Channel[];
}
export const EditsContext = createContext<EditsApi>({ edits: {}, edit: () => undefined, hidden: [], all: [] });
