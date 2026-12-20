import { useActionData, useLoaderData, useRouteLoaderData, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { api, failure, load, type Announcement, type Unit } from "../api";
import { Alert, Confirm, Sheet, UnitMark, day } from "../ui";

export const loader = ({ request }: LoaderFunctionArgs) => load<Announcement[]>(request, "/api/manage/announcements");

export async function action({ request }: ActionFunctionArgs) {
  const form = await request.formData();
  const intent = form.get("intent");
  try {
    if (intent === "delete") {
      await api(`/api/manage/announcements/${form.get("id")}`, { method: "DELETE" });
    } else {
      const field = (k: string) => form.get(k);
      await api("/api/manage/announcements", {
        method: "POST",
        body: { unitId: field("unitId"), title: field("title"), body: field("body"), showUntil: field("showUntil") },
      });
    }
    return null;
  } catch (e) {
    return { ...failure(e, request), intent };
  }
}

// "sv" 的日期格式剛好是 YYYY-MM-DD，用裝置當地時間
const fromToday = (days: number) => {
  const d = new Date();
  return new Date(d.getFullYear(), d.getMonth(), d.getDate() + days).toLocaleDateString("sv");
};

export function Component() {
  const news = useLoaderData<typeof loader>();
  // 管理版面已經載入可管理的單位
  const units = useRouteLoaderData<{ unit: Unit }[]>("manage")!.map((u) => u.unit).filter((u) => u.active);
  const data = useActionData<typeof action>();
  return (
    <>
      <title>公告 - KoiKoi</title>
      <div className="page-head row">
        <h1>公告</h1>
        {units.length > 0 && (
          <Sheet label="發布公告" submit="發布" intent="post">
            {units.length > 1 ? (
              <div className="field">
                <label htmlFor="unitId">單位</label>
                <select id="unitId" name="unitId" required>
                  {units.map((u) => <option key={u.id} value={u.id}>{u.name}</option>)}
                </select>
              </div>
            ) : <input type="hidden" name="unitId" value={units[0].id} />}
            <div className="field">
              <label htmlFor="title">標題</label>
              <input id="title" name="title" required maxLength={40} autoComplete="off" />
            </div>
            <div className="field">
              <label htmlFor="body">內容（選填）</label>
              <textarea id="body" name="body" maxLength={300} rows={4} />
            </div>
            <div className="field">
              <label htmlFor="showUntil">顯示到</label>
              <input id="showUntil" name="showUntil" type="date" required min={fromToday(0)} max={fromToday(60)} defaultValue={fromToday(7)} />
            </div>
          </Sheet>
        )}
      </div>
      {data?.intent === "delete" && <Alert data={data} />}
      {news.length === 0 ? (
        <div className="empty"><p>目前沒有公告</p></div>
      ) : (
        <ul className="list home-news">
          {news.map((a) => (
            <li key={a.id}>
              <div className="news-head">
                <UnitMark unit={a.unit} />
                <span><b>{a.title}</b><span className="meta">{a.unit.name} · 顯示到 {day(`${a.showUntil}T00:00`)}</span></span>
                <Confirm label="刪除" ariaLabel={`刪除「${a.title}」`} title={`刪除「${a.title}」？`} confirm="刪除" intent="delete" className="btn btn--quiet">
                  <input type="hidden" name="id" value={a.id} />
                </Confirm>
              </div>
              {a.body && <p className="prose">{a.body}</p>}
            </li>
          ))}
        </ul>
      )}
    </>
  );
}
