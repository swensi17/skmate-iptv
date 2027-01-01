import { useEffect, useRef, useState } from "preact/hooks";
import { Marquee, Title } from "./ChannelRow";

/**
 * A film's name under its poster, a programme's in a list: cut with "…" at rest, it runs sideways while its card is chosen or under the mouse.
 * The name listens for itself, so nothing but this line is drawn again, and one that fits never moves.
 */
export function RunName(p: { class: string; text: string }) {
  const box = useRef<HTMLSpanElement>(null);
  const [tall, setTall] = useState<number | null>(null);
  useEffect(() => {
    const el = box.current, card = el?.closest<HTMLElement>("button");
    if (!el || !card) return;
    const on = () => { const line = el.firstElementChild as HTMLElement | null; if (line && (line.scrollWidth > line.clientWidth + 1 || line.scrollHeight > line.clientHeight + 2)) setTall((h) => h ?? line.offsetHeight); };
    const off = () => { if (document.activeElement !== card) setTall(null); };
    const out = () => setTall(null);
    if (document.activeElement === card) on();
    card.addEventListener("focus", on);
    card.addEventListener("blur", out);
    card.addEventListener("mouseenter", on);
    card.addEventListener("mouseleave", off);
    return () => { card.removeEventListener("focus", on); card.removeEventListener("blur", out); card.removeEventListener("mouseenter", on); card.removeEventListener("mouseleave", off); };
  }, [p.text]);
  return (
    <span class="run-name" ref={box} style={tall === null ? undefined : { minHeight: `${tall}px` }}>
      {tall === null ? <span class={p.class}><Title text={p.text} /></span> : <Marquee class={`${p.class} run-one`} text={p.text} on />}
    </span>
  );
}
