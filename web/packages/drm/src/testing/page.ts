/* The little of a page the design touches, for tests run without a browser. */
type Fn = (e: unknown) => void;
export class FakeElement {
  children: FakeElement[] = [];
  parentNode: FakeElement | null = null;
  style: Record<string, string> = {};
  className = "";
  type = ""; value = "";
  focus() { /* no focus here */ }
  blur() { /* no focus here */ }
  own = "";
  onclick: Fn | null = null;
  clientHeight = 1080; clientWidth = 1920; offsetWidth = 0;
  get offsetHeight() { return this.className.includes("d-safe") || this.style.display === "none" ? 0 : 50; }
  private heard: Record<string, Fn[]> = {};
  constructor(readonly tag: string) {}
  get classList() {
    const all = () => this.className.split(" ").filter(Boolean);
    return {
      add: (c: string) => { if (!all().includes(c)) this.className = all().concat(c).join(" "); },
      remove: (c: string) => { this.className = all().filter((x) => x !== c).join(" "); },
      contains: (c: string) => all().includes(c),
    };
  }
  appendChild(c: FakeElement) { c.parentNode = this; this.children.push(c); return c; }
  removeChild(c: FakeElement) { this.children = this.children.filter((x) => x !== c); c.parentNode = null; return c; }
  setAttribute() { /* not read */ }
  contains() { return true; }
  getBoundingClientRect() { return { top: 0, left: 0 }; }
  addEventListener(e: string, f: Fn) { (this.heard[e] = this.heard[e] || []).push(f); }
  removeEventListener(e: string, f: Fn) { this.heard[e] = (this.heard[e] || []).filter((x) => x !== f); }
  fire(e: string, x: unknown) { (this.heard[e] || []).slice().forEach((f) => f(x)); }
  heardBy(e: string) { return (this.heard[e] || []).length; }
  get textContent(): string { return this.own + this.children.map((c) => c.textContent).join(""); }
  set textContent(v: string) { this.children = []; this.own = v; }
  set innerHTML(_: string) { this.children = []; this.own = ""; }
  /** Every seen element with the class [c]. */
  all(c: string): FakeElement[] {
    if (this.style.display === "none" || this.style.visibility === "hidden") return [];
    const mine = this.className.split(" ").includes(c) ? [this as FakeElement] : [];
    return mine.concat(...this.children.map((x) => x.all(c)));
  }
}
export function fakePage() {
  const head = new FakeElement("head"), body = new FakeElement("body"), win = new FakeElement("window");
  const doc = {
    head, body, hidden: false,
    createElement: (t: string) => new FakeElement(t),
    createTextNode: (s: string) => { const n = new FakeElement("#text"); n.own = s; return n; },
  };
  return { head, body, win, doc };
}
