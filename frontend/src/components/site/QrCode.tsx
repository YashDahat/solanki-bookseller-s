import { useMemo } from 'react';
import { makeQr } from '@/lib/qr';

/** Renders text as a scannable QR code (SVG, black on white with a quiet zone). */
export default function QrCode({ text, size = 240, label }: { text: string; size?: number; label: string }) {
  const m = useMemo(() => makeQr(text), [text]);
  const q = 4;
  const n = m.length + q * 2;
  const path: string[] = [];
  m.forEach((row, y) => row.forEach((on, x) => { if (on) path.push(`M${x + q},${y + q}h1v1h-1z`); }));
  return (
    <svg role="img" aria-label={label} viewBox={`0 0 ${n} ${n}`} width={size} height={size} shapeRendering="crispEdges" className="max-w-full rounded bg-white">
      <rect width={n} height={n} fill="#fff" />
      <path d={path.join('')} fill="#000" />
    </svg>
  );
}
