import { useEffect, useRef, useState } from "preact/hooks";
import { note } from "../state/journal";
import { Guard } from "../views/Guard";
import { lazyView } from "../views/lazyView";
import { loadDrmView } from "../views/screens";
import type { DrmViewProps } from "./DrmView";
import { BOOT_SAFE_MS, drmBoot } from "./store";

/** The design's code is fetched only here, once the design is chosen. */
const DrmView = lazyView<DrmViewProps>(() => loadDrmView());
/** Not on the screen by then: the ordinary design comes back. */
const READY_MS = 12_000;

/** Opens the DRM design, and hands back to the ordinary one ([act.failed]) when it cannot be shown. */
export function DrmGate(p: DrmViewProps) {
  const [may] = useState(() => drmBoot.begin());
  const ready = useRef(false);
  const over = useRef(false);
  const failed = (message: string): void => {
    if (over.current) return;
    over.current = true;
    note("drm", message);
    drmBoot.stood();
    p.act.failed(message);
  };
  useEffect(() => {
    if (!may) { failed("two starts in a row were cut off"); return; }
    const late = setTimeout(() => { if (!ready.current) failed("not on the screen in time"); }, READY_MS);
    const safe = setTimeout(drmBoot.stood, BOOT_SAFE_MS);
    // Left by the viewer's own choice: not a start that was cut off.
    const gone = (): void => { if (document.visibilityState === "hidden") drmBoot.stood(); };
    window.addEventListener("pagehide", drmBoot.stood);
    document.addEventListener("visibilitychange", gone);
    return () => { clearTimeout(late); clearTimeout(safe); drmBoot.stood(); window.removeEventListener("pagehide", drmBoot.stood); document.removeEventListener("visibilitychange", gone); };
  }, []);
  if (!may) return null;
  return <Guard area="drm" onFail={failed}><DrmView {...p} act={{ ...p.act, ready: () => { ready.current = true; p.act.ready(); }, failed }} /></Guard>;
}
