import { Link } from 'react-router-dom';
import { useWaysToEarn } from '@/hooks/siteHooks';

/** Live earn rules from the loyalty engine; never hard-coded numbers. */
export default function WaysToEarn({ compact = false }: { compact?: boolean }) {
  const { data } = useWaysToEarn();
  if (!data || data.length === 0) return null;
  return (
    <div>
      <ul className={`grid gap-3 ${compact ? 'sm:grid-cols-2' : 'sm:grid-cols-2 lg:grid-cols-3'}`}>
        {data.map((w) => (
          <li key={w.eventType} className="paper-card flex items-center justify-between gap-3 p-3">
            <span>{w.label}</span>
            <span className="hanko hanko--done shrink-0">+{w.coins} coins</span>
          </li>
        ))}
      </ul>
      <p className="mt-3 text-sm text-muted-foreground">Coins are for taking part, never for a good rating: critical reviews earn the same. <Link className="underline" to="/loyalty-terms">Loyalty terms</Link></p>
    </div>
  );
}
