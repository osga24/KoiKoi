import { lazy, Suspense, type CSSProperties } from "react";
import { Form, Link, useActionData, useLoaderData, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { api, failure, type EventDetail, type EventSummary, type Unit } from "../api";
import { Alert, Cal, Confirm, Cover, EventList, ShareLink, Icon, Submit, UnitMark, day, hours, time, useMe } from "../ui";
import { NotifyButton } from "../push";

export async function exploreLoader({ request }: LoaderFunctionArgs) {
  const q = new URL(request.url).searchParams.get("q")?.trim() ?? "";
  const events = await api<EventSummary[]>(`/api/events${q ? `?q=${encodeURIComponent(q)}` : ""}`, { signal: request.signal });
  return { q, events };
}

export function Explore() {
  const { q, events } = useLoaderData<typeof exploreLoader>();
  return (
    <>
      <div className="page-head row">
        <h1>近期活動</h1>
        <Form role="search" className="search" key={q}>
          <label className="visually-hidden" htmlFor="q">搜尋活動</label>
          <input id="q" name="q" type="search" defaultValue={q} placeholder="搜尋活動" enterKeyHint="search" />
          <button className="btn btn--quiet">搜尋</button>
        </Form>
      </div>
      <EventList
        events={events}
        empty={q ? <p>找不到「{q}」</p> : <p>目前沒有即將舉行的活動</p>}
      />
    </>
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
  const intent = (await request.formData()).get("intent");
  try {
    await api(`/api/events/${params.id}/registration`, { method: intent === "cancel" ? "DELETE" : "POST" });
    return null;
  } catch (e) {
    return failure(e, request);
  }
}

export function EventPage() {
  const e = useLoaderData<typeof eventLoader>();
  const me = useMe();
  const reg = e.registration?.active ? e.registration : null;
  return (
    <article className="event tinted" style={{ "--tint": e.unit.color } as CSSProperties}>
      <title>{`${e.title} - KoiKoi`}</title>
      <Cover id={e.id} className="cover" />
      <div className="event-head">
        <h1>{e.title}</h1>
        <div className="row host-row">
          <p className="host"><UnitMark unit={e.unit} /><Link to={`/units/${e.unit.id}`}>{e.unit.name}</Link></p>
          <ShareLink id={e.id} title={e.title} />
        </div>
      </div>
      <dl className="facts">
        <div>
          <dt className="visually-hidden">時間</dt>
          <dd><Cal at={e.startTime} /><span><b>{day(e.startTime)}</b><span className="meta num">{hours(e.startTime, e.endTime)}</span></span></dd>
        </div>
        <div>
          <dt className="visually-hidden">地點</dt>
          <dd><span className="tile"><Icon name="pin" /></span><span><b>{e.location}</b></span></dd>
        </div>
      </dl>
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
          ) : e.canRegister ? (
            <Form method="post"><Submit name="intent" value="register">報名</Submit></Form>
          ) : !me && e.status === "OPEN" ? (
            <Link className="btn" to={`/login?next=/events/${e.id}`}>登入後報名</Link>
          ) : (
            <p className="tag" data-status={e.status}>{e.statusLabel}</p>
          )}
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
