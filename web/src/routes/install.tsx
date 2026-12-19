import { useEffect, useState, type ReactNode } from "react";
import { Link } from "react-router";
import { Icon, type IconName } from "../ui";

type InstallPrompt = Event & { prompt(): Promise<void>; userChoice: Promise<{ outcome: "accepted" | "dismissed" }> };

// Chrome 在開頁時就發這個事件，先收起來給這頁的「安裝」按鈕用；不擋 Chrome 自己的安裝提示
let deferred: InstallPrompt | null = null;
addEventListener("beforeinstallprompt", (e) => (deferred = e as InstallPrompt));
addEventListener("appinstalled", () => (deferred = null));

export const standalone = () =>
  matchMedia("(display-mode: standalone)").matches || (navigator as Navigator & { standalone?: boolean }).standalone === true;

const ua = navigator.userAgent;
const android = /Android/.test(ua);
const inApp = /\bLine\//.test(ua) ? "line" : /FBAN|FBAV|Instagram/.test(ua) ? "other" : null;
const browser = /CriOS/.test(ua) ? "chrome" : /SamsungBrowser/.test(ua) ? "samsung" : null;

const K = ({ icon, label, children }: { icon?: IconName; label?: string; children?: ReactNode }) => (
  <span className="key">
    {icon && <Icon name={icon} />}
    {children ?? <span className="visually-hidden">{label}</span>}
  </span>
);

type Step = [ReactNode, ReactNode?];

function Steps({ steps }: { steps: Step[] }) {
  return (
    // list-style: none 會讓 Safari 拿掉清單語意
    <ol className="list steps" role="list">
      {steps.map(([text, note], i) => (
        <li key={i}>
          <p>{text}</p>
          {note && <p className="meta">{note}</p>}
        </li>
      ))}
    </ol>
  );
}

const relogin: Step = ["從主畫面打開 KoiKoi，再登入一次", "主畫面上的 KoiKoi 和瀏覽器不共用登入"];

const SAFARI: Step[] = [
  [<>點底部的 <K icon="more" label="更多" />，再點 <K icon="share">分享</K></>, <>工具列上直接有 <K icon="share">分享</K> 就點它</>],
  [<>往下滑，點 <K icon="add">加入主畫面</K></>],
  [<>確認 <K>打開為網頁 App</K> 是開的，點右上角的 <K>加入</K></>],
  relogin,
];
const IOS_CHROME: Step[] = [
  [<>點網址列右邊的 <K icon="share">分享</K></>],
  [<>點 <K icon="add">加入主畫面</K>，再點 <K>加入</K></>],
  relogin,
];
const CHROME: Step[] = [
  [<>點右上角的 <K icon="kebab" label="更多選項" /></>],
  [<>點 <K>加到主畫面</K></>, <>有些版本叫 <K>安裝應用程式</K></>],
  [<>點 <K>安裝</K>，之後從主畫面打開 KoiKoi</>],
];
const SAMSUNG: Step[] = [
  [<>點右下角的 <K icon="menu" label="選單" /></>],
  [<>點 <K>新增頁面至</K>，選 <K>主螢幕</K></>],
  [<>點 <K>新增</K>，之後從主畫面打開 KoiKoi</>],
];

const GUIDES = {
  ios: [{ label: "用 Safari 的話", steps: SAFARI }, { label: "用 Chrome 的話", steps: IOS_CHROME, ua: "chrome" }],
  android: [{ label: "用 Chrome 的話", steps: CHROME }, { label: "用三星網際網路的話", steps: SAMSUNG, ua: "samsung" }],
};

export function Install() {
  const [os, setOs] = useState<"ios" | "android">(android ? "android" : "ios");
  const [prompt, setPrompt] = useState(deferred);
  const [done, setDone] = useState(standalone);

  useEffect(() => {
    const keep = (e: Event) => setPrompt(e as InstallPrompt);
    const installed = () => setDone(true);
    addEventListener("beforeinstallprompt", keep);
    addEventListener("appinstalled", installed);
    return () => {
      removeEventListener("beforeinstallprompt", keep);
      removeEventListener("appinstalled", installed);
    };
  }, []);

  // 偵測到的瀏覽器排第一，另一個收在下面
  const [main, alt] = GUIDES[os][1].ua === browser ? [...GUIDES[os]].reverse() : GUIDES[os];

  async function install() {
    // 一個事件只能叫出一次安裝視窗，先收掉按鈕，連點也不會重複叫
    const p = prompt!;
    deferred = null;
    setPrompt(null);
    try {
      await p.prompt();
      if ((await p.userChoice).outcome === "accepted") setDone(true);
    } catch {
      // 叫不出來就照下面的步驟手動加
    }
  }

  return (
    <>
      <title>加入主畫面 - KoiKoi</title>
      <div className="page-head">
        <h1>加入主畫面</h1>
        <p className="meta">從主畫面打開就是全螢幕，也收得到活動異動通知</p>
      </div>
      {done ? (
        <div className="empty">
          <p>KoiKoi 已經在主畫面上了</p>
          <Link className="btn" to="/">探索活動</Link>
        </div>
      ) : (
        <div className="howto">
          {inApp === "line" ? (
            <div className="alert row spread">
              <p>LINE 裡的瀏覽器不能加入主畫面</p>
              {/* LINE 看到這個參數會改用手機的預設瀏覽器開；要整頁載入才會被攔到 */}
              <a className="btn" href="/install?openExternalBrowser=1">用瀏覽器開啟</a>
            </div>
          ) : inApp && (
            <p className="alert">App 裡的瀏覽器不能加入主畫面，請點右上角的 {android ? <K icon="kebab" label="更多選項" /> : <K icon="more" label="更多" />}，改用瀏覽器開啟</p>
          )}
          <fieldset className="seg">
            <legend className="visually-hidden">手機系統</legend>
            {([["ios", "iPhone/iPad"], ["android", "Android"]] as const).map(([value, label]) => (
              <label key={value}>
                <input type="radio" name="os" value={value} checked={os === value} onChange={() => setOs(value)} />
                {label}
              </label>
            ))}
          </fieldset>
          {prompt && <button type="button" className="btn install-cta" onClick={install}>安裝 KoiKoi</button>}
          <Steps steps={main.steps} />
          <details className="alt" key={os}>
            <summary>{alt.label}</summary>
            <Steps steps={alt.steps} />
          </details>
        </div>
      )}
    </>
  );
}
