// Плеер Samsung, как его знает веб-версия (webapis.avplay), только играет libmpv под страницей.
(() => {
  const call = (n, a) => window.__TAURI__.core.invoke(n, a).catch((e) => console.error(n, e));
  window.__mark = (name, data = "") => call("proba_mark", { name, data: String(data) });
  let state = "NONE", l = {}, ok = null, fail = null, time = 0, url = "";
  window.__mpv = (e, v) => {
    if (e === "ready") { state = "READY"; ok && ok(); ok = null; window.__mark("picture"); }
    if (e === "end") { if (fail && ok) fail(v); else l.onerror && l.onerror(v); }
    if (e === "time") { time = v * 1000; l.oncurrentplaytime && l.oncurrentplaytime(time); }
  };
  window.tizen = window.tizen || {};
  window.webapis = { avplay: {
    open(u) { url = u; state = "IDLE"; }, close() { state = "NONE"; }, stop() { if (state !== "NONE") call("mpv_stop"); state = "IDLE"; },
    play() { state = "PLAYING"; }, pause() { state = "PAUSED"; }, getState: () => state, getCurrentTime: () => time, getDuration: () => 0,
    prepareAsync(a, b) { ok = a; fail = b; call("mpv_open", { url }); },
    seekTo() {}, setListener(x) { l = x; }, setDisplayMethod() {}, setStreamingProperty() {}, setBufferingParam() {},
    setDisplayRect(x, y, w, h) { call("mpv_rect", { x, y, w, h }); },
    getTotalTrackInfo: () => [], getCurrentStreamInfo: () => [], setSelectTrack() {},
  } };
  window.__mark("script");
})();
