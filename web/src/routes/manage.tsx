import { lazy, Suspense, useEffect, useId, useRef, useState, type ChangeEvent, type FormEvent, type CSSProperties, type MouseEvent, type ReactNode, type RefObject } from "react";
import {
  Form, Link, NavLink, Outlet, redirect, useActionData, useBeforeUnload, useBlocker, useFetcher, useLoaderData, useRouteLoaderData, useSearchParams,
  type ActionFunctionArgs, type Blocker, type LoaderFunctionArgs,
} from "react-router";
import { api, ApiError, failure, load, type Category, type CheckInResult, type CoverLayout, type EventDetail, type EventSummary, type Guest, type Unit, type UnitRef } from "../api";
import { Alert, Avatar, Confirm, EventList, ShareLink, Submit, UnitMark, time, useMe, when } from "../ui";
import { Markdown } from "./explore";

type ManagedUnit = { unit: Unit; events: EventSummary[] };

export const manageLoader = ({ request }: LoaderFunctionArgs) => load<ManagedUnit[]>(request, "/api/manage/units");

const over = (e: EventSummary) => e.status === "ENDED" || e.status === "CANCELLED";

// 開始前看報名人數，開始後看報到人數
const counts = (e: EventSummary) => (
  <>
    {e.inviteOnly && <span className="tag">私人</span>}
    {e.status === "CANCELLED" ? <span className="tag" data-status={e.status}>{e.statusLabel}</span> : (
      <span className="num">{e.status === "OPEN" || e.status === "FULL" ? `報名 ${e.registered} / ${e.capacity}` : `報到 ${e.checkedIn} / ${e.registered}`}</span>
    )}
  </>
);

const useUnits = () => useRouteLoaderData<typeof manageLoader>("manage")!;
const byStart = (a: EventSummary, b: EventSummary) => a.startTime.localeCompare(b.startTime);

// 和後端 Event.CHECK_IN_LEAD 一樣：開始前 60 分鐘開放掃描，到結束為止
const LEAD = 3600e3;
const scannable = (e: EventSummary, now: number) =>
  e.status !== "CANCELLED" && now >= Date.parse(e.startTime) - LEAD && now < Date.parse(e.endTime);

/** 管理主控台：模組欄常駐，點了只把那個模組載入右邊。 */
export function Desk() {
  const units = useLoaderData<typeof manageLoader>();
  const me = useMe()!;
  const now = Date.now();
  const live = units.flatMap((u) => u.events).filter((e) => scannable(e, now)).length;
  const modules: [string, ReactNode][] = [
    ["/manage/events", "活動"],
    ["/manage/check-in", <>報到{live > 0 && <span className="count num">{live}<span className="visually-hidden"> 場可報到</span></span>}</>],
    ["/manage/announcements", "公告"],
  ];
  if (me.admin) modules.push(["/manage/units", "單位"]);
  return (
    <div className="desk">
      <nav aria-label="管理" className="modules">
        {modules.map(([to, label]) => <NavLink key={to} to={to} viewTransition>{label}</NavLink>)}
      </nav>
      <div className="module"><Outlet /></div>
    </div>
  );
}

export function Events() {
  const units = useUnits();
  const [params, setParams] = useSearchParams();
  const only = units.find((u) => u.unit.id === params.get("unit"));
  // 後端由舊到新排；結束的收起來，最近結束的在前
  const events = (only ? [only] : units).flatMap((u) => u.events).sort(byStart);
  const past = events.filter(over).reverse();
  const list = (events: EventSummary[], empty: string) => (
    <EventList events={events} empty={<p>{empty}</p>} to={(e) => `/manage/events/${e.id}`} note={counts} showUnit={!only && units.length > 1} />
  );
  return (
    <>
      <title>活動 - KoiKoi</title>
      <div className="page-head row">
        <h1>活動</h1>
        {units.length > 0 && <NewEvent units={only ? [only.unit] : units.map((u) => u.unit)} />}
      </div>
      {units.length === 0 ? <div className="empty"><p>你還沒有被指派到任何單位</p></div> : (
        <>
          {units.length > 1 && (
            <div className="tools">
              <label className="visually-hidden" htmlFor="unit-filter">單位</label>
              <select id="unit-filter" className="unit-filter" value={only?.unit.id ?? ""}
                onChange={(ev) => setParams(ev.target.value ? { unit: ev.target.value } : {}, { replace: true, preventScrollReset: true })}>
                <option value="">全部單位</option>
                {Object.entries(Object.groupBy(units, (u) => u.unit.typeLabel)).map(([type, group]) => (
                  <optgroup key={type} label={type}>
                    {group!.map(({ unit }) => <option key={unit.id} value={unit.id}>{unit.name}</option>)}
                  </optgroup>
                ))}
              </select>
            </div>
          )}
          {list(events.filter((e) => !over(e)), past.length ? "沒有即將舉行的活動" : "還沒有活動")}
          {past.length > 0 && (
            <details className="alt past">
              <summary>已結束 {past.length}</summary>
              {list(past, "")}
            </details>
          )}
        </>
      )}
    </>
  );
}

/** 只有一個單位就直接去表單；好幾個就先選主辦單位。 */
function NewEvent({ units }: { units: Unit[] }) {
  const id = useId();
  if (units.length === 1) return <Link className="btn" to={`/manage/events/new?unit=${units[0].id}`}>新增活動</Link>;
  return (
    <>
      <button type="button" className="btn" popoverTarget={id}>新增活動</button>
      <ul id={id} popover="auto" className="pick" aria-label="主辦單位">
        {units.map((u) => (
          <li key={u.id}>
            <Link to={`/manage/events/new?unit=${u.id}`} onClick={() => document.getElementById(id)?.hidePopover()}>
              <UnitMark unit={u} />{u.name}
            </Link>
          </li>
        ))}
      </ul>
    </>
  );
}

/** 進行中或今天的活動；開放掃描的點了直接開相機，還沒開放的進名單。 */
export function CheckIn() {
  const units = useUnits();
  const now = Date.now();
  const today = new Date(now).toLocaleDateString("sv");
  const events = units.flatMap((u) => u.events)
    .filter((e) => scannable(e, now) || (e.status !== "CANCELLED" && e.startTime.startsWith(today) && Date.parse(e.endTime) > now))
    .sort(byStart);
  return (
    <>
      <title>報到 - KoiKoi</title>
      <div className="page-head"><h1>報到</h1></div>
      <EventList events={events} empty={<p>今天沒有要報到的活動</p>} showUnit={units.length > 1}
        to={(e) => `/manage/events/${e.id}${scannable(e, now) ? "/scan" : ""}`}
        note={(e) => scannable(e, now)
          ? <span className="num">報到 {e.checkedIn} / {e.registered}</span>
          : <span className="num meta">{time(local(Date.parse(e.startTime) - LEAD))} 開放報到</span>} />
    </>
  );
}

// 伺服器沒設定 Gemini 金鑰時不顯示 AI 按鈕
const aiEnabled = (request: Request) =>
  api<{ enabled: boolean }>("/api/manage/ai", { signal: request.signal }).then((r) => r.enabled, () => false);

const categoriesOf = (request: Request) => api<Category[]>("/api/categories", { signal: request.signal });

export async function newEventLoader({ request }: LoaderFunctionArgs) {
  const unitId = new URL(request.url).searchParams.get("unit");
  const [units, ai, categories] = await Promise.all([load<ManagedUnit[]>(request, "/api/manage/units"), aiEnabled(request), categoriesOf(request)]);
  const unit = units.find((u) => u.unit.id === unitId)?.unit;
  if (!unit) throw new Response("", { status: 404 });
  return { unit, event: null, ai, categories };
}

export async function editEventLoader({ params, request }: LoaderFunctionArgs) {
  const [event, ai, categories] = await Promise.all([load<EventDetail>(request, `/api/events/${params.id}`), aiEnabled(request), categoriesOf(request)]);
  return { unit: event.unit, event, ai, categories };
}

function input(form: FormData) {
  const hours = String(form.get("creditHours") ?? "");
  return {
    title: form.get("title"), description: form.get("description"), location: form.get("location"),
    startTime: form.get("startTime") || null, endTime: form.get("endTime") || null,
    capacity: Number(form.get("capacity")), creditHours: hours === "" ? null : Number(hours),
    imageId: form.get("imageId") || null, bannerId: form.get("bannerId") || null,
    coverColor: form.get("coverColor") || null, coverLayout: form.get("coverLayout") || null, inviteCode: form.get("inviteCode") || null,
    category: form.get("category") || null,
  };
}

export async function eventFormAction({ params, request }: ActionFunctionArgs) {
  const form = await request.formData();
  try {
    if (form.get("intent") === "cancel-event") {
      await api(`/api/manage/events/${params.id}/cancel`, { method: "POST" });
      return redirect(`/manage/events/${params.id}`);
    }
    if (params.id) {
      await api(`/api/manage/events/${params.id}`, { method: "PUT", body: input(form) });
      return redirect(`/manage/events/${params.id}`);
    }
    const unitId = new URL(request.url).searchParams.get("unit");
    const created = await api<EventDetail>("/api/manage/events", { method: "POST", body: { ...input(form), unitId } });
    return redirect(`/manage/events/${created.id}`);
  } catch (e) {
    return failure(e, request);
  }
}

// 32 個字剛好整除 256，不會偏向某些字；拿掉容易看錯的 0、O、1、I
const CODE_CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
const newCode = () => Array.from(crypto.getRandomValues(new Uint8Array(6)), (b) => CODE_CHARS[b % 32]).join("");

// datetime-local 的值，用裝置當地時間；"sv" 的格式剛好是 YYYY-MM-DD HH:mm:ss
const local = (ms: number) => new Date(ms).toLocaleString("sv").slice(0, 16).replace(" ", "T");

export function EventForm() {
  const { unit, event: e, ai, categories } = useLoaderData<typeof newEventLoader | typeof editEventLoader>();
  const editable = !e || (e.status !== "CANCELLED" && e.status !== "ENDED");
  const form = useRef<HTMLFormElement>(null);
  const blocker = useUnsaved(form);
  const [start, setStart] = useState(e?.startTime.slice(0, 16) ?? "");
  const [preview, setPreview] = useState<string | null>(null);
  const [invite, setInvite] = useState(!!e?.inviteCode);
  const [code] = useState(() => e?.inviteCode ?? newCode());

  // 結束時間跟著開始時間移，保留原本的長度；原本沒有長度就給 2 小時
  function moveEnd(ev: ChangeEvent<HTMLInputElement>) {
    const next = ev.currentTarget.value;
    const end = field(ev.currentTarget.form!, "endTime");
    const length = Date.parse(end.value) - Date.parse(start || next);
    if (next) end.value = local(Date.parse(next) + (length > 0 ? length : 2 * 3600e3));
    setStart(next);
  }

  return (
    <section className="narrow editor">
      <title>{`${e ? "編輯活動" : "新增活動"} - KoiKoi`}</title>
      <h1>{e ? "編輯活動" : "新增活動"}</h1>
      <p className="meta line"><UnitMark unit={unit} />{unit.name}</p>
      <Form method="post" className="stack" ref={form}>
        <Alert data={useActionData()} />
        <fieldset disabled={!editable} className="stack">
          <div className="field">
            <label htmlFor="title">活動名稱</label>
            <input id="title" name="title" maxLength={50} required autoComplete="off" defaultValue={e?.title} />
          </div>
          <div className="field">
            <label htmlFor="category">分類</label>
            <select id="category" name="category" defaultValue={e?.category ?? "OTHER"}>
              {categories.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
            </select>
          </div>
          <div className="field">
            <label htmlFor="location">地點</label>
            <input id="location" name="location" required autoComplete="off" defaultValue={e?.location} />
          </div>
          <div className="grid-2">
            <div className="field">
              <label htmlFor="startTime">開始</label>
              <input id="startTime" name="startTime" type="datetime-local" required value={start} onChange={moveEnd} />
            </div>
            <div className="field">
              <label htmlFor="endTime">結束</label>
              <input id="endTime" name="endTime" type="datetime-local" required min={start || undefined} defaultValue={e?.endTime.slice(0, 16)} />
            </div>
            <div className="field">
              <label htmlFor="capacity">名額</label>
              <input id="capacity" name="capacity" type="number" inputMode="numeric" min={Math.max(1, e?.registered ?? 1)} required defaultValue={e?.capacity} />
            </div>
            <div className="field">
              <label htmlFor="creditHours">認證時數（選填）</label>
              <input id="creditHours" name="creditHours" type="number" inputMode="decimal" min={0} max={24} step={0.5} defaultValue={e?.creditHours ?? ""} />
            </div>
          </div>
          <label className="check">
            <input type="checkbox" checked={invite} onChange={(ev) => setInvite(ev.currentTarget.checked)} />
            私人活動
          </label>
          {invite && (
            <div className="field">
              <label htmlFor="inviteCode">邀請碼</label>
              <input id="inviteCode" name="inviteCode" required minLength={4} maxLength={20} defaultValue={code}
                autoComplete="off" autoCapitalize="characters" autoCorrect="off" spellCheck={false} />
            </div>
          )}
          <div className="field">
            <div className="field-head">
              <label htmlFor="description">說明</label>
              <button type="button" className="btn btn--quiet" aria-pressed={preview !== null}
                onClick={() => setPreview(preview === null ? field(form.current!, "description").value : null)}>
                預覽
              </button>
            </div>
            <textarea id="description" name="description" rows={6} maxLength={2000} defaultValue={e?.description} hidden={preview !== null} />
            {preview !== null && (
              <div className="md preview">
                {preview.trim() ? (
                  <Suspense fallback={<div className="prose">{preview}</div>}><Markdown text={preview} /></Suspense>
                ) : <p className="meta">還沒有說明</p>}
              </div>
            )}
          </div>
          <Assist unit={unit} e={e} enabled={ai} />
          <div className="row">
            <Submit name="intent" value="save">{e ? "儲存" : "建立活動"}</Submit>
            <Link className="btn btn--quiet" to={e ? `/manage/events/${e.id}` : "/manage/events"}>返回</Link>
          </div>
        </fieldset>
      </Form>
      {e && editable && (
        <div className="row danger-zone">
          <Confirm label="取消活動" title={`取消「${e.title}」？`} confirm="取消活動" intent="cancel-event" />
        </div>
      )}
      <Leave blocker={blocker} />
    </section>
  );
}

const snapshot = (form: HTMLFormElement) => JSON.stringify([...new FormData(form)]);

/** 改了還沒存就要離開時先問；送出表單、存好後的轉頁都不擋。 */
function useUnsaved(form: RefObject<HTMLFormElement | null>) {
  const saved = useRef("");
  useEffect(() => { saved.current = snapshot(form.current!); }, [form]);
  const dirty = () => !!form.current && snapshot(form.current) !== saved.current;
  useBeforeUnload((ev) => { if (dirty()) ev.preventDefault(); });
  return useBlocker(({ currentLocation, nextLocation }) => currentLocation.pathname !== nextLocation.pathname && dirty());
}

function Leave({ blocker }: { blocker: Blocker }) {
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

function useTask(fallback: string) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function run(task: () => Promise<void>) {
    setBusy(true);
    setError("");
    try {
      await task();
    } catch (e) {
      setError(e instanceof ApiError ? e.problem.detail : fallback);
    } finally {
      setBusy(false);
    }
  }
  return { busy, error, run };
}

const field = (form: HTMLFormElement, name: string) => form.elements.namedItem(name) as HTMLInputElement;

// 經過原生 setter 再發 input 事件，受控的欄位（開始時間）才會跟著更新
function put(el: HTMLInputElement, value: string) {
  Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), "value")!.set!.call(el, value);
  el.dispatchEvent(new Event("input", { bubbles: true }));
}

type Draft = {
  title: string; description: string; category: string | null; location: string | null;
  startTime: string | null; endTime: string | null; capacity: number | null; creditHours: number | null;
};

// 裁切對話框用到才載入
const Crop = lazy(() => import("../crop"));

const SHAPES = {
  bannerId: { name: "橫幅", width: 1200, height: 630 },
  imageId: { name: "圖示", width: 640, height: 640 },
} as const;

const PALETTE = [
  ["#14203e", "深藍"], ["#e3401f", "朱紅"], ["#1971c2", "藍"], ["#2f9e44", "綠"], ["#7048e8", "紫"], ["#f08c00", "橘"], ["#f4efe6", "米白"],
] as const;
const LAYOUTS: [CoverLayout, string][] = [["SPLIT", "分欄"], ["POSTER", "大標題"], ["CENTER", "置中"]];

/** 沒有橫幅時分享預覽用自動封面；表單一改就重畫預覽，連續輸入時等停下來再畫。 */
function CoverStyle({ unit, e, imageId, hidden }: { unit: UnitRef; e: EventDetail | null; imageId: string | null; hidden: boolean }) {
  const ref = useRef<HTMLFieldSetElement>(null);
  const [src, setSrc] = useState("");
  useEffect(() => {
    const form = ref.current!.form!;
    let timer = 0;
    const draw = () => {
      const f = new FormData(form);
      const q = new URLSearchParams({
        title: String(f.get("title")), location: String(f.get("location")), start: String(f.get("startTime")), end: String(f.get("endTime")),
        unit: unit.name, color: String(f.get("coverColor") || unit.color), layout: String(f.get("coverLayout")), image: imageId ?? "",
      });
      setSrc(`/covers/preview.png?${q}`);
    };
    const later = () => { clearTimeout(timer); timer = window.setTimeout(draw, 400); };
    draw();
    form.addEventListener("input", later);
    return () => { form.removeEventListener("input", later); clearTimeout(timer); };
  }, [unit, imageId]);

  return (
    <fieldset className="art" data-shape="cover" ref={ref} hidden={hidden}>
      <legend>封面</legend>
      {!hidden && src && <img src={src} alt="封面預覽" width={1200} height={630} />}
      <fieldset className="seg" aria-label="版型">
        {LAYOUTS.map(([value, label]) => (
          <label key={value}>
            <input type="radio" name="coverLayout" value={value} defaultChecked={(e?.coverLayout ?? "SPLIT") === value} />
            {label}
          </label>
        ))}
      </fieldset>
      <fieldset className="swatches" aria-label="顏色">
        {[[unit.color, "單位顏色", ""], ...PALETTE.filter(([c]) => c !== unit.color.toLowerCase()).map(([c, name]) => [c, name, c])].map(([color, name, value]) => (
          <label key={name} className={value ? undefined : "mark"} style={{ "--swatch": color, "--unit": color } as CSSProperties}>
            <input type="radio" name="coverColor" value={value} aria-label={name} defaultChecked={(e?.coverColor ?? "") === value} />
            {!value && <span aria-hidden="true">{Array.from(unit.name)[0]}</span>}
          </label>
        ))}
      </fieldset>
    </fieldset>
  );
}

/** 選好的圖先裁切再上傳；已有的圖可以拿出來重新裁切。 */
function Picture({ name, unitId, id, setId, say, children }: {
  name: keyof typeof SHAPES; unitId: string; id: string | null; setId: (id: string | null) => void;
  say: (text: string) => void; children?: ReactNode;
}) {
  const shape = SHAPES[name];
  const [img, setImg] = useState<HTMLImageElement | null>(null);
  const task = useTask("讀不到這張圖片，請換一張試試");

  function open(src: string) {
    task.run(async () => {
      const el = new Image();
      el.src = src;
      await el.decode();
      setImg(el);
    });
  }

  function cropped(blob: Promise<Blob> | null) {
    const src = img!.src;
    setImg(null);
    // 圖已經解碼好，放掉網址不影響裁切
    if (src.startsWith("blob:")) URL.revokeObjectURL(src);
    if (blob) task.run(async () => {
      const body = await blob;
      setId((await api<{ imageId: string }>(`/api/manage/images?unitId=${encodeURIComponent(unitId)}`, { method: "POST", body })).imageId);
      say(`已更新${shape.name}`);
    });
  }

  return (
    <fieldset className="art" data-shape={name}>
      <legend>{shape.name}（選填）</legend>
      {id && <img src={`/api/images/${id}`} alt={shape.name} width={shape.width} height={shape.height} />}
      <div className="row">
        <label className="btn btn--line">
          {/* 每次開啟前清掉，才能再選同一張 */}
          <input type="file" accept="image/*" className="visually-hidden" disabled={task.busy}
            onClick={(ev) => { ev.currentTarget.value = ""; }}
            onChange={(ev) => { const file = ev.currentTarget.files?.[0]; if (file) open(URL.createObjectURL(file)); }} />
          {task.busy ? "處理中…" : id ? `更換${shape.name}` : `上傳${shape.name}`}
        </label>
        {children}
        {id && <button type="button" className="btn btn--quiet" onClick={() => open(`/api/images/${id}`)} disabled={task.busy}>調整</button>}
        {id && <button type="button" className="btn btn--quiet" onClick={() => setId(null)}>移除</button>}
      </div>
      {task.error && <p className="alert" role="alert">{task.error}</p>}
      {img && <Suspense><Crop img={img} width={shape.width} height={shape.height} title={`調整${shape.name}`} onClose={cropped} /></Suspense>}
      <input type="hidden" name={name} value={id ?? ""} />
    </fieldset>
  );
}

/** 活動圖片可以自己上傳或請 AI 產生；AI 只把草稿填進表單，用過就要勾選確認，主辦者看過才送得出去。 */
function Assist({ unit, e, enabled }: { unit: UnitRef; e: EventDetail | null; enabled: boolean }) {
  const unitId = unit.id;
  const [imageId, setImageId] = useState(e?.imageId ?? null);
  const [bannerId, setBannerId] = useState(e?.bannerId ?? null);
  const [before, setBefore] = useState<[string, string][] | null>(null);
  const [used, setUsed] = useState(false);
  const [said, setSaid] = useState("");
  // VoiceOver 不會重念和上一次一樣的訊息
  const say = (text: string) => setSaid((last) => (last === text ? text + "\u00a0" : text));
  const write = useTask("AI 暫時無法使用，請稍後再試");
  const draw = useTask("AI 暫時無法使用，請稍後再試");
  const draft = <T,>(form: HTMLFormElement, kind: string) =>
    api<T>(`/api/manage/ai/${kind}`, { method: "POST", body: { ...input(new FormData(form)), unitId } });

  // 依說明補齊：只填空著的欄位，說明換成 AI 寫的；還沒有圖示就接著產生
  function fill(ev: MouseEvent<HTMLButtonElement>) {
    const form = ev.currentTarget.form!;
    write.run(async () => {
      const d = await draft<Draft>(form, "description");
      const old: [string, string][] = [];
      const set = (name: string, value: unknown, empty = (v: string): boolean => v === "") => {
        const el = field(form, name);
        if (value == null || value === "" || !empty(el.value)) return;
        old.push([name, el.value]);
        put(el, String(value));
      };
      set("title", d.title);
      set("category", d.category, (v) => v === "OTHER");
      set("location", d.location);
      // 先填結束再填開始：開始時間改了會帶動結束時間，順序反過來結束時間就填不進去
      set("endTime", d.endTime?.slice(0, 16));
      set("startTime", d.startTime?.slice(0, 16));
      set("capacity", d.capacity);
      set("creditHours", d.creditHours);
      set("description", d.description, () => true);
      setBefore(old);
      setUsed(true);
      say("已填入 AI 整理的內容");
      if (!imageId) drawImage(form);
    });
  }

  function restore(ev: MouseEvent<HTMLButtonElement>) {
    const form = ev.currentTarget.form!;
    for (const [name, value] of before!.toReversed()) put(field(form, name), value);
    setBefore(null);
  }

  function drawImage(form: HTMLFormElement) {
    draw.run(async () => {
      setImageId((await draft<{ imageId: string }>(form, "image")).imageId);
      setUsed(true);
      say("已產生圖片");
    });
  }

  return (
    <>
      {enabled && (
        <div className="row">
          <button type="button" className="btn btn--line" onClick={fill} disabled={write.busy} aria-busy={write.busy}>
            {write.busy ? "整理中…" : "AI 依說明補齊"}
          </button>
          {before && <button type="button" className="btn btn--quiet" onClick={restore}>還原</button>}
        </div>
      )}
      {write.error && <p className="alert" role="alert">{write.error}</p>}
      <Picture name="bannerId" unitId={unitId} id={bannerId} setId={setBannerId} say={say} />
      <CoverStyle unit={unit} e={e} imageId={imageId} hidden={!!bannerId} />
      <Picture name="imageId" unitId={unitId} id={imageId} setId={setImageId} say={say}>
        {enabled && (
          <button type="button" className="btn btn--line" onClick={(ev) => drawImage(ev.currentTarget.form!)} disabled={draw.busy} aria-busy={draw.busy}>
            {draw.busy ? "產生中…" : imageId ? "重新產生" : "AI 產生"}
          </button>
        )}
      </Picture>
      {draw.error && <p className="alert" role="alert">{draw.error}</p>}
      <p className="visually-hidden" role="status">{said}</p>
      {used && (
        <label className="check">
          <input type="checkbox" required />
          我已確認 AI 產生的內容
        </label>
      )}
    </>
  );
}

export const guestsLoader = ({ params, request }: LoaderFunctionArgs) =>
  load<{ event: EventDetail; guests: Guest[] }>(request, `/api/manage/events/${params.id}/guests`);

export async function guestsAction({ params, request }: ActionFunctionArgs) {
  const form = await request.formData();
  try {
    if (form.get("intent") === "undo") {
      const q = new URLSearchParams({ reason: String(form.get("reason")) });
      await api(`/api/events/${params.id}/check-ins/${form.get("userId")}?${q}`, { method: "DELETE" });
      return null;
    }
    const studentId = String(form.get("studentId"));
    return { checked: await api<CheckInResult>(`/api/events/${params.id}/check-ins`, { method: "POST", body: { studentId } }) };
  } catch (e) {
    return failure(e, request);
  }
}

type Show = "all" | "out" | "in";

export function ManageEvent() {
  const { event: e, guests } = useLoaderData<typeof guestsLoader>();
  const open = e.status !== "CANCELLED";
  const editable = open && e.status !== "ENDED";
  const [q, setQ] = useState("");
  const [show, setShow] = useState<Show>("all");
  const [toast, setToast] = useState({ text: "", tone: "ok" });
  const timer = useRef(0);
  const search = useRef<HTMLInputElement>(null);
  const enter = useFetcher<typeof guestsAction>();
  const key = q.trim().toUpperCase();
  const waiting = guests.filter((g) => !g.checkedInAt).length;
  const shown = guests.filter((g) =>
    (show === "all" || (show === "in") === !!g.checkedInAt) && (g.name.toUpperCase().includes(key) || g.studentId.includes(key)));
  const filters: [Show, string][] = [["all", "全部"], ["out", `未報到 ${waiting}`], ["in", `已報到 ${guests.length - waiting}`]];

  function say(text: string, tone = "ok") {
    setToast({ text, tone });
    clearTimeout(timer.current);
    timer.current = window.setTimeout(() => setToast({ text: "", tone }), 3000);
    // 用搜尋找到人的，清掉搜尋好找下一位
    if (q) {
      setQ("");
      search.current?.focus();
    }
  }
  const checked = (r: CheckInResult) => say(`${r.name} ${r.studentId} 已報到`);
  useEffect(() => {
    if (enter.data && "checked" in enter.data) checked(enter.data.checked);
  }, [enter.data]);

  // 打完整學號按 Enter 直接報到，接條碼掃描器掃學生證也是這樣；只打名字不會誤報到
  function submitSearch(ev: FormEvent<HTMLFormElement>) {
    ev.preventDefault();
    const g = guests.find((x) => x.studentId === key);
    if (!g || !open) return;
    if (g.checkedInAt) say(`${g.name} 已經報到過了`, "again");
    else enter.submit({ studentId: g.studentId }, { method: "post" });
  }

  return (
    <div className="console">
      <title>{`${e.title} - KoiKoi`}</title>
      <div className="page-head">
        <nav aria-label="位置" className="meta"><Link to="/manage/events">活動</Link></nav>
        <h1>{e.title}</h1>
        <p className="meta line"><UnitMark unit={e.unit} />{e.unit.name}</p>
        <p className="meta line">{when(e.startTime, e.endTime)}{e.status !== "OPEN" && <span className="tag" data-status={e.status}>{e.statusLabel}</span>}</p>
      </div>
      <div className="side">
        <dl className="panel">
          <div><dt>已報到</dt><dd className="num">{e.checkedIn}</dd></div>
          <div><dt>已報名</dt><dd className="num">{e.registered} / {e.capacity}</dd></div>
          {e.inviteCode && <div className="wide"><dt>邀請碼</dt><dd className="code">{e.inviteCode}</dd></div>}
        </dl>
        <div className="row actions">
          {open && <Link className="btn ticket-cta" to={`/manage/events/${e.id}/scan`}>掃描報到</Link>}
          {editable && <Link className="btn btn--line" to={`/manage/events/${e.id}/edit`}>編輯</Link>}
          {open && <ShareLink path={`/events/${e.id}`} title={e.title} />}
          <Link className="btn btn--line" to={`/events/${e.id}`}>活動頁</Link>
        </div>
      </div>
      <section className="block roster" aria-labelledby="guests-title">
        <div className="row spread">
          <h2 id="guests-title">名單</h2>
          {guests.length > 0 && <a className="btn btn--quiet" href={`/api/manage/events/${e.id}/guests.csv`} download>匯出 CSV</a>}
        </div>
        <Alert data={useActionData()} />
        {guests.length === 0 ? (
          <div className="empty"><p>還沒有人報名</p></div>
        ) : (
          <>
            <search className="tools">
              <form className="search" onSubmit={submitSearch}>
                <label className="visually-hidden" htmlFor="find">搜尋名單</label>
                <input id="find" ref={search} type="search" placeholder="姓名或學號" value={q} onChange={(ev) => setQ(ev.target.value)}
                  autoComplete="off" autoCorrect="off" autoCapitalize="none" spellCheck={false} enterKeyHint="search" />
              </form>
              <fieldset className="seg">
                <legend className="visually-hidden">顯示</legend>
                {filters.map(([v, label]) => (
                  <label key={v}><input type="radio" name="show" checked={show === v} onChange={() => setShow(v)} />{label}</label>
                ))}
              </fieldset>
            </search>
            {enter.state === "idle" && <Alert data={enter.data} />}
            {shown.length === 0 ? (
              <div className="empty"><p>{key ? `找不到「${q.trim()}」` : show === "in" ? "還沒有人報到" : "都報到了"}</p></div>
            ) : (
              <ul className="list guests">
                {shown.map((g) => <GuestRow key={g.userId} g={g} open={open} onChecked={checked} />)}
              </ul>
            )}
          </>
        )}
      </section>
      <p className="toast" data-tone={toast.tone} role="status">{toast.text}</p>
    </div>
  );
}

/** 每一列各自送出，連點好幾位也不會互相打斷。 */
function GuestRow({ g, open, onChecked }: { g: Guest; open: boolean; onChecked: (r: CheckInResult) => void }) {
  const f = useFetcher<typeof guestsAction>();
  const busy = f.state !== "idle";
  useEffect(() => {
    if (f.data && "checked" in f.data) onChecked(f.data.checked);
  }, [f.data]);
  return (
    <li>
      <strong className="who"><Avatar name={g.name} avatarId={g.avatarId} lazy />{g.name}</strong>
      <span className="sid num meta">{g.studentId}</span>
      <span className="mail meta">{g.email}</span>
      <span className="did">
        {g.checkedInAt ? <span className="tag" data-status="CHECKED">{time(g.checkedInAt)} {g.checkInLabel}</span> : !open && <span className="meta">未報到</span>}
      </span>
      <span className="act">
        {g.checkedInAt ? (
          <Confirm label="撤銷" ariaLabel={`撤銷 ${g.name}`} title={`撤銷 ${g.name} 的報到？`} confirm="撤銷報到" intent="undo" className="btn btn--quiet">
            <input type="hidden" name="userId" value={g.userId} />
            <div className="field">
              <label htmlFor={`reason-${g.userId}`}>原因</label>
              <input id={`reason-${g.userId}`} name="reason" required maxLength={100} />
            </div>
          </Confirm>
        ) : open && (
          <f.Form method="post">
            <button className="btn btn--line" name="studentId" value={g.studentId} aria-label={`${g.name} 報到`} disabled={busy} aria-busy={busy}>
              報到
            </button>
          </f.Form>
        )}
      </span>
      <Alert data={f.data} />
    </li>
  );
}
