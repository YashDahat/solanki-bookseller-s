import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useAuth } from '@/context/AuthContext';
import { siteService } from '@/services/siteService';
import { useActedOn, useMySuggestions } from '@/hooks/siteHooks';
import { withToast } from '@/lib/apiToast';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';

const AREAS = [['BOOKS', 'Books we should stock'], ['STALL', 'The stall'], ['WEBSITE', 'This website'], ['EVENTS', 'Events and signings'], ['OTHER', 'Something else']];

export default function IdeasPage() {
  const { isAuthenticated } = useAuth();
  const qc = useQueryClient();
  const { data: acted } = useActedOn();
  const { data: mine } = useMySuggestions();
  const [text, setText] = useState('');
  const [area, setArea] = useState('BOOKS');
  const [touched, setTouched] = useState(false);
  const len = text.trim().length;
  const err = len < 10 || len > 500 ? 'Your idea needs 10 to 500 characters.' : null;
  const send = useMutation({
    mutationFn: () => withToast(siteService.suggest({ text: text.trim(), area }), 'Thank you! Anand reads every idea'),
    onSuccess: () => { setText(''); setTouched(false); qc.invalidateQueries({ queryKey: ['my-suggestions'] }); },
  });
  return (
    <div className="page page--narrow space-y-10">
      <header><h1 className="font-display h-section text-primary">Suggest an idea</h1><p className="text-muted-foreground">A book to stock, a way to make the stall better. Sending an idea earns coins (the exact number is in Ways to earn).</p></header>
      <form className="paper-card max-w-xl space-y-4 p-5" noValidate onSubmit={(e) => { e.preventDefault(); setTouched(true); if (!err && isAuthenticated) send.mutate(); }}>
        {touched && err && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive">{err}</div>}
        <div><Label htmlFor="ar">About</Label><select id="ar" className="h-10 w-full rounded-md border bg-background px-2" value={area} onChange={(e) => setArea(e.target.value)}>{AREAS.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select></div>
        <div><Label htmlFor="tx">Your idea</Label><Textarea id="tx" value={text} maxLength={500} onChange={(e) => setText(e.target.value)} className={touched && err ? 'border-destructive' : ''} /></div>
        {isAuthenticated ? <Button type="submit" disabled={send.isPending}>{send.isPending ? 'Sending…' : 'Send idea'}</Button> : <Button asChild><Link to="/login?redirect=%2Fideas">Sign in to send</Link></Button>}
      </form>
      {acted && acted.length > 0 && (
        <section aria-labelledby="ao"><h2 id="ao" className="mb-3 text-2xl font-semibold text-primary">Ideas we acted on</h2>
          <ul className="space-y-3">{acted.map((a) => <li key={a.id} className="paper-card p-4"><p>“{a.text}”</p><p className="mt-1 text-sm text-muted-foreground">{a.publicNote}</p></li>)}</ul></section>
      )}
      {mine && mine.length > 0 && (
        <section aria-labelledby="my"><h2 id="my" className="mb-3 text-2xl font-semibold text-primary">Your ideas</h2>
          <ul className="space-y-2">{mine.map((m) => <li key={m.id} className="flex items-center justify-between gap-3 border-b py-2"><span>{m.text}</span><span className="hanko hanko--source shrink-0">{m.status === 'NEW' ? 'New' : m.status === 'PLANNED' ? 'Planned' : 'Done'}</span></li>)}</ul></section>
      )}
    </div>
  );
}
