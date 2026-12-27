import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { Clock, MessageCircle, Share2 } from 'lucide-react';
import { toast } from 'sonner';
import { useCart } from '@/cart';
import { useBook, useShopInfo } from '@/hooks/siteHooks';
import { BookGrid, FavButton, ShelfStamp, TypographicCover, percentOff } from '@/components/site/BookParts';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { inr, SHOP, waLink } from '@/lib/format';

export default function BookDetailPage() {
  const { slug } = useParams<{ slug: string }>();
  const { data: book, isLoading, isError } = useBook(slug);
  const { addItem } = useCart();
  const { data: shop } = useShopInfo();
  const navigate = useNavigate();
  const [holdOpen, setHoldOpen] = useState(false);

  if (isLoading) return <p className="page">Loading…</p>;
  if (isError || !book) {
    return <div className="page page--narrow"><p>We couldn’t find that book.</p><Button asChild variant="link" className="px-0"><Link to="/books">Back to books</Link></Button></div>;
  }
  const add = () => {
    addItem({ id: `BOOK:${book.id}`, name: book.title, unitPrice: book.priceRupees, imageUrl: book.coverImageUrl ?? null, metadata: { itemType: 'BOOK', itemId: book.id } });
    toast.success('Added to your bag');
  };
  // Corridor hold: the book goes through the normal order (pickup window "Within 2 hours"), so Anand ji sees it on the board.
  const hold = () => {
    addItem({ id: `BOOK:${book.id}`, name: book.title, unitPrice: book.priceRupees, imageUrl: book.coverImageUrl ?? null, metadata: { itemType: 'BOOK', itemId: book.id } });
    setHoldOpen(false);
    navigate('/checkout?hold=1');
  };
  // Only a copy that is on the shelf can be held today; sourced titles take 2–4 days.
  const canHold = book.orderable && book.shelfStatus === 'ON_SHELF' && shop?.isOpenNow === true;
  const msg = `Hi Anand ji, is ${book.title} by ${book.author} on the shelf?`;
  const share = async () => {
    const text = `Look what's on the shelf at Solanki's: ${book.title} by ${book.author}`;
    const url = window.location.href;
    try { if (navigator.share) { await navigator.share({ title: book.title, text, url }); return; } } catch { /* fall through */ }
    window.open(waLink(`${text} ${url}`, ''), '_blank', 'noopener');
  };

  return (
    <div className="page space-y-12">
      <div className="grid gap-8 md:grid-cols-12">
        <div className="md:col-span-4 lg:col-span-3"><TypographicCover book={book} /></div>
        <div className="space-y-4 md:col-span-8 md:pl-6 lg:col-span-6">
          <p className="text-sm uppercase tracking-widest text-muted-foreground">{book.genreLabel}</p>
          <h1 className="font-display h-section text-primary">{book.title}</h1>
          <p className="text-lg">by {book.author}</p>
          <p className="text-3xl font-semibold">{inr(book.priceRupees)}{book.mrpRupees > book.priceRupees && <s className="ml-2 text-base font-normal text-muted-foreground"><span className="sr-only">MRP </span>{inr(book.mrpRupees)}</s>}</p>
          {book.mrpRupees > book.priceRupees && <p className="text-sm">You save {inr(book.mrpRupees - book.priceRupees)} ({percentOff(book)}% off MRP) on this title.</p>}
          <p className="text-sm text-muted-foreground">A genuine edition, sourced through publishers and trusted distributors.</p>
          <ShelfStamp status={book.shelfStatus} updatedAt={book.shelfUpdatedAt} />
          {book.shelfLocation && <p className="text-sm text-muted-foreground">Find it at: {book.shelfLocation}</p>}
          {book.staffNote && <p className="border-l-4 border-[hsl(var(--vermilion))] pl-3 italic">{book.staffNote}</p>}
          <div className="flex flex-wrap gap-3">
            {canHold && <Button size="lg" variant="outline" onClick={() => setHoldOpen(true)}><Clock size={18} className="mr-2" aria-hidden="true" />Hold for 2 hours</Button>}
            {book.orderable ? <Button size="lg" onClick={add}>Add to bag</Button> : <Button asChild size="lg"><Link to={`/ask-anand?type=source&title=${encodeURIComponent(book.title)}&author=${encodeURIComponent(book.author)}&isbn=${book.isbn13 ?? ''}`}>Ask Anand ji to find it</Link></Button>}
            <Button asChild size="lg" className="btn-whatsapp"><a href={waLink(msg)} target="_blank" rel="noopener noreferrer"><MessageCircle size={18} className="mr-2" />Ask on WhatsApp</a></Button>
            <FavButton bookId={book.id} />
            <Button size="lg" variant="outline" onClick={share} aria-label="Share"><Share2 size={18} /></Button>
          </div>
          <p className="text-sm text-muted-foreground">Not sure this is the right book for you? <Link className="underline" to={`/ask-anand?type=recommend&lastLoved=${encodeURIComponent(book.title)}`}>Ask Anand ji</Link>. Anand ji checks the shelf by hand and confirms before your books are set aside. After you collect them, a review or feedback earns coins, whatever you rate. <Link className="underline" to="/support">Need help?</Link></p>
        </div>
      </div>
      <Dialog open={holdOpen} onOpenChange={setHoldOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Hold “{book.title}” for 2 hours</DialogTitle>
            <DialogDescription>Anand ji sets the copy aside at the counter for two hours from when he confirms. Pay by UPI now, then collect it at the stall.</DialogDescription>
          </DialogHeader>
          <ul className="list-disc space-y-1 pl-5 text-sm">
            <li>Pickup: {SHOP.address}</li>
            <li>Opposite SGS Mall, beside Dorabjee’s on Moledina Road, Camp. <Link className="underline" to="/find-the-stall">How to find us</Link></li>
            <li>You will see “Books set aside” on your order once Anand ji has it ready.</li>
          </ul>
          <DialogFooter className="gap-2 sm:gap-0">
            <Button asChild variant="outline" className="btn-whatsapp"><a href={waLink(`Hi Anand ji, please hold ${book.title} by ${book.author} for 2 hours.`)} target="_blank" rel="noopener noreferrer"><MessageCircle size={16} className="mr-2" />Ask on WhatsApp instead</a></Button>
            <Button onClick={hold}>Hold and pay</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
      {book.related && book.related.length > 0 && (
        <section aria-labelledby="rel"><h2 id="rel" className="font-display h-section mb-4 text-primary">More from this shelf</h2><BookGrid books={book.related} /></section>
      )}
    </div>
  );
}

