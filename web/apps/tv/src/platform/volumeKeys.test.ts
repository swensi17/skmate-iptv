import { describe, expect, it } from "vitest";
import { isVolumeKey } from "./volumeKeys";

describe("volume keys", () => {
  it("knows the remote's volume and mute keys", () => {
    expect(isVolumeKey({ key: "AudioVolumeUp" })).toBe(true);
    expect(isVolumeKey({ key: "Unidentified", keyCode: 449 })).toBe(true);
    expect(isVolumeKey({ key: "ArrowUp", keyCode: 38 })).toBe(false);
  });
});
