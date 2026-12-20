import { Link } from 'react-router-dom';
import { Heart } from 'lucide-react';
import { useAuth } from '@/context/AuthContext';
import { useFavouriteIds, useToggleFavourite } from '@/hooks/siteHooks';
import { inr } from '@/lib/format';
import type { ShelfStatus, SiteBook } from '@/types/site';

const STATUS: Record<ShelfStatus, { label: string; cls: string }> = {
  ON_SHELF: { label: 'On the shelf', cls: 'hanko--shelf' },
  CAN_SOURCE: { label: 'Can be sourced, 2–4 days', cls: 'hanko--source' },
  OUT_OF_PRINT: { label: 'Out of print: ask Anand ji', cls: 'hanko--out' },
};

export function ShelfStamp({ status, updatedAt }: { status: ShelfStatus; updatedAt?: string | null }) {
  const s = STATUS[status];
  const d = updatedAt ? new Date(updatedAt) : null;
  return (
    <span className="inline-flex flex-col items-start gap-0.5">
      <span className={`hanko stamp-press ${s.cls}`}>{s.label}</span>
      {d && !Number.isNaN(d.getTime()) && (
        <span className="text-xs text-muted-foreground">Updated {d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short' })}</span>
      )}
    </span>
  );
}

const CLOTHS = ['#5C1D24', '#1B4332', '#2E3A59', '#7A4A1D', '#4A2B4F', '#3A3A32'];
function hash(s: string) { let h = 0; for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) >>> 0; return h; }

/** Title and author set on a cloth colour derived from the slug: no stock photos, no invented covers. */
export function TypographicCover({ book, className = '' }: { book: Pick<SiteBook, 'title' | 'author' | 'slug' | 'coverImageUrl'>; className?: string }) {
  if (book.coverImageUrl) {
    return <img src={book.coverImageUrl} alt={`Cover of ${book.title}`} loading="lazy" className={`aspect-[2/3] w-full rounded-[2px] object-cover ${className}`} />;
  }
  const bg = CLOTHS[hash(book.slug) % CLOTHS.length];
  return (
    <div role="img" aria-label={`${book.title} by ${book.author}`} className={`relative flex aspect-[2/3] w-full flex-col justify-between overflow-hidden rounded-[2px] p-3 text-[#FBF7EE] ${className}`} style={{ background: bg }}>
      <span className="absolute inset-y-0 left-2 w-px bg-[#C59B27]/70" aria-hidden="true" />
      <span className="absolute inset-y-0 left-3 w-px bg-[#C59B27]/40" aria-hidden="true" />
      <span className="pl-4 font-display text-[clamp(1.05rem,2.2vw,1.5rem)] leading-tight">{book.title}</span>
      <span className="pl-4 text-xs uppercase tracking-widest text-[#C59B27]">{book.author}</span>
    </div>
  );
}

export function FavButton({ bookId }: { bookId: number }) {
  const { isAuthenticated } = useAuth();
  const { data: ids } = useFavouriteIds();
  const toggle = useToggleFavourite();
  const on = !!ids?.includes(bookId);
  if (!isAuthenticated) return null;
  return (
    <button type="button" aria-pressed={on} aria-label={on ? 'Remove from favourites' : 'Save to favourites'} onClick={() => toggle.mutate({ id: bookId, on: !on })}
      className="inline-flex h-11 w-11 items-center justify-center rounded-full border bg-card hover:bg-accent">
      <Heart size={18} className={on ? 'fill-[hsl(var(--vermilion))] text-[hsl(var(--vermilion))]' : ''} />
    </button>
  );
}

/** Percentage off MRP for one title (0 when not discounted). */
export function percentOff(book: Pick<SiteBook, 'priceRupees' | 'mrpRupees'>) {
  if (!book.mrpRupees || book.mrpRupees <= book.priceRupees) return 0;
  return Math.round(((book.mrpRupees - book.priceRupees) / book.mrpRupees) * 100);
}

export function BookCard({ book }: { book: SiteBook }) {
  return (
    <Link to={`/books/${book.slug}`} className="paper-card group flex flex-col gap-3 p-3 transition-transform hover:-translate-y-0.5">
      <TypographicCover book={book} />
      <div className="flex flex-1 flex-col gap-1">
        <h3 className="line-clamp-2 font-semibold leading-snug group-hover:underline">{book.title}</h3>
        <p className="text-sm text-muted-foreground">{book.author}</p>
        {book.staffNote && <p className="border-l-2 border-[hsl(var(--vermilion))] pl-2 text-sm italic">{book.staffNote}</p>}
        <div className="mt-auto flex flex-wrap items-end justify-between gap-2 pt-2">
          <span className="font-semibold">{inr(book.priceRupees)}{book.mrpRupees > book.priceRupees && <><s className="ml-1 text-xs font-normal text-muted-foreground"><span className="sr-only">MRP </span>{inr(book.mrpRupees)}</s> <span className="text-xs font-normal">{percentOff(book)}% off</span></>}</span>
          <ShelfStamp status={book.shelfStatus} />
        </div>
      </div>
    </Link>
  );
}

export function BookGrid({ books }: { books: SiteBook[] }) {
  return (
    <div className="grid grid-cols-2 gap-4 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5 2xl:grid-cols-6">
      {books.map((b) => <BookCard key={b.id} book={b} />)}
    </div>
  );
}
