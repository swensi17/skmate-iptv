import { describe, expect, it } from "vitest";
import { installIntlStub } from "./intlStub";

type Fake = { Intl?: { DateTimeFormat: new (l?: string, o?: object) => { format(d: number): string }; PluralRules?: unknown } };

describe("the Intl stand-in", () => {
  it("leaves a real Intl alone", () => {
    expect(installIntlStub({ Intl: {} })).toBe(false);
  });

  it("formats a date where there is none, and claims no plural rules", () => {
    const root: Fake = {};
    expect(installIntlStub(root)).toBe(true);
    const f = new root.Intl!.DateTimeFormat("en", { weekday: "short", day: "numeric", month: "short" });
    expect(f.format(new Date(2026, 10, 30).getTime())).toBe("Mon 30 Nov");
    expect(root.Intl!.PluralRules).toBeUndefined();
  });

  it("speaks Russian when asked in Russian", () => {
    const root: Fake = {};
    installIntlStub(root);
    const d = new Date(2026, 11, 3).getTime();
    expect(new root.Intl!.DateTimeFormat("ru", { weekday: "short", day: "numeric", month: "short" }).format(d)).toBe("Чт, 3 дек.");
    expect(new root.Intl!.DateTimeFormat("ru-RU", { weekday: "long" }).format(d)).toBe("Четверг");
    expect(new root.Intl!.DateTimeFormat("en", { weekday: "short", day: "numeric", month: "short" }).format(d)).toBe("Thu 3 Dec");
  });
});
