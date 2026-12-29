/*
 * The viewer points: a mouse, or the pointer of an LG remote. The focus goes with the pointer, and it must not scroll the
 * page: what is pointed at would slide away, and the press would open something else. Any key ends the pointing.
 */
let on = false;
if (typeof window !== "undefined") {
  const point = () => { on = true; };
  window.addEventListener("mousemove", point, true);
  window.addEventListener("mousedown", point, true);
  window.addEventListener("keydown", () => { on = false; }, true);
}
export const pointing = (): boolean => on;
