// 活動封面：沒有橫幅時的分享預覽，從活動資料即時畫出 1200×630 的圖；
// 也替 /events/:id 的 HTML 加上分享預覽用的 og 標籤
import { createServer } from "node:http";
import { createHash } from "node:crypto";
import { readFile } from "node:fs/promises";
import { render } from "takumi-js";
import type { Node } from "takumi-js/helpers";
import { EVENT_PAGE, fetchEvent as fetchFrom, H, originOf, W, when, withOg, type Ev as Cover } from "./og.ts";

const INK = "#14203e";
const ACCENT = "#e3401f";

const channel = (c: number) => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4);
const luminance = (hex: string) => {
  const [r, g, b] = [1, 3, 5].map((i) => channel(parseInt(hex.slice(i, i + 2), 16) / 255));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
// 和網頁的 contrast-color() 一樣：白字和深色字挑對比高的
export const textOn = (bg: string) => {
  const l = luminance(bg);
  return 1.05 / (l + 0.05) >= (l + 0.05) / (luminance(INK) + 0.05) ? "#ffffff" : INK;
};

export const glyph = (title: string) => title.match(/[\p{L}\p{N}]/u)?.[0] ?? "K";

const box = (style: Node["style"], children: Node[]): Node => ({ type: "container", style, children });
const text = (text: string, style: Node["style"]): Node => ({ type: "text", text, style });

const HEX = /^#[0-9a-f]{6}$/i;

// 版型：SPLIT 右邊方塊放活動圖示或大字；POSTER 滿版大標題；CENTER 圖示和標題置中。圖示不是正方形就從中間裁
export function cover(e: Cover, icon: Uint8Array, art?: Uint8Array): Node {
  const bg = [e.coverColor, e.unit.color].find((c) => c && HEX.test(c)) ?? ACCENT;
  const fg = textOn(bg);
  const tint = fg === INK ? "rgba(255,255,255,0.2)" : "rgba(0,0,0,0.14)";
  const at = e.startTime ? when(e.startTime, e.endTime) : "";
  const unit = box({ display: "flex", alignItems: "center", gap: 16 }, [
    { type: "image", src: icon, width: 48, height: 48, style: { borderRadius: 12 } },
    text(e.unit.name, { fontSize: 28, fontWeight: 700, lineClamp: 1 }),
  ]);
  const tile = (size: number, radius: number): Node => art
    ? { type: "image", src: art, width: size, height: size, style: { objectFit: "cover", borderRadius: radius } }
    : box({ width: size, height: size, display: "flex", alignItems: "center", justifyContent: "center", borderRadius: radius, backgroundColor: tint }, [
      text(glyph(e.title), { fontSize: size * 0.64, fontWeight: 700, lineHeight: 1 }),
    ]);
  const root = (style: Node["style"], children: Node[]) =>
    box({ width: W, height: H, display: "flex", backgroundColor: bg, color: fg, fontFamily: "Noto Sans TC", ...style }, children);

  if (e.coverLayout === "POSTER") return root({ flexDirection: "column", justifyContent: "space-between", padding: 72 }, [
    unit,
    text(e.title, { fontSize: 88, fontWeight: 700, lineHeight: 1.18, lineClamp: 3 }),
    box({ display: "flex", flexDirection: "column", gap: 6 }, [
      text(at, { fontSize: 30, fontWeight: 700 }),
      text(e.location, { fontSize: 26, opacity: 0.82, lineClamp: 1 }),
    ]),
  ]);
  if (e.coverLayout === "CENTER") return root({ flexDirection: "column", alignItems: "center", justifyContent: "center", gap: 28, padding: 72, textAlign: "center" }, [
    tile(168, 36),
    text(e.title, { fontSize: 60, fontWeight: 700, lineHeight: 1.25, lineClamp: 2 }),
    text([at, e.location].filter(Boolean).join("・"), { fontSize: 28, fontWeight: 700, opacity: 0.9, lineClamp: 1 }),
  ]);
  return root({}, [
    box({ width: W - H, height: H, padding: 64, display: "flex", flexDirection: "column", justifyContent: "space-between" }, [
      unit,
      text(e.title, { fontSize: 58, fontWeight: 700, lineHeight: 1.25, lineClamp: 4 }),
      box({ display: "flex", flexDirection: "column", gap: 6 }, [
        text(at, { fontSize: 28, fontWeight: 700 }),
        text(e.location, { fontSize: 24, opacity: 0.82, lineClamp: 1 }),
      ]),
    ]),
    box({ width: H, height: H, display: "flex", alignItems: "center", justifyContent: "center", backgroundColor: tint }, [
      art ? { type: "image", src: art, width: H, height: H, style: { objectFit: "cover" } } : text(glyph(e.title), { fontSize: 400, fontWeight: 700, lineHeight: 1 }),
    ]),
  ]);
}

// @fontsource 已把 Noto Sans TC 切成上百個 unicode-range 子集；只登記，畫圖時用到哪些字才讀哪些檔
const FONT_DIR = new URL("./node_modules/@fontsource/noto-sans-tc/", import.meta.url);
async function fontFaces(weight: number) {
  const css = await readFile(new URL(`${weight}.css`, FONT_DIR), "utf8");
  return [...css.matchAll(/url\(\.\/(files\/[^)]+\.woff2)\)[^}]*?unicode-range: ([^;]+);/g)].map(([, file, range]) => ({
    name: "Noto Sans TC",
    key: file,
    weight,
    unicodeRange: range.split(",").map((r): [number, number] => {
      const [a, b = a] = r.trim().slice(2).split("-");
      return [parseInt(a, 16), parseInt(b, 16)];
    }),
    data: () => readFile(new URL(file, FONT_DIR)),
  }));
}
const fonts = [...(await fontFaces(400)), ...(await fontFaces(700))];
const icon = await readFile(new URL("./public/icon.png", import.meta.url));

export const renderCover = (e: Cover, art?: Uint8Array) => render(cover(e, icon, art), { width: W, height: H, format: "png", fonts });

// .env 裡留空的值當成沒設定
const API = process.env.KOIKOI_API || "http://localhost:8080";
const PUBLIC_URL = process.env.KOIKOI_PUBLIC_URL;
const INDEX = new URL(`${process.env.KOIKOI_WEB_DIST || "./dist"}/`.replace(/\/+$/, "/"), import.meta.url);

const fetchEvent = (id: string) => fetchFrom(API, id);
async function fetchArt(imageId: string) {
  const res = await fetch(`${API}/api/images/${encodeURIComponent(imageId)}`, { signal: AbortSignal.timeout(5000) });
  if (!res.ok) throw new Error(`image ${res.status}`);
  return new Uint8Array(await res.arrayBuffer());
}

// shortcut: 整包清空而不是 LRU，活動數上千時再換
// ETag 加上啟動時間：改了封面樣式重啟後，瀏覽器不會拿舊圖的 304
const BOOT = Date.now().toString(36);
const covers = new Map<string, { etag: string; png: Uint8Array }>();

// 編輯頁的即時預覽：用表單上的值畫，不讀活動；字數上限和表單一樣
// shortcut: 預覽沒有限流，被拿來大量畫圖時在反向代理加限流
async function preview(q: URLSearchParams) {
  const date = (s: string) => (Number.isNaN(Date.parse(`${s.slice(0, 16)}Z`)) ? "" : s);
  const startTime = date(q.get("start") ?? "");
  const image = q.get("image") ?? "";
  const e: Cover = {
    id: "", title: (q.get("title") ?? "").slice(0, 50), location: (q.get("location") ?? "").slice(0, 100),
    unit: { name: (q.get("unit") ?? "").slice(0, 50), color: q.get("color") ?? "" }, coverLayout: q.get("layout"),
    startTime, endTime: date(q.get("end") ?? "") || startTime,
  };
  const art = /^[A-Za-z0-9-]{1,64}$/.test(image) ? await fetchArt(image).catch(() => undefined) : undefined;
  return renderCover(e, art);
}

const server = createServer(async (req, res) => {
  const url = new URL(req.url ?? "/", "http://x");
  const path = url.pathname;
  const img = path.match(/^\/covers\/([A-Za-z0-9]{1,32})\.png$/);
  const page = path.match(EVENT_PAGE);
  try {
    if (req.method !== "GET" && req.method !== "HEAD") {
      res.writeHead(405, { Allow: "GET, HEAD" }).end();
    } else if (path === "/covers/preview.png") {
      const png = await preview(url.searchParams);
      res.writeHead(200, { "Content-Type": "image/png", "Content-Length": png.byteLength, "Cache-Control": "public, max-age=300" });
      res.end(req.method === "HEAD" ? undefined : png);
    } else if (img) {
      const e = await fetchEvent(img[1]);
      if (!e) return void res.writeHead(404).end();
      const fields: Cover = { id: e.id, title: e.title, unit: e.unit, location: e.location, startTime: e.startTime, endTime: e.endTime, imageId: e.imageId,
        coverColor: e.coverColor, coverLayout: e.coverLayout };
      const etag = `"${createHash("sha1").update(BOOT + JSON.stringify(fields)).digest("base64url")}"`;
      const headers = { ETag: etag, "Cache-Control": "public, max-age=60, stale-while-revalidate=600" };
      if (req.headers["if-none-match"] === etag) return void res.writeHead(304, headers).end();
      let hit = covers.get(e.id);
      if (hit?.etag !== etag) {
        if (covers.size >= 500) covers.clear();
        hit = { etag, png: await renderCover(fields, e.imageId ? await fetchArt(e.imageId) : undefined) };
        covers.set(e.id, hit);
      }
      res.writeHead(200, { ...headers, "Content-Type": "image/png", "Content-Length": hit.png.byteLength });
      res.end(req.method === "HEAD" ? undefined : hit.png);
    } else if (page) {
      let html = await readFile(new URL("index.html", INDEX), "utf8");
      const e = await fetchEvent(page[1]);
      if (e) html = withOg(html, e, originOf(req.headers, PUBLIC_URL));
      res.writeHead(200, { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-cache" });
      res.end(req.method === "HEAD" ? undefined : html);
    } else {
      res.writeHead(404).end();
    }
  } catch (err) {
    console.error(req.url, err);
    if (!res.headersSent) res.writeHead(502).end();
    else res.end();
  }
});

if (import.meta.main) {
  const port = Number(process.env.KOIKOI_COVER_PORT || 8081);
  server.listen(port, () => console.log(`cover :${port}, api ${API}`));
}
