import { Link } from 'react-router-dom';
import { Reveal } from '@/components/site/Reveal';
import { Button } from '@/components/ui/button';

const BEATS = [
  { t: 'The stall on Moledina Road', d: 'In Camp, opposite SGS Mall and beside Dorabjee’s, Solanki Booksellers sits in Atul Chambers: a small shop with a lot of shelf.' },
  { t: 'Camp’s reading life', d: 'Readers who have bought from Anand for years sit alongside college students after manga and young professionals after the next bestseller.' },
  { t: 'The recommendation habit', d: 'Tell him the last book you enjoyed and he comes back with four or five good ones. That is the shop, and it is why Ask Anand exists online.' },
  { t: 'Authors at the stall', d: 'On 6 October 2025, Chetan Bhagat stopped by on his tour for 12 Years: My Messed-Up Love Story. He was welcomed with tutaris and a Puneri pagadi, and signed copies for fans.', when: '6 Oct 2025' },
  { t: 'Today: order online, collect across from SGS Mall', d: 'Check the shelf, set books aside, pay by UPI, and walk over. Or have them delivered within Pune.' },
];

export default function OurStoryPage() {
  return (
    <div className="page page--text space-y-10">
      <header><h1 className="font-display h-hero text-primary">Our story</h1><p className="mt-2 text-lg">A bookstall Pune readers describe as “Pune ki aan baan shaan”.</p></header>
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
      <p className="text-sm text-muted-foreground">Source for the 2025 visit: <a className="underline" href="https://www.mypunepulse.com/?p=171496" target="_blank" rel="noopener noreferrer">My Pune Pulse</a>.</p>
      <div className="flex flex-wrap gap-3">
        <Button asChild><Link to="/ask-anand?type=notify&title=Author%20signings">Tell me about the next signing</Link></Button>
        <Button asChild variant="outline"><Link to="/books">Find a book</Link></Button>
      </div>
    </div>
  );
}
