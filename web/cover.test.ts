import { test } from "node:test";
import assert from "node:assert/strict";
import { escape, glyph, H, renderCover, textOn, W, when } from "./cover.ts";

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

test("畫得出 PNG", async () => {
  const png = Buffer.from(await renderCover({
    id: "E0001", title: "資安講座：從 CTF 看網路攻防", unit: { name: "資訊管理系", color: "#1971c2" },
    location: "管理學院 MA101 國際會議廳", startTime: "2026-12-21T13:30:00", endTime: "2026-12-21T15:30:00",
  }));
  assert.equal(png.subarray(1, 4).toString(), "PNG");
  assert.equal(png.readUInt32BE(16), W);
  assert.equal(png.readUInt32BE(20), H);
});
