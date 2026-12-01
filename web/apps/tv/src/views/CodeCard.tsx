import { Qr } from "@skmate/ui";
import skMark from "../assets/skmate-sk.png";

/**
 * What another device needs to reach this one (LocalSyncScreen.kt HostingCard): the QR on a white rounded plate and,
 * right under it, the code itself in large accent digits, then the address and one line on what to do. One look for
 * the playlist from a phone and for the sync of two TVs.
 */
export function CodeCard(p: { qr?: string; code: string; address?: string; hint?: string; until?: number }) {
  // How long the code still lives, as a thin line that drains (no words): a new code takes its place by itself.
  const left = p.until ? Math.max(0, p.until - Date.now() / 1000) : 0;
  return (
    <div class="code-card">
      {p.qr ? <div class="code-qr"><Qr text={p.qr} size={220} logo={skMark} /></div> : null}
      <div class="code-digits" aria-label={p.code.split("").join(" ")}>{p.code}</div>
      {left > 0 ? <div class="code-life" aria-hidden="true"><i key={p.code} style={{ animationDuration: `${Math.round(left)}s` }} /></div> : null}
      {p.address ? <div class="code-addr">{p.address}</div> : null}
      {p.hint ? <div class="code-hint">{p.hint}</div> : null}
    </div>
  );
}
