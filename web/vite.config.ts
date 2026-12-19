import { readFile } from "node:fs/promises";
import { resolve } from "node:path";
import { defineConfig, type Plugin } from "vite";
import react from "@vitejs/plugin-react";
import basicSsl from "@vitejs/plugin-basic-ssl";
import { EVENT_PAGE, fetchEvent, originOf, withOg } from "./og.ts";

const API = "http://localhost:8080";

// 開發時（含 pnpm tunnel）活動頁也帶分享預覽；正式環境由 cover.ts 負責。後端沒開或查不到活動就照常回 SPA
const sharePreview = (): Plugin => ({
  name: "koikoi-share-preview",
  apply: "serve",
  configureServer(server) {
    server.middlewares.use(async (req, res, next) => {
      const id = new URL(req.url ?? "/", "http://x").pathname.match(EVENT_PAGE)?.[1];
      if (!id || req.method !== "GET") return next();
      try {
        const e = await fetchEvent(API, id);
        if (!e) return next();
        const html = await server.transformIndexHtml(req.url!, await readFile(resolve(server.config.root, "index.html"), "utf8"));
        res.setHeader("Content-Type", "text/html; charset=utf-8");
        res.end(withOg(html, e, originOf(req.headers)));
      } catch {
        next();
      }
    });
  },
});

// `pnpm dev:lan`：手機相機需要 HTTPS，用自簽憑證開到區網
export default defineConfig(({ mode }) => ({
  plugins: [react(), sharePreview(), ...(mode === "lan" ? [basicSsl()] : [])],
  server: {
    proxy: { "/api": API, "/covers": "http://localhost:8081" },
  },
}));
