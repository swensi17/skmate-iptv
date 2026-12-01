import { Qr } from "@skmate/ui";

/**
 * What another device needs to reach this one (LocalSyncScreen.kt HostingCard): the QR on a white rounded plate and,
 * right under it, the code itself in large accent digits, then the address and one line on what to do. One look for
 * the playlist from a phone and for the sync of two TVs.
 */
export function CodeCard(p: { qr?: string; code: string; address?: string; hint?: string }) {
  return (
    <div class="code-card">
      {p.qr ? <div class="code-qr"><Qr text={p.qr} size={252} /></div> : null}
      <div class="code-digits" aria-label={p.code.split("").join(" ")}>{p.code}</div>
      {p.address ? <div class="code-addr">{p.address}</div> : null}
      {p.hint ? <div class="code-hint">{p.hint}</div> : null}
    </div>
  );
}
