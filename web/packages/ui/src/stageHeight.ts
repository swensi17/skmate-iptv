import { useEffect, useState } from "preact/hooks";
import { stageHeight, watchStageHeight } from "./stage";

/** Preact hook: the height of the stage; the component is drawn again when the window changes it. */
export function useStageHeight(): number {
  const [h, setH] = useState(stageHeight);
  useEffect(() => {
    setH(stageHeight()); // it may have changed between the first draw and this effect
    return watchStageHeight(setH);
  }, []);
  return h;
}
