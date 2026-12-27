/** The little of a DOM that Preact needs to draw: enough to test what stands where, without a browser. */
export class TestNode {
  parentNode: TestNode | null = null;
  childNodes: TestNode[] = [];
  attributes: unknown[] = [];
  style: Record<string, string> = {};
  data = "";
  id = "";
  namespaceURI = "x";
  ownerDocument: unknown = null;
  constructor(public nodeType: number, public localName: string) {}
  get nodeName(): string { return this.localName; }
  get firstChild(): TestNode | null { return this.childNodes[0] ?? null; }
  get nextSibling(): TestNode | null { const all = this.parentNode?.childNodes; return all?.[all.indexOf(this) + 1] ?? null; }
  insertBefore(c: TestNode, before: TestNode | null): TestNode {
    c.parentNode?.removeChild(c);
    if (before) {
      const i = this.childNodes.indexOf(before);
      if (i < 0) throw new Error("NotFoundError");
      this.childNodes.splice(i, 0, c);
    } else this.childNodes.push(c);
    c.parentNode = this;
    return c;
  }
  appendChild(c: TestNode): TestNode { return this.insertBefore(c, null); }
  removeChild(c: TestNode): void { const i = this.childNodes.indexOf(c); if (i < 0) throw new Error("NotFoundError"); this.childNodes.splice(i, 1); c.parentNode = null; }
  remove(): void { this.parentNode?.removeChild(this); }
  contains(c: TestNode | null): boolean { for (let n = c; n; n = n.parentNode) if (n === this) return true; return false; }
  setAttribute(): void { /* not looked at */ }
  removeAttribute(): void { /* not looked at */ }
  addEventListener(): void { /* no events here */ }
  removeEventListener(): void { /* no events here */ }
}

export function testDocument(): { createElement: (n: string) => TestNode } {
  const make = (type: number, name: string) => { const n = new TestNode(type, name); n.ownerDocument = doc; return n; };
  const doc = {
    createElement: (n: string) => make(1, n),
    createElementNS: (_: string, n: string) => make(1, n),
    createTextNode: (d: string) => { const n = make(3, "#text"); n.data = d; return n; },
  };
  return doc;
}
