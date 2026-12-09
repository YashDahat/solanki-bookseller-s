import { useEffect, useRef, useState } from 'react';

interface Detector { detect: (v: HTMLVideoElement) => Promise<{ rawValue: string }[]> }
type DetectorCtor = new (o: { formats: string[] }) => Detector;

/** Camera barcode scanner (EAN-13 / UPC / EAN-8). Uses the browser's BarcodeDetector; where it is missing the manual ISBN box is the fallback. */
export default function BarcodeScanner({ onDetect }: { onDetect: (code: string) => void }) {
  const video = useRef<HTMLVideoElement>(null);
  const cb = useRef(onDetect);
  cb.current = onDetect;
  const [msg, setMsg] = useState<string | null>(null);

  useEffect(() => {
    const Ctor = (window as unknown as { BarcodeDetector?: DetectorCtor }).BarcodeDetector;
    if (!Ctor) { setMsg('This browser cannot scan barcodes. Use Chrome on Android, or type the ISBN.'); return; }
    if (!navigator.mediaDevices?.getUserMedia) { setMsg('Camera access needs a secure (https) connection.'); return; }
    let stream: MediaStream | null = null;
    let timer: number | undefined;
    let stopped = false;
    let last = '';
    let lastAt = 0;
    const detector = new Ctor({ formats: ['ean_13', 'ean_8', 'upc_a', 'upc_e'] });
    navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' }, audio: false }).then((s) => {
      if (stopped) { s.getTracks().forEach((t) => t.stop()); return; }
      stream = s;
      const v = video.current;
      if (!v) return;
      v.srcObject = s;
      void v.play();
      timer = window.setInterval(async () => {
        if (!v.videoWidth) return;
        try {
          const found = await detector.detect(v);
          const code = found[0]?.rawValue;
          const now = Date.now();
          if (code && (code !== last || now - lastAt > 2500)) { last = code; lastAt = now; cb.current(code); }
        } catch { /* ignore a failed frame */ }
      }, 300);
    }).catch(() => setMsg('Camera permission was denied. Type the ISBN instead.'));
    return () => { stopped = true; if (timer) window.clearInterval(timer); stream?.getTracks().forEach((t) => t.stop()); };
  }, []);

  if (msg) return <p role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive">{msg}</p>;
  return (
    <div className="relative overflow-hidden rounded border bg-black">
      <video ref={video} playsInline muted className="aspect-video w-full object-cover" aria-label="Camera view for barcode scanning" />
      <span aria-hidden="true" className="pointer-events-none absolute inset-x-6 top-1/2 h-0.5 -translate-y-1/2 bg-red-500/80" />
    </div>
  );
}
