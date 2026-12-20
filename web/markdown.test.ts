import { test } from "node:test";
import assert from "node:assert/strict";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { Markdown } from "./src/markdown.ts";

const md = (text: string) => renderToStaticMarkup(createElement(Markdown, { text })).replace(/^<div class="prose md">|<\/div>$/g, "");

test("清單、粗體、小標、連結", () => {
  assert.equal(md("# 活動內容\n- **帶筆電**\n- 第二項\n\n1. 報到\n2. 開始"),
    "<h3>活動內容</h3><ul><li><strong>帶筆電</strong></li><li>第二項</li></ul><ol><li>報到</li><li>開始</li></ol>");
  assert.equal(md("[報名表](https://forms.gle/x) 或 https://koikoi.tw"),
    '<p><a href="https://forms.gle/x" target="_blank" rel="noopener noreferrer">報名表</a> 或 <a href="https://koikoi.tw" target="_blank" rel="noopener noreferrer">https://koikoi.tw</a></p>');
});

test("以前的純文字說明：換行照舊", () => {
  assert.equal(md("第一行\n第二行\n\n第二段"), "<p>第一行<br/>第二行</p><p>第二段</p>");
});

test("時程表放在可以左右捲動的區塊", () => {
  assert.equal(md("| 時間 | 內容 |\n|---|---|\n| 13:30 | 報到 |"),
    '<div class="scroller" tabindex="0" role="region" aria-label="表格"><table><thead><tr><th scope="col">時間</th><th scope="col">內容</th></tr></thead>'
    + "<tbody><tr><td>13:30</td><td>報到</td></tr></tbody></table></div>");
});

test("HTML、危險連結只是文字；圖片只收 https", () => {
  const html = md('<script>alert(1)</script>\n\n<img src=x onerror=alert(1)> [點我](javascript:alert(1)) ![圖](https://x.tw/a.png) ![壞圖](/a.png) ![js](javascript:alert(1))');
  assert.doesNotMatch(html, /<script|<img src="x|href="javascript|src="\/a.png|src="javascript/);
  assert.match(html, /&lt;script&gt;alert\(1\)&lt;\/script&gt;/);
  assert.match(html, /\[點我\]\(javascript:alert\(1\)\)/);
  assert.match(html, /<img src="https:\/\/x.tw\/a.png" alt="圖" loading="lazy" decoding="async" referrerPolicy="no-referrer"\/> 壞圖 js/);
});

test("斜體、刪除線、程式碼、引言、分隔線、待辦清單", () => {
  assert.equal(md("*注意* ~~舊的~~ `<b>&`"), "<p><em>注意</em> <del>舊的</del> <code>&lt;b&gt;&amp;</code></p>");
  assert.equal(md("```mermaid\ngraph TD\n  A --> B\n```"),
    '<div class="scroller" tabindex="0" role="region" aria-label="程式碼"><pre><code>graph TD\n  A --&gt; B</code></pre></div>');
  assert.equal(md("> 一\n>> 二\n\n---"), "<blockquote><p>一</p><blockquote><p>二</p></blockquote></blockquote><hr/>");
  assert.equal(md("- [x] 帶筆電\n- [ ] 帶水壺"),
    '<ul><li><input type="checkbox" disabled="" checked=""/>帶筆電</li><li><input type="checkbox" disabled=""/>帶水壺</li></ul>');
  assert.equal(md("[報名][f]\n\n[f]: https://forms.gle/x"),
    '<p><a href="https://forms.gle/x" target="_blank" rel="noopener noreferrer">報名</a></p>');
});
