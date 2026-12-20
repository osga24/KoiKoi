import { useEffect, useRef, useState } from "react";
import { Link, useLoaderData, type LoaderFunctionArgs } from "react-router";
import { api, ApiError, load, type CheckInResult, type EventDetail } from "../api";
import { Avatar, Icon, time } from "../ui";

export const scanLoader = ({ params, request }: LoaderFunctionArgs) => load<EventDetail>(request, `/api/events/${params.id}`);

type Result =
  | { tone: "ok"; r: CheckInResult }
  | { tone: "again"; r: CheckInResult }
  | { tone: "no"; detail: string };

/** 主辦者掃學生的動態 QR。結果全螢幕顯示 2.5 秒，用圖示與文字區分，不只靠顏色。 */
export function Scan() {
  const e = useLoaderData<typeof scanLoader>();
  const video = useRef<HTMLVideoElement>(null);
  const [camera, setCamera] = useState<"starting" | "on" | "off">("starting");
  const [result, setResult] = useState<Result | null>(null);
  const [tally, setTally] = useState({ checkedIn: e.checkedIn, registered: e.registered });
  const paused = useRef(false);

  useEffect(() => {
    let stream: MediaStream | undefined;
    let timer = 0;
    let stopped = false;
    let last = "";

    const show = (r: Result) => {
      setResult(r);
      if ("r" in r) setTally({ checkedIn: r.r.checkedIn, registered: r.r.registered });
      timer = window.setTimeout(() => { setResult(null); paused.current = false; }, 2500);
    };

    (async () => {
      try {
        // shortcut: polyfill 的 wasm 預設從 jsDelivr 下載，校園網路擋 CDN 時改成自架 zxing-wasm
        if (!("BarcodeDetector" in window)) await import("barcode-detector/polyfill");
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: "environment" }, audio: false });
        if (stopped) return stream.getTracks().forEach((t) => t.stop());
        const v = video.current!;
        v.srcObject = stream;
        await v.play();
        setCamera("on");
        const detector = new BarcodeDetector({ formats: ["qr_code"] });
        while (!stopped) {
          await new Promise((r) => setTimeout(r, 150));
          if (paused.current || v.readyState < 2) continue;
          const code = (await detector.detect(v).catch(() => []))[0]?.rawValue;
          if (!code || code === last) continue;
          last = code;
          paused.current = true;
          try {
            show({ tone: "ok", r: await api<CheckInResult>(`/api/events/${e.id}/check-ins`, { method: "POST", body: { code } }) });
          } catch (err) {
            if (err instanceof ApiError && err.problem.result) show({ tone: "again", r: err.problem.result });
            else show({ tone: "no", detail: err instanceof ApiError ? err.problem.detail : "無法報到" });
          }
        }
      } catch {
        if (!stopped) setCamera("off");
      }
    })();

    return () => {
      stopped = true;
      clearTimeout(timer);
      stream?.getTracks().forEach((t) => t.stop());
    };
  }, [e.id]);

  return (
    <main className="scan">
      <title>{`掃描報到 - ${e.title}`}</title>
      <header className="scan-bar">
        <h1>{e.title}</h1>
        <p className="num" aria-live="polite">{tally.checkedIn} / {tally.registered}</p>
        <Link className="btn btn--line" to={`/manage/events/${e.id}`}>完成</Link>
      </header>
      <video ref={video} muted playsInline aria-label="相機畫面" />
      {camera === "on" && <div className="viewfinder" aria-hidden="true" />}
      {camera === "off" && (
        <div className="scan-msg" role="alert">
          <p>無法開啟相機</p>
          <Link className="btn" to={`/manage/events/${e.id}`}>改用學號報到</Link>
        </div>
      )}
      <div role="status">
        {result && (
        <button type="button" className="scan-result" data-tone={result.tone}
          onClick={() => { setResult(null); paused.current = false; }}>
          <Icon name={result.tone} />
          {result.tone === "no" ? (
            <strong>{result.detail}</strong>
          ) : (
            <>
              {result.r.avatarId && <Avatar name={result.r.name} avatarId={result.r.avatarId} />}
              <strong>{result.r.name}</strong>
              <span className="num">{result.r.studentId}</span>
              <span>{result.tone === "ok" ? "報到完成" : `已在 ${time(result.r.checkedInAt)} 報到過`}</span>
            </>
          )}
        </button>
        )}
      </div>
    </main>
  );
}
