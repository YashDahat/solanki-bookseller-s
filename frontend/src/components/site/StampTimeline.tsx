import { Check } from 'lucide-react';
import { useStages } from '@/hooks/siteHooks';
import { minutesLabel } from '@/lib/format';

/** Workflow progress as hanko stamps on a ledger line. Stage list comes from the live workflow. */
export default function StampTimeline({ workflowCode, currentStageCode }: { workflowCode: string; currentStageCode?: string | null }) {
  const { data: stages } = useStages(workflowCode);
  if (!stages) return null;
  const cancelled = currentStageCode === 'CANCELLED';
  const flow = stages.filter((s) => s.code !== 'CANCELLED').sort((a, b) => a.ordinal - b.ordinal);
  const cur = flow.findIndex((s) => s.code === currentStageCode);
  return (
    <ol className="relative space-y-4 border-l-2 border-[hsl(var(--foreground)/0.4)] pl-6" aria-label="Order progress">
      {flow.map((s, i) => {
        const done = !cancelled && cur >= 0 && i < cur;
        const here = !cancelled && i === cur;
        return (
          <li key={s.code} className="relative" aria-current={here ? 'step' : undefined}>
            <span className={`absolute -left-[2.15rem] flex h-7 w-7 items-center justify-center rounded-full border-2 bg-background ${done || here ? 'border-[hsl(var(--vermilion))] text-[hsl(var(--vermilion))]' : 'border-border text-muted-foreground'} ${here ? 'stamp-press' : ''}`}>
              {done ? <Check size={14} aria-hidden="true" /> : <span className="text-[10px]">{i + 1}</span>}
            </span>
            <p className={`font-semibold ${here ? 'text-primary' : done ? '' : 'text-muted-foreground'}`}>{s.label}{here && <span className="hanko hanko--done ml-2 align-middle">now</span>}</p>
            {!s.terminal && s.targetMinutes ? <p className="text-xs text-muted-foreground">Usually within {minutesLabel(s.targetMinutes)}</p> : null}
          </li>
        );
      })}
      {cancelled && <li className="font-semibold text-destructive">Cancelled</li>}
    </ol>
  );
}
