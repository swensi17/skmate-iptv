import { expect, it } from "vitest";
import { ItemPrefsStore } from "./memory";

it("resetting the zoom keeps a channel's sound track remembered by its name", () => {
  const kept = new Map<string, string>();
  const store = new ItemPrefsStore(() => ({ getItem: (k) => kept.get(k) ?? null, setItem: (k, v) => { kept.set(k, v); } }));
  store.rememberAudio("ch", "", "Track 2");
  store.rememberZoom("ch", "crop");
  store.rememberZoom("other", "crop");
  store.clearZoom();
  expect(store.get("ch")?.audioName).toBe("Track 2");
  expect(store.get("ch")?.zoom).toBeUndefined();
  expect(store.get("other")).toBeNull();
});
