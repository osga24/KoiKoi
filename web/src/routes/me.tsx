import { lazy, Suspense, useEffect, useState, type CSSProperties, type ReactNode } from "react";
import { Form, Link, redirect, useActionData, useFetcher, useLoaderData, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { encode } from "uqr";
import { api, ApiError, failure, load, type Certificate, type EventSummary, type Me, type Profile, type PublicProfile } from "../api";
import { Alert, Avatar, EventList, Icon, ShareLink, Submit, day, fullDay, hours, time, useMe } from "../ui";
import { unsubscribe } from "../push";
import { standalone } from "./install";

type MyEvent = { event: EventSummary; checkedInAt: string | null };

export async function myEventsLoader({ request }: LoaderFunctionArgs) {
  const [rows, feedback] = await Promise.all([load<MyEvent[]>(request, "/api/me/events"), load<EventSummary[]>(request, "/api/me/feedback")]);
  return { rows, feedback };
}

export function MyEvents() {
  const { rows, feedback } = useLoaderData<typeof myEventsLoader>();
  const checked = new Map(rows.map((r) => [r.event.id, r.checkedInAt]));
  const waiting = rows.some((r) => !r.checkedInAt && r.event.status !== "CANCELLED");
  return (
    <>
      <title>我的活動 - KoiKoi</title>
      <div className="page-head row">
        <h1>我的活動</h1>
        {waiting && <Link className="btn ticket-cta" to="/me/ticket" viewTransition><Icon name="qr" />報到 QR</Link>}
      </div>
      {feedback.length > 0 && (
        <section className="home-section fb-todo" aria-labelledby="fb-todo">
          <h2 id="fb-todo">待填回饋</h2>
          <EventList events={feedback} empty={null} to={(e) => `/events/${e.id}/feedback`} note={() => null} />
        </section>
      )}
      <section className="home-section" aria-labelledby="upcoming">
        <h2 id="upcoming" className={feedback.length ? undefined : "visually-hidden"}>即將參加</h2>
        <EventList
          events={rows.map((r) => r.event)}
          empty={<><p>還沒有報名的活動</p><Link className="btn" to="/">探索活動</Link></>}
          note={(e) => {
            const at = checked.get(e.id);
            return at ? <span className="tag" data-status="CHECKED">已報到 {time(at)}</span> : null;
          }}
        />
      </section>
    </>
  );
}

function useWakeLock() {
  useEffect(() => {
    let lock: WakeLockSentinel | null = null;
    const take = () => {
      if (document.visibilityState === "visible" && "wakeLock" in navigator) {
        navigator.wakeLock.request("screen").then((l) => (lock = l), () => {});
      }
    };
    take();
    document.addEventListener("visibilitychange", take);
    return () => {
      document.removeEventListener("visibilitychange", take);
      lock?.release();
    };
  }, []);
}

function Qr({ text, label }: { text: string; label: string }) {
  const { data, size } = encode(text, { ecc: "M", border: 0 });
  let d = "";
  data.forEach((row, y) => row.forEach((on, x) => { if (on) d += `M${x} ${y}h1v1h-1z`; }));
  return (
    <svg className="qr" viewBox={`0 0 ${size} ${size}`} shapeRendering="crispEdges" role="img" aria-label={label}>
      <path d={d} />
    </svg>
  );
}

/** 報到 QR：每 15 秒換一個，畫面保持常亮。 */
export function Ticket() {
  const me = useMe();
  const [ticket, setTicket] = useState<{ code: string; refreshIn: number } | null>(null);
  const [error, setError] = useState<string | null>(null);
  useWakeLock();

  useEffect(() => {
    let timer = 0;
    const ac = new AbortController();
    const refresh = () => {
      clearTimeout(timer);
      api<{ code: string; refreshIn: number }>("/api/ticket/code", { signal: ac.signal }).then(
        (t) => {
          setTicket(t);
          setError(null);
          timer = window.setTimeout(refresh, Math.max(t.refreshIn, 1) * 1000);
        },
        (e) => {
          if (ac.signal.aborted) return;
          setError(e instanceof ApiError ? e.problem.detail : "連不上伺服器");
          timer = window.setTimeout(refresh, 5000);
        },
      );
    };
    const onVisible = () => document.visibilityState === "visible" && refresh();
    refresh();
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      ac.abort();
      clearTimeout(timer);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, []);

  return (
    <main className="ticket">
      <title>報到 QR - KoiKoi</title>
      <Link className="btn btn--quiet close" to="/me/events" viewTransition>完成</Link>
      <h1 className="visually-hidden">報到 QR</h1>
      <figure>
        <div className="qr-box" aria-busy={!ticket}>
          {ticket ? <Qr text={ticket.code} label="報到 QR 碼" /> : <span className="qr-skeleton" />}
        </div>
        {ticket && (
          <span key={ticket.code} className="drain" style={{ "--refresh": `${ticket.refreshIn}s` } as CSSProperties} aria-hidden="true" />
        )}
        <figcaption>
          {me?.avatarId && <Avatar name={me.name} avatarId={me.avatarId} />}
          <strong>{me?.name}</strong>
          <span className="num">{me?.studentId}</span>
        </figcaption>
      </figure>
      {error && <p className="alert" role="alert">{error}</p>}
    </main>
  );
}

export const profileLoader = ({ request }: LoaderFunctionArgs) => load<Profile>(request, "/api/me/profile");

// 參與紀錄的「參與證明」按鈕送活動 ID，沒帶就是登出
export async function profileAction({ request }: ActionFunctionArgs) {
  const eventId = (await request.formData()).get("certificate");
  if (eventId) {
    try {
      const c = await api<Certificate>(`/api/events/${eventId}/certificate`, { method: "POST" });
      return redirect(`/certificates/${c.code}`);
    } catch (e) {
      return failure(e, request);
    }
  }
  await unsubscribe().catch(() => {});
  await api("/api/auth/logout", { method: "POST" });
  return redirect("/");
}

export function ProfilePage() {
  const p = useLoaderData<typeof profileLoader>();
  const me = useMe()!;
  return (
    <>
      <title>個人檔案 - KoiKoi</title>
      <Head who={me} sub={me.studentId ?? me.email}>
        <Link className="btn btn--line" to="/me/profile/edit">編輯</Link>
        {me.publicProfile && <ShareLink path={`/users/${me.handle ?? me.id}`} title={me.name ?? ""} />}
      </Head>
      <Alert data={useActionData()} />
      <Participation p={p} empty={<><p>還沒有參與紀錄</p><Link className="btn" to="/">探索活動</Link></>} />
      {p.absent.length > 0 && (
        <section className="block">
          <h2>報名未出席</h2>
          <History events={p.absent} />
        </section>
      )}
      <div className="row actions">
        {p.totalCount > 0 && <a className="btn btn--line" href="/api/me/participation.csv" download>下載參與紀錄</a>}
        {me.admin && <Link className="btn btn--line" to="/manage/units">單位管理</Link>}
        {!standalone() && <Link className="btn btn--line" to="/install">加入主畫面</Link>}
        <Form method="post"><button className="btn btn--quiet">登出</button></Form>
      </div>
    </>
  );
}

function History({ events }: { events: Profile["absent"] }) {
  return (
    <ul className="list history">
      {events.map((e) => (
        <li key={e.id}>
          <Link to={`/events/${e.id}`}>{e.title}</Link>
          <span className="meta">{day(e.startTime)}</span>
          <span className="meta">{e.unitName}</span>
          {e.creditHours != null && <span className="meta num">{e.creditHours} 小時</span>}
          {e.certificate === "AVAILABLE" && (
            <Form method="post" className="history-end">
              <Submit className="btn btn--quiet" name="certificate" value={e.id}>參與證明</Submit>
            </Form>
          )}
          {e.certificate === "NEEDS_FEEDBACK" && <span className="meta history-end">填寫回饋後可取得證明</span>}
        </li>
      ))}
    </ul>
  );
}

function Head({ who, sub, children }: { who: Pick<Me, "name" | "avatarId" | "bio">; sub?: string; children?: ReactNode }) {
  return (
    <div className="page-head profile-head">
      <Avatar name={who.name} avatarId={who.avatarId} />
      <h1>{who.name}</h1>
      {sub && <p className="meta">{sub}</p>}
      {who.bio && <p className="prose">{who.bio}</p>}
      {children && <div className="row">{children}</div>}
    </div>
  );
}

function Participation({ p, empty }: { p: Omit<Profile, "absent">; empty: ReactNode }) {
  return (
    <>
      <dl className="panel">
        <div><dt>本學期參與</dt><dd className="num">{p.thisSemesterCount} 場</dd></div>
        <div><dt>累計參與</dt><dd className="num">{p.totalCount} 場</dd></div>
        <div><dt>累計認證時數</dt><dd className="num">{p.totalHours} 小時</dd></div>
      </dl>
      {p.semesters.length === 0 ? (
        <div className="empty">{empty}</div>
      ) : (
        p.semesters.map((s) => (
          <section key={s.semester} className="block">
            <h2>{s.semester} 學期</h2>
            <p className="meta num">{s.count} 場，{s.hours} 小時</p>
            <History events={s.events} />
          </section>
        ))
      )}
    </>
  );
}

export async function profileEditAction({ request }: ActionFunctionArgs) {
  const form = await request.formData();
  try {
    if (form.get("intent") === "avatar") {
      await api("/api/me/avatar", { method: "PUT", body: form.get("avatar") });
      return null;
    }
    if (form.get("intent") === "remove-avatar") {
      await api("/api/me/avatar", { method: "DELETE" });
      return null;
    }
    await api("/api/me", {
      method: "PUT",
      body: {
        name: String(form.get("name")).trim(), bio: String(form.get("bio")).trim(), publicProfile: form.get("publicProfile") === "on",
        handle: String(form.get("handle") ?? "").trim(),
      },
    });
  } catch (e) {
    return failure(e, request);
  }
  return redirect("/me/profile");
}

export function ProfileEdit() {
  const me = useMe()!;
  return (
    <section className="narrow">
      <title>編輯個人檔案 - KoiKoi</title>
      <h1>編輯個人檔案</h1>
      <AvatarField me={me} />
      <Form method="post" className="stack">
        <Alert data={useActionData()} />
        <div className="field">
          <label htmlFor="name">姓名</label>
          <input id="name" name="name" autoComplete="name" maxLength={30} required defaultValue={me.name ?? ""} />
        </div>
        <div className="field">
          <label htmlFor="bio">自我介紹</label>
          <textarea id="bio" name="bio" rows={4} maxLength={150} defaultValue={me.bio} />
        </div>
        {me.studentId && (
          <div className="toggle">
            <label>
              公開個人檔案
              {/* Safari 顯示成開關，其他瀏覽器是一般勾選框 */}
              <input type="checkbox" name="publicProfile" defaultChecked={me.publicProfile} aria-describedby="public-note" {...{ switch: "" }} />
            </label>
            <p id="public-note" className="meta">任何拿到連結的人都能看到你的頭貼、姓名、自我介紹與參與紀錄，不包含學號與報名未出席紀錄</p>
          </div>
        )}
        {me.studentId && (
          <div className="field">
            <label htmlFor="handle">自訂 ID</label>
            <div className="affix">
              <span id="handle-prefix">/users/</span>
              {/* 沒填就用隨機編號，所以拿目前的編號當提示 */}
              <input id="handle" name="handle" defaultValue={me.handle ?? ""} placeholder={me.id} maxLength={20}
                pattern="[A-Za-z][A-Za-z0-9_]{2,19}" title="3 到 20 字，英文字母開頭，只能用英文、數字和底線"
                autoCapitalize="none" autoCorrect="off" spellCheck={false} aria-describedby="handle-prefix" />
            </div>
          </div>
        )}
        <div className="row">
          <Submit>儲存</Submit>
          <Link className="btn btn--quiet" to="/me/profile">返回</Link>
        </div>
      </Form>
    </section>
  );
}

// 裁切對話框用到才載入
const Crop = lazy(() => import("../crop"));

/** 選好的照片先裁成正方形，按「使用」就上傳；走 fetcher，存好後 root 會重新抓 session，頭貼跟著換。 */
function AvatarField({ me }: { me: Me }) {
  const f = useFetcher<typeof profileEditAction>();
  const busy = f.state !== "idle";
  const [img, setImg] = useState<HTMLImageElement | null>(null);
  const [unreadable, setUnreadable] = useState(false);

  async function open(file: File) {
    const el = new Image();
    el.src = URL.createObjectURL(file);
    try {
      await el.decode();
      setUnreadable(false);
      setImg(el);
    } catch {
      URL.revokeObjectURL(el.src);
      setUnreadable(true);
    }
  }

  async function cropped(blob: Promise<Blob> | null) {
    // 圖已經解碼好，放掉網址不影響裁切
    URL.revokeObjectURL(img!.src);
    setImg(null);
    if (!blob) return;
    const form = new FormData();
    form.set("intent", "avatar");
    form.set("avatar", await blob);
    f.submit(form, { method: "post", encType: "multipart/form-data" });
  }

  return (
    <div className="avatar-edit" role="group" aria-label="頭貼" aria-busy={busy}>
      <Avatar name={me.name} avatarId={me.avatarId} />
      <div className="row">
        <label className="btn btn--line">
          {/* 每次開啟前清掉，才能再選同一張 */}
          <input type="file" accept="image/*" className="visually-hidden" disabled={busy}
            onClick={(ev) => { ev.currentTarget.value = ""; }}
            onChange={(ev) => { const file = ev.currentTarget.files?.[0]; if (file) open(file); }} />
          {busy ? "處理中…" : "換照片"}
        </label>
        {me.avatarId && (
          <button type="button" className="btn btn--quiet" disabled={busy}
            onClick={() => f.submit({ intent: "remove-avatar" }, { method: "post" })}>
            移除
          </button>
        )}
      </div>
      {unreadable && <p className="alert" role="alert">讀不到這張照片，請換一張試試</p>}
      {!busy && <Alert data={f.data} />}
      {img && <Suspense><Crop img={img} width={512} height={512} title="裁切頭貼" onClose={cropped} /></Suspense>}
    </div>
  );
}

export const userLoader = ({ params, request }: LoaderFunctionArgs) => load<PublicProfile>(request, `/api/users/${params.id}`);

/** 公開的個人檔案：不顯示學號與缺席紀錄。 */
export function UserPage() {
  const p = useLoaderData<typeof userLoader>();
  return (
    <>
      <title>{`${p.name} - KoiKoi`}</title>
      <Head who={p} />
      <Participation p={p} empty={<p>還沒有參與紀錄</p>} />
    </>
  );
}

export const certificateLoader = ({ params, request }: LoaderFunctionArgs) => load<Certificate>(request, `/api/certificates/${params.code}`);

/** 參與證明，也是驗證頁：不需登入，拿到連結或掃 QR 的人都能核對。 */
export function CertificatePage() {
  const c = useLoaderData<typeof certificateLoader>();
  const e = c.event;
  const url = `${location.origin}/certificates/${c.code}`;
  return (
    <article className="narrow cert">
      <title>{`參與證明 - ${e.title} - KoiKoi`}</title>
      <p className="state line" data-tone={c.valid ? "ok" : undefined}>
        <Icon name={c.valid ? "ok" : "no"} />{c.valid ? "有效" : "這張參與證明已失效"}
      </p>
      <h1>參與證明</h1>
      {/* 失效時（報到被撤銷等）沒有報到時間，也不再證明什麼，只留活動資料供核對 */}
      {c.valid && c.checkedInAt ? (
        <p className="cert-text">
          茲證明 <b>{c.name}</b>（學號 <span className="num">{c.studentId}</span>）參加{e.unit.name}主辦之「{e.title}」，並於
          <span className="num"> {fullDay(c.checkedInAt)} {time(c.checkedInAt)} </span>完成報到。
        </p>
      ) : (
        <p className="cert-text">{e.unit.name}「{e.title}」</p>
      )}
      <dl className="cert-facts">
        <div><dt>活動時間</dt><dd className="num">{fullDay(e.startTime)} {hours(e.startTime, e.endTime)}</dd></div>
        <div><dt>地點</dt><dd>{e.location}</dd></div>
        {e.creditHours != null && <div><dt>認證時數</dt><dd className="num">{e.creditHours} 小時</dd></div>}
        <div><dt>證明編號</dt><dd className="num">{c.code}</dd></div>
        <div><dt>核發日期</dt><dd className="num">{fullDay(c.issuedAt)}</dd></div>
      </dl>
      <figure className="cert-qr">
        <Qr text={url} label="驗證網址 QR 碼" />
        <figcaption className="meta">{url}</figcaption>
      </figure>
      <div className="row actions cert-actions">
        {c.valid && <button type="button" className="btn" onClick={() => window.print()}>列印</button>}
        <ShareLink path={`/certificates/${c.code}`} title={`${c.name}的參與證明`} />
      </div>
    </article>
  );
}
