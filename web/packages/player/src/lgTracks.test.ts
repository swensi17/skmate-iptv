import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { LG_SUBTITLE_BASE, lgSubtitles, LgSubtitles, lgTracks } from "./lgTracks";

const INFO = JSON.stringify({ sourceInfo: { numPrograms: 1, container: "mkv", programInfo: [{ numAudioTracks: 2, numSubtitleTracks: 2, subtitleTrackInfo: [{ language: "ru", type: "text" }, { language: "(null)", type: "text" }] }], mediaId: "_B" } });

describe("the subtitles inside a stream on LG (#5170)", () => {
  let calls: Array<{ uri: string; params: Record<string, unknown>; b: { onservicecallback: ((s: string) => void) | null } }> = [];
  class Bridge {
    onservicecallback: ((s: string) => void) | null = null;
    call(uri: string, params: string) { calls.push({ uri: uri.replace("luna://com.webos.media/", ""), params: JSON.parse(params) as Record<string, unknown>, b: this }); }
    cancel() { calls.push({ uri: "cancel", params: {}, b: this }); }
  }
  beforeEach(() => { vi.useFakeTimers(); calls = []; });
  afterEach(() => { vi.useRealTimers(); });
  const element = (texts: unknown[] = []) => ({ mediaId: "_A", textTracks: texts }) as unknown as HTMLVideoElement & { mediaId: string };

  it("asks the pipeline of this stream, not the one before it, and tells its tracks", () => {
    const video = element();
    const tv = new LgSubtitles(video, Bridge);
    const src = lgTracks(video, tv);
    const changed = vi.fn();
    src.watch(changed);
    vi.advanceTimersByTime(1000);
    expect(calls).toEqual([]);
    video.mediaId = "_B";
    vi.advanceTimersByTime(300);
    expect(calls.map((c) => [c.uri, c.params])).toEqual([["subscribe", { mediaId: "_B", subscribe: true }]]);
    calls[0]?.b.onservicecallback?.('{"returnValue":true}');
    expect(changed).not.toHaveBeenCalled();
    calls[0]?.b.onservicecallback?.(INFO);
    expect(changed).toHaveBeenCalledTimes(1);
    expect(src.subtitles()).toEqual([{ id: LG_SUBTITLE_BASE, label: "", lang: "ru", selected: false }, { id: LG_SUBTITLE_BASE + 1, label: "", lang: "", selected: false }]);
  });

  it("switches them on, picks the track, and off again", () => {
    const video = element();
    const tv = new LgSubtitles(video, Bridge);
    const src = lgTracks(video, tv);
    video.mediaId = "_B";
    vi.advanceTimersByTime(300);
    calls[0]?.b.onservicecallback?.(INFO);
    calls = [];
    src.selectSubtitle(LG_SUBTITLE_BASE + 1);
    expect(calls.map((c) => c.uri)).toEqual(["setSubtitleEnable"]);
    calls[0]?.b.onservicecallback?.('{"returnValue":true}');
    expect(calls[1]?.params).toEqual({ mediaId: "_B", type: "text", index: 1 });
    expect(src.subtitles().map((s) => s.selected)).toEqual([false, true]);
    calls = [];
    src.selectSubtitle(null);
    expect(calls.map((c) => [c.uri, c.params.enable])).toEqual([["setSubtitleEnable", false]]);
    tv.stop();
    expect(src.subtitles()).toEqual([]);
  });

  it("a pipeline that kept its name is asked once the picture plays", () => {
    const tv = new LgSubtitles(element(), Bridge);
    vi.advanceTimersByTime(1000);
    tv.playing();
    tv.playing();
    expect(calls.map((c) => c.uri)).toEqual(["subscribe"]);
  });

  it("names the sound tracks the element only counts (#6017)", () => {
    const video = Object.assign(element(), { audioTracks: [{ label: "", language: "", enabled: true }, { label: "", language: "", enabled: false }] });
    const src = lgTracks(video, new LgSubtitles(video, Bridge));
    expect(src.audio().map((a) => a.lang)).toEqual(["", ""]);
    video.mediaId = "_B";
    vi.advanceTimersByTime(300);
    calls[0]?.b.onservicecallback?.(JSON.stringify({ sourceInfo: { programInfo: [{ audioTrackInfo: [{ language: "rus" }, { language: "(null)" }] }] } }));
    expect(src.audio().map((a) => [a.id, a.lang, a.selected])).toEqual([[0, "rus", true], [1, "", false]]);
  });

  it("keeps quiet where the TV has no such service, where the element names its own, and on a broken answer", () => {
    const video = element([{ kind: "subtitles", label: "Own", language: "en", mode: "disabled" }]);
    const tv = new LgSubtitles(video, null);
    expect(lgTracks(video, tv).subtitles()).toEqual([{ id: 0, label: "Own", lang: "en", selected: false }]);
    vi.advanceTimersByTime(60_000);
    expect(calls).toEqual([]);
    expect(lgSubtitles("not json")).toBeNull();
    expect(lgSubtitles('{"sourceInfo":{}}')).toEqual([]);
  });
});
