import { useMemo, useState } from 'react';
import type { ReaderRequest, RequestMessage } from '@/types/site';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { cn } from '@/lib/utils';

const MAX = 2000;
const when = (iso?: string | null) =>
  iso ? new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' }) : '';

/** The reader's original ask, written the way they would say it. */
export function requestSummary(r: ReaderRequest): string {
  if (r.requestType === 'RECOMMEND') {
    const parts = [`I loved ${r.lastLoved ?? '…'}.`];
    if (r.favouriteAuthors) parts.push(`Favourite authors: ${r.favouriteAuthors}.`);
    if (r.readingFor === 'GIFT') parts.push('It is a gift.');
    if (r.readingFor === 'CHILD') parts.push(`For a child${r.childAge ? ` aged ${r.childAge}` : ''}.`);
    if (r.budgetLabel) parts.push(`Budget: ${r.budgetLabel}.`);
    return parts.join(' ');
  }
  const book = `${r.title ?? ''}${r.author ? ` by ${r.author}` : ''}${r.isbn ? ` (ISBN ${r.isbn})` : ''}`;
  return r.requestType === 'SOURCE'
    ? `Please find ${book}${(r.copies ?? 1) > 1 ? `, ${r.copies} copies` : ''}.`
    : `Tell me when ${book} is in.`;
}

interface Bubble { key: string; mine: boolean; who: string; body: string; at?: string | null }

/**
 * The Ask Anand conversation as chat bubbles: the original request first, then every message.
 * `perspective` decides which side is "mine" (reader on the public site, Anand in admin).
 * Pass `onSend` to show a reply box while the request is still open.
 */
export default function RequestConversation({
  request, perspective, onSend, sending, readerName,
}: {
  request: ReaderRequest;
  perspective: 'READER' | 'ANAND';
  onSend?: (body: string) => Promise<unknown>;
  sending?: boolean;
  readerName?: string | null;
}) {
  const [text, setText] = useState('');
  const [touched, setTouched] = useState(false);
  const readerLabel = perspective === 'READER' ? 'You' : (readerName || 'Reader');
  const anandLabel = perspective === 'ANAND' ? 'You (Anand)' : 'Anand';

  const bubbles = useMemo<Bubble[]>(() => {
    const first: Bubble = {
      key: 'request', mine: perspective === 'READER', who: readerLabel,
      body: requestSummary(request) + (request.notes ? `\n${request.notes}` : ''), at: request.createdAt,
    };
    const rest = (request.messages ?? []).map((m: RequestMessage, i) => ({
      key: `m${m.id ?? `legacy-${i}`}`,
      mine: m.author === perspective,
      who: m.author === 'READER' ? readerLabel : anandLabel,
      body: m.body,
      at: m.createdAt,
    }));
    return [first, ...rest];
  }, [request, perspective, readerLabel, anandLabel]);

  const error = !text.trim() ? 'Write a message first.' : text.length > MAX ? `Keep it under ${MAX} characters.` : null;
  const send = async () => {
    setTouched(true);
    if (error || !onSend) return;
    try {
      await onSend(text.trim());
      setText('');
      setTouched(false);
    } catch {
      // failure already toasted by the API client
    }
  };

  return (
    <div className="space-y-4">
      <ol className="space-y-3" aria-label="Conversation">
        {bubbles.map((b) => (
          <li key={b.key} className={cn('flex', b.mine ? 'justify-end' : 'justify-start')}>
            <div className={cn(
              'max-w-[85%] rounded-lg border px-3 py-2 text-sm',
              b.mine ? 'border-primary/30 bg-primary text-primary-foreground' : 'bg-card text-card-foreground',
            )}>
              <p className="mb-1 text-xs font-semibold opacity-80">
                {b.who}{b.at && <span className="font-normal"> · {when(b.at)}</span>}
              </p>
              <p className="whitespace-pre-line break-words">{b.body}</p>
            </div>
          </li>
        ))}
      </ol>

      {onSend && request.open && (
        <form className="space-y-2" noValidate onSubmit={(e) => { e.preventDefault(); void send(); }}>
          {touched && error && (
            <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive">{error}</div>
          )}
          <Label htmlFor={`msg-${request.id}`}>{perspective === 'READER' ? 'Reply to Anand' : 'Reply to the reader'}</Label>
          <Textarea
            id={`msg-${request.id}`}
            rows={3}
            maxLength={MAX}
            value={text}
            className={touched && error ? 'border-destructive focus-visible:ring-destructive' : ''}
            onChange={(e) => setText(e.target.value)}
            placeholder={perspective === 'READER' ? 'Answer Anand’s question or ask him something…' : 'Ask a counter question or share an update…'}
          />
          <div className="flex items-center justify-between gap-3">
            <span className="text-xs text-muted-foreground">{text.length}/{MAX}</span>
            <Button type="submit" disabled={sending || !!error}>{sending ? 'Sending…' : 'Send'}</Button>
          </div>
        </form>
      )}
      {!request.open && (
        <p className="text-sm text-muted-foreground">This conversation is closed. Start a new request if you need anything else.</p>
      )}
    </div>
  );
}
