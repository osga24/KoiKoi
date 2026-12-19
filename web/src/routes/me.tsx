import { useEffect, useState, type CSSProperties } from "react";
import { Form, Link, redirect, useLoaderData, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { encode } from "uqr";
import { api, ApiError, load, type EventSummary, type Profile } from "../api";
import { EventList, Icon, day, time, useMe } from "../ui";
import { unsubscribe } from "../push";
import { standalone } from "./install";

type MyEvent = { event: EventSummary; checkedInAt: string | null };

export const myEventsLoader = ({ request }: LoaderFunctionArgs) => load<MyEvent[]>(request, "/api/me/events");

export function MyEvents() {
  const rows = useLoaderData<typeof myEventsLoader>();
  const checked = new Map(rows.map((r) => [r.event.id, r.checkedInAt]));
  const waiting = rows.some((r) => !r.checkedInAt && r.event.status !== "CANCELLED");
  return (
    <>
      <title>我的活動 - KoiKoi</title>
      <div className="page-head row">
        <h1>我的活動</h1>
        {waiting && <Link className="btn ticket-cta" to="/me/ticket" viewTransition><Icon name="qr" />報到 QR</Link>}
      </div>
      <EventList
        events={rows.map((r) => r.event)}
        empty={<><p>還沒有報名的活動</p><Link className="btn" to="/">探索活動</Link></>}
        note={(e) => {
          const at = checked.get(e.id);
          return at ? <span className="tag" data-status="CHECKED">已報到 {time(at)}</span> : null;
        }}
      />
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

function Qr({ text }: { text: string }) {
  const { data, size } = encode(text, { ecc: "M", border: 0 });
  let d = "";
  data.forEach((row, y) => row.forEach((on, x) => { if (on) d += `M${x} ${y}h1v1h-1z`; }));
  return (
    <svg className="qr" viewBox={`0 0 ${size} ${size}`} shapeRendering="crispEdges" role="img" aria-label="報到 QR 碼">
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
          {ticket ? <Qr text={ticket.code} /> : <span className="qr-skeleton" />}
        </div>
        {ticket && (
          <span key={ticket.code} className="drain" style={{ "--refresh": `${ticket.refreshIn}s` } as CSSProperties} aria-hidden="true" />
        )}
        <figcaption>
          <strong>{me?.name}</strong>
          <span className="num">{me?.studentId}</span>
        </figcaption>
      </figure>
      {error && <p className="alert" role="alert">{error}</p>}
    </main>
  );
}

export const profileLoader = ({ request }: LoaderFunctionArgs) => load<Profile>(request, "/api/me/profile");

export async function logoutAction(_: ActionFunctionArgs) {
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
      <div className="page-head">
        <h1>{me.name}</h1>
        <p className="meta">{me.studentId ?? me.email}</p>
      </div>
      <dl className="panel">
        <div><dt>本學期參與</dt><dd className="num">{p.thisSemesterCount} 場</dd></div>
        <div><dt>累計參與</dt><dd className="num">{p.totalCount} 場</dd></div>
        <div><dt>累計認證時數</dt><dd className="num">{p.totalHours} 小時</dd></div>
      </dl>
      {p.semesters.length === 0 ? (
        <div className="empty"><p>還沒有參與紀錄</p><Link className="btn" to="/">探索活動</Link></div>
      ) : (
        p.semesters.map((s) => (
          <section key={s.semester} className="block">
            <h2>{s.semester} 學期</h2>
            <p className="meta num">{s.count} 場，{s.hours} 小時</p>
            <History events={s.events} />
          </section>
        ))
      )}
      {p.absent.length > 0 && (
        <section className="block">
          <h2>報名未出席</h2>
          <History events={p.absent} />
        </section>
      )}
      <div className="row actions">
        {p.totalCount > 0 && <a className="btn btn--line" href="/api/me/participation.csv" download>下載參與紀錄</a>}
        {me.admin && <Link className="btn btn--line" to="/admin/units">單位管理</Link>}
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
        </li>
      ))}
    </ul>
  );
}
