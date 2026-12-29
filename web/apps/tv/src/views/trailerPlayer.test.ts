import { expect, it } from "vitest";
import { siteUrl, talkOf } from "./clips";
import { trailerUrl } from "./TrailerPlayer";

it("the trailer stands in YouTube's own player, or in our page around it for an installed package", () => {
  expect(trailerUrl("abcdefghijk", true, "https://skmate.uz")).toMatch(/^https:\/\/www\.youtube-nocookie\.com\/embed\/abcdefghijk\?.*origin=https%3A%2F%2Fskmate\.uz$/);
  expect(trailerUrl("abcdefghijk", false, "file://")).toBe("https://skmate.uz/trailer/?v=abcdefghijk");
});

it("a site's player is told and heard in its own words, one nobody knows is only shown", () => {
  const ru = "https://rutube.ru/play/embed/7d0499b8e270c492ecf91060146edfa1", talk = talkOf(ru)!;
  expect(talk.seek(60)).toEqual({ type: "player:setCurrentTime", data: { time: 60 } });
  expect(talk.hear({ type: "player:currentTime", data: { time: 5, duration: 90 } })).toEqual({ at: 5, length: 90 });
  expect(talk.hear({ type: "player:changeState", data: { state: "playing" } })).toEqual({ state: "play" });
  expect(talk.hear({ type: "player:adStart", data: {} })).toEqual({ state: "ad" });
  expect(siteUrl(ru)).toBe(ru);
  expect(talkOf("https://player.vimeo.com/video/76979871")!.hear({ event: "playProgress", data: { seconds: 2, duration: 9 } })).toEqual({ at: 2, length: 9, state: "play" });
  expect(talkOf("abcdefghijk")!.hear({ event: "infoDelivery", info: { playerState: 2, currentTime: 3 } })).toEqual({ at: 3, state: "pause" });
  expect(talkOf("https://ok.ru/videoembed/1")).toBeNull();
  expect(siteUrl("https://ok.ru/videoembed/1")).toBe("https://ok.ru/videoembed/1?autoplay=1");
});
