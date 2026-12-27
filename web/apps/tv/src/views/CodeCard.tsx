import { useEffect, useState } from "preact/hooks";
import { Qr } from "@skmate/ui";
import { Ticks } from "./Spinner";
import skMark from "../assets/skmate-sk.png";

/** 9:41: what is left of a code's life, whole seconds. */
export function lifeText(secondsLeft: number): string {
  const s = Math.max(0, Math.floor(secondsLeft));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

/** The time a code has left, counted down once a second (one short line of text: nothing for a TV to work at). */
function Countdown({ until }: { until: number }) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => { const id = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(id); }, [until]);
  return <div class="code-life" aria-hidden="true">{lifeText(until - now / 1000)}</div>;
}

/**
 * What another device needs to reach this one (LocalSyncScreen.kt HostingCard). With a QR: one white plate holding the
 * QR (the sk mark in its middle) and, under it on the same plate, the code in large digits and the time it has left;
 * then one line on what to do, nothing else. Without a QR (the sync of two TVs): the code in large accent digits, its
 * time and the hint. The plate takes the focus, so the remote's Back reaches the window. A new code comes by itself.
 * No digits where nothing takes them: the backup of a phone is only for the QR.
 */
export function CodeCard(p: { qr?: string; code: string; address?: string; hint?: string; until?: number; big?: boolean; loading?: boolean; /** While loading: no place for digits, as none will come. */ bare?: boolean }) {
  // A new code on its way: the same size, so nothing jumps when it comes, but a dark plate with a spinner and words. On a
  // white one with a pale square it read as a QR that had not been drawn (#5407).
  if (p.loading) {
    const px = p.big ? 340 : 220;
    return (
      <div class="code-card with-qr waiting">
        <div class="code-qr" tabIndex={0} data-focus="link-code">
          <div class="code-qr-wait" style={{ width: `${px}px`, height: `${px}px` }}>
            <div class="code-qr-spin"><Ticks /></div>
            {p.hint ? <div class="code-qr-say">{p.hint}</div> : null}
          </div>
          {p.bare ? null : <div class="code-digits">––––––</div>}
          <div class="code-life">&nbsp;</div>
        </div>
        <div class="code-hint">&nbsp;</div>
      </div>
    );
  }
  const life = p.until ? <Countdown key={p.code} until={p.until} /> : null;
  const digits = p.code ? <div class="code-digits" aria-label={p.code.split("").join(" ")}>{p.code}</div> : null;
  return (
    <div class={`code-card${p.qr ? " with-qr" : ""}`}>
      {p.qr ? (
        <div class="code-qr" tabIndex={0} data-focus="link-code">
          <Qr text={p.qr} size={p.big ? 340 : 220} logo={skMark} fallback={<div class="code-qr-text">{(p.qr.split("?")[0] ?? "").replace(/^https?:\/\/|\/$/g, "")}</div>} />
          {digits}
          {life}
        </div>
      ) : (
        <>{digits}{life}</>
      )}
      {p.address ? <div class="code-addr">{p.address}</div> : null}
      {p.hint ? <div class="code-hint">{p.hint}</div> : null}
    </div>
  );
}
