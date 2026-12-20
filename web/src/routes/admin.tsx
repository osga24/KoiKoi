import { useState } from "react";
import { Form, Link, redirect, useActionData, useLoaderData, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { api, failure, load, type Unit, type UnitType } from "../api";
import { Alert, Confirm, Sheet, Submit, UnitMark, day } from "../ui";
import { DOMAIN, schoolEmail } from "./auth";

const TYPES: [UnitType, string][] = [
  ["ADMINISTRATIVE", "行政單位"], ["DEPARTMENT", "系所"], ["STUDENT_ASSOCIATION", "學生自治組織"], ["CLUB", "社團"],
];

const unitInput = (form: FormData) => ({
  name: form.get("name"), type: form.get("type"), description: form.get("description"), color: form.get("color"),
});

export const unitsLoader = ({ request }: LoaderFunctionArgs) => load<Unit[]>(request, "/api/admin/units");

export async function unitsAction({ request }: ActionFunctionArgs) {
  const form = await request.formData();
  try {
    if (form.get("intent") === "import") {
      const body = new FormData();
      body.set("file", form.get("file")!);
      return await api<{ added: number }>("/api/admin/units/import", { method: "POST", body });
    }
    const unit = await api<Unit>("/api/admin/units", { method: "POST", body: unitInput(form) });
    return redirect(`/admin/units/${unit.id}`);
  } catch (e) {
    return failure(e, request);
  }
}

function UnitFields({ unit }: { unit?: Unit }) {
  return (
    <>
      <div className="field">
        <label htmlFor="name">單位名稱</label>
        <input id="name" name="name" maxLength={50} required autoComplete="off" defaultValue={unit?.name} />
      </div>
      <div className="grid-2">
        <div className="field">
          <label htmlFor="type">類型</label>
          <select id="type" name="type" required defaultValue={unit?.type ?? "CLUB"}>
            {TYPES.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
          </select>
        </div>
        <div className="field">
          <label htmlFor="color">代表色</label>
          <input id="color" name="color" type="color" defaultValue={unit?.color ?? "#e8743b"} />
        </div>
      </div>
      <div className="field">
        <label htmlFor="description">簡介</label>
        <textarea id="description" name="description" rows={3} defaultValue={unit?.description} />
      </div>
    </>
  );
}

export function Units() {
  const units = useLoaderData<typeof unitsLoader>();
  const data = useActionData<typeof unitsAction>();
  const [q, setQ] = useState("");
  const query = q.trim().toLowerCase();
  const shown = units.filter((u) => u.name.toLowerCase().includes(query));
  return (
    <>
      <title>單位管理 - KoiKoi</title>
      <div className="page-head row">
        <h1>單位管理</h1>
        <div className="row">
          <Sheet label="匯入主辦者" submit="匯入" intent="import" encType="multipart/form-data" className="btn btn--line">
            <div className="field">
              <label htmlFor="file">CSV 檔（單位名稱、單位類型、主辦者信箱）</label>
              <input id="file" name="file" type="file" accept=".csv,text/csv" required />
            </div>
          </Sheet>
          <Sheet label="新增單位" submit="新增" intent="create"><UnitFields /></Sheet>
        </div>
      </div>
      {data && "added" in data && <p className="state" data-tone="ok" role="status">新增 {data.added} 位主辦者</p>}
      {units.length === 0 ? (
        <div className="empty"><p>還沒有單位</p></div>
      ) : (
        <>
          <search className="search">
            <label className="visually-hidden" htmlFor="q">搜尋單位</label>
            <input id="q" type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder="搜尋單位" enterKeyHint="search" autoComplete="off" />
          </search>
          {shown.length === 0 && <div className="empty"><p>找不到「{q.trim()}」</p></div>}
          {TYPES.map(([type, label]) => {
            const group = shown.filter((u) => u.type === type).sort((a, b) => Number(b.active) - Number(a.active));
            return group.length > 0 && (
              <section key={type} className="unit-group">
                <h2>{label}</h2>
                <ul className="list units">
                  {group.map((u) => (
                    <li key={u.id}>
                      <Link to={`/admin/units/${u.id}`}><UnitMark unit={u} />{u.name}</Link>
                      {!u.active && <span className="tag" data-status="CANCELLED">停用</span>}
                    </li>
                  ))}
                </ul>
              </section>
            );
          })}
        </>
      )}
    </>
  );
}

export async function unitLoader({ params, request }: LoaderFunctionArgs) {
  const [units, members] = await Promise.all([
    load<Unit[]>(request, "/api/admin/units"),
    load<{ email: string; grantedAt: string }[]>(request, `/api/admin/units/${params.id}/members`),
  ]);
  const unit = units.find((u) => u.id === params.id);
  if (!unit) throw new Response("", { status: 404 });
  return { unit, members };
}

export async function unitAction({ params, request }: ActionFunctionArgs) {
  const form = await request.formData();
  const base = `/api/admin/units/${params.id}`;
  try {
    switch (form.get("intent")) {
      case "save": await api(base, { method: "PUT", body: unitInput(form) }); return { saved: true };
      case "deactivate": await api(`${base}/active`, { method: "PUT", body: { active: false } }); return null;
      case "activate": await api(`${base}/active`, { method: "PUT", body: { active: true } }); return null;
      case "add": await api(`${base}/members`, { method: "POST", body: { email: schoolEmail(String(form.get("email")).trim()) } }); return { added: true };
      case "remove": await api(`${base}/members/${encodeURIComponent(String(form.get("email")))}`, { method: "DELETE" }); return null;
    }
    return null;
  } catch (e) {
    return failure(e, request);
  }
}

export function UnitAdmin() {
  const { unit, members } = useLoaderData<typeof unitLoader>();
  const data = useActionData<typeof unitAction>();
  return (
    <>
      <title>{`${unit.name} - KoiKoi`}</title>
      <div className="page-head">
        <nav aria-label="位置" className="meta"><Link to="/admin/units">單位管理</Link></nav>
        <h1><UnitMark unit={unit} />{unit.name}</h1>
        {!unit.active && <p className="tag" data-status="CANCELLED">停用</p>}
      </div>
      <Alert data={data} />
      <div className="split">
        <section className="block">
          <h2>主辦者</h2>
          {members.length === 0 ? (
            <div className="empty"><p>還沒有主辦者</p></div>
          ) : (
            <ul className="list members">
              {members.map((m) => (
                <li key={m.email}>
                  <div>
                    <p>{m.email}</p>
                    <p className="meta">{day(m.grantedAt)}</p>
                  </div>
                  <Confirm label="移除" ariaLabel={`移除 ${m.email}`} title={`移除 ${m.email}？`} confirm="移除" intent="remove" className="btn btn--quiet">
                    <input type="hidden" name="email" value={m.email} />
                  </Confirm>
                </li>
              ))}
            </ul>
          )}
          <Form method="post" className="inline-form" key={data && "added" in data ? members.length : "add"}>
            <div className="field">
              <label htmlFor="email">信箱</label>
              <div className="affix">
                <input id="email" name="email" autoComplete="off" autoCapitalize="none" autoCorrect="off" spellCheck={false}
                  aria-describedby="email-domain" required />
                <span id="email-domain">{DOMAIN}</span>
              </div>
            </div>
            <Submit className="btn btn--line" name="intent" value="add">加入</Submit>
          </Form>
        </section>
        <section className="block">
          <h2>基本資料</h2>
          <Form method="post" className="stack" key={unit.name + unit.color}>
            <UnitFields unit={unit} />
            <div className="row">
              <Submit name="intent" value="save">儲存</Submit>
              {data && "saved" in data && <p className="state" data-tone="ok" role="status">已儲存</p>}
            </div>
          </Form>
          <div className="row danger-zone">
            {unit.active ? (
              <Confirm label="停用單位" title={`停用「${unit.name}」？`} confirm="停用" intent="deactivate" />
            ) : (
              <Form method="post"><Submit className="btn btn--line" name="intent" value="activate">重新啟用</Submit></Form>
            )}
          </div>
        </section>
      </div>
    </>
  );
}
