import { useQuery } from '@tanstack/react-query';
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { inr } from '@/lib/format';
import { productsDeskService } from '@/services/productsDeskService';

const STATUS = { DRAFT: 'Waiting to verify', COMMITTED: 'Added to stock', DISCARDED: 'Discarded' } as const;
const RESULT = { ADDED: 'Copies added', CREATED: 'New book (pending shelf audit)', MATCHED: 'Already in catalogue' } as const;

/** Read-only intake record of one bill: header and every line as it went into stock. */
export default function InvoiceRecordDialog({ invoiceId, onClose }: { invoiceId: number | null; onClose: () => void }) {
  const { data: inv, isLoading } = useQuery({
    queryKey: ['purchase-invoice', invoiceId],
    queryFn: () => productsDeskService.invoice(invoiceId as number),
    enabled: invoiceId != null,
  });
  const when = (iso?: string | null) => (iso ? new Date(iso).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Kolkata' }) : '–');
  return (
    <Dialog open={invoiceId != null} onOpenChange={(o) => { if (!o) onClose(); }}>
      <DialogContent className="max-h-[90vh] max-w-2xl overflow-y-auto">
        <DialogHeader>
          <DialogTitle>Intake record{inv?.billNumber ? `: invoice #${inv.billNumber}` : invoiceId != null ? ` #${invoiceId}` : ''}</DialogTitle>
          <DialogDescription>{inv ? `${inv.supplierName ?? inv.distributorName ?? 'Supplier not set'} · ${STATUS[inv.status]}` : 'Loading the bill…'}</DialogDescription>
        </DialogHeader>
        {isLoading && <p role="status" className="text-sm text-muted-foreground">Loading…</p>}
        {inv && (
          <div className="space-y-4">
            <dl className="grid grid-cols-2 gap-x-4 gap-y-2 rounded border bg-secondary p-3 text-sm sm:grid-cols-4">
              <dt className="text-muted-foreground">Bill date</dt><dd>{inv.billDate ?? '–'}</dd>
              <dt className="text-muted-foreground">Taken in</dt><dd>{when(inv.createdAt)}</dd>
              <dt className="text-muted-foreground">Added to stock</dt><dd>{when(inv.committedAt)}</dd>
              <dt className="text-muted-foreground">Read by</dt><dd>{inv.aiExtracted ? 'Gemini' : 'Hand'}</dd>
              <dt className="text-muted-foreground">Lines</dt><dd>{inv.lineCount}</dd>
              <dt className="text-muted-foreground">Copies</dt><dd>{inv.totalCopies}</dd>
              <dt className="text-muted-foreground">New books</dt><dd>{inv.newBooks}</dd>
              <dt className="text-muted-foreground">Net total</dt><dd>{inv.netValueTotal == null ? '–' : inr(Math.round(Number(inv.netValueTotal)))}</dd>
            </dl>
            {inv.notes && <p className="text-sm text-muted-foreground">{inv.notes}</p>}
            <ol className="space-y-2">
              {(inv.lines ?? []).map((l) => (
                <li key={l.id} className="flex items-start gap-3 rounded border bg-card p-2 text-sm">
                  {l.coverImageUrl ? <img src={l.coverImageUrl} alt="" className="h-12 w-9 shrink-0 rounded object-cover" /> : <span aria-hidden="true" className="h-12 w-9 shrink-0 rounded bg-muted" />}
                  <div className="min-w-0 flex-1">
                    <p className="font-medium">{l.lineNo}. {l.title ?? 'Untitled'}</p>
                    <p className="break-words text-muted-foreground">{[l.author, l.publisher, l.isbn13].filter(Boolean).join(' · ')}</p>
                  </div>
                  <div className="shrink-0 text-right">
                    <p>{l.quantity} × {l.mrpRupees == null ? '–' : inr(l.mrpRupees)}</p>
                    {l.commitResult && <p className="text-xs text-muted-foreground">{RESULT[l.commitResult]}</p>}
                  </div>
                </li>
              ))}
            </ol>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
