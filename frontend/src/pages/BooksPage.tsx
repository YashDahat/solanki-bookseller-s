import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useBooks, useGenres } from '@/hooks/siteHooks';
import { BookGrid } from '@/components/site/BookParts';
import { Input } from '@/components/ui/input';
import { Button } from '@/components/ui/button';

/** Short notes on why each shelf is worth browsing; keyed by genre code. */
const GENRE_NOTES: Record<string, string> = {
  SELF_HELP: 'Books on confidence, communication, habits, money and work. Not sure which one fits you? Ask Anand ji.',
  NON_FICTION: 'Real lives, real ideas: history, business, science and the world around us.',
  LITERARY_FICTION: 'Stories that stay with you long after the last page.',
  BESTSELLERS: 'What Pune is reading right now, in genuine editions.',
  GRAPHIC_NOVELS_MANGA: 'Manga volumes and graphic novels. Ask Anand ji to tell you when the next volume is in.',
  BOX_SETS: 'Complete series in one go, often a good gift.',
  CHILDRENS: 'Books that build a reading habit early. Tell Anand ji the child’s age and he will suggest a few.',
  MARATHI: 'Marathi books, from classics to new titles.',
};

export default function BooksPage() {
  const [sp, setSp] = useSearchParams();
  const genre = sp.get('genre') ?? '';
  const status = sp.get('status') ?? '';
  const picks = sp.get('shelf') === 'anands-picks';
  const urlQ = sp.get('q') ?? '';
  const [q, setQ] = useState(urlQ);
  const [dq, setDq] = useState(urlQ);
  const [page, setPage] = useState(0);
  useEffect(() => { const t = setTimeout(() => { setDq(q); setPage(0); }, 250); return () => clearTimeout(t); }, [q]);
  useEffect(() => { try { localStorage.setItem('solanki.visitedBooks', '1'); } catch { /* ignore */ } }, []);
  const { data: genres } = useGenres();
  const { data, isLoading } = useBooks({ q: dq, genre, status, featured: picks, page, size: 24 });

  const set = (k: string, v: string) => { const n = new URLSearchParams(sp); if (v) n.set(k, v); else n.delete(k); setSp(n, { replace: true }); setPage(0); };
  const chip = (active: boolean) => `rounded-full border px-4 py-2 text-sm ${active ? 'bg-primary text-primary-foreground' : 'bg-card hover:bg-accent'}`;

  return (
    <div className="page space-y-6">
      <header>
        <h1 className="font-display h-section text-primary">{picks ? 'Anand ji’s shelf' : 'Books on the shelf'}</h1>
        <p className="mt-1">Genuine books, sourced through publishers and trusted distributors. <strong>Up to 30% off</strong> selected titles: each book shows its own price, with the MRP struck through when it is discounted.</p>
        {genre && GENRE_NOTES[genre] && <p className="mt-1">{GENRE_NOTES[genre]}</p>}
        <p className="mt-1 text-muted-foreground">Search, then add to your bag. Anand ji confirms each book by hand before it is set aside for you. Not sure what to pick? <Link className="underline" to="/ask-anand?type=recommend">Ask Anand ji for a recommendation</Link>.</p>
      </header>
      <div role="search" className="flex flex-col gap-3">
        <label htmlFor="bq" className="sr-only">Search by title, author or ISBN</label>
        <Input id="bq" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search title, author or ISBN" className="h-12 max-w-xl" />
        <div className="flex flex-wrap gap-2" aria-label="Genres">
          <button type="button" className={chip(!genre)} onClick={() => set('genre', '')}>All</button>
          {(genres ?? []).map((g) => <button key={g.code} type="button" className={chip(genre === g.code)} onClick={() => set('genre', g.code)}>{g.label} ({g.count})</button>)}
        </div>
        <div className="flex flex-wrap gap-2 text-sm">
          <button type="button" className={chip(!status)} onClick={() => set('status', '')}>Any status</button>
          <button type="button" className={chip(status === 'ON_SHELF')} onClick={() => set('status', 'ON_SHELF')}>On the shelf</button>
          <button type="button" className={chip(status === 'CAN_SOURCE')} onClick={() => set('status', 'CAN_SOURCE')}>Can be sourced</button>
        </div>
      </div>
      {isLoading ? <p>Loading the shelf…</p> : data && data.content.length > 0 ? (
        <>
          <BookGrid books={data.content} />
          {data.totalPages > 1 && (
            <div className="flex items-center justify-center gap-4">
              <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
              <span>Page {page + 1} of {data.totalPages}</span>
              <Button variant="outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</Button>
            </div>
          )}
        </>
      ) : (
        <div className="paper-card max-w-xl p-6">
          <p className="text-lg">Not on our list yet? Anand ji can try to find a genuine copy for you.</p>
          <Button asChild className="mt-3"><Link to={`/ask-anand?type=source&title=${encodeURIComponent(dq)}`}>Ask Anand ji to find it</Link></Button>
        </div>
      )}
    </div>
  );
}
