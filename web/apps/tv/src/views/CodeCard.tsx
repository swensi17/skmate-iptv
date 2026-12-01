import { Qr } from "@skmate/ui";
import skMark from "../assets/skmate-sk.png";

/**
 * What another device needs to reach this one (LocalSyncScreen.kt HostingCard). With a QR: one white plate holding the
 * QR (the sk mark in its middle) and, under it on the same plate, the code in large digits and a thin line that drains
 * while the code lives; then one line on what to do, nothing else. Without a QR (the sync of two TVs): the code in
 * large accent digits, the line and the hint. The plate takes the focus, so the remote's Back reaches the window.
 */
export function CodeCard(p: { qr?: string; code: string; address?: string; hint?: string; until?: number; big?: boolean }) {
  // How long the code still lives, as a thin line that drains (no words): a new code takes its place by itself.
  const left = p.until ? Math.max(0, p.until - Date.now() / 1000) : 0;
  const life = left > 0 ? <div class="code-life" aria-hidden="true"><i key={p.code} style={{ animationDuration: `${Math.round(left)}s` }} /></div> : null;
  const digits = <div class="code-digits" aria-label={p.code.split("").join(" ")}>{p.code}</div>;
  return (
    <div class={`code-card${p.qr ? " with-qr" : ""}`}>
      {p.qr ? (
        <div class="code-qr" tabIndex={0} data-focus="link-code">
          <Qr text={p.qr} size={p.big ? 340 : 220} logo={skMark} />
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
