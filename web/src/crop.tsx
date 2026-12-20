import { useEffect, useId, useRef, useState } from "react";
import Cropper, { type Area } from "react-easy-crop";

/** 依裁切範圍畫成 width×height 的 JPEG；新畫的圖不帶原檔的 GPS 等資訊。 */
function render(img: HTMLImageElement, a: Area, width: number, height: number) {
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d")!;
  // JPEG 沒有透明，透明的地方給白底而不是黑底
  ctx.fillStyle = "white";
  ctx.fillRect(0, 0, width, height);
  ctx.drawImage(img, a.x, a.y, a.width, a.height, 0, 0, width, height);
  return new Promise<Blob>((resolve, reject) =>
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("toBlob"))), "image/jpeg", 0.85));
}

/** 裁切對話框：拖曳、雙指或滑桿縮放，按「使用」交回裁好的圖，其他方式關掉交回 null。 */
export default function Crop({ img, width, height, title, onClose }: {
  img: HTMLImageElement; width: number; height: number; title: string; onClose: (blob: Promise<Blob> | null) => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const [crop, setCrop] = useState({ x: 0, y: 0 });
  const [zoom, setZoom] = useState(1);
  const area = useRef<Area>(null);
  useEffect(() => { if (!ref.current!.open) ref.current!.showModal(); }, []);

  function closed() {
    const ok = ref.current!.returnValue === "ok" && area.current;
    ref.current!.returnValue = "";
    onClose(ok ? render(img, area.current!, width, height) : null);
  }

  // 對話框在活動表單裡，不能再包一層 form，按鈕直接關
  return (
    <dialog ref={ref} className="confirm crop" aria-labelledby={id} onClose={closed}>
      <h2 id={id}>{title}</h2>
      <div className="crop-stage">
        <Cropper image={img.src} aspect={width / height} crop={crop} zoom={zoom} showGrid={false} keyboardStep={8}
          onCropChange={setCrop} onZoomChange={setZoom} onCropComplete={(_, px) => { area.current = px; }}
          cropperProps={{ "aria-label": "裁切範圍" }} />
      </div>
      <input type="range" aria-label="縮放" min={1} max={3} step={0.01} value={zoom}
        onChange={(ev) => setZoom(ev.currentTarget.valueAsNumber)} />
      <div className="row">
        <button type="button" className="btn btn--line" onClick={() => ref.current!.close()}>取消</button>
        <button type="button" className="btn" onClick={() => ref.current!.close("ok")}>使用</button>
      </div>
    </dialog>
  );
}
