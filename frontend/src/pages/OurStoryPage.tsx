import { Link } from 'react-router-dom';
import { Reveal } from '@/components/site/Reveal';
import { Button } from '@/components/ui/button';

const BEATS = [
  { t: 'The stall on Moledina Road', d: 'In Camp, opposite SGS Mall and beside Dorabjee’s, Solanki Booksellers sits in Atul Chambers: a small shop with a lot of shelf, and books stacked to the ceiling.' },
  { t: 'Genuine books, honest prices', d: 'Over the years the shop has built working relationships with publishers and book distributors. That is how the books on our shelf reach us: through trusted channels, as genuine editions. You don’t need a big chain store to buy a real book, and you don’t need to pay full price for it either: selected titles are up to 30% off.' },
  { t: 'Anand ji and the recommendation habit', d: 'Tell Anand ji the last book you enjoyed and he comes back with four or five good ones, often before you finish your sentence. Readers say it in their reviews again and again. That habit is the heart of the shop, and it is why Ask Anand ji exists online.' },
  { t: 'Readers who keep coming back', d: 'Readers who have bought from Anand ji for years sit alongside college students looking for manga and young professionals after the next book that will help them at work.' },
  { t: 'Authors at the stall', d: 'On 6 October 2025, Chetan Bhagat stopped by on his tour for 12 Years: My Messed-Up Love Story. He was welcomed with tutaris and a Puneri pagadi, and signed copies for fans.', when: '6 Oct 2025' },
  { t: 'Today: order online, collect across from SGS Mall', d: 'Check the shelf, set books aside, pay by UPI, and walk over. Or have them delivered within Pune. Either way, Anand ji is a message away if you are not sure what to pick.' },
];

const NEEDS = [
  'Build confidence',
  'Speak and write better',
  'Grow at work',
  'Understand money and investing',
  'Make relationships work',
  'Build better habits',
  'Get through a hard phase',
  'See things a new way',
];

export default function OurStoryPage() {
  return (
    <div className="page page--text space-y-10">
      <header>
        <h1 className="font-display h-hero text-primary">Our story</h1>
        <p className="mt-2 text-lg">Authentic books. Honest prices. A personal touch.</p>
        <p className="mt-2">A bookstall Pune readers describe as “Pune ki aan baan shaan”, and a bookseller they come back to for advice as much as for books.</p>
      </header>

      <ol className="relative space-y-10 border-l-2 border-[hsl(var(--foreground)/0.5)] pl-6">
        <span aria-hidden="true" className="tl-fill absolute -left-[2px] top-0 h-full w-[2px] bg-[hsl(var(--vermilion))]" />
        {BEATS.map((b, i) => (
          <li key={b.t} className="relative">
            <span aria-hidden="true" className="absolute -left-[2.05rem] top-1.5 h-3 w-3 rounded-full border-2 border-[hsl(var(--vermilion))] bg-background" />
            <Reveal delay={i * 40}>
              {b.when && <p className="hanko hanko--done mb-2">{b.when}</p>}
              <h2 className="text-2xl font-semibold text-primary">{b.t}</h2>
              <p className="mt-1">{b.d}</p>
            </Reveal>
          </li>
        ))}
      </ol>

      <section aria-labelledby="way-h" className="paper-card space-y-4 p-5 sm:p-6">
        <h2 id="way-h" className="text-2xl font-semibold text-primary">Don’t just buy a book. Find the book you need.</h2>
        <p>Everyone walks in with something different on their mind. Anand ji’s way is simple: he listens first, asks what you are hoping for, and then suggests books that fit. Readers come to him when they want to:</p>
        <ul className="grid gap-2 sm:grid-cols-2">
          {NEEDS.map((n) => (
            <li key={n} className="flex items-start gap-2"><span aria-hidden="true" className="mt-2 h-1.5 w-1.5 shrink-0 rounded-full bg-[hsl(var(--vermilion))]" />{n}</li>
          ))}
        </ul>
        <p className="text-sm text-muted-foreground">Anand ji is a bookseller, not a doctor or counsellor. He suggests books worth reading; for health or personal difficulties, please also speak to a qualified professional.</p>
      </section>

      <p className="text-sm text-muted-foreground">Source for the 2025 visit: <a className="underline" href="https://www.mypunepulse.com/?p=171496" target="_blank" rel="noopener noreferrer">My Pune Pulse</a>.</p>
      <div className="flex flex-wrap gap-3">
        <Button asChild><Link to="/ask-anand?type=recommend">Ask Anand ji for a recommendation</Link></Button>
        <Button asChild variant="outline"><Link to="/books">Find a book</Link></Button>
        <Button asChild variant="outline"><Link to="/ask-anand?type=notify&title=Author%20signings">Tell me about the next signing</Link></Button>
      </div>
    </div>
  );
}
