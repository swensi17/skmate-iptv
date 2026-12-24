import { useContext, useState } from "preact/hooks";
import type { Channel } from "@skmate/core";
import { logoOf } from "./logoPick";
import { GuideContext } from "../state/GuideContext";

/**
 * The channel's logo before its name in the player's info (Android 14c77c8d: logo and name together). No plate behind
 * it (#3218); without a logo, or one that does not load, the name stands alone.
 */
export function InfoChannelMark({ channel }: { channel: Channel }) {
  const { data, logos } = useContext(GuideContext);
  const src = logoOf(channel, data, logos);
  const [broken, setBroken] = useState<string | null>(null);
  if (!src || broken === src) return null;
  return (
    <span class="tb-ch-logo">
      <img src={src} alt="" decoding="async" onError={() => setBroken(src)} />
    </span>
  );
}
