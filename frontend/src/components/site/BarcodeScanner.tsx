import { useCallback, useEffect, useRef, useState } from 'react';
import { Flashlight, FlashlightOff, RefreshCw } from 'lucide-react';
import type { IScannerControls } from '@zxing/browser';
import type { DecodeHintType as HintType } from '@zxing/library';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';

/** Remembers the camera that worked last time (per device and browser); a convenience, never required. */
const CAMERA_KEY = 'solanki.scanner.camera';
const readCamera = () => { try { return localStorage.getItem(CAMERA_KEY) ?? ''; } catch { return ''; } };
const saveCamera = (id: string) => { try { localStorage.setItem(CAMERA_KEY, id); } catch { /* storage blocked */ } };

/** Same code read this many times in a row (within CONFIRM_WINDOW_MS) before it counts: stops one-frame misreads. */
const CONFIRM_READS = 2;
const CONFIRM_WINDOW_MS = 1200;
/** The same book is not reported twice within this time, so a book held under the camera is added once. */
const REPEAT_GAP_MS = 2500;

/** EAN-13 / EAN-8 / UPC-A check digit. ZXing checks it too; this is a second guard before anything is sold. */
function checksumOk(code: string): boolean {
  if (!/^\d{8}$|^\d{12,13}$/.test(code)) return false;
  const digits = code.split('').map(Number);
  const check = digits.pop() as number;
  const sum = digits.reverse().reduce((acc, d, i) => acc + d * (i % 2 === 0 ? 3 : 1), 0);
  return (10 - (sum % 10)) % 10 === check;
}

type TorchTrack = MediaTrackCapabilities & { torch?: boolean };
type FocusConstraints = MediaTrackConstraints & { advanced?: Array<MediaTrackConstraintSet & { focusMode?: string }> };

function cameraError(e: unknown): string {
  const name = (e as { name?: string })?.name;
  if (name === 'NotAllowedError' || name === 'SecurityError') return 'Camera permission was denied. Allow the camera in the browser settings, or type the ISBN.';
  if (name === 'NotFoundError' || name === 'OverconstrainedError') return 'No usable camera was found on this device. Type the ISBN instead.';
  if (name === 'NotReadableError' || name === 'AbortError') return 'The camera is busy in another app or tab. Close it there and press Try again.';
  return 'The camera could not start. Press Try again, or type the ISBN.';
}

/**
 * Camera barcode scanner for book barcodes (EAN-13 / ISBN, EAN-8, UPC-A, UPC-E), decoded with ZXing in the browser so
 * it behaves the same on Android Chrome, iPhone Safari and desktop. Each code must read the same twice in a row and
 * pass its check digit before `onDetect` fires. Lets staff pick the camera (phones with several back lenses often
 * default to one that cannot focus up close) and switch the torch on where the phone supports it.
 */
export default function BarcodeScanner({ onDetect }: { onDetect: (code: string) => void }) {
  const video = useRef<HTMLVideoElement>(null);
  const cb = useRef(onDetect);
  cb.current = onDetect;
  const controls = useRef<IScannerControls | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [starting, setStarting] = useState(true);
  const [cameras, setCameras] = useState<MediaDeviceInfo[]>([]);
  const [cameraId, setCameraId] = useState<string>(readCamera);
  const [torchAvailable, setTorchAvailable] = useState(false);
  const [torchOn, setTorchOn] = useState(false);
  const [lastRead, setLastRead] = useState('');
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
      setError('Camera scanning needs a secure (https) connection. Type the ISBN instead.');
      setStarting(false);
      return;
    }
    let cancelled = false;
    let candidate = '';
    let candidateCount = 0;
    let candidateAt = 0;
    let reported = '';
    let reportedAt = 0;
    setError(null);
    setStarting(true);
    setTorchAvailable(false);
    setTorchOn(false);

    (async () => {
      try {
        const [{ BrowserMultiFormatOneDReader, BrowserCodeReader }, { BarcodeFormat, DecodeHintType }] = await Promise.all([
          import('@zxing/browser'),
          import('@zxing/library'),
        ]);
        if (cancelled) return;
        const hints = new Map<HintType, unknown>([
          [DecodeHintType.POSSIBLE_FORMATS, [BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E]],
          [DecodeHintType.TRY_HARDER, true],
        ]);
        const reader = new BrowserMultiFormatOneDReader(hints, { delayBetweenScanAttempts: 80, delayBetweenScanSuccess: 150 });
        const videoConstraints: MediaTrackConstraints = {
          ...(cameraId ? { deviceId: { exact: cameraId } } : { facingMode: { ideal: 'environment' } }),
          width: { ideal: 1280 },
          height: { ideal: 720 },
        };
        const v = video.current;
        if (!v) return;
        const ctl = await reader.decodeFromConstraints({ video: videoConstraints, audio: false }, v, (result) => {
          if (!result) return;
          const code = result.getText().trim();
          // UPC-E carries a compressed check digit that ZXing already verified; the others get a second check here.
          if (result.getBarcodeFormat() !== BarcodeFormat.UPC_E && !checksumOk(code)) return;
          const now = Date.now();
          if (code === candidate && now - candidateAt <= CONFIRM_WINDOW_MS) candidateCount += 1;
          else { candidate = code; candidateCount = 1; }
          candidateAt = now;
          if (candidateCount < CONFIRM_READS) return;
          if (code === reported && now - reportedAt < REPEAT_GAP_MS) return;
          reported = code;
          reportedAt = now;
          candidateCount = 0;
          setLastRead(code);
          try { navigator.vibrate?.(60); } catch { /* no haptics */ }
          cb.current(code);
        });
        if (cancelled) { ctl.stop(); return; }
        controls.current = ctl;
        // Torch + continuous autofocus are best-effort. Query capabilities first and only apply what
        // THIS camera advertises: desktop/laptop webcams don't support focusMode, and applying it blindly
        // makes applyConstraints reject with OverconstrainedError — which the old synchronous try/catch
        // could not catch (the call is async) and which, on macOS Chrome, blanks the live preview.
        try {
          const caps = ctl.streamVideoCapabilitiesGet?.((t) => [t]) as (TorchTrack & { focusMode?: string[] }) | undefined;
          setTorchAvailable(Boolean(caps?.torch && ctl.switchTorch));
          if (caps?.focusMode?.includes('continuous')) {
            void Promise.resolve(
              ctl.streamVideoConstraintsApply?.({ advanced: [{ focusMode: 'continuous' }] } as FocusConstraints),
            ).catch(() => { /* focus hint rejected — harmless */ });
          }
        } catch { /* capabilities unavailable */ }
        // Device labels are only filled in after permission is granted, so list cameras now.
        try {
          const list = await BrowserCodeReader.listVideoInputDevices();
          if (!cancelled) setCameras(list.filter((d) => d.deviceId));
        } catch { /* listing is optional */ }
        if (!cancelled) setStarting(false);
      } catch (e) {
        if (cancelled) return;
        // A remembered camera that is gone (new phone, unplugged webcam): forget it and fall back to the back camera.
        if (cameraId && (e as { name?: string })?.name === 'OverconstrainedError') { saveCamera(''); setCameraId(''); return; }
        setError(cameraError(e));
        setStarting(false);
      }
    })();

    return () => {
      cancelled = true;
      controls.current?.stop();
      controls.current = null;
    };
  }, [cameraId, attempt]);

  const pickCamera = (id: string) => { saveCamera(id); setCameraId(id); };
  const toggleTorch = useCallback(async () => {
    const ctl = controls.current;
    if (!ctl?.switchTorch) return;
    try { await ctl.switchTorch(!torchOn); setTorchOn((t) => !t); } catch { setTorchAvailable(false); }
  }, [torchOn]);

  if (error) {
    return (
      <div role="alert" className="flex flex-wrap items-center justify-between gap-3 rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive">
        <span>{error}</span>
        <Button type="button" variant="outline" size="sm" onClick={() => setAttempt((n) => n + 1)}><RefreshCw size={16} className="mr-2" />Try again</Button>
      </div>
    );
  }

  return (
    <div className="space-y-2">
      <div className="relative overflow-hidden rounded border bg-black">
        <video ref={video} playsInline muted className="aspect-video w-full object-cover" aria-label="Camera view for barcode scanning" />
        <span aria-hidden="true" className="pointer-events-none absolute inset-x-[12%] top-1/2 h-1/3 -translate-y-1/2 rounded border-2 border-white/80" />
        <span aria-hidden="true" className="pointer-events-none absolute inset-x-[14%] top-1/2 h-0.5 -translate-y-1/2 bg-red-500/80" />
        {starting && <span className="absolute inset-0 flex items-center justify-center bg-black/60 text-sm text-white">Starting camera…</span>}
      </div>
      <div className="flex flex-wrap items-end gap-2">
        {cameras.length > 1 && (
          <div className="min-w-0 flex-1">
            <Label htmlFor="scan-camera" className="text-sm">Camera</Label>
            <Select value={cameraId || undefined} onValueChange={pickCamera}>
              <SelectTrigger id="scan-camera" className="h-11"><SelectValue placeholder="Back camera (default)" /></SelectTrigger>
              <SelectContent>
                {cameras.map((c, i) => <SelectItem key={c.deviceId} value={c.deviceId}>{c.label || `Camera ${i + 1}`}</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
        )}
        {torchAvailable && (
          <Button type="button" variant={torchOn ? 'default' : 'outline'} className="h-11" aria-pressed={torchOn} onClick={toggleTorch}>
            {torchOn ? <FlashlightOff size={18} className="mr-2" /> : <Flashlight size={18} className="mr-2" />}{torchOn ? 'Torch off' : 'Torch on'}
          </Button>
        )}
      </div>
      <p className="text-sm text-muted-foreground" aria-live="polite">
        {lastRead ? `Scanned ${lastRead}. Hold the next barcode inside the frame.` : 'Hold the barcode flat inside the frame, about a hand’s width from the camera.'}
      </p>
    </div>
  );
}
