import { useEffect, useState } from "preact/hooks";

/** With the circle switched off (Settings › Loading circle) an opening longer than this shows it after all: a black screen
 *  with nothing on it looked like a hang. */
export const LONG_LOADING_MS = 4_000;

/** Whether the loading circle is on screen: at once while [always], else only once [what] has been [loading] for long. */
export function useLongLoading(loading: boolean, what: string, always: boolean): boolean {
  const [long, setLong] = useState<string | null>(null);
  useEffect(() => {
    setLong(null);
    if (!loading || always) return;
    const id = setTimeout(() => setLong(what), LONG_LOADING_MS);
    return () => clearTimeout(id);
  }, [loading, what, always]);
  return loading && (always || long === what);
}
