import { logoGate } from "@skmate/ui";
import { useEffect, useRef, useState } from "preact/hooks";

/**
 * A picture of a list that waits its turn: it starts loading once the list has stood still, a few at a time (logoGate).
 * A picture seen before is [ready] at once. [patient]: a large one (a poster) that is slow to come is left loading; a
 * logo whose server stays silent counts as [failed].
 */
export function useGatedImage(src: string | undefined, patient = false): { ready: boolean; failed: boolean; finish: (ok: boolean) => void } {
  const [broken, setBroken] = useState<string | null>(null);
  const [armed, setArmed] = useState<string | null>(null);
  /** The picture this one is loading now: only its own place among the loads is given back. */
  const loading = useRef<string | null>(null);
  useEffect(() => {
    if (!src) return;
    const cancel = logoGate.request(src, () => { loading.current = src; setArmed(src); }, () => {
      if (loading.current !== src) return;
      loading.current = null;
      if (!patient) setBroken(src);
    });
    return () => { cancel(); if (loading.current === src) { loading.current = null; logoGate.done(src, false); } };
  }, [src]);
  const finish = (ok: boolean) => {
    if (!src) return;
    if (loading.current === src) loading.current = null;
    logoGate.done(src, ok);
    if (!ok) setBroken(src);
  };
  return { ready: !!src && (armed === src || logoGate.isSeen(src)), failed: !src || broken === src, finish };
}
