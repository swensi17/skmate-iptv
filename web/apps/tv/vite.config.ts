import { defineConfig } from "vite";
import preact from "@preact/preset-vite";
import legacy from "@vitejs/plugin-legacy";
import { transformWithEsbuild, type Plugin } from "vite";
import { Readable } from "node:stream";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { parsedOnce } from "./platform/parsedOnce.mjs";
import { createRequire } from "node:module";
import { homedir } from "node:os";

const pkg = JSON.parse(readFileSync(new URL("./package.json", import.meta.url), "utf8")) as { version: string };

/**
 * Development only: a browser may not read a guide from a server that sends no CORS headers, so in `npm run dev`
 * the page asks this endpoint, which fetches the address and passes the bytes on. A TV app does not need it.
 */
function devProxy(): Plugin {
  return {
    name: "skmate-dev-proxy",
    apply: "serve",
    configureServer(server) {
      server.middlewares.use("/__proxy", async (req, res) => {
        // Only for the page this server itself serves: another site's page in the browser, or a name that is not this
        // machine's (DNS rebinding), must not use it to fetch things from inside the network.
        const host = req.headers.host ?? "";
        const site = req.headers["sec-fetch-site"];
        const origin = req.headers.origin;
        const ownHost = /^(localhost|127\.0\.0\.1|\[::1\]|\d{1,3}(\.\d{1,3}){3})(:\d+)?$/i.test(host);
        const sameOrigin = (() => { try { return typeof origin !== "string" || new URL(origin).host === host; } catch { return false; } })();
        const crossSite = typeof site === "string" && site !== "same-origin" && site !== "none";
        if ((req.method !== "GET" && req.method !== "HEAD") || !ownHost || !sameOrigin || crossSite) { res.statusCode = 403; res.end("forbidden"); return; }
        const target = new URL(req.url ?? "", "http://x").searchParams.get("url");
        if (!target || !/^https?:\/\//i.test(target)) { res.statusCode = 400; res.end("bad url"); return; }
        try {
          const up = await fetch(target, { redirect: "follow" });
          res.statusCode = up.status;
          const type = up.headers.get("content-type");
          if (type) res.setHeader("Content-Type", type);
          if (up.body) {
            // A server that cuts the connection mid-download must end this one request, never the dev server.
            const body = Readable.fromWeb(up.body as never);
            body.on("error", () => res.destroy());
            res.on("close", () => body.destroy());
            body.pipe(res);
          } else {
            res.end();
          }
        } catch (e) {
          res.statusCode = 502;
          res.end(String(e));
        }
      });
    },
  };
}

const BUILD = Number(process.env.SKMATE_BUILD) || Date.now();

const here = (p: string) => fileURLToPath(new URL(p, import.meta.url));

/**
 * The CSS side of the old TV browsers (webOS 4 = Chromium 53, Tizen 4 = 56, Tizen 5 = 63): flex `gap`, `inset`,
 * `:has()` and a few more get fallbacks (see postcss/legacy-tv.cjs). The plugin reads every stylesheet of the app, so
 * the layout of a box is known even when its `display`, direction and `gap` come from different rules and files.
 * It is loaded with require (the config bundler would inline the CommonJS file and break its own require calls), and
 * loaded again when the file changes: the dev server uses the edited plugin for the next stylesheet it transforms.
 */
const nodeRequire = createRequire(import.meta.url);
const legacyCssFile = nodeRequire.resolve("./postcss/legacy-tv.cjs");
const legacyCssOptions = {
  dirs: [here("./src"), here("../../packages/ui/src")],
  first: ["packages/ui/src/tokens.css", "packages/ui/src/ui.css", "apps/tv/src/app.css"],
};
let legacyCssLoaded: { mtime: number; plugin: { Once: (...args: unknown[]) => unknown } } | null = null;
const legacyCssPlugin = {
  postcssPlugin: "skmate-legacy-tv",
  Once(...args: unknown[]) {
    const mtime = statSync(legacyCssFile).mtimeMs;
    if (!legacyCssLoaded || legacyCssLoaded.mtime !== mtime) {
      delete nodeRequire.cache[legacyCssFile];
      const create = nodeRequire(legacyCssFile) as (o: typeof legacyCssOptions) => { Once: (...a: unknown[]) => unknown };
      legacyCssLoaded = { mtime, plugin: create(legacyCssOptions) };
    }
    return legacyCssLoaded.plugin.Once(...args);
  },
};

/**
 * One copy of the stylesheet. Vite links the app's CSS in index.html and also writes all of it into the legacy entry,
 * which puts it on the page a second time as a <style>. A TV of 2019 (the legacy build) then checked every element
 * against 9000 rules instead of 4500: a third of the time of each step in the channel list. The linked copy stays;
 * main.tsx waits for it before the first draw. Only CSS that index.html links is taken out.
 */
function singleStylesheet(): Plugin {
  return {
    name: "skmate-single-stylesheet",
    apply: "build",
    enforce: "post",
    generateBundle(_o, bundle) {
      for (const f of Object.values(bundle)) {
        if (f.type !== "chunk" || !f.isEntry || !/-legacy/.test(f.fileName) || /polyfills/.test(f.fileName)) continue;
        const at = /([\w$]+)\s*=\s*document\.createElement\((["'`])style\2\)([,;])\s*\1\.textContent\s*=\s*/.exec(f.code);
        if (!at) { this.warn(`no inlined stylesheet found in ${f.fileName}`); continue; }
        // The text is strings joined with the addresses of the fonts: all of it, up to where the <style> goes on the page.
        const from = at.index + at[0].length;
        const name = (at[1] as string).replace(/\$/g, "\\$");
        const end = new RegExp(`[,;]\\s*document\\.head\\.appendChild\\(${name}\\)`).exec(f.code.slice(from));
        if (!end) this.error(`the inlined stylesheet of ${f.fileName} has no end`);
        else f.code = `${f.code.slice(0, from)}""${f.code.slice(from + end.index)}`;
      }
    },
  };
}

/** The TV builds' scripts are read by the engine once, not three times (platform/parsedOnce.mjs). */
function readOnce(): Plugin {
  return {
    name: "skmate-read-once",
    apply: "build",
    enforce: "post",
    generateBundle(_o, bundle) {
      for (const f of Object.values(bundle)) {
        if (f.type !== "chunk" || !/-legacy-/.test(f.fileName) || /polyfills/.test(f.fileName)) continue;
        const code = parsedOnce(f.code);
        if (code) f.code = code; else this.warn(`${f.fileName} has another shape and is read more than once`);
      }
    },
  };
}

/**
 * The scripts of the TV builds that a start does not need (languages, players, settings) are named .chunk instead of .js.
 * The update shell of a package up to 2.9.21 reads every .js and .css of the kept build as text and rewrites it at each
 * start, 5 MB on a TV of 2017 (#5512); a file of another kind it only takes in hand. The shell itself is replaced by an
 * install alone, a name comes with any update. A <script> runs whatever its file is called.
 */
function lazyChunks(): Plugin {
  return {
    name: "skmate-lazy-chunks",
    apply: "build",
    enforce: "post",
    generateBundle(_o, bundle) {
      const late = Object.values(bundle).filter((f) => f.type === "chunk" && !f.isEntry && /-legacy-[\w-]+\.js$/.test(f.fileName) && !/polyfills/.test(f.fileName)).map((f) => f.fileName);
      if (late.length === 0) return;
      const names = new Set(late.map((n) => n.split("/").pop() as string));
      const calls = (code: string) => code.replace(/[\w.-]+-legacy-[\w-]+\.js\b/g, (n) => (names.has(n) ? n.replace(/\.js$/, ".chunk") : n));
      for (const f of Object.values(bundle)) if (f.type === "chunk") f.code = calls(f.code);
      for (const n of late) {
        const f = bundle[n];
        if (f?.type !== "chunk") continue;
        delete bundle[n];
        this.emitFile({ type: "asset", fileName: n.replace(/\.js$/, ".chunk"), source: f.code });
      }
    },
  };
}

/**
 * The guide's worker is one file for every engine and goes past the legacy bundle, which rewrites only the page's own
 * scripts: with async functions and object spread in it, it never started on webOS 4 (Chromium 53) and Tizen 4 (56), and
 * the whole guide was read on the thread of the remote. What Chromium 53 lacks of Object goes in front: the page's
 * polyfills are not there in a worker.
 */
const WORKER_FILLS = 'if(!Object.entries)Object.entries=function(o){return Object.keys(o).map(function(k){return[k,o[k]]})};'
  + 'if(!Object.values)Object.values=function(o){return Object.keys(o).map(function(k){return o[k]})};'
  + 'if(!Object.getOwnPropertyDescriptors)Object.getOwnPropertyDescriptors=function(o){var r={};Reflect.ownKeys(o).forEach(function(k){r[k]=Object.getOwnPropertyDescriptor(o,k)});return r};';
function workerForOldTvs(): Plugin {
  return {
    name: "skmate-worker-for-old-tvs",
    enforce: "post",
    async generateBundle(_o, bundle) {
      for (const f of Object.values(bundle)) if (f.type === "chunk") f.code = WORKER_FILLS + (await transformWithEsbuild(f.code, f.fileName, { target: "chrome53", minify: true, sourcemap: false, legalComments: "none" })).code;
    },
  };
}

/** What is new on the TVs in this version: its section of CHANGELOG.md. The update window of the version before shows it (package-tv.mjs signs it). */
function whatsNew(): string | undefined {
  try {
    const parts = readFileSync(new URL("../../../CHANGELOG.md", import.meta.url), "utf8").split(/\r?\n(?=## )/);
    return parts.find((p) => p.startsWith(`## ${pkg.version}, LG`))?.split(/\r?\n/).slice(1).join("\n").trim() || undefined;
  } catch { return undefined; }
}

/** Next to the app, `version.json` says which build is deployed: a running app compares it with its own to find an update. */
function versionFile(): Plugin {
  return {
    name: "skmate-version-file",
    apply: "build",
    generateBundle() {
      this.emitFile({ type: "asset", fileName: "version.json", source: JSON.stringify({ version: pkg.version, build: BUILD, notes: whatsNew() }) });
    },
  };
}

/*
 * SkMate's TMDB key for the posters and the films / series split (state/tmdb.ts): from VITE_SKMATE_TMDB_KEY, else from
 * the release machine's secrets file (SKMATE_TMDB_FILE, else ~/Projects/skmate-secrets/tmdb/tmdb.json or ~/dev/..., "api_key").
 * Never in the repository. Without either the build simply asks TMDB nothing. Until 2.8.2 the release builds went out
 * without it, so no TV ever saw a poster.
 */
function tmdbKey(): string {
  const fromEnv = (process.env.VITE_SKMATE_TMDB_KEY ?? "").trim();
  if (fromEnv) return fromEnv;
  // The secrets folder lies under ~/dev on the old release machine and under ~/Projects on this one.
  const files = [process.env.SKMATE_TMDB_FILE, `${homedir()}/Projects/skmate-secrets/tmdb/tmdb.json`, `${homedir()}/dev/skmate-secrets/tmdb/tmdb.json`];
  for (const file of files) {
    if (!file) continue;
    try {
      const k = (JSON.parse(readFileSync(file, "utf8")) as { api_key?: unknown }).api_key;
      if (typeof k === "string" && k.trim()) return k.replace(/[^A-Za-z0-9]/g, "");
    } catch { /* the next place */ }
  }
  console.warn("[skmate] no TMDB key found: this build shows no film posters (set VITE_SKMATE_TMDB_KEY or SKMATE_TMDB_FILE)");
  return "";
}

// The oldest target is webOS 4 (Chromium 53) and Tizen 4 (Chromium 56): a legacy bundle goes next to the modern one.
const inlineVars = nodeRequire("./postcss/inline-vars.cjs") as (o: { files: string[] }) => { postcssPlugin: string };

/** The class names the app's own <button>s are written with (postcss/button-align.cjs). */
function buttonClasses(): string[] {
  const { buttonClasses: of } = nodeRequire("./postcss/button-align.cjs") as { buttonClasses: (text: string) => Set<string> };
  const out = new Set<string>();
  const walk = (dir: string) => { for (const e of readdirSync(dir, { withFileTypes: true })) {
    const p = `${dir}/${e.name}`;
    if (e.isDirectory()) walk(p); else if (/(?<!\.test)\.tsx$/.test(e.name)) of(readFileSync(p, "utf8")).forEach((c) => out.add(c));
  } };
  walk(here("./src")); walk(here("../../packages/ui/src"));
  return Array.from(out);
}

/*
 * `vite build --mode old`: the package for the oldest Samsung TVs (Tizen 2.4, 2016), into dist-old. Their browser
 * knows neither ES2015 nor CSS custom properties: the one bundle is plain ES5 with polyfills, every var() has a plain
 * value before it, and the heavy effects are off (html.old-tv). The ordinary build is not touched by any of it.
 */
export default defineConfig(({ mode }) => {
  const old = mode === "old";
  return {
  base: "./",
  // One Preact for the whole bundle. The workspaces hold different copies (10.x beside the app, another one at the
  // root); two copies in one bundle break hooks ("Cannot read properties of undefined (reading '__H')").
  resolve: { dedupe: ["preact"], alias: old ? [{ find: /^\.\/views\/screens$/, replacement: here("./src/views/screens.old.ts") }]
    // English is a file of its own; the light build keeps it inside, as its screens.
    : [{ find: /^\.\/en$/, replacement: here("./src/i18n/en.web.ts") }] },
  define: { __APP_VERSION__: JSON.stringify(pkg.version), __APP_BUILD__: String(BUILD), __OLD_TV__: String(old), __SKMATE_TMDB_KEY__: JSON.stringify(tmdbKey()) },
  plugins: [devProxy(), versionFile(), preact(), old
    ? [legacy({ targets: ["ie >= 11"], renderModernChunks: false }), readOnce(), lazyChunks()]
    // Only here: the light build has no linked stylesheet, the copy inside its entry is the only one (2.9.16 went out without it).
    : [legacy({ targets: ["chrome >= 53", "safari >= 10"] }), singleStylesheet(), readOnce(), lazyChunks()]],
  worker: { plugins: () => [workerForOldTvs()] },
  css: { postcss: { plugins: old ? [nodeRequire(here("./postcss/motion-off.cjs"))(), legacyCssPlugin, nodeRequire(here("./postcss/light-tv.cjs"))(), inlineVars({ files: [here("../../packages/ui/src/tokens.css"), here("../../packages/ui/src/ui.css"), here("./src/app.css")] }), nodeRequire(here("./postcss/button-align.cjs"))({ classes: buttonClasses(), base: /packages\/ui\/src\/ui\.css$/ }), nodeRequire(here("./postcss/webkit-prefix.cjs"))()] : [nodeRequire(here("./postcss/motion-off.cjs"))(), legacyCssPlugin, nodeRequire(here("./postcss/scale-fonts.cjs"))()] } },
  // esbuild minifies the CSS for the oldest engine too: it must not fold the fallbacks back (top/right/bottom/left
  // into `inset`, for one).
  build: old
    ? { target: "es2015", cssTarget: "safari9", sourcemap: false, outDir: "dist-old" }
    : { target: "es2017", cssTarget: "chrome53", sourcemap: false },
  server: { port: 5173, host: true },
  };
});
