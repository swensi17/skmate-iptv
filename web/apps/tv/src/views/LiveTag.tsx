/** The one LIVE tag of what is on now (Android LiveTag): a red capsule, a white dot and LIVE. [small] is the programme's 14 px. */
export function LiveTag({ small }: { small?: boolean }) {
  return <span class={`live-tag${small ? " sm" : ""}`}><i />LIVE</span>;
}
