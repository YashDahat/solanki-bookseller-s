import { Eye, PencilLine, ShieldAlert, Trash2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { inr } from '@/lib/format';
import { duplicateText } from '@/config/productsDesk';
import type { InvoiceDuplicate } from '@/types/productsDesk';

interface Props {
  open: boolean;
  duplicate: InvoiceDuplicate | null;
  onOpenChange: (open: boolean) => void;
  /** Opens the original intake record (only when the original was taken in on the desk). */
  onViewOriginal: (purchaseInvoiceId: number) => void;
  /** Throws away this duplicate scan (nothing has touched stock). */
  onDismiss: () => void;
  dismissing?: boolean;
  /** The bill number was read wrongly: close and let Anand correct it. */
  onFixNumber: () => void;
}

/** Warning shown the moment a scanned / typed bill matches one already added to stock. */
export default function DuplicateInvoiceDialog({ open, duplicate, onOpenChange, onViewOriginal, onDismiss, dismissing, onFixNumber }: Props) {
  if (!duplicate) return null;
  const d = duplicate;
  const date = (iso?: string | null, withTime = false) => (iso
    ? new Date(iso).toLocaleString('en-IN', withTime ? { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Kolkata' } : { dateStyle: 'medium', timeZone: 'Asia/Kolkata' })
    : '–');
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2"><ShieldAlert size={20} aria-hidden="true" className="text-amber-600" />Duplicate invoice detected</DialogTitle>
          <DialogDescription className="text-foreground">{duplicateText(d)}</DialogDescription>
        </DialogHeader>
        <dl className="grid grid-cols-2 gap-x-4 gap-y-2 rounded border bg-secondary p-3 text-sm">
          <dt className="text-muted-foreground">Invoice no.</dt><dd className="font-medium">#{d.invoiceId}</dd>
          <dt className="text-muted-foreground">Supplier</dt><dd>{d.supplierName ?? 'Not recorded'}</dd>
          <dt className="text-muted-foreground">Bill date</dt><dd>{date(d.invoiceDate)}</dd>
          <dt className="text-muted-foreground">Added to stock</dt><dd>{date(d.ingestedAt, true)}</dd>
          <dt className="text-muted-foreground">Line items</dt><dd>{d.lineCount ?? '–'}</dd>
          <dt className="text-muted-foreground">Net total</dt><dd>{d.totalAmount == null ? '–' : inr(Math.round(Number(d.totalAmount)))}</dd>
        </dl>
        <p className="text-sm text-muted-foreground">This scan is kept as a draft and cannot be added to stock. If the bill number was misread, correct it and save again.</p>
        <DialogFooter className="gap-2 sm:gap-0">
          <Button variant="ghost" onClick={onFixNumber}><PencilLine size={18} className="mr-2" />Fix bill number</Button>
          {d.originalInvoiceId != null && (
            <Button variant="outline" onClick={() => onViewOriginal(d.originalInvoiceId as number)}><Eye size={18} className="mr-2" />View original intake</Button>
          )}
          <Button variant="destructive" disabled={dismissing} onClick={onDismiss}><Trash2 size={18} className="mr-2" />{dismissing ? 'Dismissing…' : 'Dismiss this scan'}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
