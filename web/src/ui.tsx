import { useEffect, useId, useRef, useState, type CSSProperties, type ReactNode, type RefObject } from "react";
import { Form, Link, useActionData, useBeforeUnload, useBlocker, useNavigation, useRouteLoaderData, type Blocker } from "react-router";
import type { EventSummary, Failure, Me, UnitRef } from "./api";

export const useMe = () => (useRouteLoaderData("root") as { user: Me | null }).user;

const dayFmt = new Intl.DateTimeFormat("zh-TW", { month: "numeric", day: "numeric", weekday: "short" });
const dateFmt = new Intl.DateTimeFormat("zh-TW", { month: "long", day: "numeric" });
const weekdayFmt = new Intl.DateTimeFormat("zh-TW", { weekday: "short" });
const fullFmt = new Intl.DateTimeFormat("zh-TW", { year: "numeric", month: "long", day: "numeric" });
// 後端給台北時間、不帶時區（可能有微秒）；只取到分鐘，當成裝置當地時間解析，Safari 也吃得下
const date = (s: string) => new Date(s.slice(0, 16));
export const day = (s: string) => dayFmt.format(date(s));
export const time = (s: string) => s.slice(11, 16);
export const fullDay = (s: string) => fullFmt.format(date(s));
const sameDay = (start: string, end: string) => start.slice(0, 10) === end.slice(0, 10);
export const hours = (start: string, end: string) =>
  sameDay(start, end) ? `${time(start)}–${time(end)}` : `${time(start)} 至 ${day(end)} ${time(end)}`;
export const when = (start: string, end: string) => `${day(start)} ${hours(start, end)}`;

// "sv" 的日期格式剛好是 YYYY-MM-DD，用裝置當地時間
const isoDay = (d: Date) => d.toLocaleDateString("sv");
export function dayLabel(key: string) {
  const now = new Date();
  if (key === isoDay(now)) return "今天";
  if (key === isoDay(new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1))) return "明天";
  return dateFmt.format(date(`${key}T00:00`));
}

/** 主辦單位的標記：代表色加上名稱第一個字。 */
export function UnitMark({ unit }: { unit: UnitRef }) {
  return (
    <span className="mark" style={{ "--unit": unit.color } as CSSProperties} aria-hidden="true">
      {Array.from(unit.name)[0]}
    </span>
  );
}

/** 使用者頭貼；旁邊都有名字，所以不另外念。沒有照片時顯示名字第一個字。 */
export function Avatar({ name, avatarId, lazy }: { name: string | null; avatarId: string | null; lazy?: boolean }) {
  return avatarId ? (
    <img className="avatar" src={`/api/images/${avatarId}`} alt="" width={512} height={512} decoding="async" loading={lazy ? "lazy" : undefined} />
  ) : (
    <span className="avatar" aria-hidden="true">{Array.from(name ?? "")[0]}</span>
  );
}

/** 依日期分組的時間軸；只合併相鄰的同一天，保留後端給的順序。 */
/** 手機叫出系統分享選單，不支援的瀏覽器改成複製連結。 */
export function ShareLink({ path, title }: { path: string; title: string }) {
  const [tip, setTip] = useState("");
  const last = useRef("");
  const timer = useRef(0);

  async function share() {
    const url = location.origin + path;
    if (navigator.share) {
      try {
        return await navigator.share({ title, url });
      } catch (e) {
        if ((e as DOMException).name === "AbortError") return;
      }
    }
    let text = "已複製連結";
    try {
      await navigator.clipboard.writeText(url);
    } catch {
      text = "無法複製連結";
    }
    // VoiceOver 不會重念和上一次一樣的訊息
    if (text === last.current) text += "\u00a0";
    last.current = text;
    setTip(text);
    clearTimeout(timer.current);
    timer.current = window.setTimeout(() => setTip(""), 2500);
  }

  return (
    <span className="share">
      <button type="button" className="btn btn--line" onClick={share}><Icon name="share" />分享</button>
      <span className="share-tip" role="status">{tip}</span>
    </span>
  );
}

// 封面服務沒開時不留破圖
export const Cover = ({ id, className }: { id: string; className: string }) => (
  <img className={className} src={`/covers/${id}.png`} alt="" width={1200} height={630}
    fetchPriority="high" decoding="async" onError={(e) => { e.currentTarget.hidden = true; }} />
);

// 列表縮圖：有圖示用圖示，沒有就用封面顏色配標題第一個字（和 cover.ts 的 glyph 一樣）
export const Thumb = ({ e }: { e: EventSummary }) => e.imageId
  ? <img className="thumb" src={`/api/images/${e.imageId}`} alt="" width={640} height={640} loading="lazy" decoding="async" />
  : <span className="thumb mark" style={{ "--unit": e.coverColor ?? e.unit.color } as CSSProperties} aria-hidden="true">
    {e.title.match(/[\p{L}\p{N}]/u)?.[0] ?? "K"}
  </span>;

export function EventList({ events, empty, to = (e) => `/events/${e.id}`, note, showUnit = true }: {
  events: EventSummary[];
  empty: ReactNode;
  to?: (e: EventSummary) => string;
  note?: (e: EventSummary) => ReactNode;
  showUnit?: boolean;
}) {
  if (events.length === 0) return <div className="empty">{empty}</div>;
  const days: { key: string; events: EventSummary[] }[] = [];
  for (const e of events) {
    const key = e.startTime.slice(0, 10);
    const last = days.at(-1);
    if (last?.key === key) last.events.push(e);
    else days.push({ key, events: [e] });
  }
  return (
    <ol className="timeline">
      {days.map((d) => (
        <li key={d.key} className="day">
          <h2 className="day-head">
            <b>{dayLabel(d.key)}</b>
            <span>{weekdayFmt.format(date(`${d.key}T00:00`))}</span>
          </h2>
          <ul className="cards">
            {d.events.map((e) => (
              <li key={e.id} className="ev" data-status={e.status} style={{ "--unit": e.unit.color } as CSSProperties}>
                <div className="ev-body">
                  <p className="meta num">{hours(e.startTime, e.endTime)}</p>
                  <h3><Link to={to(e)} viewTransition>{e.title}</Link></h3>
                  {showUnit && <p className="meta line"><UnitMark unit={e.unit} />{e.unit.name}</p>}
                  <p className="meta line"><Icon name="pin" />{e.location}</p>
                  <p className="note">{note ? note(e) : <Status e={e} />}</p>
                </div>
                <Thumb e={e} />
              </li>
            ))}
          </ul>
        </li>
      ))}
    </ol>
  );
}

export function Status({ e }: { e: EventSummary }) {
  if (e.status === "OPEN") return <span className="num meta">剩 {e.remaining} 位</span>;
  return <span className="tag" data-status={e.status}>{e.statusLabel}</span>;
}

export function Submit({ children, className = "btn", name, value, formNoValidate }: {
  children: ReactNode; className?: string; name?: string; value?: string; formNoValidate?: boolean;
}) {
  const nav = useNavigation();
  const busy = nav.state === "submitting" && (!name || nav.formData?.get(name) === value);
  return (
    <button type="submit" className={className} name={name} value={value} formNoValidate={formNoValidate} disabled={busy} aria-busy={busy}>
      {children}
    </button>
  );
}

export function Alert({ data }: { data: unknown }) {
  const f = data as Failure | undefined;
  if (!f?.error) return null;
  return (
    <div className="alert" role="alert">
      <p>{f.error}</p>
      {f.errors && <ul>{f.errors.map((x) => <li key={x}>{x}</li>)}</ul>}
    </div>
  );
}

/** 不可逆的動作先確認：安全的按鈕拿焦點，確認鍵才真的送出。 */
export function Confirm({ label, ariaLabel, title, confirm, intent, children, className = "btn btn--line" }: {
  label: string; ariaLabel?: string; title: string; confirm: string; intent: string; children?: ReactNode; className?: string;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  // React 的 autoFocus 只在掛載時生效，對話框打開時才把焦點交給欄位或安全的按鈕
  const open = () => {
    ref.current?.showModal();
    ref.current?.querySelector<HTMLElement>("input:not([type=hidden]), [data-safe]")?.focus();
  };
  return (
    <>
      <button type="button" className={className} aria-label={ariaLabel} onClick={open}>{label}</button>
      <dialog ref={ref} className="confirm" aria-labelledby={id}>
        <Form method="post" onSubmit={() => ref.current?.close()}>
          <h2 id={id}>{title}</h2>
          {children}
          <div className="row">
            <button type="button" className="btn btn--line" data-safe onClick={() => ref.current?.close()}>返回</button>
            <button type="submit" className="btn btn--danger" name="intent" value={intent}>{confirm}</button>
          </div>
        </Form>
      </dialog>
    </>
  );
}

/** 對話框裡的表單：失敗時留著顯示自己的錯誤，成功才關。 */
export function Sheet({ label, submit, intent, encType, className = "btn", children }: {
  label: string; submit: string; intent: string; encType?: "multipart/form-data"; className?: string; children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const data = useActionData();
  const { state } = useNavigation();
  const sent = useRef(false);
  const [error, setError] = useState<unknown>(null);
  // 同一頁可能有好幾個對話框，只認自己送出的那一次結果
  useEffect(() => {
    if (state !== "idle" || !sent.current) return;
    sent.current = false;
    if ((data as Failure | undefined)?.error) {
      setError(data);
    } else {
      ref.current?.querySelector("form")?.reset();
      ref.current?.close();
    }
  }, [state, data]);
  const open = () => {
    setError(null);
    ref.current?.showModal();
    ref.current?.querySelector<HTMLElement>("input, select, textarea")?.focus();
  };
  return (
    <>
      <button type="button" className={className} onClick={open}>{label}</button>
      <dialog ref={ref} className="confirm" aria-labelledby={id}>
        <Form method="post" encType={encType} onSubmit={() => { sent.current = true; }}>
          <h2 id={id}>{label}</h2>
          <Alert data={error} />
          {children}
          <div className="row">
            <button type="button" className="btn btn--line" onClick={() => ref.current?.close()}>取消</button>
            <Submit name="intent" value={intent}>{submit}</Submit>
          </div>
        </Form>
      </dialog>
    </>
  );
}

const snapshot = (form: HTMLFormElement) => JSON.stringify([...new FormData(form)]);

/** 改了還沒存就要離開時先問；送出表單、存好後的轉頁都不擋。 */
export function useUnsaved(form: RefObject<HTMLFormElement | null>) {
  const saved = useRef("");
  useEffect(() => { saved.current = snapshot(form.current!); }, [form]);
  const dirty = () => !!form.current && snapshot(form.current) !== saved.current;
  useBeforeUnload((ev) => { if (dirty()) ev.preventDefault(); });
  return useBlocker(({ currentLocation, nextLocation }) => currentLocation.pathname !== nextLocation.pathname && dirty());
}

export function Leave({ blocker }: { blocker: Blocker }) {
  const ref = useRef<HTMLDialogElement>(null);
  const blocked = blocker.state === "blocked";
  useEffect(() => { if (blocked) ref.current?.showModal(); }, [blocked]);
  function closed() {
    const leave = ref.current!.returnValue === "leave";
    ref.current!.returnValue = "";
    if (leave) blocker.proceed?.();
    else blocker.reset?.();
  }
  return (
    <dialog ref={ref} className="confirm" aria-labelledby="leave-title" onClose={closed}>
      <form method="dialog">
        <h2 id="leave-title">放棄還沒儲存的變更？</h2>
        <div className="row">
          <button className="btn btn--line" value="stay">繼續編輯</button>
          <button className="btn btn--danger" value="leave">放棄變更</button>
        </div>
      </form>
    </dialog>
  );
}

const ICONS = {
  ok: <path d="M5 12.5l4.5 4.5L19 7.5" />,
  again: <><circle cx="12" cy="12" r="9" /><path d="M12 7.5v6M12 16.5v.5" /></>,
  no: <path d="M6 6l12 12M18 6L6 18" />,
  pin: <><path d="M12 21s-7-6-7-11.5a7 7 0 0 1 14 0C19 15 12 21 12 21z" /><circle cx="12" cy="9.5" r="2.5" /></>,
  calendar: <><rect x="4" y="5" width="16" height="15" rx="2.5" /><path d="M4 10h16M8.5 3v4M15.5 3v4" /></>,
  explore: <><circle cx="12" cy="12" r="9" /><path d="M15.5 8.5l-2 5-5 2 2-5z" /></>,
  ticket: <path d="M4 8a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v1.5a2.5 2.5 0 0 0 0 5V16a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-1.5a2.5 2.5 0 0 0 0-5zM14.5 6v2M14.5 11v2M14.5 16v2" />,
  manage: <><rect x="4" y="4" width="7" height="7" rx="1.5" /><rect x="13" y="4" width="7" height="7" rx="1.5" /><rect x="4" y="13" width="7" height="7" rx="1.5" /><rect x="13" y="13" width="7" height="7" rx="1.5" /></>,
  profile: <><circle cx="12" cy="8" r="4" /><path d="M4.5 20c1.4-3.3 4.2-5 7.5-5s6.1 1.7 7.5 5" /></>,
  share: <path d="M8.5 9H7a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-7a2 2 0 0 0-2-2h-1.5M12 3.5V14M8.5 7L12 3.5 15.5 7" />,
  add: <><rect x="4" y="4" width="16" height="16" rx="4" /><path d="M12 8.5v7M8.5 12h7" /></>,
  more: <g fill="currentColor" stroke="none"><circle cx="5.5" cy="12" r="1.75" /><circle cx="12" cy="12" r="1.75" /><circle cx="18.5" cy="12" r="1.75" /></g>,
  kebab: <g fill="currentColor" stroke="none"><circle cx="12" cy="5.5" r="1.75" /><circle cx="12" cy="12" r="1.75" /><circle cx="12" cy="18.5" r="1.75" /></g>,
  menu: <path d="M4.5 7h15M4.5 12h15M4.5 17h15" />,
  qr: <><rect x="4" y="4" width="6" height="6" rx="1" /><rect x="14" y="4" width="6" height="6" rx="1" /><rect x="4" y="14" width="6" height="6" rx="1" /><path d="M14 14h2v2h-2zM18 18h2v2h-2zM18 14h2M14 18v2" /></>,
};

export type IconName = keyof typeof ICONS;

export function Icon({ name }: { name: IconName }) {
  return (
    <svg viewBox="0 0 24 24" className="icon" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      {ICONS[name]}
    </svg>
  );
}
