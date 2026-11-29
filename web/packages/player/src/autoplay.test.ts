import { describe, expect, it, vi } from "vitest";
import { playWithSound } from "./autoplay";

// No DOM here: a window that only carries events is enough.
const g = globalThis as unknown as { window?: EventTarget };
g.window ??= new EventTarget();
const press = () => g.window!.dispatchEvent(new Event("keydown"));

const fake = (refuse: boolean) => {
  const v = { muted: false, paused: true, dataset: {} as Record<string, string>, calls: 0,
    play: vi.fn(function (this: { muted: boolean; calls: number }) { v.calls++; return refuse && !v.muted ? Promise.reject(Object.assign(new Error("x"), { name: "NotAllowedError" })) : Promise.resolve(); }) };
  return v;
};

describe("starting with sound", () => {
  it("plays as asked when allowed", async () => {
    const v = fake(false); playWithSound(v as unknown as HTMLVideoElement); await Promise.resolve(); await Promise.resolve();
    expect(v.muted).toBe(false); expect(v.calls).toBe(1);
  });
  it("refused: plays muted, the next key gives the sound back", async () => {
    const v = fake(true); playWithSound(v as unknown as HTMLVideoElement);
    await new Promise((r) => setTimeout(r, 0));
    expect(v.muted).toBe(true); expect(v.calls).toBe(2);
    press();
    expect(v.muted).toBe(false);
  });
  it("a picture muted on purpose stays muted", async () => {
    const v = fake(true); v.muted = true; playWithSound(v as unknown as HTMLVideoElement);
    await new Promise((r) => setTimeout(r, 0));
    press();
    expect(v.muted).toBe(true);
  });
});
