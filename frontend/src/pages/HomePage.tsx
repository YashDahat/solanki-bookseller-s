import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowRight, MapPin, MessageCircle } from 'lucide-react';
import { useAuth } from '@/context/AuthContext';
import { useLoyaltyMe } from '@/hooks/loyaltyHooks';
import { useBooks, useGenres, useNextStep, useShopInfo } from '@/hooks/siteHooks';
import { BookGrid } from '@/components/site/BookParts';
import { Reveal, RuledHeader } from '@/components/site/Reveal';
import WaysToEarn from '@/components/site/WaysToEarn';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { SHOP, waLink } from '@/lib/format';

function closeLabel(t?: string | null) {
  if (!t) return '';
  const [h, m] = t.split(':').map(Number);
  const hh = h % 12 === 0 ? 12 : h % 12;
  return `${hh}${m ? `:${String(m).padStart(2, '0')}` : ''} ${h >= 12 ? 'PM' : 'AM'}`;
}

const PILLARS = [
  { t: 'Genuine books', d: 'Sourced through our long-standing contacts with publishers and trusted book distributors.' },
  { t: 'Honest prices', d: 'Up to 30% off on selected books. Each book shows its own price, with the MRP struck through when it is discounted.' },
  { t: 'Anand ji’s guidance', d: 'Tell him what you enjoy, or what you want to get better at, and he suggests books that fit.' },
];

const REVIEWS = [
  { who: 'avani shah', when: 'Sep 2026', text: 'If you tell Mr Solanki the last book you enjoyed reading he will come up with 4-5 excellent reccos in under a minute.' },
  { who: 'A N', when: 'Nov 2026', text: 'Anand is a great guy, been buying books from him since years. Simple and sincere!' },
  { who: 'Rouchelle Dabral', when: '2024', text: 'Many notable authors keep coming here… whenever I chance upon an event.' },
];

function WelcomeBand() {
  const { isAuthenticated } = useAuth();
  const { data: me } = useLoyaltyMe();
  const { data: next } = useNextStep();
  if (!isAuthenticated) {
    return (
      <section className="section bg-secondary" aria-labelledby="welcome-h">
        <div className="site-container grid gap-8 lg:grid-cols-2">
          <Reveal>
            <h2 id="welcome-h" className="font-display h-section text-primary">Pull up a stool.</h2>
            <p className="mt-3 max-w-prose">Browse as long as you like; nobody is forcing you to sign up. Join and every book earns coins, your favourites are kept, and Anand ji’s picks for you stay in one place.</p>
            <div className="mt-5 flex flex-wrap gap-3">
              <Button asChild><Link to="/signup">Join and earn coins</Link></Button>
              <Button asChild variant="outline"><Link to="/get-started">What you can do here</Link></Button>
            </div>
          </Reveal>
          <Reveal delay={100}><h3 className="mb-3 font-semibold">Ways to earn</h3><WaysToEarn compact /></Reveal>
        </div>
      </section>
    );
  }
  const step =
    next?.kind === 'READER_REQUEST' ? { t: next.stageCode === 'ANSWERED' ? 'Anand ji has replied: see your picks' : 'Your request is with Anand ji', to: `/orders/${next.orderId}` }
    : next?.kind === 'BOOK_ORDER' ? { t: `Your order: ${next.stageLabel ?? 'in progress'}`, to: `/orders/${next.orderId}` }
    : next?.kind === 'REORDER' ? { t: 'Order the same books again', to: `/orders/${next.orderId}` } : null;
  return (
    <section className="section bg-secondary" aria-labelledby="welcome-h">
      <div className="site-container flex flex-wrap items-center justify-between gap-6">
        <div>
          <h2 id="welcome-h" className="font-display h-section text-primary">Welcome back.</h2>
          <p className="mt-2">You have <strong>{me?.coinBalance ?? 0} coins</strong> in your account.</p>
        </div>
        <div className="flex flex-wrap gap-3">
          {step && <Button asChild><Link to={step.to}>{step.t} <ArrowRight size={16} className="ml-1" /></Link></Button>}
          <Button asChild variant="outline"><Link to="/account">My account</Link></Button>
        </div>
      </div>
    </section>
  );
}

export default function HomePage() {
  const navigate = useNavigate();
  const [loved, setLoved] = useState('');
  const [q, setQ] = useState('');
  const { data: shop } = useShopInfo();
  const { data: featured } = useBooks({ featured: true, size: 12 });
  const { data: genres } = useGenres();

  const ask = (e: FormEvent) => {
    e.preventDefault();
    navigate(`/ask-anand?type=recommend&lastLoved=${encodeURIComponent(loved.trim())}`);
  };
  const find = (e: FormEvent) => { e.preventDefault(); navigate(`/books?q=${encodeURIComponent(q.trim())}`); };

  return (
    <>
      {/* Hero: open ledger spread */}
      <section className="pt-[var(--page-y)]" aria-label="Welcome">
        <div className="site-container">
          <div className="grid overflow-hidden rounded-[3px] shadow-[6px_6px_0_hsl(var(--secondary))] md:grid-cols-[7fr_auto_5fr]">
            <div className="ledger-cloth flex flex-col justify-center gap-5 p-6 sm:p-10">
              <p className="text-sm uppercase tracking-widest text-[#E2C46B]">Moledina Road, Camp · <span className="font-deva normal-case tracking-normal">पुस्तक</span></p>
              <h1 className="font-display h-hero hero-in">Don’t just buy a book. Find the book you need.</h1>
              <p className="hero-in text-lg text-[#FDFBF7]/90">Tell Anand ji the last book you loved, or what you are looking for right now. He will suggest the next few.</p>
              <form onSubmit={ask} className="hero-in flex flex-col gap-3 sm:flex-row" aria-label="Ask Anand ji">
                <label htmlFor="loved" className="sr-only">The last book I loved was</label>
                <Input id="loved" value={loved} onChange={(e) => setLoved(e.target.value)} maxLength={200} placeholder="The last book I loved was…" className="h-12 bg-[#FDFBF7] text-[#231F20]" />
                <Button type="submit" className="h-12 bg-[#C59B27] text-[#231F20] hover:bg-[#d6ac37]">Ask Anand ji</Button>
              </form>
            </div>
            <div className="ledger-cloth spine px-2 pb-3 md:py-6" aria-hidden="true">
              {[0, 1, 2, 3].map((i) => <i key={i} style={{ ['--i' as string]: i }} />)}
            </div>
            <div className="flex flex-col justify-center gap-5 bg-card p-6 sm:p-10">
              <form onSubmit={find} role="search" className="flex gap-2">
                <label htmlFor="hq" className="sr-only">Search books</label>
                <Input id="hq" value={q} onChange={(e) => setQ(e.target.value)} placeholder="Title, author or ISBN" className="h-12" />
                <Button type="submit" variant="outline" className="h-12">Find a book</Button>
              </form>
              <div className="flex flex-wrap gap-2">
                {(genres ?? []).filter((g) => g.count > 0).map((g) => (
                  <Link key={g.code} to={`/books?genre=${g.code}`} className="rounded-full border px-3 py-2 text-sm hover:bg-accent">{g.label}</Link>
                ))}
              </div>
              <p className="text-sm"><strong>Genuine books. Up to 30% off</strong> selected titles. Each book shows its own price.</p>
              <div className="flex flex-wrap items-center gap-3 text-sm">
                {shop && <span className={`hanko ${shop.isOpenNow ? 'hanko--shelf' : 'hanko--out'}`}>{shop.isOpenNow ? `Open now · till ${closeLabel(shop.closesAt)}` : `Closed · opens ${shop.nextOpening?.day ?? 'soon'} ${closeLabel(shop.nextOpening?.time)}`}</span>}
                <Link to="/find-the-stall" className="inline-flex items-center gap-1 underline"><MapPin size={14} /> Find the stall</Link>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* 01 who we are */}
      <section className="section">
        <div className="site-container grid gap-8 lg:grid-cols-12">
          <div className="lg:col-span-5"><RuledHeader num="१" eyebrow="Who we are" title="Authentic books. Honest prices. A personal touch." /></div>
          <Reveal className="lg:col-span-6 lg:col-start-7">
            <p className="text-lg">A small bookstall opposite SGS Mall that Pune readers keep coming back to. You don’t need a big chain store to buy a genuine book, and you don’t need to work out what to read on your own.</p>
            <dl className="mt-5 space-y-4">
              {PILLARS.map((p) => (
                <div key={p.t} className="border-l-2 border-[hsl(var(--vermilion))] pl-3">
                  <dt className="font-semibold">{p.t}</dt>
                  <dd className="text-muted-foreground">{p.d}</dd>
                </div>
              ))}
            </dl>
            <Button asChild variant="link" className="mt-3 px-0"><Link to="/our-story">Read our story <ArrowRight size={16} className="ml-1" /></Link></Button>
          </Reveal>
        </div>
      </section>

      {/* 02 shelf */}
      <section className="section pt-0">
        <div className="site-container">
          <RuledHeader num="२" eyebrow="What’s on the shelf" title="Check the shelf before you cross the road" />
          {featured && featured.content.length > 0 ? <BookGrid books={featured.content} /> : <p className="text-muted-foreground">The shelf list is being updated. <Link className="underline" to="/ask-anand">Ask Anand ji</Link> what’s in.</p>}
          <div className="mt-6 flex flex-wrap gap-3">
            <Button asChild><Link to="/books">Find a book</Link></Button>
            <Button asChild variant="outline"><Link to="/books?shelf=anands-picks">Anand ji’s picks</Link></Button>
          </div>
        </div>
      </section>

      {/* 03 ask anand */}
      <section className="section bg-secondary">
        <div className="site-container">
          <RuledHeader num="३" eyebrow="Ask Anand ji" title="Not sure what to read? Talk to Anand ji." />
          <p className="mb-6 max-w-prose">Some readers want to build confidence or speak better at work. Others want to understand money, build better habits, or simply find a story that stays with them. Tell Anand ji what you are looking for: he reads every request himself and replies with books that fit.</p>
          <ul className="grid gap-0 divide-y border-y md:grid-cols-3 md:divide-x md:divide-y-0">
            {[
              { t: 'Recommend my next read', d: 'Tell him what you loved, or what you hope a book will help with. He answers with a short list.', to: '/ask-anand?type=recommend' },
              { t: 'Find this book for me', d: 'Not on the shelf? He tries to source a genuine copy through his publisher and distributor contacts.', to: '/ask-anand?type=source' },
              { t: 'Tell me when it’s in', d: 'Manga volumes, box sets, new releases: you hear first.', to: '/ask-anand?type=notify' },
            ].map((c, i) => (
              <li key={c.t} className={`p-5 ${i === 1 ? 'md:translate-y-4' : ''}`}>
                <Reveal delay={i * 80}>
                  <h3 className="text-xl font-semibold">{c.t}</h3>
                  <p className="mt-1 text-muted-foreground">{c.d}</p>
                  <Button asChild variant="link" className="mt-2 px-0"><Link to={c.to}>Ask Anand ji <ArrowRight size={16} className="ml-1" /></Link></Button>
                </Reveal>
              </li>
            ))}
          </ul>
        </div>
      </section>

      {/* 04 why people return */}
      <section className="section">
        <div className="site-container">
          <RuledHeader num="४" eyebrow="Why readers come back" title="In their words" />
          <div className="grid gap-6 lg:grid-cols-3">
            {REVIEWS.map((r, i) => (
              <Reveal key={r.who} delay={i * 80}>
                <figure className="paper-card h-full p-5">
                  <blockquote className="italic">“{r.text}”</blockquote>
                  <figcaption className="mt-3 text-sm text-muted-foreground">{r.who}, {r.when}</figcaption>
                </figure>
              </Reveal>
            ))}
          </div>
          <p className="mt-5">{shop ? `${shop.rating}★ on Google from ${shop.reviewCount} readers.` : '4.2★ on Google from 71 readers.'} <a className="underline" href={SHOP.googleReview} target="_blank" rel="noopener noreferrer">Review us on Google</a></p>
        </div>
      </section>

      <WelcomeBand />

      {/* 05 visit or order */}
      <section className="section">
        <div className="site-container grid gap-8 lg:grid-cols-2">
          <div>
            <RuledHeader num="५" eyebrow="Visit or order" title="Come by, or have it set aside" />
            <p>{SHOP.address}</p>
            <div className="mt-4 flex flex-wrap gap-3">
              <Button asChild><Link to="/books">Order for pickup or delivery</Link></Button>
              <Button asChild className="btn-whatsapp"><a href={waLink('Hi Anand ji, I have a question about a book.')} target="_blank" rel="noopener noreferrer"><MessageCircle size={16} className="mr-2" />WhatsApp</a></Button>
              <Button asChild variant="outline"><a href={SHOP.maps} target="_blank" rel="noopener noreferrer">Directions</a></Button>
            </div>
          </div>
          <Reveal>
            <table className="w-full text-left"><caption className="sr-only">Opening hours</caption><tbody>
              {(shop?.hours ?? []).map((h) => (
                <tr key={h.day} className="border-b"><th scope="row" className="py-2 font-normal capitalize">{h.day.toLowerCase()}</th><td className="py-2 text-right">{h.closed ? 'Closed' : `${closeLabel(h.open)} – ${closeLabel(h.close)}`}</td></tr>
              ))}
            </tbody></table>
            {!shop && <p className="text-muted-foreground">Tue, Thu, Fri, Sun 10 AM–9 PM · Wed, Sat 10 AM–8 PM · Monday closed</p>}
          </Reveal>
        </div>
      </section>
    </>
  );
}

