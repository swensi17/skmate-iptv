// Запросы страницы к чужим серверам идут через программу: ей не мешает CORS и доходят любые заголовки.
// Длинный ответ приходит частями, как от настоящего fetch: `app/src/data.rs`, `crates/data/src/net.rs`.
const own = window.fetch.bind(window);
const base = location.hostname.endsWith(".localhost") ? "http://net.localhost/" : "net://localhost/";
// Имя страницы: по нему программа закрывает загрузки, начатые до перезагрузки.
const page = Math.random().toString(36).slice(2);
let count = 0;

async function call(what, query, signal) {
  const answer = await own(`${base}${what}?${encodeURIComponent(query)}`, { cache: "no-store", signal });
  const all = await answer.arrayBuffer();
  const size = new DataView(all).getUint32(0);
  const about = JSON.parse(new TextDecoder().decode(new Uint8Array(all, 4, size)));
  // `net` читает правка экранов 2001: молчащий сервер и обрыв сети человек видит разными словами.
  if (about.fail) throw Object.assign(new TypeError("Failed to fetch"), { net: about.fail });
  return { ...about, bytes: new Uint8Array(all, 4 + size) };
}

async function describe(input, init) {
  const from = input instanceof Request ? input : null;
  const { signal, mode, cache, ...rest } = init ?? {};
  // Адрес сюда не попадает: Request не берёт адрес с логином внутри, а программа его понимает.
  const ask = from ? new Request(from, rest) : new Request("http://page.invalid/", rest);
  const headers = Object.fromEntries(ask.headers);
  // Из Request движок убирает User-Agent, Referer и другие «запретные» заголовки, из Headers нет.
  if (init?.headers) for (const [k, v] of new Headers(init.headers)) headers[k] = v;
  const body = ask.method === "GET" || ask.method === "HEAD" ? undefined : await ask.text();
  return { method: ask.method, headers, ...(body ? { body } : {}) };
}

window.fetch = async (input, init) => {
  const url = typeof input === "string" ? input : input instanceof URL ? input.href : input.url;
  const outside = /^https?:\/\//i.test(url) && !/^https?:\/\/(tauri|net|ipc)\.localhost(\/|$)/i.test(url);
  if (!outside) return own(input, init);

  const signal = init?.signal ?? (input instanceof Request ? input.signal : undefined);
  signal?.throwIfAborted();
  const id = `${page}.${++count}`;
  let out = null;
  const drop = () => { call("drop", id).catch(() => undefined); };
  const abort = () => { drop(); try { out?.error(signal.reason); } catch { /* уже закрыт */ } };
  const done = () => signal?.removeEventListener("abort", abort);
  signal?.addEventListener("abort", abort);

  try {
    const first = await call("open", JSON.stringify({ id, url, ...(await describe(input, init)) }), signal);
    let part = 0;
    const body = !first.more ? first.bytes : new ReadableStream({
      start(c) { out = c; c.enqueue(first.bytes); },
      async pull(c) {
        try {
          const b = await call("next", `${id}/${++part}`, signal);
          if (b.bytes.length) c.enqueue(b.bytes);
          if (!b.more) { done(); c.close(); }
        } catch (e) { done(); drop(); c.error(e); }
      },
      cancel() { done(); drop(); },
    });
    if (!first.more) done();
    // Response знает только статусы 200–599, а панели отвечают и 884.
    const usual = first.status >= 200 && first.status <= 599;
    const empty = [204, 205, 304].includes(first.status);
    const answer = new Response(empty ? null : body, { status: usual ? first.status : 520, headers: first.headers });
    if (!usual) Object.defineProperty(answer, "status", { value: first.status });
    Object.defineProperty(answer, "url", { value: first.url });
    return answer;
  } catch (e) { done(); throw e; }
};

// Вторая копия localStorage в файле программы: движок пишет свою на диск с опозданием до минуты (`crates/data/src/keep.rs`).
{
  const N = "desk.n", store = localStorage, proto = Storage.prototype;
  const { setItem, removeItem, clear } = proto;
  // Копия списка каналов большая и скачивается заново, а тексты плейлистов из файлов движок держит в IndexedDB.
  const skip = (k) => k === N || k.startsWith("skmate.cache.");
  const dirty = new Set();
  let n = Number(store.getItem(N)) || 0, timer = 0, busy = false;

  const flush = async () => {
    clearTimeout(timer); timer = 0;
    if (busy || !dirty.size) return;
    const keys = [...dirty], set = {};
    dirty.clear(); busy = true;
    // Строку с половиной символа JSON программы не примет, такую хранит только движок.
    for (const k of keys) { const v = store.getItem(k); if (v === null || !/\p{Surrogate}/u.test(v)) set[k] = v; }
    n++;
    try { setItem.call(store, N, String(n)); } catch { /* места нет: номер останется в файле */ }
    try { await window.skmateHost.ask("data_keep", { change: { n, set } }); } catch { keys.forEach((k) => dirty.add(k)); }
    busy = false;
    if (dirty.size) later(1000);
  };
  const later = (ms = 200) => { timer ||= setTimeout(flush, ms); };
  const touch = (k) => { if (!skip(k)) { dirty.add(k); later(); } };

  try {
    const ask = new XMLHttpRequest();
    ask.open("GET", `${base}kept?${n}`, false); ask.send();
    const kept = JSON.parse(ask.responseText);
    const keys = [...new Set([...Object.keys(kept.set), ...Object.keys(store)])].filter((k) => !skip(k));
    const newer = kept.n > n;
    // Сначала удалить, потом писать: иначе может не хватить места.
    if (newer) for (const k of keys) if (!(k in kept.set)) removeItem.call(store, k);
    for (const k of keys) {
      const v = kept.set[k] ?? null;
      if (v === store.getItem(k)) continue;
      if (newer) { if (v !== null) setItem.call(store, k, v); } else touch(k);
    }
    if (newer) setItem.call(store, N, String(n = kept.n));
  } catch (e) { console.warn("вторая копия хранилища", e); }

  proto.setItem = function (k, v) { const old = this === store ? store.getItem(k) : null; setItem.call(this, k, v); if (this === store && old !== String(v)) touch(String(k)); };
  proto.removeItem = function (k) { const had = this === store && store.getItem(k) !== null; removeItem.call(this, k); if (had) touch(String(k)); };
  proto.clear = function () { const keys = this === store ? Object.keys(store) : []; clear.call(this); keys.forEach(touch); };
  addEventListener("pagehide", flush);
}
