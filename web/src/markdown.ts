// 活動說明的 Markdown：不撐開版面的語法都畫出來，標題一律縮成小標，HTML 照原文顯示。
// 交給 React 建元素、不用 innerHTML，所以原文裡的 HTML 只會是文字。
// 用 createElement 而不是 JSX，node --test 才能直接跑（markdown.test.ts）
import { createElement as h, Fragment, type ReactNode } from "react";
import { lexer, type Token, type Tokens } from "marked";

// breaks：單一換行也斷行，以前用純文字寫的說明排版不變
const OPTIONS = { gfm: true, breaks: true };

const safeHref = (href: string) => /^https?:\/\//i.test(href);

// 待辦清單的勾選框只是顯示，不能按
const box = (checked: boolean, key: number) => h("input", { key, type: "checkbox", checked, disabled: true });

// 表格、程式碼太寬時只有自己左右捲動，不撐開頁面；能捲動就要能用鍵盤聚焦
const scroller = (key: number, label: string, child: ReactNode) =>
  h("div", { key, className: "scroller", tabIndex: 0, role: "region", "aria-label": label }, child);

function inline(tokens: Token[] = []): ReactNode[] {
  return tokens.map((t, key) => {
    switch (t.type) {
      case "strong":
        return h("strong", { key }, inline(t.tokens));
      case "link":
        return safeHref(t.href)
          ? h("a", { key, href: t.href, target: "_blank", rel: "noopener noreferrer" }, inline(t.tokens))
          : h(Fragment, { key }, t.raw);
      case "em":
      case "del":
        return h(t.type, { key }, inline(t.tokens));
      case "codespan":
        return h("code", { key }, t.text);
      // 只接受 https 圖片；不給來源網站知道是從哪一頁看的
      case "image":
        return /^https:\/\//i.test(t.href)
          ? h("img", { key, src: t.href, alt: t.text, title: t.title ?? undefined, loading: "lazy", decoding: "async", referrerPolicy: "no-referrer" })
          : t.text;
      case "checkbox":
        return box(t.checked, key);
      case "br":
        return h("br", { key });
      case "text":
        return t.tokens ? h(Fragment, { key }, inline(t.tokens)) : t.text;
      case "escape":
        return t.text;
      default:
        return t.raw;
    }
  });
}

function cells(row: Tokens.TableCell[], tag: "th" | "td") {
  return row.map((c, key) => h(tag, { key, scope: tag === "th" ? "col" : undefined }, inline(c.tokens)));
}

function blocks(tokens: Token[] = []): ReactNode[] {
  return tokens.map((t, key) => {
    switch (t.type) {
      case "paragraph":
        return h("p", { key }, inline(t.tokens));
      // 不管幾個 #，都是「活動說明」底下的小標
      case "heading":
        return h("h3", { key }, inline(t.tokens));
      case "list":
        return h(t.ordered ? "ol" : "ul", { key, start: t.ordered && t.start !== 1 && t.start !== "" ? t.start : undefined },
          t.items.map((item: Tokens.ListItem, i: number) => h("li", { key: i }, blocks(item.tokens))));
      case "table":
        return scroller(key, "表格",
          h("table", null,
            h("thead", null, h("tr", null, cells(t.header, "th"))),
            h("tbody", null, t.rows.map((row: Tokens.TableCell[], i: number) => h("tr", { key: i }, cells(row, "td"))))));
      // mermaid 之類的圖表也只當程式碼顯示
      case "code":
        return scroller(key, "程式碼", h("pre", null, h("code", null, t.text)));
      case "blockquote":
        return h("blockquote", { key }, blocks(t.tokens));
      case "hr":
        return h("hr", { key });
      case "checkbox":
        return box(t.checked, key);
      case "text":
        return h(Fragment, { key }, t.tokens ? inline(t.tokens) : t.text);
      // 參考式連結的定義在 lexer 已經套用到連結上
      case "space":
      case "def":
        return null;
      default:
        return h("p", { key }, t.raw.trim());
    }
  });
}

export function Markdown({ text }: { text: string }) {
  return h("div", { className: "prose md" }, blocks(lexer(text, OPTIONS)));
}
