import { logoGate } from "@skmate/ui";
import { useContext, useEffect, useRef, useState } from "preact/hooks";
import { PictureTurnContext } from "../state/pictureTurn";
import { cameAs, knownWay, loadPicture } from "../state/tmdbVia";

/**
 * A picture of a list that waits its turn: it starts loading once the list has stood still, a few at a time (logoGate).
 * A picture seen before is [ready] at once. [patient]: a large one (a poster) that is slow to come is left loading; a
 * logo whose server stays silent counts as [failed]. [from]: the address to draw. A picture of TMDB comes by whichever way
 * answers (tmdbVia.ts), so it is [ready] only once it is here.
 */
export function useGatedImage(src: string | undefined, patient = false): { ready: boolean; failed: boolean; from: string | undefined; finish: (ok: boolean) => void } {
  const [broken, setBroken] = useState<string | null>(null);
  const [armed, setArmed] = useState<string | null>(null);
  /** The picture this one is loading now: only its own place among the loads is given back. */
  const loading = useRef<string | null>(null);
  /** The address this one was drawn from: the common list of them lets the oldest go, and a card on the page keeps its picture. */
  const drawn = useRef<{ src: string; way: string } | null>(null);
  const turn = useContext(PictureTurnContext);
  useEffect(() => {
    if (!src) return;
    let gone = false;
    const cancel = turn.request(src, () => {
      loading.current = src;
      if (knownWay(src)) { setArmed(src); return; }
      void loadPicture(src).then((way) => {
        if (gone) return;
        if (loading.current === src) loading.current = null;
        logoGate.done(src, way !== null);
        if (way) { setBroken(null); setArmed(src); } else setBroken(src);
      });
    }, () => {
      if (loading.current !== src) return;
      loading.current = null;
      if (!patient) setBroken(src);
    });
    return () => { gone = true; cancel(); if (loading.current === src) { loading.current = null; logoGate.done(src, false); } };
  }, [src]);
  const finish = (ok: boolean) => {
    if (!src) return;
    if (loading.current === src) loading.current = null;
    logoGate.done(src, ok);
    // Drawn already, it stays when another way comes to be the first.
    if (ok && from) cameAs(src, from);
    if (!ok) setBroken(src);
  };
  const known = src ? knownWay(src) : undefined;
  if (src && known) drawn.current = { src, way: known };
  const from = known ?? (drawn.current?.src === src ? drawn.current?.way : undefined);
  return { from, ready: !!from && (armed === src || logoGate.isSeen(src as string)), failed: !src || broken === src, finish };
}
