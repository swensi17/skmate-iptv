import { createElement, render, type Component, type ComponentChildren, type VNode } from "preact";

/*
 * createPortal of preact/compat (Preact 10), without importing compat (see memo.ts): the same fake parent node, so the
 * dialogs land in the container itself, no wrapper element, and keep the contexts of where they are written. The
 * double-underscore names are Preact 10's internal fields (_vnode, _parent, _children, _mask), as compat uses them;
 * portal.test.ts holds them to the installed Preact.
 */

interface Internal { __v: { __m?: unknown; __: Internal["__v"] | null } | null }
type Fake = { nodeType: 1; parentNode: Element; childNodes: Node[]; __k: { __m: unknown }; contains: () => boolean; namespaceURI: string | null;
  insertBefore(c: Node, b: Node | null): void; removeChild(c: Node): void };
type PortalThis = Component & Internal & { temp: Fake | null; host: Element | null };

function ContextProvider(this: Component, p: { context: object; children?: ComponentChildren }) {
  this.getChildContext = () => p.context;
  return p.children;
}

function Portal(this: PortalThis, p: { vnode: ComponentChildren; container: Element }) {
  const self = this;
  const container = p.container;
  self.componentWillUnmount = () => {
    render(null, self.temp as unknown as Element);
    self.temp = null;
    self.host = null;
  };
  if (self.host && self.host !== container) self.componentWillUnmount();
  if (!self.temp) {
    let root = self.__v;
    while (root !== null && !root.__m && root.__ !== null) root = root.__;
    self.host = container;
    self.temp = {
      nodeType: 1, parentNode: container, childNodes: [], __k: { __m: root?.__m }, contains: () => true, namespaceURI: container.namespaceURI,
      insertBefore(child, before) { this.childNodes.push(child); (self.host as Element).insertBefore(child, before); },
      removeChild(child) { this.childNodes.splice(this.childNodes.indexOf(child) >>> 1, 1); (self.host as Element).removeChild(child); },
    };
  }
  render(createElement(ContextProvider, { context: self.context }, p.vnode), self.temp as unknown as Element);
  return null;
}

/** Draws [vnode] into [container] (a dialog over everything), keeping the contexts of the place it is written. */
export function createPortal(vnode: ComponentChildren, container: Element): VNode {
  return createElement(Portal as never, { vnode, container }) as unknown as VNode;
}
