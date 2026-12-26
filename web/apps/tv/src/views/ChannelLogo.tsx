import { useContext, useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { logoGate } from "@skmate/ui";
import type { Channel } from "@skmate/core";
import { GuideContext } from "../state/GuideContext";
import { hueOf, monogram } from "../text";
import { StageIcon } from "./GroupIcon";
import { hostOfLogo, logosOf, pickLogo } from "./logoPick";
import { note } from "../state/journal";
import { otherWay, pictureWays } from "../state/tmdbVia";

/** Hosts whose logo failed, told once each per run: a report then shows which server the missing logos are on. */
const toldHosts = new Set<string>();
function tellLogo(kind: string, url: string): void {
  const host = hostOfLogo(url);
  if (!host || toldHosts.has(host)) return;
  toldHosts.add(host);
  note("logo", `${kind} ${host} did not load`);
}

const stale = new Set<HTMLElement>();
let freshId = 0;
/**
 * Lays [row] out anew at the next frame, all the rows asked for in one go: each forced a layout of the whole page for
 * itself, and a screen of logos whose server is down held a slow TV for half a second at start.
 */
export function layOutAnew(row: HTMLElement): void {
  stale.add(row);
  if (freshId) return;
  freshId = requestAnimationFrame(() => {
    freshId = 0;
    const rows = Array.from(stale);
    stale.clear();
    rows.forEach((r) => { r.style.display = "none"; });
    void rows[0]?.offsetWidth;
    rows.forEach((r) => { r.style.display = ""; });
  });
}

/**
 * The channel's logo: its own (`tvg-logo`), else the one the programme guide gives it; when there is none, or it does
 * not load, a coloured badge with the channel's letters.
 *
 * [tile]: Android's logo plate (LiveStage.kt LivePlate on ui/components/ChannelLogoTile.kt): the logo keeps its own
 * transparency (no white plate), a soft grey stands in while it loads, and a channel without one shows the TV glyph
 * (78% of the plate's height, dim) on the control grey. The box is sized by its parent's CSS (`.logo-tile`).
 */
export function ChannelLogo({ channel, tile }: { channel: Channel; tile?: boolean }) {
  const { data, logos } = useContext(GuideContext);
  // Logos that did not load for this row: the next one (the guide's, after the playlist's own) takes its place.
  const [brokenList, setBrokenList] = useState<readonly string[]>([]);
  const [loaded, setLoaded] = useState<string | null>(null);
  const [own, guide] = logosOf(channel, data, logos);
  const src = pickLogo(own, guide, brokenList);
  const broken = src && brokenList.includes(src) ? src : null;
  const setBroken = (u: string) => { tellLogo(u === channel.logo ? "own" : "guide", u); setBrokenList((l) => (l.includes(u) ? l : [...l, u])); };
  // A logo starts loading only once the list has stood still (see logoGate); until then the badge / grey holds its place.
  const [armed, setArmed] = useState<string | null>(null);
  // A picture whose server stayed silent: cancelled (its connection freed), the badge or the TV glyph in its place.
  const [late, setLate] = useState<string | null>(null);
  const setLateOrNext = (u: string) => { setLate(u); setBroken(u); };
  const picture = useRef<HTMLImageElement>(null);
  /** The logo this one is loading now (its place among the few loads at a time), until it loads, fails or is given up. */
  const loading = useRef<string | null>(null);
  useEffect(() => {
    if (!src) return;
    const cancel = logoGate.request(src, () => { loading.current = src; setArmed(src); }, () => {
      loading.current = null;
      const img = picture.current;
      // A film's poster given as the logo, and TMDB silent here: the other way before the glyph.
      if (img && src && !img.naturalWidth && otherWay(img)) return;
      if (img && !(img.complete && img.naturalWidth)) { img.removeAttribute("src"); setLateOrNext(src); }
    });
    // Gone mid-load: its place is freed. Only its own: another row loading the same logo keeps its place.
    return () => { cancel(); if (loading.current === src) { loading.current = null; logoGate.done(src, false); } };
  }, [src]);
  const ready = !!src && (armed === src || logoGate.isSeen(src));
  const finish = (ok: boolean) => { if (loading.current === src) loading.current = null; logoGate.done(src as string, ok); };
  const box = useRef<HTMLSpanElement>(null);
  const failed = !!src && broken === src;
  // A logo that fails swaps the picture for the TV glyph. Chromium (TVs, MSX, a scaled stage) then kept painting the
  // row as it was laid out before: the plate beside the name, the name over the plate. One fresh layout of the row
  // puts both where they are.
  useLayoutEffect(() => {
    if (!failed) return;
    const row = box.current?.parentElement;
    if (!row) return;
    layOutAnew(row);
    return () => { stale.delete(row); };
  }, [failed]);
  const silent = !!src && late === src;
  if (tile) {
    const show = !!src && !failed && !silent;
    return (
      <span ref={box} class={`logo-tile${show ? (loaded === src ? "" : " wait") : " none"}`} aria-hidden="true">
        {show
          ? (ready ? <img ref={picture} src={src && pictureWays(src)[0]} alt="" decoding="async" onLoad={() => { finish(true); setLoaded(src); }} onError={() => { finish(false); setBroken(src); }} /> : null)
          : <StageIcon name="tv" size={24} />}
      </span>
    );
  }
  if (src && ready && broken !== src && !silent) {
    return <img ref={picture} class="logo" src={src && pictureWays(src)[0]} alt="" decoding="async" onLoad={() => finish(true)} onError={() => { finish(false); setBroken(src); }} />;
  }
  return <span class="logo badge" style={{ "--h": String(hueOf(channel.name)) }} aria-hidden="true">{monogram(channel.name)}</span>;
}
