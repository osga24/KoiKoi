import { test } from "node:test";
import assert from "node:assert/strict";
import { render } from "takumi-js";
import { cover, glyph, renderCover, textOn } from "./cover.ts";
import { escape, H, originOf, W, when, withOg } from "./og.ts";

test("字色挑對比高的那個", () => {
  assert.equal(textOn("#1971c2"), "#ffffff");
  assert.equal(textOn("#ffd43b"), "#14203e");
});

test("時間格式和網頁一致", () => {
  assert.equal(when("2026-12-21T13:30:00", "2026-12-21T15:30:00"), "12/21（週一） 13:30–15:30");
  assert.equal(when("2026-12-21T09:00:00", "2026-12-22T17:00:00"), "12/21（週一） 09:00 至 12/22（週二） 17:00");
});

test("大字跳過標點", () => {
  assert.equal(glyph("【快閃】吉他社"), "快");
  assert.equal(glyph("2027 迎新"), "2");
  assert.equal(glyph("！？"), "K");
});

test("跳脫 HTML", () => {
  assert.equal(escape(`"><script>&'`), "&#34;&#62;&#60;script&#62;&#38;&#39;");
});

test("分享預覽的網址：對外網址優先，其次是通道或反向代理帶來的標頭", () => {
  assert.equal(originOf({ host: "localhost:5173" }), "http://localhost:5173");
  assert.equal(originOf({ host: "localhost:5173", "x-forwarded-host": "koi.ga24.me", "x-forwarded-proto": "https" }), "https://koi.ga24.me");
  assert.equal(originOf({ host: "x", "x-forwarded-host": "a.tw, b.tw" }), "http://a.tw");
  assert.equal(originOf({ host: "x" }, "https://koikoi.tw/"), "https://koikoi.tw");
  assert.equal(originOf({ host: "x" }, ""), "http://x");
});

test("og 標籤插進 head 而且有跳脫", () => {
  const html = withOg("<head><title>KoiKoi</title></head>", {
    id: "E1", title: `<b>"講座"</b>`, unit: { name: "u", color: "#000000" }, location: "A&B",
    startTime: "2026-12-21T13:30:00", endTime: "2026-12-21T15:30:00",
  }, "https://koikoi.tw");
  assert.match(html, /<title>&#60;b&#62;&#34;講座&#34;&#60;\/b&#62; - KoiKoi<\/title>/);
  assert.match(html, /og:image" content="https:\/\/koikoi.tw\/covers\/E1.png"/);
  assert.match(html, /og:description" content="12\/21（週一） 13:30–15:30，A&#38;B"/);
  assert.ok(html.trimEnd().endsWith("</head>"));
});

test("有橫幅時分享預覽用橫幅", () => {
  const html = withOg("<head></head>", {
    id: "E1", title: "t", unit: { name: "u", color: "#000000" }, location: "l",
    startTime: "2026-12-21T13:30:00", endTime: "2026-12-21T15:30:00", bannerId: "b-1",
  }, "https://koikoi.tw");
  assert.match(html, /og:image" content="https:\/\/koikoi.tw\/api\/images\/b-1"/);
});

test("畫得出 PNG", async () => {
  const png = Buffer.from(await renderCover({
    id: "E0001", title: "資安講座：從 CTF 看網路攻防", unit: { name: "資訊管理系", color: "#1971c2" },
    location: "管理學院 MA101 國際會議廳", startTime: "2026-12-21T13:30:00", endTime: "2026-12-21T15:30:00",
  }));
  assert.equal(png.subarray(1, 4).toString(), "PNG");
  assert.equal(png.readUInt32BE(16), W);
  assert.equal(png.readUInt32BE(20), H);
});

test("活動圖片畫在右邊方塊，不是正方形就從中間裁", async () => {
  const ev = {
    id: "E0001", title: "資安講座", unit: { name: "資訊管理系", color: "#1971c2" },
    location: "MA101", startTime: "2026-12-21T13:30:00", endTime: "2026-12-21T15:30:00",
  };
  // 3:1 的紅綠藍直條，從中間裁成正方形後只剩綠色
  const stripe = (backgroundColor: string) => ({ type: "container" as const, style: { width: 100, height: 100, backgroundColor }, children: [] });
  const art = await render({ type: "container", style: { width: 300, height: 100, display: "flex" }, children: ["#ff0000", "#00ff00", "#0000ff"].map(stripe) },
    { width: 300, height: 100, format: "jpeg" });
  assert.equal(Buffer.from(art).subarray(0, 3).toString("hex"), "ffd8ff");
  const rgba = Buffer.from(await render(cover(ev, art, art), { width: W, height: H, format: "raw" }));
  const at = (x: number, y: number) => [...rgba.subarray((y * W + x) * 4, (y * W + x) * 4 + 3)];
  for (const x of [W - H + 10, W - 10]) {
    const [r, g, b] = at(x, H / 2);
    assert.ok(g > 200 && r < 60 && b < 60, `(${x}) ${[r, g, b]}`);
  }
});

test("版型和封面顏色；預覽沒填時間也畫得出來", async () => {
  const ev = { id: "", title: "期末音樂會", unit: { name: "吉他社", color: "#1971c2" }, location: "", startTime: "", endTime: "", coverColor: "#f4efe6" };
  const raw = async (coverLayout: string) => Buffer.from(await render(cover({ ...ev, coverLayout }, new Uint8Array()), { width: W, height: H, format: "raw" }));
  for (const layout of ["SPLIT", "POSTER", "CENTER"]) {
    const rgba = await raw(layout);
    // 左下角是背景：用自訂的米白，不是單位的藍
    assert.deepEqual([...rgba.subarray(((H - 4) * W + 4) * 4, ((H - 4) * W + 4) * 4 + 3)], [0xf4, 0xef, 0xe6], layout);
  }
});
