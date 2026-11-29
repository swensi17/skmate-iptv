/*
 * Starting a picture with its sound. A page in a frame (Media Station X on LG and Samsung opens us in one) or a
 * browser without a press yet may refuse to play with sound: the picture then stayed black (no "playing") or, on
 * some, played silent for good. Here a refused start plays muted at once, and the first key or touch after it
 * (that counts as the viewer's gesture) gives the sound back. A picture muted on purpose (the preview) is left alone.
 */
const AUTO = "skmateAutoMuted";

function unmuteOnGesture(video: HTMLVideoElement): void {
  if (typeof window === "undefined") return;
  const give = () => {
    window.removeEventListener("keydown", give, true);
    window.removeEventListener("pointerdown", give, true);
    if (video.dataset[AUTO] !== "1") return;
    delete video.dataset[AUTO];
    video.muted = false;
    if (video.paused) void video.play().catch(() => undefined);
  };
  window.addEventListener("keydown", give, true);
  window.addEventListener("pointerdown", give, true);
}

/** play(), and if the browser refuses it for want of a gesture, play muted until the next key or touch. */
export function playWithSound(video: HTMLVideoElement): void {
  let p: Promise<void> | undefined;
  try { p = video.play(); } catch { return; }
  if (!p) return;
  p.catch((e: unknown) => {
    const name = (e as { name?: string } | null)?.name;
    if (name !== "NotAllowedError" || video.muted) return;
    video.muted = true;
    video.dataset[AUTO] = "1";
    void video.play().catch(() => undefined);
    unmuteOnGesture(video);
  });
}
