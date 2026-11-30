import { useContext, useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { logoGate, STALL_MS } from "@skmate/ui";
import type { Channel } from "@skmate/core";
import { GuideContext } from "../state/GuideContext";
import { hueOf, monogram } from "../text";
import { StageIcon } from "./GroupIcon";

/**
 * The channel's logo: its own (`tvg-logo`), else the one the programme guide gives it; when there is none, or it does
 * not load, a coloured badge with the channel's letters.
 *
 * [tile]: Android's logo plate (LiveStage.kt LivePlate on ui/components/ChannelLogoTile.kt): the logo keeps its own
 * transparency (no white plate), a soft grey stands in while it loads, and a channel without one shows the TV glyph
 * (78% of the plate's height, dim) on the control grey. The box is sized by its parent's CSS (`.logo-tile`).
 */
export function ChannelLogo({ channel, tile }: { channel: Channel; tile?: boolean }) {
  const { data } = useContext(GuideContext);
  const [broken, setBroken] = useState<string | null>(null);
  const [loaded, setLoaded] = useState<string | null>(null);
  const src = channel.logo ?? data.logoOf(channel.id);
  // A logo starts loading only once the list has stood still (see logoGate); until then the badge / grey holds its place.
  const [armed, setArmed] = useState<string | null>(null);
  useEffect(() => {
    if (!src) return;
    const cancel = logoGate.request(src, () => setArmed(src));
    return () => { cancel(); logoGate.done(src, false); };
  }, [src]);
  const ready = !!src && (armed === src || logoGate.isSeen(src));
  const finish = (ok: boolean) => logoGate.done(src as string, ok);
  const box = useRef<HTMLSpanElement>(null);
  const failed = !!src && broken === src;
  // A logo that fails swaps the picture for the TV glyph. Chromium (TVs, MSX, a scaled stage) then kept painting the
  // row as it was laid out before: the plate beside the name, the name over the plate. One fresh layout of the row
  // puts both where they are.
  useLayoutEffect(() => {
    if (!failed) return;
    const id = requestAnimationFrame(() => {
      const row = box.current?.parentElement;
      if (!row) return;
      row.style.display = "none";
      void row.offsetWidth;
      row.style.display = "";
    });
    return () => cancelAnimationFrame(id);
  }, [failed]);
  // A picture that stays silent (its server is out of reach): the TV glyph instead of an empty grey box, the load goes on.
  const [late, setLate] = useState<string | null>(null);
  const pending = !!tile && ready && !failed && loaded !== src;
  useEffect(() => {
    if (!pending) return;
    const id = setTimeout(() => setLate(src ?? null), STALL_MS);
    return () => clearTimeout(id);
  }, [pending, src]);
  if (tile) {
    const show = !!src && !failed;
    const silent = show && late === src && loaded !== src;
    return (
      <span ref={box} class={`logo-tile${show && !silent ? (loaded === src ? "" : " wait") : " none"}`} aria-hidden="true">
        {show && ready ? <img src={src} alt="" decoding="async" style={silent ? { display: "none" } : undefined} onLoad={() => { finish(true); setLoaded(src); }} onError={() => { finish(false); setBroken(src); }} /> : null}
        {!show || silent ? <StageIcon name="tv" size={24} /> : null}
      </span>
    );
  }
  if (src && ready && broken !== src) {
    return <img class="logo" src={src} alt="" decoding="async" onLoad={() => finish(true)} onError={() => { finish(false); setBroken(src); }} />;
  }
  return <span class="logo badge" style={{ "--h": String(hueOf(channel.name)) }} aria-hidden="true">{monogram(channel.name)}</span>;
}
