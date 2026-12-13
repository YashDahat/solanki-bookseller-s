import { useRef, useState } from 'react';
import { ImageUp } from 'lucide-react';
import { toast } from 'sonner';
import type { DecodeHintType as HintType } from '@zxing/library';
import { Button } from '@/components/ui/button';

/** EAN-13 / EAN-8 / UPC-A check digit. ZXing checks it too; this is a second guard before anything is used. */
function checksumOk(code: string): boolean {
  if (!/^\d{8}$|^\d{12,13}$/.test(code)) return false;
  const digits = code.split('').map(Number);
  const check = digits.pop() as number;
  const sum = digits.reverse().reduce((acc, d, i) => acc + d * (i % 2 === 0 ? 3 : 1), 0);
  return (10 - (sum % 10)) % 10 === check;
}

/**
 * Always-available "Upload barcode" button — decodes a chosen/photographed image with ZXing, using NO camera
 * stream. So it needs no secure (https) context and works over an http LAN address and in any browser. On a phone
 * `capture="environment"` opens the native rear camera (or the gallery); on desktop it's a file picker. The decoded
 * ISBN is handed to `onDetect`, exactly like a live scan, so it drops into the desk's field.
 */
export default function BarcodeImageButton({ onDetect, className }: { onDetect: (code: string) => void; className?: string }) {
  const input = useRef<HTMLInputElement>(null);
  const [decoding, setDecoding] = useState(false);

  const decode = async (file: File) => {
    setDecoding(true);
    const url = URL.createObjectURL(file);
    try {
      const [{ BrowserMultiFormatOneDReader }, { BarcodeFormat, DecodeHintType }] = await Promise.all([
        import('@zxing/browser'),
        import('@zxing/library'),
      ]);
      const hints = new Map<HintType, unknown>([
        [DecodeHintType.POSSIBLE_FORMATS, [BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E]],
        [DecodeHintType.TRY_HARDER, true],
      ]);
      const result = await new BrowserMultiFormatOneDReader(hints).decodeFromImageUrl(url);
      const code = result.getText().trim();
      // UPC-E carries a compressed check digit ZXing already verified; the others get a second check here.
      if (result.getBarcodeFormat() !== BarcodeFormat.UPC_E && !checksumOk(code)) {
        toast.warning('That photo didn’t hold a readable book barcode. Try again straight-on, filling the frame.');
        return;
      }
      try { navigator.vibrate?.(60); } catch { /* no haptics */ }
      onDetect(code);
    } catch {
      toast.warning('No barcode found in that image. Photograph it flat and close, with no glare, then try again.');
    } finally {
      URL.revokeObjectURL(url);
      setDecoding(false);
    }
  };

  return (
    <>
      <input
        ref={input}
        type="file"
        accept="image/*"
        capture="environment"
        className="hidden"
        onChange={(e) => { const f = e.target.files?.[0]; if (f) void decode(f); e.target.value = ''; }}
      />
      <Button type="button" variant="outline" className={className} disabled={decoding} onClick={() => input.current?.click()}>
        <ImageUp size={18} className="mr-2" />{decoding ? 'Reading…' : 'Upload barcode'}
      </Button>
    </>
  );
}
