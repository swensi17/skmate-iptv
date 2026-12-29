/*
 * A mouse button is down (or the OK of a pointer remote). The focus it gives must not scroll the page: what was pressed
 * would slide away from under the pointer, and the release would click something else or nothing.
 */
let down = false;
if (typeof window !== "undefined") {
  window.addEventListener("mousedown", () => { down = true; }, true);
  window.addEventListener("mouseup", () => { down = false; }, true);
  window.addEventListener("keydown", () => { down = false; }, true); // released outside the window
}
export const pressed = (): boolean => down;
