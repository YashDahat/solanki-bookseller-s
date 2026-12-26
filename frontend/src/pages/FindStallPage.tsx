import { MessageCircle } from 'lucide-react';
import { useShopInfo } from '@/hooks/siteHooks';
import { Reveal } from '@/components/site/Reveal';
import { Button } from '@/components/ui/button';
import { SHOP, waLink } from '@/lib/format';

const STEPS = [
  { n: '१', t: 'Walk along Moledina Road', d: 'Stay on the main road in Camp. You are looking for the building called Atul Chambers.' },
  { n: '२', t: 'SGS Mall is behind you', d: 'Stand with SGS Mall at your back: the stall is opposite it.' },
  { n: '३', t: 'Dorabjee’s is beside us', d: 'Dorabjee’s is next door. If you can see it, you are in the right place.' },
  { n: '४', t: 'Atul Chambers, shop 4', d: 'Step in. Anand ji is behind the counter and the books are stacked to the ceiling. Tell him what you are looking for.' },
];

function Step({ n, i }: { n: string; i: number }) {
  return (
    <svg viewBox="0 0 120 80" role="img" aria-label={`Step ${i + 1} illustration`} className="h-24 w-36 shrink-0">
      <rect x="2" y="2" width="116" height="76" fill="none" stroke="currentColor" strokeWidth="1" />
      <line x1="2" y1="58" x2="118" y2="58" stroke="currentColor" strokeWidth="1" strokeDasharray="4 3" />
      {[0, 1, 2, 3].map((k) => <rect key={k} x={14 + k * 26} y={i === 3 ? 22 : 30 - ((k + i) % 3) * 4} width="18" height={i === 3 ? 36 : 28 + ((k + i) % 3) * 4} fill="#5C1D24" opacity={0.85 - k * 0.12} />)}
      <text x="60" y="74" textAnchor="middle" fontSize="10" fill="currentColor">{i + 1}/4</text>
      <circle cx="104" cy="16" r="10" fill="none" stroke="#B8321F" strokeWidth="1.5" />
      <text x="104" y="20" textAnchor="middle" fontSize="12" fill="#B8321F">{n}</text>
    </svg>
  );
}

export default function FindStallPage() {
  const { data: shop } = useShopInfo();
  return (
    <div className="page space-y-10">
      <header className="max-w-3xl">
        <h1 className="font-display h-section text-primary">Find the stall</h1>
        <p className="mt-2 text-lg">{SHOP.address}</p>
        {shop && <p className="mt-2"><span className={`hanko ${shop.isOpenNow ? 'hanko--shelf' : 'hanko--out'}`}>{shop.isOpenNow ? 'Open now' : `Closed. Opens ${shop.nextOpening?.day ?? 'soon'}`}</span></p>}
      </header>
      <div className="grid gap-10 lg:grid-cols-2">
        <ol className="space-y-6">
          {STEPS.map((s, i) => (
            <li key={s.t}><Reveal delay={i * 80}><div className="paper-card flex items-center gap-4 p-4"><Step n={s.n} i={i} /><div><h2 className="text-lg font-semibold"><span className="font-deva mr-2 text-[hsl(var(--vermilion))]">{s.n}</span>{s.t}</h2><p className="text-muted-foreground">{s.d}</p></div></div></Reveal></li>
          ))}
        </ol>
        <div className="space-y-6">
          <table className="w-full text-left"><caption className="mb-2 text-left text-lg font-semibold">Hours</caption><tbody>
            {(shop?.hours ?? []).map((h) => <tr key={h.day} className="border-b"><th scope="row" className="py-2 font-normal capitalize">{h.day.toLowerCase()}</th><td className="py-2 text-right">{h.closed ? 'Closed' : `${h.open} – ${h.close}`}</td></tr>)}
          </tbody></table>
          <p><strong>Parking:</strong> two-wheeler parking is nearby; car parking in Camp is hard, so a ride or a short walk from the mall is easiest.</p>
          <div className="flex flex-wrap gap-3">
            <Button asChild><a href={SHOP.maps} target="_blank" rel="noopener noreferrer">Open in Maps</a></Button>
            <Button asChild className="btn-whatsapp"><a href={waLink('Hi Anand ji, I\'m outside. Which way?')} target="_blank" rel="noopener noreferrer"><MessageCircle size={16} className="mr-2" />I’m outside, which way?</a></Button>
            <Button asChild variant="outline"><a href={SHOP.tel}>Call {SHOP.phone}</a></Button>
          </div>
          <p className="text-sm text-muted-foreground">Illustrations are drawings; photographs of the corridor will replace them.</p>
        </div>
      </div>
    </div>
  );
}
