import { defineConfig } from "vite";
import preact from "@preact/preset-vite";
import legacy from "@vitejs/plugin-legacy";
import type { Plugin } from "vite";
import { Readable } from "node:stream";
import { readFileSync, statSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { createRequire } from "node:module";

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

const BUILD = Date.now();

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

/** Next to the app, `version.json` says which build is deployed: a running app compares it with its own to find an update. */
function versionFile(): Plugin {
  return {
    name: "skmate-version-file",
    apply: "build",
    generateBundle() {
      this.emitFile({ type: "asset", fileName: "version.json", source: JSON.stringify({ version: pkg.version, build: BUILD }) });
    },
  };
}

// The oldest target is webOS 4 (Chromium 53) and Tizen 4 (Chromium 56): a legacy bundle goes next to the modern one.
const inlineVars = nodeRequire("./postcss/inline-vars.cjs") as (o: { files: string[] }) => { postcssPlugin: string };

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
  resolve: { dedupe: ["preact"], alias: old ? [{ find: /^\.\/views\/screens$/, replacement: here("./src/views/screens.old.ts") }] : [] },
  define: { __APP_VERSION__: JSON.stringify(pkg.version), __APP_BUILD__: String(BUILD), __OLD_TV__: String(old) },
  plugins: [devProxy(), versionFile(), preact(), old
    ? legacy({ targets: ["ie >= 11"], renderModernChunks: false })
    : legacy({ targets: ["chrome >= 53", "safari >= 10"] })],
  css: { postcss: { plugins: old ? [legacyCssPlugin, inlineVars({ files: [here("../../packages/ui/src/tokens.css"), here("../../packages/ui/src/ui.css"), here("./src/app.css")] }), nodeRequire(here("./postcss/webkit-prefix.cjs"))()] : [legacyCssPlugin] } },
  // esbuild minifies the CSS for the oldest engine too: it must not fold the fallbacks back (top/right/bottom/left
  // into `inset`, for one).
  build: old
    ? { target: "es2015", cssTarget: "safari9", sourcemap: false, outDir: "dist-old" }
    : { target: "es2017", cssTarget: "chrome53", sourcemap: false },
  server: { port: 5173, host: true },
  };
});
