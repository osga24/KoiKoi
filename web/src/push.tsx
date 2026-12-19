import { useEffect, useState } from "react";
import { Link } from "react-router";
import { api, ApiError } from "./api";
import { standalone } from "./routes/install";

type Ready = { reg: ServiceWorkerRegistration; key: string };

const b64url = (buf: ArrayBuffer) =>
  btoa(String.fromCharCode(...new Uint8Array(buf))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

const save = (sub: PushSubscription) => api("/api/push-subscriptions", { method: "POST", body: sub.toJSON() });

/** iOS 只有加入主畫面後才有 PushManager，還沒加入時改帶去教學頁；已拒絕時不顯示。 */
export function NotifyButton() {
  const [ready, setReady] = useState<Ready>();
  const [state, setState] = useState<"hidden" | "off" | "on">("hidden");
  const [error, setError] = useState("");

  useEffect(() => {
    if (!("PushManager" in window) || Notification.permission === "denied") return;
    (async () => {
      const [reg, { publicKey }] = await Promise.all([
        navigator.serviceWorker.ready,
        api<{ publicKey: string }>("/api/push-subscriptions/key"),
      ]);
      let sub = await reg.pushManager.getSubscription();
      // 伺服器換了金鑰，舊訂閱已經收不到
      if (sub && b64url(sub.options.applicationServerKey!) !== publicKey) {
        await sub.unsubscribe();
        sub = null;
      }
      // 再送一次，讓伺服器跟上換帳號或訂閱輪替
      if (sub) await save(sub);
      setReady({ reg, key: publicKey });
      setState(sub ? "hidden" : "off");
    })().catch(() => {});
  }, []);

  async function enable() {
    setError("");
    try {
      // 權限要在點擊當下要，前面不能先 await 別的東西
      const sub = await ready!.reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: ready!.key });
      await save(sub);
      setState("on");
    } catch (e) {
      if (Notification.permission === "denied") setState("hidden");
      else setError(e instanceof ApiError ? e.problem.detail : "無法開啟通知，請稍後再試");
    }
  }

  if (!("PushManager" in window) && !standalone()) return <Link className="btn btn--quiet" to="/install">加入主畫面才收得到通知</Link>;
  if (state === "on") return <p className="state" role="status">已開啟通知</p>;
  if (state === "hidden") return null;
  return (
    <>
      <button type="button" className="btn btn--quiet" onClick={enable}>活動異動時通知我</button>
      {error && <p className="alert" role="alert">{error}</p>}
    </>
  );
}

/** 登出時取消這台裝置的訂閱，換人登入就不會收到前一位的通知。 */
export async function unsubscribe() {
  const reg = await navigator.serviceWorker?.getRegistration();
  await (await reg?.pushManager?.getSubscription())?.unsubscribe();
}
