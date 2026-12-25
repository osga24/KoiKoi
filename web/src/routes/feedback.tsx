import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { flushSync } from "react-dom";
import { Form, Link, redirect, useActionData, useLoaderData, useNavigation, useSubmit, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { api, failure, load, type FeedbackForm, type FeedbackReport, type Question, type QuestionResult, type QuestionType } from "../api";
import { Alert, Confirm, Icon, Leave, ShareLink, Sheet, Submit, UnitMark, day, time, useUnsaved } from "../ui";

const SCALE = [1, 2, 3, 4, 5];
const choice = (t: QuestionType) => t === "SINGLE" || t === "MULTI";
// 送出成功後表單換成感謝，焦點跟過去，讀螢幕軟體才不會停在消失的按鈕上
const focus = (el: HTMLElement | null) => el?.focus();

export const formLoader = ({ params, request }: LoaderFunctionArgs) => load<FeedbackForm>(request, `/api/events/${params.id}/feedback`);

export async function formAction({ params, request }: ActionFunctionArgs) {
  const form = await request.formData();
  const answers = Array.from({ length: Number(form.get("count")) }, (_, i) => form.getAll(`q${i}`).map(String).filter((s) => s.trim()));
  try {
    await api(`/api/events/${params.id}/feedback`, { method: "POST", body: { answers } });
    return { sent: true };
  } catch (e) {
    return failure(e, request);
  }
}

/** 參加者填寫回饋；不能填的時候說明原因。 */
export function Fill() {
  const f = useLoaderData<typeof formLoader>();
  const data = useActionData<typeof formAction>();
  const e = f.event;
  return (
    <section className="narrow">
      <title>{`回饋 - ${e.title} - KoiKoi`}</title>
      <h1>{e.title}</h1>
      <p className="meta line"><UnitMark unit={e.unit} />{e.unit.name}</p>
      {f.state === "OPEN" ? (
        <Form method="post" className="stack fb-fill">
          <input type="hidden" name="count" value={f.questions.length} />
          {f.questions.map((q, i) => <Answer key={i} q={q} name={`q${i}`} />)}
          <Alert data={data} />
          <div className="row">
            <Submit>送出</Submit>
          </div>
        </Form>
      ) : (
        <div className="empty" tabIndex={-1} ref={data && "sent" in data ? focus : undefined}>
          {f.state === "ANSWERED" ? <p className="state" data-tone="ok">已收到你的回饋，謝謝</p> : <p>{f.stateLabel}</p>}
          <Link className="btn btn--line" to={`/events/${e.id}`}>回活動頁</Link>
        </div>
      )}
    </section>
  );
}

function Answer({ q, name }: { q: Question; name: string }) {
  const title = <>{q.title}{q.required && <span className="tag">必填</span>}</>;
  if (q.type === "TEXT") {
    return (
      <div className="field fb-q">
        <label htmlFor={name}>{title}</label>
        <textarea id={name} name={name} rows={3} maxLength={1000} required={q.required} />
      </div>
    );
  }
  if (q.type === "MULTI") return <Multi q={q} name={name}>{title}</Multi>;
  return (
    <fieldset className="fb-q">
      <legend>{title}</legend>
      {q.type === "RATING" ? (
        <div className="seg">
          {SCALE.map((n) => <label key={n}><input type="radio" name={name} value={n} required={q.required} />{n}</label>)}
        </div>
      ) : (
        <div className="fb-opts">
          {q.options.map((o) => <label key={o}><input type="radio" name={name} value={o} required={q.required} />{o}</label>)}
        </div>
      )}
    </fieldset>
  );
}

function Multi({ q, name, children }: { q: Question; name: string; children: ReactNode }) {
  const ref = useRef<HTMLFieldSetElement>(null);
  // 勾選框沒有「至少選一個」的原生檢查，必填時把錯誤掛在第一個框上
  const check = () => {
    const boxes = [...ref.current!.querySelectorAll("input")];
    boxes[0].setCustomValidity(q.required && !boxes.some((b) => b.checked) ? "請至少選一項" : "");
  };
  useEffect(check, [q.required]);
  return (
    <fieldset className="fb-q" ref={ref} onChange={check}>
      <legend>{children}</legend>
      <div className="fb-opts">
        {q.options.map((o) => <label key={o}><input type="checkbox" name={name} value={o} />{o}</label>)}
      </div>
    </fieldset>
  );
}

export const reportLoader = ({ params, request }: LoaderFunctionArgs) =>
  load<FeedbackReport>(request, `/api/manage/events/${params.id}/feedback`);

export async function reportAction({ params, request }: ActionFunctionArgs) {
  const form = await request.formData();
  const intent = form.get("intent");
  const path = `/api/manage/events/${params.id}/feedback`;
  try {
    await (intent === "delete" ? api(path, { method: "DELETE" })
      : intent === "certificate" ? api(`${path}/certificate`, { method: "PUT", body: { required: form.get("required") === "on" } })
      : api(`${path}/${intent}`, { method: "POST" }));
    return null;
  } catch (e) {
    return failure(e, request);
  }
}

// 有人填寫後題目就鎖住；已取消的活動沒有人能填
const editable = (r: FeedbackReport) => !r.survey?.locked && r.event.status !== "CANCELLED";
// 活動開始前還沒有人報到，開放了也沒人能填
const started = (r: FeedbackReport) => r.event.status === "ONGOING" || r.event.status === "ENDED";
const at = (t: string) => `${day(t)} ${time(t)}`;

function phase(r: FeedbackReport) {
  const s = r.survey!;
  if (s.closedAt) return `${at(s.closedAt)} 停止填寫`;
  if (s.openedAt) return `${at(s.openedAt)} 開放填寫`;
  return started(r) ? "尚未開放填寫" : "活動開始後可以開放填寫";
}

/** 主辦者看填寫狀況與每題結果。 */
export function Report() {
  const r = useLoaderData<typeof reportLoader>();
  const data = useActionData<typeof reportAction>();
  const submit = useSubmit();
  const nav = useNavigation();
  // 送出中先顯示新值；失敗時回到伺服器的值
  const required = nav.formData?.get("intent") === "certificate" ? nav.formData.get("required") === "on" : r.survey?.requiredForCertificate;
  const { event: e, survey } = r;
  const base = `/manage/events/${e.id}/feedback`;
  return (
    <div className="console">
      <title>{`回饋問卷 - ${e.title} - KoiKoi`}</title>
      <div className="page-head">
        <nav aria-label="位置" className="meta"><Link to={`/manage/events/${e.id}`}>{e.title}</Link></nav>
        <h1>回饋問卷</h1>
        {survey && <p className="meta num">{phase(r)}</p>}
      </div>
      {!survey ? (
        <div className="empty block">
          <p>還沒有回饋問卷</p>
          {editable(r) && <Link className="btn" to={`${base}/edit`}>建立問卷</Link>}
        </div>
      ) : (
        <>
          <div className="side">
            <dl className="panel">
              <div><dt>已填寫</dt><dd className="num">{r.responses} / {r.eligible}</dd></div>
              <div><dt>填寫率</dt><dd className="num">{percent(r.responses, r.eligible)}%</dd></div>
            </dl>
            {e.status !== "CANCELLED" && (
              <Form method="post" className="toggle">
                <input type="hidden" name="intent" value="certificate" />
                <label>
                  填寫完才能取得參與證明
                  <input type="checkbox" name="required" checked={required} onChange={(ev) => submit(ev.currentTarget.form)} {...{ switch: "" }} />
                </label>
              </Form>
            )}
            <div className="row actions">
              {survey.openedAt && !survey.closedAt ? (
                <Form method="post"><Submit className="btn btn--line" name="intent" value="close">停止填寫</Submit></Form>
              ) : started(r) && (
                <Sheet label={survey.openedAt ? "再次開放填寫" : "開放填寫"} submit="開放" intent="open">
                  <p className="num">推播通知 {r.eligible - r.responses} 位還沒填的報到者</p>
                </Sheet>
              )}
              {editable(r) && <Link className="btn btn--line" to={`${base}/edit`}>編輯題目</Link>}
              {r.responses > 0 && <a className="btn btn--line" href={`/api/manage/events/${e.id}/feedback.csv`} download>匯出 CSV</a>}
              {e.status !== "CANCELLED" && <ShareLink path={`/events/${e.id}/feedback`} title={`${e.title} 回饋問卷`} />}
              <Confirm label="刪除問卷" className="btn btn--quiet" confirm="刪除" intent="delete"
                title={r.responses ? `刪除問卷和已收到的 ${r.responses} 份回覆？` : "刪除回饋問卷？"} />
            </div>
            <Alert data={data} />
          </div>
          <section className="block" aria-labelledby="results">
            <h2 id="results" className="visually-hidden">結果</h2>
            <ol className="list fb-results">
              {survey.questions.map((q, i) => <li key={i}><Result q={q} r={r.results[i]} /></li>)}
            </ol>
          </section>
        </>
      )}
    </div>
  );
}

const percent = (n: number, total: number) => (total ? Math.round((n * 100) / total) : 0);

function Result({ q, r }: { q: Question; r: QuestionResult }) {
  return (
    <>
      <h3>{q.title}</h3>
      <p className="meta line num">{r.answered} 人作答{q.type === "MULTI" && <span className="tag">多選</span>}</p>
      {q.type === "TEXT" ? (
        <Texts texts={r.texts} />
      ) : q.type === "RATING" ? (
        <div className="fb-rating">
          {r.average != null && <p className="fb-avg"><b className="num">{r.average.toFixed(2)}</b><span className="meta">平均</span></p>}
          <Bars rows={SCALE.toReversed().map((n) => [`${n} 分`, r.counts[n - 1]])} total={r.answered} />
        </div>
      ) : (
        <Bars rows={q.options.map((o, j) => [o, r.counts[j]])} total={r.answered} />
      )}
    </>
  );
}

/** 每列印出人數與百分比，長條只是輔助；多選的百分比以作答人數為分母。 */
function Bars({ rows, total }: { rows: [string, number][]; total: number }) {
  return (
    <ul className="fb-bars">
      {rows.map(([label, n]) => (
        <li key={label} style={{ "--pct": `${percent(n, total)}%` } as CSSProperties}>
          <span>{label}</span>
          <span className="num">{n} 人 <span className="meta">{percent(n, total)}%</span></span>
        </li>
      ))}
    </ul>
  );
}

const SHOWN = 5;

function Texts({ texts }: { texts: string[] }) {
  if (texts.length === 0) return <p className="meta">還沒有回答</p>;
  const list = (t: string[]) => <ul className="fb-texts">{t.map((x, i) => <li key={i}>{x}</li>)}</ul>;
  return (
    <>
      {list(texts.slice(0, SHOWN))}
      {texts.length > SHOWN && (
        <details className="alt">
          <summary>其餘 {texts.length - SHOWN} 則</summary>
          {list(texts.slice(SHOWN))}
        </details>
      )}
    </>
  );
}

export async function editLoader(args: LoaderFunctionArgs) {
  const r = await reportLoader(args);
  if (!editable(r)) throw redirect(`/manage/events/${args.params.id}/feedback`);
  return r;
}

export async function editAction({ params, request }: ActionFunctionArgs) {
  const form = await request.formData();
  try {
    await api(`/api/manage/events/${params.id}/feedback`, { method: "PUT", body: { questions: JSON.parse(String(form.get("questions"))) } });
    return redirect(`/manage/events/${params.id}/feedback`);
  } catch (e) {
    return failure(e, request);
  }
}

const TYPES: [QuestionType, string][] = [["SINGLE", "單選"], ["MULTI", "多選"], ["RATING", "1 到 5 分"], ["TEXT", "文字"]];
const TEMPLATE: Question[] = [
  { type: "RATING", title: "整體而言，你對這次活動的滿意度？", required: true, options: [] },
  { type: "TEXT", title: "有什麼想對主辦單位說的？", required: false, options: [] },
];

// 題目會移動，要有固定的 key，焦點和輸入中的欄位才會跟著題目走
type Draft = Question & { key: number };
let seq = 0;
const draft = (q: Question): Draft => ({ ...q, key: seq++ });

/** 題目存在畫面的狀態裡，送出時整份轉成 JSON。 */
export function Edit() {
  const { event: e, survey } = useLoaderData<typeof editLoader>();
  const [qs, setQs] = useState(() => (survey?.questions ?? TEMPLATE).map(draft));
  const form = useRef<HTMLFormElement>(null);
  const list = useRef<HTMLOListElement>(null);
  const blocker = useUnsaved(form);
  const base = `/manage/events/${e.id}/feedback`;
  // 不是選擇題的選項留在狀態裡，換回選擇題時還在；送出時清掉
  const json = JSON.stringify(qs.map(({ key, ...q }) => ({ ...q, options: choice(q.type) ? q.options : [] })));

  const update = (i: number, patch: Partial<Question>) => setQs(qs.with(i, { ...qs[i], ...patch }));
  const move = (i: number, to: number) => setQs(qs.with(i, qs[to]).with(to, qs[i]));
  function add() {
    flushSync(() => setQs([...qs, draft({ type: "SINGLE", title: "", required: false, options: ["", ""] })]));
    list.current?.querySelector<HTMLInputElement>("li:last-child input")?.focus();
  }

  return (
    <section className="narrow editor">
      <title>{`${survey ? "編輯題目" : "建立問卷"} - ${e.title} - KoiKoi`}</title>
      <h1>{survey ? "編輯題目" : "建立問卷"}</h1>
      <p className="meta line"><UnitMark unit={e.unit} />{e.title}</p>
      <Form method="post" className="stack" ref={form}>
        <input type="hidden" name="questions" value={json} />
        <ol className="fb-edit" ref={list}>
          {qs.map((q, i) => (
            <li key={q.key}>
              <div className="field">
                <label htmlFor={`title-${q.key}`}>第 {i + 1} 題</label>
                <input id={`title-${q.key}`} value={q.title} required maxLength={100} autoComplete="off"
                  onChange={(ev) => update(i, { title: ev.target.value })} />
              </div>
              <div className="row">
                <select className="fb-type" aria-label={`第 ${i + 1} 題題型`} value={q.type}
                  onChange={(ev) => {
                    const type = ev.target.value as QuestionType;
                    update(i, { type, options: choice(type) && q.options.length < 2 ? ["", ""] : q.options });
                  }}>
                  {TYPES.map(([t, label]) => <option key={t} value={t}>{label}</option>)}
                </select>
                <label className="check fb-req">
                  <input type="checkbox" checked={q.required} onChange={(ev) => update(i, { required: ev.target.checked })} />
                  必填
                </label>
              </div>
              {choice(q.type) && (
                <fieldset className="fb-choices" data-type={q.type}>
                  <legend className="visually-hidden">第 {i + 1} 題選項</legend>
                  {q.options.map((o, j) => (
                    <div key={j} className="fb-choice">
                      <input aria-label={`選項 ${j + 1}`} value={o} required maxLength={50} autoComplete="off"
                        onChange={(ev) => update(i, { options: q.options.with(j, ev.target.value) })} />
                      <button type="button" className="btn btn--quiet" disabled={q.options.length <= 2}
                        onClick={() => update(i, { options: q.options.toSpliced(j, 1) })} aria-label={`刪除選項 ${j + 1}`}><Icon name="no" /></button>
                    </div>
                  ))}
                  {q.options.length < 10 && (
                    <button type="button" className="btn btn--quiet" onClick={() => update(i, { options: [...q.options, ""] })}>新增選項</button>
                  )}
                </fieldset>
              )}
              <div className="row fb-tools">
                <button type="button" className="btn btn--quiet" disabled={i === 0} onClick={() => move(i, i - 1)} aria-label={`第 ${i + 1} 題上移`}>上移</button>
                <button type="button" className="btn btn--quiet" disabled={i === qs.length - 1} onClick={() => move(i, i + 1)} aria-label={`第 ${i + 1} 題下移`}>下移</button>
                <button type="button" className="btn btn--quiet" disabled={qs.length === 1} onClick={() => setQs(qs.toSpliced(i, 1))} aria-label={`刪除第 ${i + 1} 題`}>刪除題目</button>
              </div>
            </li>
          ))}
        </ol>
        {qs.length < 20 && <button type="button" className="btn btn--line" onClick={add}>新增題目</button>}
        <Alert data={useActionData()} />
        <div className="row">
          <Submit>{survey ? "儲存" : "建立問卷"}</Submit>
          <Link className="btn btn--quiet" to={base}>返回</Link>
        </div>
      </Form>
      <Leave blocker={blocker} />
    </section>
  );
}
