import { useMemo, useRef, useState } from 'react';
import { Camera, CheckCircle2 } from 'lucide-react';
import { toast } from 'sonner';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import BarcodeScanner from '@/components/site/BarcodeScanner';
import BarcodeImageButton from '@/components/site/BarcodeImageButton';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { cleanIsbn, toIsbn13 } from '@/lib/isbn';
import { siteService } from '@/services/siteService';
import { stockService } from '@/services/stockService';
import type { SiteBook } from '@/types/site';
import type { ShelfVerifyInput } from '@/types/siteStock';
import '@/types/siteStock';

const QUICK = [1, 2, 3, 5];
const PENDING_SHOWN = 40;

interface Logged { key: number; title: string; before: number; after: number; wasPending: boolean }
let seq = 1;

/**
 * Verify shelf (Zero-Stock Master): titles seeded from distributor bills sit at 0 copies, "Pending audit", until
 * someone counts them on the rack. Point the camera at a book, it matches the catalogue instantly (from the list
 * already loaded on the desk), then one tap on +1 / +2 / +3 / +5 or an exact count makes that stock live.
 */
export default function ShelfAudit() {
  const qc = useQueryClient();
  const { data: books } = useQuery({ queryKey: ['admin-books'], queryFn: siteService.adminBooks });
  const [scan, setScan] = useState(false);
  const [scanAdds, setScanAdds] = useState(false);
  const [code, setCode] = useState('');
  const [codeErr, setCodeErr] = useState<string | null>(null);
  const [current, setCurrent] = useState<SiteBook | null>(null);
  const [unknown, setUnknown] = useState<string | null>(null);
  const [exact, setExact] = useState('');
  const [search, setSearch] = useState('');
  const [log, setLog] = useState<Logged[]>([]);
  const resultRef = useRef<HTMLDivElement>(null);

  const byIsbn = useMemo(() => {
    const m = new Map<string, SiteBook>();
    for (const b of books ?? []) if (b.isbn13 && b.active) m.set(b.isbn13, b);
    return m;
  }, [books]);
  const pending = useMemo(() => (books ?? []).filter((b) => b.active && b.pendingAudit), [books]);
  const needle = search.trim().toLowerCase();
  const pendingShown = pending.filter((b) => !needle || b.title.toLowerCase().includes(needle)
    || b.author.toLowerCase().includes(needle) || (b.isbn13 ?? '').includes(cleanIsbn(needle) || '\u0000'));

  const verify = useMutation({
    mutationFn: (body: ShelfVerifyInput) => stockService.verifyShelf(body),
    onSuccess: (r) => {
      if (!r.found) { setCurrent(null); setUnknown(r.isbn); return; }
      setCurrent(r.book);
      setExact('');
      setLog((l) => [{ key: seq++, title: r.book.title, before: r.before, after: r.after, wasPending: r.wasPending }, ...l].slice(0, 8));
      toast.success(`${r.book.title}: shelf count ${r.before} → ${r.after}. Live now.`);
      qc.invalidateQueries({ queryKey: ['admin-books'] });
      qc.invalidateQueries({ queryKey: ['desk-status'] });
      qc.invalidateQueries({ queryKey: ['desk-summary'] });
    },
  });

  /** A scan, upload or typed ISBN: match it at once from the loaded catalogue, ask the server only on a miss. */
  const pick = async (raw: string) => {
    const isbn = toIsbn13(raw);
    if (!isbn) { setCodeErr('That is not a valid ISBN. Check the digits or scan again.'); return; }
    setCodeErr(null);
    setCode(isbn);
    setUnknown(null);
    const local = byIsbn.get(isbn);
    if (local) {
      setCurrent(local);
      if (scanAdds) verify.mutate({ bookId: local.id, addCopies: 1 });
      resultRef.current?.focus();
      return;
    }
    try {
      const hit = (await stockService.lookup(isbn)).find((b) => b.isbn13 === isbn);
      if (hit) {
        setCurrent(hit);
        if (scanAdds) verify.mutate({ bookId: hit.id, addCopies: 1 });
      } else { setCurrent(null); setUnknown(isbn); }
    } catch { /* the global toast reports the failed request */ }
    resultRef.current?.focus();
  };

  const n = Number(exact);
  const exactOk = exact.trim() !== '' && Number.isInteger(n) && n >= 0 && n <= 100000;
  const exactErr = exact.trim() !== '' && !exactOk ? 'The exact count must be a whole number from 0 to 100000.' : null;
  const busy = verify.isPending;

  return (
    <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,22rem)]">
      <div className="min-w-0 space-y-5">
        <section className="space-y-3" aria-labelledby="sa-scan">
          <h2 id="sa-scan" className="text-lg font-semibold">Scan a book on the rack</h2>
          <p className="text-muted-foreground">Titles taken in from distributor bills start at 0 copies (“Seeded / Pending audit”) so nothing shows as in stock until it is really on the shelf. Scan the book, then tap how many copies you see.</p>
          {codeErr && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive">{codeErr}</div>}
          <div className="flex flex-wrap items-end gap-3">
            <div className="min-w-[12rem] flex-1">
              <Label htmlFor="sa-isbn">ISBN</Label>
              <Input id="sa-isbn" className={`h-12 ${codeErr ? 'border-destructive' : ''}`} inputMode="numeric" autoComplete="off" value={code}
                aria-invalid={!!codeErr} onChange={(e) => { setCode(e.target.value); setCodeErr(null); }}
                onKeyDown={(e) => { if (e.key === 'Enter' && code.trim()) void pick(code); }} />
            </div>
            <Button className="h-12" variant="outline" disabled={!code.trim()} onClick={() => void pick(code)}>Find</Button>
            <BarcodeImageButton onDetect={(c) => void pick(c)} className="h-12" />
            <Button className="h-12" variant={scan ? 'default' : 'outline'} aria-pressed={scan} onClick={() => setScan((s) => !s)}>
              <Camera size={18} className="mr-2" aria-hidden="true" />{scan ? 'Stop camera' : 'Scan with camera'}
            </Button>
          </div>
          <label className="flex items-center justify-between gap-3 rounded border bg-card p-3 text-sm">
            <span><span className="font-medium">Count by scanning</span><span className="block text-muted-foreground">Each scan adds 1 copy. Scan every copy on the rack in turn.</span></span>
            <Switch checked={scanAdds} onCheckedChange={setScanAdds} aria-label="Count by scanning: each scan adds 1 copy" />
          </label>
          {scan && <BarcodeScanner onDetect={(c) => void pick(c)} />}
        </section>

        <section ref={resultRef} tabIndex={-1} aria-live="polite" aria-label="Matched book" className="outline-none">
          {unknown && (
            <div className="rounded border bg-card p-4">
              <p className="font-semibold">ISBN {unknown} is not in the catalogue.</p>
              <p className="text-sm text-muted-foreground">Take it in through Bill intake, or add it from the Stock matrix with “Add book”.</p>
            </div>
          )}
          {current && (
            <div className="space-y-4 rounded border bg-card p-4">
              <div className="flex gap-4">
                {current.coverImageUrl
                  ? <img src={current.coverImageUrl} alt="" className="h-24 w-16 shrink-0 rounded object-cover" />
                  : <div aria-hidden="true" className="h-24 w-16 shrink-0 rounded bg-secondary" />}
                <div className="min-w-0">
                  <p className="text-lg font-semibold leading-tight">{current.title}</p>
                  <p className="text-sm text-muted-foreground">{current.author}{current.isbn13 ? ` · ${current.isbn13}` : ''}</p>
                  <p className="mt-1 text-sm">
                    On the shelf now: <span className="font-semibold">{current.stockTracked ? current.stockOnHand ?? 0 : 'not counted'}</span>
                    {current.pendingAudit
                      ? <span className="ml-2 rounded bg-amber-500/15 px-2 py-0.5 text-xs font-medium text-amber-800 dark:text-amber-300">Seeded / Pending audit</span>
                      : current.shelfVerifiedAt && <span className="ml-2 text-xs text-muted-foreground">Verified {new Date(current.shelfVerifiedAt).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })}</span>}
                  </p>
                </div>
              </div>
              <div className="space-y-2">
                <p className="text-sm font-medium" id="sa-add-label">Copies you can see on the rack</p>
                <div className="grid grid-cols-4 gap-2" role="group" aria-labelledby="sa-add-label">
                  {QUICK.map((q) => (
                    <Button key={q} type="button" className="h-14 text-lg" disabled={busy} onClick={() => verify.mutate({ bookId: current.id, addCopies: q })}
                      aria-label={`Add ${q} ${q === 1 ? 'copy' : 'copies'} for ${current.title}`}>+{q}</Button>
                  ))}
                </div>
              </div>
              <div className="space-y-2">
                {exactErr && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive">{exactErr}</div>}
                <div className="flex flex-wrap items-end gap-2">
                  <div className="w-40"><Label htmlFor="sa-exact">Or set the exact count</Label>
                    <Input id="sa-exact" className={`h-11 ${exactErr ? 'border-destructive' : ''}`} inputMode="numeric" value={exact} aria-invalid={!!exactErr}
                      onChange={(e) => setExact(e.target.value.replace(/\D/g, ''))}
                      onKeyDown={(e) => { if (e.key === 'Enter' && exactOk) verify.mutate({ bookId: current.id, setCount: n }); }} /></div>
                  <Button className="h-11" variant="outline" disabled={!exactOk || busy} onClick={() => verify.mutate({ bookId: current.id, setCount: n })}>
                    <CheckCircle2 size={18} className="mr-2" aria-hidden="true" />Confirm count
                  </Button>
                </div>
                <p className="text-xs text-muted-foreground">Setting 0 confirms there are no copies here; the title then counts as out of stock and joins the restock run.</p>
              </div>
            </div>
          )}
          {!current && !unknown && <p className="rounded border border-dashed p-4 text-sm text-muted-foreground">Scan or type an ISBN, or pick a title from the pending list.</p>}
        </section>

        {log.length > 0 && (
          <section aria-labelledby="sa-log">
            <h2 id="sa-log" className="mb-2 text-lg font-semibold">Verified this session</h2>
            <ul className="divide-y rounded border bg-card">
              {log.map((l) => (
                <li key={l.key} className="flex flex-wrap justify-between gap-2 p-3 text-sm">
                  <span className="min-w-0 break-words">{l.title}{l.wasPending && <span className="ml-2 text-xs text-muted-foreground">(was pending)</span>}</span>
                  <span className="font-medium">{l.before} → {l.after}</span>
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>

      <aside className="min-w-0 space-y-3" aria-labelledby="sa-pending">
        <h2 id="sa-pending" className="text-lg font-semibold">Pending audit ({pending.length})</h2>
        <p className="text-sm text-muted-foreground">Seeded from bills, not counted yet. They are not sold, not shown as in stock and not reordered until verified.</p>
        <div><Label htmlFor="sa-search">Search pending titles</Label>
          <Input id="sa-search" className="h-11" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Title, author or ISBN" /></div>
        {pending.length === 0
          ? <p className="rounded border border-dashed p-4 text-sm text-muted-foreground">Nothing waiting. Every title on file has a verified count.</p>
          : (
            <ul className="max-h-[32rem] divide-y overflow-y-auto rounded border bg-card">
              {pendingShown.slice(0, PENDING_SHOWN).map((b) => (
                <li key={b.id} className="flex items-center justify-between gap-2 p-3">
                  <button type="button" className="min-h-[44px] min-w-0 flex-1 text-left" onClick={() => { setCurrent(b); setUnknown(null); setCode(b.isbn13 ?? ''); resultRef.current?.focus(); }}>
                    <span className="block break-words font-medium leading-tight">{b.title}</span>
                    <span className="block text-xs text-muted-foreground">{b.author}{b.isbn13 ? ` · ${b.isbn13}` : ''}</span>
                  </button>
                  <Button type="button" size="sm" variant="outline" className="min-h-[44px]" disabled={busy}
                    aria-label={`Add 1 copy for ${b.title}`} onClick={() => verify.mutate({ bookId: b.id, addCopies: 1 })}>+1</Button>
                </li>
              ))}
              {pendingShown.length === 0 && <li className="p-3 text-sm text-muted-foreground">No pending title matches.</li>}
              {pendingShown.length > PENDING_SHOWN && <li className="p-3 text-xs text-muted-foreground">Showing {PENDING_SHOWN} of {pendingShown.length}. Search to narrow it down.</li>}
            </ul>
          )}
      </aside>
    </div>
  );
}
