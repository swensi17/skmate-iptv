import { expect, it } from "vitest";
import { newKey } from "./pairCrypto";
import { copyLink, openCopy, sealCopy, TooBig } from "./phoneCopy";
import type { RelayCode } from "./phoneRelay";

const code = (): RelayCode => ({ code: "123456", secret: "s/=", until: 0, key: newKey(), way: "1" });

it("a backup goes sealed, short or long, and opens only with its own key", async () => {
  for (const text of ['{"a":"Первый"}', `{"a":"${Array.from({ length: 30_000 }, (_, i) => `Канал ${i}`).join(",")}"}`]) {
    const c = code(), p = await sealCopy(c, text);
    expect(p.kind).toBe("backup");
    expect(p.text!.startsWith("{") && p.text!.length < 200_000 && !/Первый|Канал/.test(p.text!)).toBe(true); // what the service asks for, and nothing to read in it
    expect(await openCopy(c, p)).toBe(text);
    expect(await openCopy({ ...c, key: newKey() }, p)).toBeNull();
    expect(await openCopy({ ...c, code: "654321" }, p)).toBeNull();
  }
});
it("a plain backup sent by someone who guessed the code is not taken", async () => {
  expect(await openCopy(code(), { kind: "backup", text: '{"app":"skmate-web","version":1,"items":{"a":"b"}}' })).toBeNull();
});
it("one too large is said so", async () => {
  await expect(sealCopy(code(), Array.from({ length: 60_000 }, () => Math.random().toString(36)).join(""))).rejects.toBeInstanceOf(TooBig);
});
it("the key and the secret stay behind the #, which no server gets", () => {
  const c = code();
  for (const way of ["save", "load"] as const) expect(copyLink(c, way).split("#")[0]).not.toMatch(new RegExp(`${c.key}|s/=|s%2F`));
});
