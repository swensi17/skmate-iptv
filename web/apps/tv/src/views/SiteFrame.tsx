import { useLayoutEffect, useRef, useState } from "preact/hooks";
import { desktop } from "../state/desktop";
import type { Site } from "../state/useSite";
import "./film.css";

/** The site's player under the controls of ours: it takes no focus and no clicks, but for its advertisement's own buttons. */
export function SiteFrame(p: { site: Site; zoom?: string | undefined }) {
  const root = useRef<HTMLDivElement>(null);
  const [box, setBox] = useState({ w: 0, h: 0 });
  useLayoutEffect(() => {
    const el = root.current;
    if (!el) return;
    const measure = () => setBox({ w: el.clientWidth, h: el.clientHeight });
    measure();
    window.addEventListener("resize", measure);
    return () => window.removeEventListener("resize", measure);
  }, []);
  // A click on the advertisement takes the keys into the frame: they come back with the film.
  useLayoutEffect(() => { if (!p.site.ad) window.focus(); }, [p.site.ad]);
  // On a TV 720 lines, one decoder for everything; the picture is then only drawn larger.
  const width = Math.round((desktop() ? 1920 : 1280) / Math.max(1, window.devicePixelRatio || 1)), height = Math.round((width * 9) / 16);
  const fit = Math.min(box.w / width, box.h / height) || 0;
  return (
    <div class={`site${p.site.ad ? " ad" : ""}`} ref={root}>
      {fit > 0 ? (
        <div class="cut" style={{ width: `${width}px`, height: `${height}px`, transform: `translate(-50%, -50%) ${p.zoom ?? ""} scale(${Math.round(fit * 1000) / 1000})` }}>
        <iframe key={p.site.n} ref={p.site.frame} src={p.site.src} allow="autoplay; encrypted-media; fullscreen" referrerpolicy="strict-origin-when-cross-origin" tabIndex={-1} title=""
          style={{ width: `${width}px`, height: `${height + 2 * p.site.spare}px`, top: `${-p.site.spare}px` }} onLoad={p.site.loaded} />
        </div>
      ) : null}
    </div>
  );
}
