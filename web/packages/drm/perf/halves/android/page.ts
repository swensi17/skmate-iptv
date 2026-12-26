import { mount, type DrmApp } from "../app";
import { makeAndroidHost, type AndroidHost } from "./host";

/**
 * The page inside the Android app. It speaks to nobody but the port the app hands it once, on the page's own load; the
 * remote comes through the same port, so the page needs no focus.
 */
let app: DrmApp | null = null;
let link: AndroidHost | null = null;

function connect(port: MessagePort): void {
  const send = (text: string): void => port.postMessage(text);
  const fail = (e: unknown): void => { if (app) app.stop(); app = null; send(JSON.stringify({ t: "failed", message: String(e) })); };
  const made = makeAndroidHost(send, {
    key: (k, down, repeat) => { if (app) app.key(k, down, repeat); },
    suspend: (on) => { if (app) app.suspend(on); },
    hello: () => { if (app) app.stop(); app = mount(document.body, made.host, false); },
  });
  link = made;
  port.onmessage = (e) => { try { made.take(String(e.data)); } catch (x) { fail(x); } };
  window.onerror = (m) => { fail(m); };
}

window.addEventListener("message", (e) => {
  if (link || e.data !== "skmate-drm" || !e.ports || !e.ports[0]) return;
  connect(e.ports[0]);
});
