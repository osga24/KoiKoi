import { Form, Link, redirect, useActionData, useSearchParams, type ActionFunctionArgs, type LoaderFunctionArgs } from "react-router";
import { api, failure, getSession, safeNext, type Me } from "../api";
import { Alert, Submit } from "../ui";

export const DOMAIN = "@yuntech.edu.tw";
// 只打帳號就補上學校網域，打完整信箱也收
export const schoolEmail = (account: string) => account.includes("@") ? account : account + DOMAIN;

export async function loginAction({ request }: ActionFunctionArgs) {
  const form = await request.formData();
  const email = schoolEmail(String(form.get("email")).trim());
  try {
    await api("/api/auth/code", { method: "POST", body: { email } });
  } catch (e) {
    return failure(e, request);
  }
  const next = new URL(request.url).searchParams.get("next");
  return redirect(`/login/verify?${new URLSearchParams({ email, next: safeNext(next) })}`);
}

export function Login() {
  return (
    <section className="narrow">
      <title>登入 - KoiKoi</title>
      <h1>登入</h1>
      <Form method="post" className="stack">
        <Alert data={useActionData()} />
        <div className="field">
          <label htmlFor="email">學校信箱</label>
          <div className="affix">
            <input id="email" name="email" autoComplete="username" autoCapitalize="none" autoCorrect="off" spellCheck={false}
              enterKeyHint="send" aria-describedby="email-domain" required autoFocus />
            <span id="email-domain">{DOMAIN}</span>
          </div>
        </div>
        <Submit>寄送驗證碼</Submit>
      </Form>
    </section>
  );
}

export async function verifyAction({ request }: ActionFunctionArgs) {
  const form = await request.formData();
  const params = new URL(request.url).searchParams;
  try {
    if (form.get("intent") === "resend") {
      await api("/api/auth/code", { method: "POST", body: { email: params.get("email") } });
      return { resent: true };
    }
    const me = await api<Me>("/api/auth/verify", { method: "POST", body: { code: String(form.get("code")).trim() } });
    const next = safeNext(params.get("next"));
    return redirect(me.needsWelcome ? `/welcome?next=${encodeURIComponent(next)}` : next);
  } catch (e) {
    return failure(e, request);
  }
}

export function Verify() {
  const [params] = useSearchParams();
  const data = useActionData<typeof verifyAction>();
  return (
    <section className="narrow">
      <title>輸入驗證碼 - KoiKoi</title>
      <h1>輸入驗證碼</h1>
      <p className="meta">{params.get("email")}</p>
      <Form method="post" className="stack">
        <Alert data={data} />
        {data && "resent" in data && <p className="state" role="status">已重新寄出</p>}
        <div className="field">
          <label htmlFor="code">6 碼驗證碼</label>
          <input id="code" name="code" className="otp" type="text" autoComplete="one-time-code"
            autoCapitalize="characters" autoCorrect="off" spellCheck={false}
            pattern="[0-9A-Za-z]{6}" maxLength={6} required autoFocus />
        </div>
        <Submit name="intent" value="verify">登入</Submit>
        <div className="row">
          <Submit className="btn btn--quiet" name="intent" value="resend" formNoValidate>重新寄送</Submit>
          <Link className="btn btn--quiet" to="/login">換一個信箱</Link>
        </div>
      </Form>
    </section>
  );
}

export async function welcomeLoader({ request }: LoaderFunctionArgs) {
  const { user } = await getSession();
  const next = safeNext(new URL(request.url).searchParams.get("next"));
  if (!user) throw redirect("/login");
  if (!user.needsWelcome) throw redirect(next);
  return null;
}

export async function welcomeAction({ request }: ActionFunctionArgs) {
  const form = await request.formData();
  try {
    await api("/api/auth/welcome", { method: "POST", body: { name: String(form.get("name")).trim(), consent: form.get("consent") === "on" } });
  } catch (e) {
    return failure(e, request);
  }
  return redirect(safeNext(new URL(request.url).searchParams.get("next")));
}

export function Welcome() {
  return (
    <section className="narrow">
      <title>歡迎 - KoiKoi</title>
      <h1>歡迎使用 KoiKoi</h1>
      <Form method="post" className="stack">
        <Alert data={useActionData()} />
        <div className="field">
          <label htmlFor="name">姓名</label>
          <input id="name" name="name" autoComplete="name" maxLength={30} required autoFocus />
        </div>
        {/* shortcut: 告知內容是草稿，正式上線前換成學校核定的版本 */}
        <details className="notice">
          <summary>個人資料蒐集告知</summary>
          <dl>
            <dt>蒐集目的</dt><dd>校園活動的報名、報到與參與紀錄。</dd>
            <dt>資料類別</dt><dd>姓名、學校信箱、學號，以及報名與報到紀錄。</dd>
            <dt>利用期間與方式</dt><dd>帳號存續期間；只提供給你報名活動的主辦單位，不對外公開。</dd>
            <dt>你的權利</dt><dd>依個人資料保護法第 3 條，可請求查詢、閱覽、複製、補充、更正、停止蒐集或刪除。</dd>
          </dl>
        </details>
        <label className="check">
          <input type="checkbox" name="consent" required />
          <span>我已閱讀並同意個人資料蒐集告知</span>
        </label>
        <Submit>開始使用</Submit>
      </Form>
    </section>
  );
}
