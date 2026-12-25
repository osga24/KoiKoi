import { lazy, Suspense, use, useState, type CSSProperties, type ReactNode } from "react";
import { Form, Link, redirect, useActionData, useLoaderData, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { api, failure, type Announcement, type Category, type Certificate, type EventDetail, type EventSummary, type Unit } from "../api";
import { Alert, Confirm, Cover, EventList, ShareLink, Icon, Status, Submit, Thumb, UnitMark, day, dayLabel, hours, time, useMe } from "../ui";
import { NotifyButton } from "../push";

export async function exploreLoader({ request }: LoaderFunctionArgs) {
  const params = new URL(request.url).searchParams;
  const q = params.get("q")?.trim() ?? "";
  const category = params.get("category") ?? "";
  const get = <T,>(path: string) => api<T>(path, { signal: request.signal });
  // 分類在前端篩，才知道哪些分類有活動；篩選時只看結果，不載公告
  const [events, categories, news] = await Promise.all([
    get<EventSummary[]>(`/api/events${q ? `?q=${encodeURIComponent(q)}` : ""}`),
    get<Category[]>("/api/categories"),
    q || category ? [] : get<Announcement[]>("/api/announcements"),
  ]);
  return { q, category, events, categories, news };
}

const SOON = 7 * 24 * 3600e3;

export function Explore() {
  const { q, category, events, categories, news } = useLoaderData<typeof exploreLoader>();
  const me = useMe();
  const filtering = !!(q || category);
  const shown = category ? events.filter((e) => e.category === category) : events;
  // 列表依開始時間排序，七天內的剛好是開頭一段，其餘留給時間軸
  const soon = filtering ? [] : events.filter((e) => Date.parse(e.startTime.slice(0, 16)) - Date.now() < SOON).slice(0, 6);
  const rest = shown.slice(soon.length);
  const tabs = categories.filter((c) => c.id === category || events.some((e) => e.category === c.id));
  const href = (c: string) => {
    const s = new URLSearchParams({ ...(q && { q }), ...(c && { category: c }) }).toString();
    return s ? `/?${s}` : "/";
  };
  const label = categories.find((c) => c.id === category)?.label;

  return (
    <>
      <div className="page-head row">
        <h1>探索</h1>
        <Form role="search" className="search" key={q}>
          <label className="visually-hidden" htmlFor="q">搜尋活動</label>
          <input id="q" name="q" type="search" defaultValue={q} placeholder="搜尋活動" enterKeyHint="search" />
          {category && <input type="hidden" name="category" value={category} />}
          <button className="btn btn--quiet">搜尋</button>
        </Form>
      </div>
      {tabs.length > 0 && (
        <nav className="home-cats" aria-label="活動分類">
          {[{ id: "", label: "全部" }, ...tabs].map((c) => (
            <Link key={c.id} to={href(c.id)} aria-current={c.id === category ? "page" : undefined} preventScrollReset>{c.label}</Link>
          ))}
        </nav>
      )}
      {news.length > 0 && (
        <section className="home-section" aria-labelledby="news">
          <h2 id="news">公告</h2>
          <ul className="list home-news">
            {news.map((a) => <li key={a.id}><News a={a} /></li>)}
          </ul>
        </section>
      )}
      {soon.length > 0 && (
        <section className="home-section" aria-labelledby="soon">
          <h2 id="soon">即將開始</h2>
          <ul className="home-shelf">
            {soon.map((e) => (
              <li key={e.id} className="home-pick" data-status={e.status} style={{ "--unit": e.unit.color } as CSSProperties}>
                <Thumb e={e} />
                <p className="meta num line">
                  {e.status === "ONGOING" ? <Status e={e} /> : <>{dayLabel(e.startTime.slice(0, 10))} {time(e.startTime)}</>}
                  {e.status === "FULL" && <Status e={e} />}
                </p>
                <h3><Link to={`/events/${e.id}`} viewTransition>{e.title}</Link></h3>
                <p className="meta line"><UnitMark unit={e.unit} />{e.unit.name}</p>
              </li>
            ))}
          </ul>
        </section>
      )}
      {(rest.length > 0 || soon.length === 0) && (
        <section className="home-section" aria-labelledby="all">
          {filtering
            ? <h2 id="all" className="visually-hidden">搜尋結果</h2>
            : <h2 id="all">{soon.length ? "更多活動" : "近期活動"}</h2>}
          {q && me && events.length === 0
            ? <Ask key={q} q={q} category={category} empty={<p>找不到「{q}」</p>} />
            : (
              <EventList
                events={rest}
                empty={q ? <p>找不到「{q}」</p> : label ? <p>目前沒有{label}活動</p> : <p>目前沒有即將舉行的活動</p>}
              />
            )}
        </section>
      )}
    </>
  );
}

// 記住剛問過的句子：看完活動按返回不用再等，也不會重複扣每日次數
const asked = new Map<string, Promise<EventSummary[]>>();
const REMEMBER = 5 * 60e3;

/** 請伺服器理解整句話來找活動；失敗或達到每日上限都當成沒找到。 */
function ask(q: string) {
  let found = asked.get(q);
  if (!found) {
    found = api<EventSummary[]>("/api/events/search", { method: "POST", body: { q } }).catch(() => {
      asked.delete(q);
      return [];
    });
    asked.set(q, found);
    setTimeout(() => asked.delete(q), REMEMBER);
  }
  return found;
}

/** 關鍵字找不到時改用整句話找。 */
function Ask({ q, category, empty }: { q: string; category: string; empty: ReactNode }) {
  // 放在 Suspense 外面，等待中重新渲染才會是同一個 promise
  const [found] = useState(() => ask(q));
  return (
    <Suspense fallback={<div className="empty" role="status"><p>尋找中</p></div>}>
      <Found found={found} category={category} empty={empty} />
    </Suspense>
  );
}

function Found({ found, category, empty }: { found: Promise<EventSummary[]>; category: string; empty: ReactNode }) {
  const events = use(found);
  return <EventList events={category ? events.filter((e) => e.category === category) : events} empty={empty} />;
}

/** 公告：有內容才能展開。 */
function News({ a }: { a: Announcement }) {
  const head = (
    <>
      <UnitMark unit={a.unit} />
      <span><b>{a.title}</b><span className="meta">{a.unit.name} · {day(a.createdAt)}</span></span>
    </>
  );
  if (!a.body) return <div className="news-head">{head}</div>;
  return (
    <details>
      <summary className="news-head">{head}</summary>
      <p className="prose">{a.body}</p>
    </details>
  );
}

// marked 有 19 KB（gzip），只在活動頁載入；和活動資料同時下載，還沒好時先顯示原文
const loadMarkdown = () => import("../markdown").then((m) => ({ default: m.Markdown }));
export const Markdown = lazy(loadMarkdown);

export const eventLoader = ({ params, request }: LoaderFunctionArgs) => {
  loadMarkdown();
  return api<EventDetail>(`/api/events/${params.id}`, { signal: request.signal });
};

export async function eventAction({ params, request }: ActionFunctionArgs) {
  const form = await request.formData();
  try {
    if (form.get("intent") === "certificate") {
      const c = await api<Certificate>(`/api/events/${params.id}/certificate`, { method: "POST" });
      return redirect(`/certificates/${c.code}`);
    }
    await api(`/api/events/${params.id}/registration`, form.get("intent") === "cancel"
      ? { method: "DELETE" }
      : { method: "POST", body: { inviteCode: form.get("inviteCode") } });
    return null;
  } catch (e) {
    return failure(e, request);
  }
}

export function EventPage() {
  const e = useLoaderData<typeof eventLoader>();
  const me = useMe();
  const reg = e.registration?.active ? e.registration : null;
  // 自動封面的分欄、置中版型已經畫了圖示，再放一次會重複
  const icon = e.imageId && (e.bannerId || e.coverLayout === "POSTER");
  return (
    <article className="event tinted" style={{ "--tint": e.unit.color } as CSSProperties}>
      <title>{`${e.title} - KoiKoi`}</title>
      {e.bannerId
        ? <img className="cover" src={`/api/images/${e.bannerId}`} alt="" width={1200} height={630} fetchPriority="high" decoding="async" />
        : <Cover id={e.id} className="cover" />}
      <div className="event-head">
        <h1>{e.title}</h1>
        <div className="row host-row">
          <p className="host"><UnitMark unit={e.unit} /><Link to={`/units/${e.unit.id}`}>{e.unit.name}</Link></p>
          <ShareLink path={`/events/${e.id}`} title={e.title} />
        </div>
      </div>
      {/* 畫面上排在標題前面；原始碼放在標題後，讀螢幕軟體從標題往下念才會念到 */}
      <div className="event-id">
        {icon && <img className="event-icon" src={`/api/images/${e.imageId}`} alt="" width={640} height={640} decoding="async" />}
        <dl className="facts">
          <div>
            <dt className="visually-hidden">時間</dt>
            <dd><Icon name="calendar" /><span><b>{day(e.startTime)}</b> <span className="meta num">{hours(e.startTime, e.endTime)}</span></span></dd>
          </div>
          <div>
            <dt className="visually-hidden">地點</dt>
            <dd><Icon name="pin" /><b>{e.location}</b></dd>
          </div>
        </dl>
      </div>
      <section className="reg" aria-labelledby="reg">
        <h2 id="reg">報名</h2>
        <dl>
          <div><dt>名額</dt><dd className="num">{e.registered} / {e.capacity}</dd></div>
          {e.creditHours != null && <div><dt>認證時數</dt><dd className="num">{e.creditHours} 小時</dd></div>}
        </dl>
        <Alert data={useActionData()} />
        <div className="row actions">
          {reg?.checkedInAt ? (
            <p className="state" data-tone="ok">已報到 {time(reg.checkedInAt)}</p>
          ) : reg ? (
            <>
              <p className="state">已報名</p>
              {e.status !== "ENDED" && e.status !== "CANCELLED" && (
                <>
                  <Link className="btn" to="/me/ticket"><Icon name="qr" />報到 QR</Link>
                  <NotifyButton />
                </>
              )}
              {e.canCancel && <Confirm label="取消報名" title={`取消「${e.title}」的報名？`} confirm="取消報名" intent="cancel" />}
            </>
          ) : e.canRegister && e.inviteOnly ? (
            <Form method="post" className="stack">
              <div className="field">
                <label htmlFor="inviteCode">邀請碼</label>
                <input id="inviteCode" name="inviteCode" required maxLength={20} autoComplete="off"
                  autoCapitalize="characters" autoCorrect="off" spellCheck={false} enterKeyHint="go" />
              </div>
              <Submit name="intent" value="register">報名</Submit>
            </Form>
          ) : e.canRegister ? (
            <Form method="post"><Submit name="intent" value="register">報名</Submit></Form>
          ) : !me && e.status === "OPEN" ? (
            <Link className="btn" to={`/login?next=/events/${e.id}`}>登入後報名</Link>
          ) : (
            <p className="tag" data-status={e.status}>{e.statusLabel}</p>
          )}
          {e.feedback === "OPEN" && <Link className="btn" to={`/events/${e.id}/feedback`}>填寫回饋</Link>}
          {e.feedback === "ANSWERED" && <p className="state" data-tone="ok">已填寫回饋</p>}
          {e.certificate === "AVAILABLE" && (
            <Form method="post"><Submit className="btn btn--line" name="intent" value="certificate">參與證明</Submit></Form>
          )}
          {e.certificate === "NEEDS_FEEDBACK" && <p className="state">填寫回饋問卷後才能取得參與證明</p>}
          {e.canManage && <Link className="btn btn--quiet" to={`/manage/events/${e.id}`}>管理活動</Link>}
        </div>
      </section>
      {e.description && (
        <section className="about" aria-labelledby="about">
          <h2 id="about">活動說明</h2>
          <Suspense fallback={<div className="prose">{e.description}</div>}>
            <Markdown text={e.description} />
          </Suspense>
        </section>
      )}
    </article>
  );
}

export const unitLoader = ({ params, request }: LoaderFunctionArgs) =>
  api<{ unit: Unit; events: EventSummary[] }>(`/api/units/${params.id}`, { signal: request.signal });

export function UnitPage() {
  const { unit, events } = useLoaderData<typeof unitLoader>();
  return (
    <>
      <title>{`${unit.name} - KoiKoi`}</title>
      <div className="page-head unit-head tinted" style={{ "--tint": unit.color } as CSSProperties}>
        <UnitMark unit={unit} />
        <h1>{unit.name}</h1>
        <p className="meta">{unit.typeLabel}</p>
        {unit.description && <p className="prose">{unit.description}</p>}
      </div>
      <EventList events={events} empty={<p>還沒有活動</p>} showUnit={false} />
    </>
  );
}
