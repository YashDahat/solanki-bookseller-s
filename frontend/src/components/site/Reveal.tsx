import { useEffect, useRef, type ReactNode } from 'react';
import '@/lib/motion';

/** Settles its children into view once (IntersectionObserver). Content is visible without JS or with reduced motion. */
export function Reveal({ children, className = '', delay = 0 }: { children: ReactNode; className?: string; delay?: number }) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (typeof IntersectionObserver === 'undefined') { el.classList.add('is-in'); return; }
    const io = new IntersectionObserver((entries) => {
      entries.forEach((e) => { if (e.isIntersecting) { e.target.classList.add('is-in'); io.unobserve(e.target); } });
    }, { threshold: 0.12 });
    io.observe(el);
    return () => io.disconnect();
  }, []);
  return <div ref={ref} className={`reveal ${className}`} style={{ ['--d' as string]: `${delay}ms` }}>{children}</div>;
}

/** Devanagari-numbered section header with a ledger rule. */
export function RuledHeader({ num, title, eyebrow }: { num: string; title: string; eyebrow?: string }) {
  return (
    <Reveal className="mb-8">
      <div className="ledger-rule pt-4">
        <div className="flex items-baseline gap-3">
          <span className="font-deva text-2xl text-[hsl(var(--vermilion))]" aria-hidden="true">{num}</span>
          {eyebrow && <span className="text-sm uppercase tracking-widest text-muted-foreground">{eyebrow}</span>}
        </div>
        <h2 className="font-display h-section mt-1 text-primary">{title}</h2>
      </div>
    </Reveal>
  );
}
