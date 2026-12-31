import { afterEach, expect, it, vi } from "vitest";

afterEach(() => { vi.doUnmock("./en"); vi.resetModules(); });
/** The app as the ordinary build makes it (vite.config.ts puts en.web.ts in the place of the English table), then what its request for English meets. */
const web = async (answer: () => void) => {
  vi.resetModules();
  vi.doMock("./en", () => vi.importActual("./en.web"));
  const app = await import("./index");
  answer();
  vi.resetModules();
  return app;
};

it("English is fetched when chosen, and its words are shown", async () => {
  const { loadLanguage, t } = await web(() => vi.doUnmock("./en"));
  expect(t("playerRetry")).toBe("Повторить");
  expect(await loadLanguage("en")).toBe(true);
  expect(t("playerRetry")).toBe("Try again");
});

it("a language that did not come leaves words on the screen, not empty places", async () => {
  const { loadLanguage, t } = await web(() => vi.doMock("./en", () => { throw new Error("404"); }));
  await loadLanguage("en");
  expect(t("playerRetry")).toBe("Повторить");
});
