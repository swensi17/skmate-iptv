import { render } from "preact";
import { OLD_TV } from "./platform/oldTv";
import { installIntlStub } from "./platform/intlStub";
import { installFetch, installPlainFallback, mayLackLetsEncrypt, setOnPlainHttp } from "./platform/fetchXhr";
import { installTextDecoder } from "./platform/textDecoder";
import "@skmate/ui/src/tokens.css";
import "@skmate/ui/src/ui.css";
import "./app.css";
import { App } from "./App";
import "./views/phone.css";
import { installIconMarks } from "./views/iconMarks";
import { installEdges, isCompact, fitStage, stretchStage, installHaptics, installLayout, installLegacySupport, installPointer, setHaptics } from "@skmate/ui";
import { detectPlatform, registerRemoteKeys } from "./platform";
import { installAndroidBack } from "./platform/android";
import { installWebBack } from "./platform/webBack";
import { plainAddress, takeCarried } from "./platform/msxPlain";
import { installObservers } from "./platform/observers";
import { installVideoPlane } from "./platform/videoPlane";
import { installDiag } from "./platform/diag";
import { loadLanguage } from "./i18n";
import { finishClearing } from "./state/backup";
import { keepSpare } from "./state/fetchPlaylist";
import { installPictureFallback } from "./state/tmdbVia";
import { installOtaCare } from "./state/otaCare";
import { installKeep, restoreKept } from "./state/keep";
import { watchShellStore } from "./state/room";
import { installJournal, note } from "./state/journal";
import { desktop } from "./state/desktop";
import { installSystemKeys } from "./state/windowBar";
import { installKeyHints } from "./views/Keys";
import { BAR_H, WindowBar } from "./views/WindowBar";
import { applyAll, load } from "./state/settings";
import { preloadHls } from "@skmate/player";

// First of all: an engine without Intl (webOS 1-2).
installIntlStub();
// The oldest Samsung TVs (Tizen 2.4): no fetch, no CSS variables; the heavy effects off (app.css html.old-tv).
if (OLD_TV) { installFetch(); installTextDecoder(); document.documentElement.classList.add("old-tv"); }
// A TV made before 2020 (Tizen 2.4-5.5, webOS 3-5: Chromium below 80, or none) may know none of Let's Encrypt's roots:
// our own sites over plain HTTP when HTTPS fails there. A newer TV trusts them, so it never goes down to HTTP at all
// (nobody on its network can push it there by blocking HTTPS).
if (OLD_TV || mayLackLetsEncrypt(navigator.userAgent)) {
  installPlainFallback(window, OLD_TV);
  setOnPlainHttp((host) => note("net", `https refused, plain http: ${host}`));
}
// The TV it runs on, for the few looks a set draws differently (a Samsung's video plane: views/home.css).
document.documentElement.setAttribute("data-platform", detectPlatform());
// First: old TV engines (Chromium 53-63) get `html.no-flex-gap` and a few polyfills before anything is drawn.
installLegacySupport();
installObservers();
registerRemoteKeys(detectPlatform());
installIconMarks(); // every icon in the Solar set, as on Android
installSystemKeys(); // before every other listener of keys
installLayout(window, document, OLD_TV); // data-layout / data-input on <html>; before fitStage, which stands down in the compact layout
if (desktop()) stretchStage(desktop()?.window ? () => (document.documentElement.classList.contains("win-full") ? 0 : BAR_H) : undefined);
fitStage();
installEdges(isCompact, OLD_TV ? 150 : 0); // no list or text is cut in half at its edge
installAndroidBack();
installWebBack();
installPointer();
// Phone: a light buzz under the finger on taps (Android vibrate, the iPhone switch tick); Settings › vibration turns it off.
// (read in [start]: load() writes the settings on some TVs, and a lost localStorage is only put back while it is empty)
installHaptics();
installVideoPlane();
installDiag();
installJournal();
installOtaCare();
installPictureFallback();
// The chosen language is fetched before the first frame, so the screen never flashes in another one.
const start = () => {
  // The theme, the sizes and the colours before the first frame, not after it: the whole page was styled twice.
  try { applyAll(load(), false); } catch { /* the app applies them once drawn */ }
  setHaptics(load().haptics !== false);
  render(<App />, document.getElementById("app") as HTMLElement);
  if (desktop()?.window) {
    const bar = document.body.appendChild(document.createElement("div"));
    bar.id = "winbar";
    render(<WindowBar />, bar);
    installKeyHints();
  }
};
const language = () => loadLanguage(load().language);
/** The linked stylesheet is in (the legacy build carries no second copy of it): the first frame is never drawn bare. */
const stylesheetReady = () => Promise.all(Array.from(document.querySelectorAll<HTMLLinkElement>('link[rel="stylesheet"]')).map((l) => (l.sheet ? undefined
  : new Promise<void>((done) => { l.addEventListener("load", () => done()); l.addEventListener("error", () => done()); setTimeout(done, 5000); })))).then(() => undefined);
// In MSX over https most channels cannot play: on to the http address, with what is set up here.
try { takeCarried(window); } catch { /* storage off */ }
const plain = plainAddress(window);
if (plain) location.replace(plain);
// A cleared cache is finished first: the guide database can only be deleted before anything opens it. A TV that lost
// localStorage (switched off at the wall) gets the viewer's data back from its copy and starts again with it.
if (!plain) void restoreKept().then((back) => {
  if (back) { location.reload(); return; }
  installKeep();
  watchShellStore();
  try { keepSpare(); } catch { /* storage off */ }
  void finishClearing().then(language, language).then(stylesheetReady, stylesheetReady).then(start, start);
});
// The stream library while the list draws, not when OK is pressed on the first channel.
if (!OLD_TV) setTimeout(preloadHls, 1500); // the old TVs play through their own decoder
