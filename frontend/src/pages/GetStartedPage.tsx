import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '@/context/AuthContext';
import { useMyOrders } from '@/hooks/orderHooks';
import { useFavouriteIds, useFavourites, useMySuggestions } from '@/hooks/siteHooks';
import WaysToEarn from '@/components/site/WaysToEarn';
import { BookGrid } from '@/components/site/BookParts';

function flag(k: string) { try { return localStorage.getItem(k) === '1'; } catch { return false; } }

export default function GetStartedPage() {
  const { isAuthenticated } = useAuth();
  const { data: orders } = useMyOrders();
  const { data: favIds } = useFavouriteIds();
  const { data: favs } = useFavourites();
  const { data: ideas } = useMySuggestions();
  const [visited, setVisited] = useState(flag('solanki.visitedStall'));
  const toggleVisited = () => { const v = !visited; setVisited(v); try { localStorage.setItem('solanki.visitedStall', v ? '1' : '0'); } catch { /* ignore */ } };

  const items = [
    { label: 'Find a book on the shelf', done: flag('solanki.visitedBooks'), to: '/books' },
    { label: 'Add a favourite', done: (favIds?.length ?? 0) > 0, to: '/books' },
    { label: 'Ask Anand ji for a recommendation', done: !!orders?.some((o) => o.workflowCode === 'reader_request'), to: '/ask-anand' },
    { label: 'Place a pickup or delivery order', done: !!orders?.some((o) => o.workflowCode === 'book_order'), to: '/books' },
    { label: 'Leave feedback', done: !!orders?.some((o) => o.feedbackSubmitted), to: '/orders' },
    { label: 'Suggest an idea', done: (ideas?.length ?? 0) > 0, to: '/ideas' },
  ];
  const doneCount = items.filter((i) => i.done).length + (visited ? 1 : 0);
  const total = items.length + 1;

  return (
    <div className="page page--narrow space-y-10">
      <header><h1 className="font-display h-section text-primary">Get started</h1>
        <p className="text-muted-foreground">{isAuthenticated ? `${doneCount} of ${total} done.` : 'Sign in to keep track of your progress.'} Each step is optional.</p></header>
      <ul className="space-y-3">
        {items.map((i) => (
          <li key={i.label} className="paper-card flex items-center justify-between gap-3 p-4">
            <span className="flex items-center gap-3"><span className={`hanko ${i.done ? 'hanko--done stamp-press' : 'hanko--out'}`}>{i.done ? 'done' : 'to do'}</span>{i.label}</span>
            {!i.done && <Link className="underline" to={i.to}>Go</Link>}
          </li>
        ))}
        <li className="paper-card flex items-center justify-between gap-3 p-4"><label className="flex items-center gap-3"><input type="checkbox" className="h-5 w-5" checked={visited} onChange={toggleVisited} />Visit the stall</label><Link className="underline" to="/find-the-stall">Directions</Link></li>
      </ul>
      <section aria-labelledby="wte"><h2 id="wte" className="mb-3 text-2xl font-semibold text-primary">Ways to earn</h2><WaysToEarn /></section>
      {isAuthenticated && favs && favs.length > 0 && <section aria-labelledby="fv"><h2 id="fv" className="mb-3 text-2xl font-semibold text-primary">Your favourites</h2><BookGrid books={favs} /></section>}
      <p className="text-sm">More: <Link className="underline" to="/account">My account</Link> · <Link className="underline" to="/orders">Orders and requests</Link> · <Link className="underline" to="/support">Support</Link></p>
    </div>
  );
}
