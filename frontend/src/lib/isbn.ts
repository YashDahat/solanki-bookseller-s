// ISBN helpers for the Products desk (client-side checks; the server re-validates checksums).

/** Digits (and a trailing X) only. */
export const cleanIsbn = (raw: string | null | undefined) => (raw ?? '').replace(/[^\dXx]/g, '').toUpperCase();

/** Valid ISBN-13 (978/979 + checksum) or ISBN-10 (with checksum). */
export function isValidIsbn(raw: string | null | undefined): boolean {
  const s = cleanIsbn(raw);
  if (/^97[89]\d{10}$/.test(s)) {
    const sum = s.split('').slice(0, 12).reduce((acc, d, i) => acc + Number(d) * (i % 2 === 0 ? 1 : 3), 0);
    return (10 - (sum % 10)) % 10 === Number(s[12]);
  }
  if (/^\d{9}[\dX]$/.test(s)) {
    const sum = s.split('').reduce((acc, d, i) => acc + (d === 'X' ? 10 : Number(d)) * (10 - i), 0);
    return sum % 11 === 0;
  }
  return false;
}

/** ISBN-10 → ISBN-13 (ISBN-13 passes through). Null when invalid. */
export function toIsbn13(raw: string | null | undefined): string | null {
  const s = cleanIsbn(raw);
  if (!isValidIsbn(s)) return null;
  if (s.length === 13) return s;
  const core = '978' + s.slice(0, 9);
  const sum = core.split('').reduce((acc, d, i) => acc + Number(d) * (i % 2 === 0 ? 1 : 3), 0);
  return core + String((10 - (sum % 10)) % 10);
}
