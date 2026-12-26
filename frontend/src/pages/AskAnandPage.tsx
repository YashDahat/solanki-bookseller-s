import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import { useAuth } from '@/context/AuthContext';
import { siteService } from '@/services/siteService';
import { useGenres, useMyRequests, useShopInfo } from '@/hooks/siteHooks';
import { withToast } from '@/lib/apiToast';
import type { ReaderRequest, ReaderRequestInput, RequestType } from '@/types/site';
import { requestSummary } from '@/components/site/RequestConversation';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';

const DRAFT = 'solanki.askDraft';
const TYPES: { id: RequestType; label: string; q: string }[] = [
  { id: 'RECOMMEND', label: 'Recommend my next read', q: 'recommend' },
  { id: 'SOURCE', label: 'Find this book for me', q: 'source' },
  { id: 'NOTIFY', label: 'Tell me when it’s in', q: 'notify' },
];
const BUDGETS = [['', 'No preference'], ['UNDER_300', 'Under ₹300'], ['FROM_300_TO_600', '₹300–600'], ['FROM_600_TO_1000', '₹600–1,000'], ['ABOVE_1000', 'Above ₹1,000'], ['NO_LIMIT', 'Any budget']];
const LANGS = [['', 'No preference'], ['ENGLISH', 'English'], ['MARATHI', 'Marathi'], ['HINDI', 'Hindi'], ['ANY', 'Any']];

interface Form {
  requestType: RequestType; lastLoved: string; favouriteAuthors: string; genres: string[]; readingFor: 'SELF' | 'GIFT' | 'CHILD'; childAge: string;
  budget: string; language: string; title: string; author: string; isbn: string; edition: string; copies: string; contactPhone: string; preferWhatsapp: boolean; notes: string;
}
const blank: Form = { requestType: 'RECOMMEND', lastLoved: '', favouriteAuthors: '', genres: [], readingFor: 'SELF', childAge: '', budget: '', language: '', title: '', author: '', isbn: '', edition: '', copies: '1', contactPhone: '', preferWhatsapp: false, notes: '' };

function validate(f: Form): Record<string, string> {
  const e: Record<string, string> = {};
  if (f.requestType === 'RECOMMEND') {
    if (f.lastLoved.trim().length < 2) e.lastLoved = 'Tell Anand ji at least one book or author you loved.';
    if (f.favouriteAuthors.length > 200) e.favouriteAuthors = 'Favourite authors: up to 200 characters.';
    if (f.readingFor === 'CHILD' && !(Number(f.childAge) >= 1 && Number(f.childAge) <= 17)) e.childAge = 'Child’s age must be between 1 and 17.';
  } else {
    if (!f.title.trim()) e.title = 'Book title is required.';
    const c = Number(f.copies);
    if (f.requestType === 'SOURCE' && !(Number.isInteger(c) && c >= 1 && c <= 20)) e.copies = 'Copies: 1 to 20.';
    const isbn = f.isbn.replace(/[-\s]/g, '');
    if (isbn && !/^(\d{10}|\d{13})$/.test(isbn)) e.isbn = 'ISBN must be 10 or 13 digits.';
  }
  if (!/^[6-9]\d{9}$/.test(f.contactPhone.trim())) e.contactPhone = 'Enter a 10-digit mobile number starting 6–9.';
  if (f.notes.length > 500) e.notes = 'Notes: up to 500 characters.';
  return e;
}

const TYPE_LABEL: Record<RequestType, string> = { RECOMMEND: 'Recommend my next read', SOURCE: 'Find this book', NOTIFY: 'Tell me when it’s in' };

function requestStatus(r: ReaderRequest): { label: string; cls: string } {
  if (!r.open) return { label: r.stageLabel || 'Closed', cls: 'hanko--out' };
  if (r.awaitingAnand) return { label: 'Waiting for Anand ji', cls: 'hanko--source' };
  return { label: 'Anand ji replied · your turn', cls: 'hanko--done' };
}

/** The reader's previous Ask Anand requests; each opens its conversation. */
function MyRequests() {
  const { isAuthenticated } = useAuth();
  const { data, isLoading } = useMyRequests();
  if (!isAuthenticated) {
    return (
      <p className="paper-card p-5">
        Sign in to see your requests and Anand ji’s replies.{' '}
        <Link className="underline" to={`/login?redirect=${encodeURIComponent('/ask-anand?tab=mine')}`}>Sign in</Link>
      </p>
    );
  }
  if (isLoading) return <p className="text-muted-foreground">Loading your requests…</p>;
  if (!data || data.length === 0) {
    return <p className="paper-card p-5 text-muted-foreground">You haven’t asked Anand ji anything yet. Use the New request tab to start.</p>;
  }
  return (
    <ul className="space-y-3" aria-label="My requests">
      {data.map((r) => {
        const s = requestStatus(r);
        const last = r.messages.length ? r.messages[r.messages.length - 1] : null;
        return (
          <li key={r.id}>
            <Link to={`/orders/${r.orderId}`} className="paper-card block p-4 transition-colors hover:bg-accent">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div className="min-w-0">
                  <p className="font-semibold">{TYPE_LABEL[r.requestType]}</p>
                  <p className="break-words text-sm text-muted-foreground">{requestSummary(r)}</p>
                </div>
                <span className={`hanko ${s.cls}`}>{s.label}</span>
              </div>
              {last && (
                <p className="mt-2 line-clamp-2 break-words text-sm">
                  <span className="font-semibold">{last.author === 'ANAND' ? 'Anand ji' : 'You'}:</span> {last.body}
                </p>
              )}
              <p className="mt-2 text-xs text-muted-foreground">
                {r.orderNumber} · {r.messages.length} {r.messages.length === 1 ? 'message' : 'messages'} · updated{' '}
                {new Date(r.lastActivityAt ?? r.createdAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })}
              </p>
            </Link>
          </li>
        );
      })}
    </ul>
  );
}

export default function AskAnandPage() {
  const [sp, setSp] = useSearchParams();
  const navigate = useNavigate();
  const { isAuthenticated } = useAuth();
  const { data: shop } = useShopInfo();
  const { data: genres } = useGenres();
  const tab = sp.get('tab') === 'mine' ? 'mine' : 'new';
  const setTab = (t: string) => {
    const next = new URLSearchParams(sp);
    if (t === 'mine') next.set('tab', 'mine'); else next.delete('tab');
    setSp(next, { replace: true });
  };
  const [f, setF] = useState<Form>(() => {
    const t = TYPES.find((x) => x.q === sp.get('type'));
    let draft: Partial<Form> = {};
    try { draft = JSON.parse(localStorage.getItem(DRAFT) ?? '{}'); } catch { /* ignore */ }
    return { ...blank, ...draft, ...(t ? { requestType: t.id } : {}), lastLoved: sp.get('lastLoved') ?? draft.lastLoved ?? '', title: sp.get('title') ?? draft.title ?? '', author: sp.get('author') ?? draft.author ?? '', isbn: sp.get('isbn') ?? draft.isbn ?? '' };
  });
  const [touched, setTouched] = useState(false);
  const errors = useMemo(() => validate(f), [f]);
  const bad = (k: string) => (touched && errors[k] ? 'border-destructive focus-visible:ring-destructive' : '');
  const set = <K extends keyof Form>(k: K, v: Form[K]) => setF((p) => ({ ...p, [k]: v }));
  useEffect(() => { try { localStorage.setItem(DRAFT, JSON.stringify(f)); } catch { /* ignore */ } }, [f]);

  const send = useMutation({
    mutationFn: () => {
      const body: ReaderRequestInput = {
        requestType: f.requestType, contactPhone: f.contactPhone.trim(), preferWhatsapp: f.preferWhatsapp, notes: f.notes.trim() || undefined,
        ...(f.requestType === 'RECOMMEND'
          ? { lastLoved: f.lastLoved.trim(), favouriteAuthors: f.favouriteAuthors.trim() || undefined, genres: f.genres.join(',') || undefined, readingFor: f.readingFor, childAge: f.readingFor === 'CHILD' ? Number(f.childAge) : null, budget: f.budget || undefined, language: f.language || undefined }
          : { title: f.title.trim(), author: f.author.trim() || undefined, isbn: f.isbn.replace(/[-\s]/g, '') || undefined, edition: f.edition.trim() || undefined, copies: f.requestType === 'SOURCE' ? Number(f.copies) : 1 }),
      };
      return withToast(siteService.placeRequest(body), 'Sent to Anand ji');
    },
    onSuccess: (r) => { try { localStorage.removeItem(DRAFT); } catch { /* ignore */ } navigate(`/orders/${r.order.id}`); },
  });

  const submit = () => {
    setTouched(true);
    if (Object.keys(errors).length) return;
    if (!isAuthenticated) { navigate('/login?redirect=' + encodeURIComponent('/ask-anand')); return; }
    send.mutate();
  };

  const promise = shop && !shop.isOpenNow && shop.nextOpening
    ? `The stall is closed right now, but requests are open. Anand ji replies by ${shop.replyByHour === 12 ? '12 noon' : `${shop.replyByHour} AM`} on ${shop.nextOpening.day.toLowerCase()}.`
    : `Anand ji reads every request himself. Expect a reply by ${shop?.replyByHour ?? 11} AM on the next opening day (we are closed on Mondays).`;
  const errList = Object.values(errors);

  return (
    <div className="page page--narrow space-y-6">
      <header>
        <h1 className="font-display h-section text-primary">Let’s find the right book for you.</h1>
        <p className="mt-2 text-lg">Tell Anand ji what you’ve loved, or what you’re looking for right now: more confidence, a better handle on money, a new skill for work, or just a good story. He’ll suggest books that fit.</p>
        <p className="mt-2 text-muted-foreground">{promise} Anand ji may ask you a question back, and you can reply in the same conversation.</p>
      </header>

      <Tabs value={tab} onValueChange={setTab}>
        <TabsList className="grid w-full grid-cols-2 sm:inline-flex sm:w-auto">
          <TabsTrigger value="new">New request</TabsTrigger>
          <TabsTrigger value="mine">My requests</TabsTrigger>
        </TabsList>

        <TabsContent value="new" className="mt-4 space-y-6">
          <div role="tablist" aria-label="Request type" className="flex flex-wrap gap-2">
            {TYPES.map((t) => (
              <button key={t.id} role="tab" aria-selected={f.requestType === t.id} type="button" onClick={() => set('requestType', t.id)}
                className={`rounded-full border px-4 py-2 ${f.requestType === t.id ? 'bg-primary text-primary-foreground' : 'bg-card hover:bg-accent'}`}>{t.label}</button>
            ))}
          </div>

          <form className="paper-card space-y-4 p-5" onSubmit={(e) => { e.preventDefault(); submit(); }} noValidate>
            {touched && errList.length > 0 && (
              <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errList.map((m) => <li key={m}>{m}</li>)}</ul></div>
            )}
            {f.requestType === 'RECOMMEND' ? (
              <>
                <div><Label htmlFor="ll">The last book (or author) I loved</Label><Input id="ll" className={bad('lastLoved')} value={f.lastLoved} maxLength={200} onChange={(e) => set('lastLoved', e.target.value)} /></div>
                <div><Label htmlFor="fa">Favourite authors (optional)</Label><Input id="fa" className={bad('favouriteAuthors')} value={f.favouriteAuthors} maxLength={200} onChange={(e) => set('favouriteAuthors', e.target.value)} /></div>
                <fieldset><legend className="mb-1 text-sm font-medium">Genres I like (optional)</legend>
                  <div className="flex flex-wrap gap-2">{(genres ?? []).map((g) => { const on = f.genres.includes(g.code); return (
                    <button key={g.code} type="button" aria-pressed={on} onClick={() => set('genres', on ? f.genres.filter((x) => x !== g.code) : [...f.genres, g.code])} className={`rounded-full border px-3 py-2 text-sm ${on ? 'bg-primary text-primary-foreground' : 'bg-card'}`}>{g.label}</button>); })}</div>
                </fieldset>
                <div className="grid gap-4 sm:grid-cols-2">
                  <div><Label htmlFor="rf">I’m reading for</Label>
                    <select id="rf" className="h-10 w-full rounded-md border bg-background px-2" value={f.readingFor} onChange={(e) => set('readingFor', e.target.value as Form['readingFor'])}><option value="SELF">Myself</option><option value="GIFT">A gift</option><option value="CHILD">A child</option></select></div>
                  {f.readingFor === 'CHILD' && <div><Label htmlFor="ca">Child’s age</Label><Input id="ca" inputMode="numeric" className={bad('childAge')} value={f.childAge} onChange={(e) => set('childAge', e.target.value)} /></div>}
                  <div><Label htmlFor="bu">Budget</Label><select id="bu" className="h-10 w-full rounded-md border bg-background px-2" value={f.budget} onChange={(e) => set('budget', e.target.value)}>{BUDGETS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></div>
                  <div><Label htmlFor="la">Language</Label><select id="la" className="h-10 w-full rounded-md border bg-background px-2" value={f.language} onChange={(e) => set('language', e.target.value)}>{LANGS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></div>
                </div>
              </>
            ) : (
              <>
                <div><Label htmlFor="ti">Book title{f.requestType === 'NOTIFY' ? ' / series and volume' : ''}</Label><Input id="ti" className={bad('title')} value={f.title} maxLength={200} onChange={(e) => set('title', e.target.value)} /></div>
                <div className="grid gap-4 sm:grid-cols-2">
                  <div><Label htmlFor="au">Author (optional)</Label><Input id="au" value={f.author} maxLength={120} onChange={(e) => set('author', e.target.value)} /></div>
                  <div><Label htmlFor="is">ISBN (optional)</Label><Input id="is" inputMode="numeric" className={bad('isbn')} value={f.isbn} onChange={(e) => set('isbn', e.target.value)} /></div>
                  <div><Label htmlFor="ed">Edition (optional)</Label><Input id="ed" value={f.edition} maxLength={80} onChange={(e) => set('edition', e.target.value)} /></div>
                  {f.requestType === 'SOURCE' && <div><Label htmlFor="co">Copies</Label><Input id="co" inputMode="numeric" className={bad('copies')} value={f.copies} onChange={(e) => set('copies', e.target.value)} /></div>}
                </div>
              </>
            )}
            <div className="grid gap-4 sm:grid-cols-2">
              <div><Label htmlFor="ph">Mobile number</Label><Input id="ph" type="tel" inputMode="numeric" autoComplete="tel-national" className={bad('contactPhone')} value={f.contactPhone} maxLength={10} onChange={(e) => set('contactPhone', e.target.value.replace(/\D/g, ''))} /></div>
              <label className="flex items-center gap-2 self-end pb-2"><input type="checkbox" className="h-5 w-5" checked={f.preferWhatsapp} onChange={(e) => set('preferWhatsapp', e.target.checked)} />Reach me on WhatsApp</label>
            </div>
            <div><Label htmlFor="no">What are you hoping to get from your next book? (optional)</Label><Textarea id="no" className={bad('notes')} value={f.notes} maxLength={500} onChange={(e) => set('notes', e.target.value)} /></div>
            <div className="flex flex-wrap items-center gap-3">
              <Button type="submit" size="lg" disabled={send.isPending || (touched && errList.length > 0)}>{send.isPending ? 'Sending…' : 'Send to Anand ji'}</Button>
              {!isAuthenticated && <span className="text-sm text-muted-foreground">You’ll be asked to sign in first. Your answers are kept. <Link className="underline" to="/signup">Create an account</Link></span>}
            </div>
          </form>
        </TabsContent>

        <TabsContent value="mine" className="mt-4">
          <MyRequests />
        </TabsContent>
      </Tabs>
    </div>
  );
}
