// 活動分享預覽（og 標籤）：正式環境由 cover.ts、開發時由 Vite 外掛加到 /events/:id 的 HTML
export const W = 1200;
export const H = 630;
export const EVENT_PAGE = /^\/events\/([A-Za-z0-9]{1,32})\/?$/;

export type Ev = { id: string; title: string; unit: { name: string; color: string }; location: string; startTime: string; endTime: string; imageId?: string | null; bannerId?: string | null;
  coverColor?: string | null; coverLayout?: string | null;
};

// 後端給台北時間、不帶時區；當成 UTC 解析再用 UTC 格式化，結果和主機時區無關
const dayFmt = new Intl.DateTimeFormat("zh-TW", { month: "numeric", day: "numeric", weekday: "short", timeZone: "UTC" });
const day = (s: string) => dayFmt.format(new Date(`${s.slice(0, 16)}Z`));
const time = (s: string) => s.slice(11, 16);
export const when = (start: string, end: string) =>
  start.slice(0, 10) === end.slice(0, 10)
    ? `${day(start)} ${time(start)}–${time(end)}`
    : `${day(start)} ${time(start)} 至 ${day(end)} ${time(end)}`;

export const escape = (s: string) => s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

export async function fetchEvent(api: string, id: string): Promise<Ev | null> {
  const res = await fetch(`${api}/api/events/${id}`, { headers: { Accept: "application/json" }, signal: AbortSignal.timeout(5000) });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`api ${res.status}`);
  return res.json();
}

type Headers = Record<string, string | string[] | undefined>;
const first = (v: string | string[] | undefined) => String(v ?? "").split(",")[0].trim();
// 分享預覽的圖片要完整網址；沒設定對外網址時，用反向代理或通道帶來的 X-Forwarded-* 組
export const originOf = (h: Headers, publicUrl?: string) =>
  publicUrl?.replace(/\/$/, "") || `${first(h["x-forwarded-proto"]) || "http"}://${first(h["x-forwarded-host"]) || first(h.host)}`;

export function withOg(html: string, e: Ev, origin: string) {
  const description = `${when(e.startTime, e.endTime)}，${e.location}`;
  const meta = [
    `<meta property="og:type" content="website" />`,
    `<meta property="og:site_name" content="KoiKoi" />`,
    `<meta property="og:title" content="${escape(e.title)}" />`,
    `<meta property="og:description" content="${escape(description)}" />`,
    `<meta property="og:url" content="${escape(`${origin}/events/${e.id}`)}" />`,
    // 橫幅上傳時已裁成 W×H
    `<meta property="og:image" content="${escape(e.bannerId ? `${origin}/api/images/${e.bannerId}` : `${origin}/covers/${e.id}.png`)}" />`,
    `<meta property="og:image:width" content="${W}" />`,
    `<meta property="og:image:height" content="${H}" />`,
    `<meta name="twitter:card" content="summary_large_image" />`,
    `<meta name="description" content="${escape(description)}" />`,
  ].join("\n    ");
  return html
    .replace("<title>KoiKoi</title>", `<title>${escape(e.title)} - KoiKoi</title>`)
    .replace("</head>", `  ${meta}\n  </head>`);
}
