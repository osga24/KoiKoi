import { Form, Link, redirect, useActionData, useLoaderData, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { api, failure, load, type CheckInResult, type EventDetail, type EventSummary, type Guest, type Unit } from "../api";
import { Alert, Confirm, EventList, ShareLink, Submit, UnitMark, time, useMe, when } from "../ui";

type ManagedUnit = { unit: Unit; events: EventSummary[] };

export const manageLoader = ({ request }: LoaderFunctionArgs) => load<ManagedUnit[]>(request, "/api/manage/units");

const counts = (e: EventSummary) => (
  <span className="num">{e.status === "CANCELLED" ? e.statusLabel : `報到 ${e.checkedIn} / ${e.registered}`}</span>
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
      {units.map(({ unit, events }) => (
        <section key={unit.id} className="block">
          <div className="row spread">
            <h2><UnitMark unit={unit} />{unit.name}</h2>
            <Link className="btn btn--line" to={`/manage/events/new?unit=${unit.id}`}>新增活動</Link>
          </div>
          <EventList events={events} empty={<p>還沒有活動</p>} to={(e) => `/manage/events/${e.id}`} note={counts} showUnit={false} />
        </section>
      ))}
    </>
  );
}

export async function newEventLoader({ request }: LoaderFunctionArgs) {
  const unitId = new URL(request.url).searchParams.get("unit");
  const units = await load<ManagedUnit[]>(request, "/api/manage/units");
  const unit = units.find((u) => u.unit.id === unitId)?.unit;
  if (!unit) throw new Response("", { status: 404 });
  return { unit, event: null };
}

export async function editEventLoader({ params, request }: LoaderFunctionArgs) {
  const event = await load<EventDetail>(request, `/api/events/${params.id}`);
  return { unit: event.unit, event };
}

function input(form: FormData) {
  const hours = String(form.get("creditHours") ?? "");
  return {
    title: form.get("title"), description: form.get("description"), location: form.get("location"),
    startTime: form.get("startTime"), endTime: form.get("endTime"),
    capacity: Number(form.get("capacity")), creditHours: hours === "" ? null : Number(hours),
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

export function EventForm() {
  const { unit, event: e } = useLoaderData<typeof newEventLoader | typeof editEventLoader>();
  const editable = !e || (e.status !== "CANCELLED" && e.status !== "ENDED");
  return (
    <section className="narrow">
      <title>{`${e ? "編輯活動" : "新增活動"} - KoiKoi`}</title>
      <h1>{e ? "編輯活動" : "新增活動"}</h1>
      <p className="meta line"><UnitMark unit={unit} />{unit.name}</p>
      <Form method="post" className="stack">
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
              <input id="startTime" name="startTime" type="datetime-local" required defaultValue={e?.startTime.slice(0, 16)} />
            </div>
            <div className="field">
              <label htmlFor="endTime">結束</label>
              <input id="endTime" name="endTime" type="datetime-local" required defaultValue={e?.endTime.slice(0, 16)} />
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
            <label htmlFor="description">說明</label>
            <textarea id="description" name="description" rows={6} maxLength={2000} defaultValue={e?.description} />
          </div>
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
    </section>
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
    const studentId = String(form.get("studentId")).trim().toUpperCase();
    return { checked: await api<CheckInResult>(`/api/events/${params.id}/check-ins`, { method: "POST", body: { studentId } }) };
  } catch (e) {
    return failure(e, request);
  }
}

export function ManageEvent() {
  const { event: e, guests } = useLoaderData<typeof guestsLoader>();
  const data = useActionData<typeof guestsAction>();
  const open = e.status !== "CANCELLED";
  return (
    <>
      <title>{`${e.title} - KoiKoi`}</title>
      <div className="page-head">
        <h1><Link to={`/events/${e.id}`}>{e.title}</Link></h1>
        <p className="meta line"><UnitMark unit={e.unit} />{e.unit.name}</p>
        <p className="meta">{when(e.startTime, e.endTime)}</p>
      </div>
      <dl className="panel">
        <div><dt>已報到</dt><dd className="num">{e.checkedIn}</dd></div>
        <div><dt>已報名</dt><dd className="num">{e.registered} / {e.capacity}</dd></div>
      </dl>
      <div className="row actions">
        {open && <Link className="btn" to={`/manage/events/${e.id}/scan`}>掃描報到</Link>}
        <Link className="btn btn--line" to={`/manage/events/${e.id}/edit`}>編輯</Link>
        {guests.length > 0 && <a className="btn btn--line" href={`/api/manage/events/${e.id}/guests.csv`} download>匯出名單</a>}
        {open && <ShareLink id={e.id} title={e.title} />}
      </div>
      {open && (
        <Form method="post" className="inline-form" key={data && "checked" in data ? data.checked.checkedInAt : "manual"}>
          <div className="field">
            <label htmlFor="studentId">學號</label>
            <input id="studentId" name="studentId" required pattern="[A-Za-z]\d{8}" autoCapitalize="characters" autoComplete="off" autoCorrect="off" spellCheck={false} />
          </div>
          <Submit className="btn btn--line" name="intent" value="manual">手動報到</Submit>
        </Form>
      )}
      <Alert data={data} />
      {data && "checked" in data && (
        <p className="state" data-tone="ok" role="status">{data.checked.name} {data.checked.studentId} 已報到</p>
      )}
      <section className="block">
        <h2>名單</h2>
        {guests.length === 0 ? (
          <div className="empty"><p>還沒有人報名</p></div>
        ) : (
          <ul className="list guests">
            {guests.map((g) => (
              <li key={g.userId}>
                <span><strong>{g.name}</strong> <span className="num meta">{g.studentId}</span></span>
                {g.checkedInAt ? (
                  <>
                    <span className="tag" data-status="CHECKED">{time(g.checkedInAt)} {g.checkInLabel}</span>
                    <Confirm label="撤銷" ariaLabel={`撤銷 ${g.name}`} title={`撤銷 ${g.name} 的報到？`} confirm="撤銷報到" intent="undo" className="btn btn--quiet">
                      <input type="hidden" name="userId" value={g.userId} />
                      <div className="field">
                        <label htmlFor={`reason-${g.userId}`}>原因</label>
                        <input id={`reason-${g.userId}`} name="reason" required maxLength={100} />
                      </div>
                    </Confirm>
                  </>
                ) : (
                  <span className="meta">未報到</span>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  );
}
