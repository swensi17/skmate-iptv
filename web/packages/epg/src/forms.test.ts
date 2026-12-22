import { expect, it } from "vitest";
import { readGuide } from "./stream";
import { XmltvScanner } from "./xmltv";

const read = (xml: string, piece = 1e9) => {
  const ch: string[] = [], pr: string[] = [];
  const s = new XmltvScanner({ onChannel: (c) => ch.push(`${c.id}:${c.names.join()}`), onProgramme: (id, p) => pr.push(`${id}:${p.title}`) });
  for (let i = 0; i < xml.length; i += piece) s.feed(xml.slice(i, i + piece));
  return { ch, pr };
};

it("reads single quotes and channels that close themselves", () => {
  const xml = `<tv><channel id="1"/><channel id='2'><display-name>B</display-name></channel><channel id="3" />
    <programme start='20261222100000 +0000' stop='20261222110000 +0000' channel='2'><title>T</title></programme></tv>`;
  for (const n of [1e9, 7, 1]) expect(read(xml, n)).toEqual({ ch: ["1:", "2:B", "3:"], pr: ["2:T"] });
});

it("reads a guide in windows-1251", async () => {
  const text = '<?xml version="1.0" encoding="windows-1251"?><tv><channel id="1"><display-name>Первый</display-name></channel></tv>';
  const bytes = Uint8Array.from(Array.from(text), (c) => { const n = c.charCodeAt(0); return n < 128 ? n : n - 0x410 + 0xc0; });
  let out = "";
  await readGuide(new Response(bytes), (t) => { out += t; });
  expect(out).toBe(text);
});

it("reads everything else as UTF-8", async () => {
  for (const head of ["", '<?xml version="1.0" encoding="UTF-8"?>', '<?xml version="1.0" encoding="no-such"?>']) {
    let out = "";
    await readGuide(new Response(new TextEncoder().encode(`${head}<tv>Ёж</tv>`)), (t) => { out += t; });
    expect(out).toBe(`${head}<tv>Ёж</tv>`);
  }
});
