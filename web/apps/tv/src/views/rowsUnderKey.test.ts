import { h, render } from "preact";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { testDocument, type TestNode } from "../testDom";

// The state of a row that appeared under a held ▲ ▼ (ui/runGate.ts). The hooks of the ui package have a preact of their own here.
vi.mock("@skmate/ui", async (original) => ({ ...(await original<typeof import("@skmate/ui")>()), useSettled: () => false, Presence: () => null }));

const channel = { id: "a", name: "Channel", url: "http://x.example/a", logo: "http://x.example/a.png", catchupDays: 7 };
const text = (n: TestNode): string => n.data + n.childNodes.map(text).join("");

describe("a row that comes into view under a held arrow", () => {
  let root: TestNode;
  beforeEach(() => {
    vi.stubGlobal("document", testDocument());
    vi.stubGlobal("window", globalThis);
    vi.stubGlobal("localStorage", { getItem: () => null, setItem: () => undefined, removeItem: () => undefined, key: () => null, length: 0 });
    root = (document as unknown as { createElement: (n: string) => TestNode }).createElement("div");
  });
  afterEach(() => { render(null, root as unknown as Element); vi.unstubAllGlobals(); });

  it("says what is on at once, only the logo waits", async () => {
    const { ChannelRow } = await import("./ChannelRow");
    const { GuideContext } = await import("../state/GuideContext");
    const programme = { start: 0, stop: 7200000, title: "Evening news" };
    const data = { nowNext: () => ({ now: programme, next: null, progress: 0.5 }) };
    const row = h(ChannelRow as never, { variant: "live", channel, index: 3, favorite: false, onOpen() {}, onFav() {} } as never);
    render(h(GuideContext.Provider, { value: { data, now: 3600000 } as never, children: row }), root as unknown as Element);
    expect(text(root)).toContain("Channel");
    expect(text(root)).toContain("Evening news");
  });
});
