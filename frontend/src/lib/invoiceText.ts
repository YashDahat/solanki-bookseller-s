// Reads bill lines out of text copied from a GST / computer bill (e.g. Google Lens "copy text" on a photo,
// or text selected from a PDF). One bill row per line; rows with an ISBN are picked up.
import { cleanIsbn, isValidIsbn, toIsbn13 } from '@/lib/isbn';

export interface ParsedLine { isbn: string; hsn: string; title: string; quantity: number; mrp: number | null }

const ISBN_RE = /(?:97[89][\d\s-]{10,16}\d)|(?:\b\d{9}[\dXx]\b)/;
const HSN_RE = /\b(49(?:01|02|03|11)\d{0,4})\b/;
const NUM_RE = /\d{1,3}(?:,\d{2,3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?/g;

export function parseInvoiceText(text: string): ParsedLine[] {
  const out: ParsedLine[] = [];
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line) continue;
    const im = ISBN_RE.exec(line);
    if (!im) continue;
    const isbn = toIsbn13(im[0]);
    if (!isbn || !isValidIsbn(cleanIsbn(im[0]))) continue;
    let rest = line.replace(im[0], ' ');
    const hm = HSN_RE.exec(rest);
    const hsn = hm ? hm[1] : '';
    if (hm) rest = rest.replace(hm[0], ' ');

    const nums: { v: number; dec: boolean }[] = [];
    for (const m of rest.matchAll(NUM_RE)) {
      const s = m[0].replace(/,/g, '');
      nums.push({ v: Number(s), dec: s.includes('.') });
    }
    const ints = nums.filter((n) => !n.dec && Number.isInteger(n.v));
    let quantity = 0;
    let mrp: number | null = null;
    // Strong signal: qty × rate = amount somewhere on the row.
    outer: for (const q of ints) {
      if (q.v < 1 || q.v > 500) continue;
      for (const r of nums) {
        if (r === q || r.v < 10 || r.v > 20000) continue;
        if (nums.some((a) => a !== r && a !== q && Math.abs(a.v - q.v * r.v) < 0.6 && q.v > 1)) { quantity = q.v; mrp = Math.round(r.v); break outer; }
      }
    }
    if (!quantity) {
      const priced = nums.filter((n) => n.v >= 10 && n.v <= 20000);
      const price = priced.find((n) => n.dec) ?? priced[priced.length - 1];
      mrp = price ? Math.round(price.v) : null;
      // Quantity: the last small whole number that isn't the serial number at the start or the price itself.
      const candidates = ints.filter((n) => n !== price && n.v >= 1 && n.v <= 500);
      const q = candidates.length > 1 ? candidates[candidates.length - 1] : candidates[0];
      quantity = q ? q.v : 1;
    }
    const title = rest
      .replace(NUM_RE, ' ')
      .replace(/[|₹$*]+/g, ' ')
      .replace(/\b(rs|inr|nos?|pcs|qty|mrp)\b\.?/gi, ' ')
      .replace(/\s{2,}/g, ' ')
      .replace(/^[\s.\-:)]+|[\s.\-:(]+$/g, '')
      .trim();
    out.push({ isbn, hsn, title: title.slice(0, 200), quantity, mrp });
  }
  return out;
}
