import { describe, expect, it } from "vitest";
import { bufferConfig, LEAN_BACK_BUFFER_S, LEAN_BUFFER_BYTES, LEAN_BUFFER_S } from "./engines/hls";

describe("bufferConfig", () => {
  it("leaves the TV's numbers as they were", () => {
    expect(bufferConfig({})).toEqual({});
    expect(bufferConfig({ bufferSeconds: 30 })).toEqual({ maxBufferLength: 30, maxMaxBufferLength: 60 });
    expect(bufferConfig({ bufferSeconds: 30, liveBehindSeconds: 120 })).toEqual({ maxBufferLength: 30, maxMaxBufferLength: 60, backBufferLength: 900 });
  });

  it("keeps a lean device to about half a minute ahead and ten seconds behind", () => {
    expect(bufferConfig({ lean: true })).toEqual({ maxBufferLength: LEAN_BUFFER_S, maxMaxBufferLength: LEAN_BUFFER_S, maxBufferSize: LEAN_BUFFER_BYTES, backBufferLength: LEAN_BACK_BUFFER_S });
    // hls.js obeys maxMaxBufferLength, so it is never above the ahead length (it was twice as much: 78 s on the tablet)
    const c = bufferConfig({ lean: true, bufferSeconds: 60 });
    expect(c.maxBufferLength).toBe(LEAN_BUFFER_S);
    expect(c.maxMaxBufferLength).toBe(LEAN_BUFFER_S);
  });

  it("honours a smaller buffer chosen in Settings, and a preview's ten seconds", () => {
    expect(bufferConfig({ lean: true, bufferSeconds: 10 })).toMatchObject({ maxBufferLength: 10, maxMaxBufferLength: 10 });
  });

  it("timeshift still keeps the played picture", () => {
    expect(bufferConfig({ lean: true, liveBehindSeconds: 60 }).backBufferLength).toBe(900);
  });
});
