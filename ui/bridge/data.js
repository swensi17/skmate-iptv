// Запросы страницы к чужим серверам идут через программу: ей не мешает CORS.
const own = window.fetch.bind(window);
const host = location.hostname.endsWith(".localhost") ? "http://net.localhost/?" : "net://localhost/?";

window.fetch = async (input, init) => {
  const url = typeof input === "string" ? input : input instanceof URL ? input.href : input.url;
  const outside = /^https?:\/\//i.test(url) && !/^https?:\/\/(tauri|net|ipc)\.localhost(\/|$)/i.test(url);
  if (!outside) return own(input, init);
  const ask = input instanceof Request ? new Request(input, init) : new Request(url, { ...init, signal: undefined });
  const body = init?.body == null ? undefined : typeof init.body === "string" ? init.body : await ask.clone().text();
  const what = { url, method: ask.method, headers: Object.fromEntries(ask.headers), ...(body === undefined ? {} : { body }) };
  const answer = await own(host + encodeURIComponent(JSON.stringify(what)), { signal: init?.signal ?? undefined });
  if (answer.headers.get("X-Net-Fail")) throw new TypeError("Failed to fetch");
  return answer;
};
