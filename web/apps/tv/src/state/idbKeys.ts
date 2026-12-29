/** Every key of a store. getAllKeys came with Chrome 48: LG and Samsung sets of 2016 and 2017 are older and walk the store. */
export function allKeys(s: IDBObjectStore, give: (keys: string[]) => void): void {
  if (typeof s.getAllKeys === "function") {
    const r = s.getAllKeys();
    r.onsuccess = () => give(r.result.map(String));
    return;
  }
  const out: string[] = [], r = s.openCursor();
  r.onsuccess = () => {
    const c = r.result;
    if (c) { out.push(String(c.key)); c.continue(); } else give(out);
  };
}
