// 分享預覽（og 標籤）：正式環境由 cover.ts、開發時由 Vite 外掛加到 /events/:id、/users/:key 和 /certificates/:code 的 HTML
export const W = 1200;
export const H = 630;
export const EVENT_PAGE = /^\/events\/([A-Za-z0-9]{1,32})\/?$/;
// 使用者 ID 或自訂 ID
export const USER_PAGE = /^\/users\/([A-Za-z0-9_]{1,32})\/?$/;
export const CERT_PAGE = /^\/certificates\/([A-Za-z0-9]{1,32})\/?$/;

export type User = { id: string; handle: string | null; name: string; avatarId: string | null; bio: string; totalCount: number; totalHours: number };

export type Ev = { id: string; title: string; unit: { name: string; color: string }; location: string; startTime: string; endTime: string; imageId?: string | null; bannerId?: string | null;
  coverColor?: string | null; coverLayout?: string | null;
};

export type Cert = { code: string; valid: boolean; name: string; event: Ev & { creditHours: number | null }; checkedInAt: string | null };

// 後端給台北時間、不帶時區；當成 UTC 解析再用 UTC 格式化，結果和主機時區無關
const dayFmt = new Intl.DateTimeFormat("zh-TW", { month: "numeric", day: "numeric", weekday: "short", timeZone: "UTC" });
const day = (s: string) => dayFmt.format(new Date(`${s.slice(0, 16)}Z`));
const time = (s: string) => s.slice(11, 16);
export const when = (start: string, end: string) =>
  start.slice(0, 10) === end.slice(0, 10)
    ? `${day(start)} ${time(start)}–${time(end)}`
    : `${day(start)} ${time(start)} 至 ${day(end)} ${time(end)}`;

export const escape = (s: string) => s.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

async function getJson<T>(url: string): Promise<T | null> {
  const res = await fetch(url, { headers: { Accept: "application/json" }, signal: AbortSignal.timeout(5000) });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`api ${res.status}`);
  return res.json();
}
export const fetchEvent = (api: string, id: string) => getJson<Ev>(`${api}/api/events/${id}`);
// 沒開公開個人檔案也是 404
export const fetchUser = (api: string, key: string) => getJson<User>(`${api}/api/users/${encodeURIComponent(key)}`);
export const fetchCertificate = (api: string, code: string) => getJson<Cert>(`${api}/api/certificates/${code}`);

type Headers = Record<string, string | string[] | undefined>;
const first = (v: string | string[] | undefined) => String(v ?? "").split(",")[0].trim();
// 分享預覽的圖片要完整網址；沒設定對外網址時，用反向代理或通道帶來的 X-Forwarded-* 組
export const originOf = (h: Headers, publicUrl?: string) =>
  publicUrl?.replace(/\/$/, "") || `${first(h["x-forwarded-proto"]) || "http"}://${first(h["x-forwarded-host"]) || first(h.host)}`;

type Og = { type: string; title: string; description: string; url: string; image: string };
function og(html: string, o: Og) {
  const meta = [
    `<meta property="og:type" content="${o.type}" />`,
    `<meta property="og:site_name" content="KoiKoi" />`,
    `<meta property="og:title" content="${escape(o.title)}" />`,
    `<meta property="og:description" content="${escape(o.description)}" />`,
    `<meta property="og:url" content="${escape(o.url)}" />`,
    `<meta property="og:image" content="${escape(o.image)}" />`,
    `<meta property="og:image:width" content="${W}" />`,
    `<meta property="og:image:height" content="${H}" />`,
    `<meta name="twitter:card" content="summary_large_image" />`,
    `<meta name="description" content="${escape(o.description)}" />`,
  ].join("\n    ");
  return html
    .replace("<title>KoiKoi</title>", `<title>${escape(o.title)} - KoiKoi</title>`)
    .replace("</head>", `  ${meta}\n  </head>`);
}

export const withOg = (html: string, e: Ev, origin: string) => og(html, {
  type: "website", title: e.title, description: `${when(e.startTime, e.endTime)}，${e.location}`, url: `${origin}/events/${e.id}`,
  // 橫幅上傳時已裁成 W×H
  image: e.bannerId ? `${origin}/api/images/${e.bannerId}` : `${origin}/covers/${e.id}.png`,
});

export function withUserOg(html: string, u: User, origin: string) {
  const key = u.handle ?? u.id;
  return og(html, {
    type: "profile", title: u.name, description: u.bio.trim() || `參與 ${u.totalCount} 場活動，累計 ${u.totalHours} 小時`,
    url: `${origin}/users/${key}`, image: `${origin}/covers/users/${key}.png`,
  });
}

// 失效的證明和證明頁一樣不放姓名
export function withCertOg(html: string, c: Cert, origin: string) {
  const e = c.event;
  return og(html, {
    type: "website", title: c.valid ? `${c.name}的參與證明` : "參與證明（已失效）",
    description: `${e.unit.name}「${e.title}」，${when(e.startTime, e.endTime)}`,
    url: `${origin}/certificates/${c.code}`, image: `${origin}/covers/certificates/${c.code}.png`,
  });
}

// 網址是活動頁、公開個人頁或證明頁時，回傳替 HTML 加上 og 標籤的函式；其他網址或查不到時回 null
export async function ogFor(api: string, path: string): Promise<((html: string, origin: string) => string) | null> {
  const id = path.match(EVENT_PAGE)?.[1];
  if (id) {
    const e = await fetchEvent(api, id);
    return e && ((html, origin) => withOg(html, e, origin));
  }
  const key = path.match(USER_PAGE)?.[1];
  if (key) {
    const u = await fetchUser(api, key);
    return u && ((html, origin) => withUserOg(html, u, origin));
  }
  const code = path.match(CERT_PAGE)?.[1];
  if (code) {
    const c = await fetchCertificate(api, code);
    return c && ((html, origin) => withCertOg(html, c, origin));
  }
  return null;
}
