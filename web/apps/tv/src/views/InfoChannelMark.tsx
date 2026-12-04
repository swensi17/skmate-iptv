import type { ComponentChildren } from "preact";
import { useContext, useState } from "preact/hooks";
import type { Channel } from "@skmate/core";
import { GuideContext } from "../state/GuideContext";

/**
 * The channel in the player's info, after its number (Android TvBoxPlayerInfo channelMark): its logo on a plate as
 * the list's, else (none, or it does not load) its name. One picture, no queue: the info shows one channel at a time.
 */
export function InfoChannelMark({ channel, children }: { channel: Channel; children: ComponentChildren }) {
  const { data } = useContext(GuideContext);
  const src = channel.logo ?? data.logoOf(channel.id);
  const [broken, setBroken] = useState<string | null>(null);
  if (!src || broken === src) return <>{children}</>;
  return (
    <span class="tb-ch-logo">
      <img src={src} alt={channel.name} decoding="async" onError={() => setBroken(src)} />
    </span>
  );
}
