import { Suspense, useEffect, useRef, useState, type ChangeEvent, type FormEvent, type MouseEvent, type RefObject } from "react";
import {
  Form, Link, redirect, useActionData, useBeforeUnload, useBlocker, useFetcher, useLoaderData,
  type ActionFunctionArgs, type Blocker, type LoaderFunctionArgs,
} from "react-router";
import { api, ApiError, failure, load, type CheckInResult, type EventDetail, type EventSummary, type Guest, type Unit } from "../api";
import { Alert, Confirm, EventList, ShareLink, Submit, UnitMark, time, useMe, when } from "../ui";
import { Markdown } from "./explore";

type ManagedUnit = { unit: Unit; events: EventSummary[] };

export const manageLoader = ({ request }: LoaderFunctionArgs) => load<ManagedUnit[]>(request, "/api/manage/units");

const over = (e: EventSummary) => e.status === "ENDED" || e.status === "CANCELLED";

// 開始前看報名人數，開始後看報到人數
const counts = (e: EventSummary) =>
  e.status === "CANCELLED" ? <span className="tag" data-status={e.status}>{e.statusLabel}</span> : (
    <span className="num">{e.status === "OPEN" || e.status === "FULL" ? `報名 ${e.registered} / ${e.capacity}` : `報到 ${e.checkedIn} / ${e.registered}`}</span>
  );

export function Manage() {
  const units = useLoaderData<typeof manageLoader>();
  const me = useMe()!;
  return (
    <>
      <title>管理 - KoiKoi</title>
      <div className="page-head row">
        <h1>管理</h1>
        {me.admin && <Link className="btn btn--line" to="/admin/units">單位管理</Link>}
      </div>
      {units.length === 0 && <div className="empty"><p>你還沒有被指派到任何單位</p></div>}
      {units.map(({ unit, events }) => {
        // 後端由舊到新排；結束的收起來，最近結束的在前
        const past = events.filter(over).reverse();
        const list = (events: EventSummary[], empty: string) => (
          <EventList events={events} empty={<p>{empty}</p>} to={(e) => `/manage/events/${e.id}`} note={counts} showUnit={false} />
        );
        return (
          <section key={unit.id} className="block">
            <div className="row spread">
              <h2><UnitMark unit={unit} />{unit.name}</h2>
              <Link className="btn btn--line" to={`/manage/events/new?unit=${unit.id}`}>新增活動</Link>
            </div>
            {list(events.filter((e) => !over(e)), past.length ? "沒有即將舉行的活動" : "還沒有活動")}
            {past.length > 0 && (
              <details className="alt past">
                <summary>已結束 {past.length}</summary>
                {list(past, "")}
              </details>
            )}
          </section>
        );
      })}
    </>
  );
}

// 伺服器沒設定 Gemini 金鑰時不顯示 AI 按鈕
const aiEnabled = (request: Request) =>
  api<{ enabled: boolean }>("/api/manage/ai", { signal: request.signal }).then((r) => r.enabled, () => false);

export async function newEventLoader({ request }: LoaderFunctionArgs) {
  const unitId = new URL(request.url).searchParams.get("unit");
  const [units, ai] = await Promise.all([load<ManagedUnit[]>(request, "/api/manage/units"), aiEnabled(request)]);
  const unit = units.find((u) => u.unit.id === unitId)?.unit;
  if (!unit) throw new Response("", { status: 404 });
  return { unit, event: null, ai };
}

export async function editEventLoader({ params, request }: LoaderFunctionArgs) {
  const [event, ai] = await Promise.all([load<EventDetail>(request, `/api/events/${params.id}`), aiEnabled(request)]);
  return { unit: event.unit, event, ai };
}

function input(form: FormData) {
  const hours = String(form.get("creditHours") ?? "");
  return {
    title: form.get("title"), description: form.get("description"), location: form.get("location"),
    startTime: form.get("startTime") || null, endTime: form.get("endTime") || null,
    capacity: Number(form.get("capacity")), creditHours: hours === "" ? null : Number(hours),
    imageId: form.get("imageId") || null,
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

// datetime-local 的值，用裝置當地時間；"sv" 的格式剛好是 YYYY-MM-DD HH:mm:ss
const local = (ms: number) => new Date(ms).toLocaleString("sv").slice(0, 16).replace(" ", "T");

export function EventForm() {
  const { unit, event: e, ai } = useLoaderData<typeof newEventLoader | typeof editEventLoader>();
  const editable = !e || (e.status !== "CANCELLED" && e.status !== "ENDED");
  const form = useRef<HTMLFormElement>(null);
  const blocker = useUnsaved(form);
  const [start, setStart] = useState(e?.startTime.slice(0, 16) ?? "");
  const [preview, setPreview] = useState<string | null>(null);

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
          <Assist unitId={unit.id} image={e?.imageId ?? null} enabled={ai} />
          <div className="row">
            <Submit name="intent" value="save">{e ? "儲存" : "建立活動"}</Submit>
            <Link className="btn btn--quiet" to={e ? `/manage/events/${e.id}` : "/manage"}>返回</Link>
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

// 最長邊縮到 1600 再轉成 JPEG：手機原圖太大，也順便拿掉照片裡的 GPS 等資訊
async function shrink(file: File) {
  const bitmap = await createImageBitmap(file);
  const scale = Math.min(1, 1600 / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(bitmap.width * scale);
  canvas.height = Math.round(bitmap.height * scale);
  const ctx = canvas.getContext("2d")!;
  // JPEG 沒有透明，透明的地方給白底而不是黑底
  ctx.fillStyle = "white";
  ctx.fillRect(0, 0, canvas.width, canvas.height);
  ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();
  return new Promise<Blob>((resolve, reject) =>
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("toBlob"))), "image/jpeg", 0.85));
}

/** 活動圖片可以自己上傳或請 AI 產生；AI 只把草稿填進表單，用過就要勾選確認，主辦者看過才送得出去。 */
function Assist({ unitId, image, enabled }: { unitId: string; image: string | null; enabled: boolean }) {
  const [imageId, setImageId] = useState(image);
  const [before, setBefore] = useState<{ title: string; description: string } | null>(null);
  const [used, setUsed] = useState(false);
  const [said, setSaid] = useState("");
  // VoiceOver 不會重念和上一次一樣的訊息
  const say = (text: string) => setSaid((last) => (last === text ? text + "\u00a0" : text));
  const write = useTask("AI 暫時無法使用，請稍後再試");
  const draw = useTask("AI 暫時無法使用，請稍後再試");
  const upload = useTask("讀不到這張圖片，請換一張試試");
  const draft = <T,>(form: HTMLFormElement, kind: string) =>
    api<T>(`/api/manage/ai/${kind}`, { method: "POST", body: { ...input(new FormData(form)), unitId } });

  function writeText(ev: MouseEvent<HTMLButtonElement>) {
    const form = ev.currentTarget.form!;
    const [title, description] = [field(form, "title"), field(form, "description")];
    write.run(async () => {
      const d = await draft<{ title: string; description: string }>(form, "description");
      setBefore({ title: title.value, description: description.value });
      title.value = d.title;
      description.value = d.description;
      setUsed(true);
      say("已填入 AI 撰寫的說明");
    });
  }

  function restore(ev: MouseEvent<HTMLButtonElement>) {
    const form = ev.currentTarget.form!;
    field(form, "title").value = before!.title;
    field(form, "description").value = before!.description;
    setBefore(null);
  }

  function drawImage(ev: MouseEvent<HTMLButtonElement>) {
    const form = ev.currentTarget.form!;
    draw.run(async () => {
      setImageId((await draft<{ imageId: string }>(form, "image")).imageId);
      setUsed(true);
      say("已產生圖片");
    });
  }

  function pick(ev: ChangeEvent<HTMLInputElement>) {
    const file = ev.currentTarget.files?.[0];
    // 清掉才能再選同一張
    ev.currentTarget.value = "";
    if (!file) return;
    upload.run(async () => {
      const body = await shrink(file);
      setImageId((await api<{ imageId: string }>(`/api/manage/images?unitId=${encodeURIComponent(unitId)}`, { method: "POST", body })).imageId);
      say("已上傳圖片");
    });
  }

  return (
    <>
      {enabled && (
        <div className="row">
          <button type="button" className="btn btn--line" onClick={writeText} disabled={write.busy} aria-busy={write.busy}>
            {write.busy ? "撰寫中…" : "AI 撰寫說明"}
          </button>
          {before && <button type="button" className="btn btn--quiet" onClick={restore}>還原說明</button>}
        </div>
      )}
      {write.error && <p className="alert" role="alert">{write.error}</p>}
      <fieldset className="art">
        <legend>活動圖片（選填）</legend>
        {imageId && <img src={`/api/images/${imageId}`} alt="活動圖片" width={1024} height={1024} />}
        <div className="row">
          <label className="btn btn--line">
            <input type="file" accept="image/*" className="visually-hidden" onChange={pick} disabled={upload.busy} />
            {upload.busy ? "上傳中…" : "上傳圖片"}
          </label>
          {enabled && (
            <button type="button" className="btn btn--line" onClick={drawImage} disabled={draw.busy} aria-busy={draw.busy}>
              {draw.busy ? "產生中…" : imageId ? "重新產生圖片" : "AI 產生圖片"}
            </button>
          )}
          {imageId && <button type="button" className="btn btn--quiet" onClick={() => setImageId(null)}>移除圖片</button>}
        </div>
        {upload.error && <p className="alert" role="alert">{upload.error}</p>}
        {draw.error && <p className="alert" role="alert">{draw.error}</p>}
      </fieldset>
      <p className="visually-hidden" role="status">{said}</p>
      <input type="hidden" name="imageId" value={imageId ?? ""} />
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
        <nav aria-label="位置" className="meta"><Link to="/manage">管理</Link></nav>
        <h1>{e.title}</h1>
        <p className="meta line"><UnitMark unit={e.unit} />{e.unit.name}</p>
        <p className="meta line">{when(e.startTime, e.endTime)}{e.status !== "OPEN" && <span className="tag" data-status={e.status}>{e.statusLabel}</span>}</p>
      </div>
      <div className="side">
        <dl className="panel">
          <div><dt>已報到</dt><dd className="num">{e.checkedIn}</dd></div>
          <div><dt>已報名</dt><dd className="num">{e.registered} / {e.capacity}</dd></div>
        </dl>
        <div className="row actions">
          {open && <Link className="btn ticket-cta" to={`/manage/events/${e.id}/scan`}>掃描報到</Link>}
          {editable && <Link className="btn btn--line" to={`/manage/events/${e.id}/edit`}>編輯</Link>}
          {open && <ShareLink id={e.id} title={e.title} />}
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
      <strong className="who">{g.name}</strong>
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
