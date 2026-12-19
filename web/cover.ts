// 活動封面：從活動資料即時畫出 1200×630 的圖，右邊 630×630 是列表縮圖裁切的範圍；
// 也替 /events/:id 的 HTML 加上分享預覽用的 og 標籤
import { createServer } from "node:http";
import { createHash } from "node:crypto";
import { readFile } from "node:fs/promises";
import { render } from "takumi-js";
import type { Node } from "takumi-js/helpers";

export const W = 1200;
export const H = 630;
const INK = "#14203e";
const ACCENT = "#e3401f";

type Cover = { id: string; title: string; unit: { name: string; color: string }; location: string; startTime: string; endTime: string };
type Ev = Cover & { description?: string };

// 後端給台北時間、不帶時區；當成 UTC 解析再用 UTC 格式化，結果和主機時區無關
const dayFmt = new Intl.DateTimeFormat("zh-TW", { month: "numeric", day: "numeric", weekday: "short", timeZone: "UTC" });
const day = (s: string) => dayFmt.format(new Date(`${s.slice(0, 16)}Z`));
const time = (s: string) => s.slice(11, 16);
export const when = (start: string, end: string) =>
  start.slice(0, 10) === end.slice(0, 10)
    ? `${day(start)} ${time(start)}–${time(end)}`
    : `${day(start)} ${time(start)} 至 ${day(end)} ${time(end)}`;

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

export const escape = (s: string) => s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

const box = (style: Node["style"], children: Node[]): Node => ({ type: "container", style, children });
const text = (text: string, style: Node["style"]): Node => ({ type: "text", text, style });

export function cover(e: Cover, icon: Uint8Array): Node {
  const bg = /^#[0-9a-f]{6}$/i.test(e.unit.color) ? e.unit.color : ACCENT;
  const fg = textOn(bg);
  return box({ width: W, height: H, display: "flex", backgroundColor: bg, color: fg, fontFamily: "Noto Sans TC" }, [
    box({ width: W - H, height: H, padding: 64, display: "flex", flexDirection: "column", justifyContent: "space-between" }, [
      box({ display: "flex", alignItems: "center", gap: 16 }, [
        { type: "image", src: icon, width: 48, height: 48, style: { borderRadius: 12 } },
        text(e.unit.name, { fontSize: 28, fontWeight: 700, lineClamp: 1 }),
      ]),
      text(e.title, { fontSize: 58, fontWeight: 700, lineHeight: 1.25, lineClamp: 4 }),
      box({ display: "flex", flexDirection: "column", gap: 6 }, [
        text(when(e.startTime, e.endTime), { fontSize: 28, fontWeight: 700 }),
        text(e.location, { fontSize: 24, opacity: 0.82, lineClamp: 1 }),
      ]),
    ]),
    box({
      width: H, height: H, display: "flex", alignItems: "center", justifyContent: "center",
      backgroundColor: fg === INK ? "rgba(255,255,255,0.2)" : "rgba(0,0,0,0.14)",
    }, [text(glyph(e.title), { fontSize: 400, fontWeight: 700, lineHeight: 1 })]),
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

export const renderCover = (e: Cover) => render(cover(e, icon), { width: W, height: H, format: "png", fonts });

// .env 裡留空的值當成沒設定
const API = process.env.KOIKOI_API || "http://localhost:8080";
const PUBLIC_URL = process.env.KOIKOI_PUBLIC_URL?.replace(/\/$/, "");
const INDEX = new URL(`${process.env.KOIKOI_WEB_DIST || "./dist"}/`.replace(/\/+$/, "/"), import.meta.url);

async function fetchEvent(id: string): Promise<Ev | null> {
  const res = await fetch(`${API}/api/events/${id}`, { headers: { Accept: "application/json" }, signal: AbortSignal.timeout(5000) });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`api ${res.status}`);
  return res.json();
}

// shortcut: 整包清空而不是 LRU，活動數上千時再換
// ETag 加上啟動時間：改了封面樣式重啟後，瀏覽器不會拿舊圖的 304
const BOOT = Date.now().toString(36);
const covers = new Map<string, { etag: string; png: Uint8Array }>();

const server = createServer(async (req, res) => {
  const path = new URL(req.url ?? "/", "http://x").pathname;
  const img = path.match(/^\/covers\/([A-Za-z0-9]{1,32})\.png$/);
  const page = path.match(/^\/events\/([A-Za-z0-9]{1,32})\/?$/);
  try {
    if (req.method !== "GET" && req.method !== "HEAD") {
      res.writeHead(405, { Allow: "GET, HEAD" }).end();
    } else if (img) {
      const e = await fetchEvent(img[1]);
      if (!e) return void res.writeHead(404).end();
      const fields: Cover = { id: e.id, title: e.title, unit: e.unit, location: e.location, startTime: e.startTime, endTime: e.endTime };
      const etag = `"${createHash("sha1").update(BOOT + JSON.stringify(fields)).digest("base64url")}"`;
      const headers = { ETag: etag, "Cache-Control": "public, max-age=60, stale-while-revalidate=600" };
      if (req.headers["if-none-match"] === etag) return void res.writeHead(304, headers).end();
      let hit = covers.get(e.id);
      if (hit?.etag !== etag) {
        if (covers.size >= 500) covers.clear();
        hit = { etag, png: await renderCover(fields) };
        covers.set(e.id, hit);
      }
      res.writeHead(200, { ...headers, "Content-Type": "image/png", "Content-Length": hit.png.byteLength });
      res.end(req.method === "HEAD" ? undefined : hit.png);
    } else if (page) {
      let html = await readFile(new URL("index.html", INDEX), "utf8");
      const e = await fetchEvent(page[1]);
      if (e) {
        const origin = PUBLIC_URL || `http://${req.headers.host}`;
        const description = `${when(e.startTime, e.endTime)}，${e.location}`;
        const meta = [
          `<meta property="og:type" content="website" />`,
          `<meta property="og:site_name" content="KoiKoi" />`,
          `<meta property="og:title" content="${escape(e.title)}" />`,
          `<meta property="og:description" content="${escape(description)}" />`,
          `<meta property="og:url" content="${escape(`${origin}/events/${e.id}`)}" />`,
          `<meta property="og:image" content="${escape(`${origin}/covers/${e.id}.png`)}" />`,
          `<meta property="og:image:width" content="${W}" />`,
          `<meta property="og:image:height" content="${H}" />`,
          `<meta name="twitter:card" content="summary_large_image" />`,
          `<meta name="description" content="${escape(description)}" />`,
        ].join("\n    ");
        html = html
          .replace("<title>KoiKoi</title>", `<title>${escape(e.title)} - KoiKoi</title>`)
          .replace("</head>", `  ${meta}\n  </head>`);
      }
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
