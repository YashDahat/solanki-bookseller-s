import { useMemo, useState } from 'react';
import { MessageSquareReply } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { BulkUploadDialog } from '@/components/admin/BulkUploadDialog';
import RequestConversation from '@/components/site/RequestConversation';
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetHeader, SheetTitle } from '@/components/ui/sheet';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { withToast } from '@/lib/apiToast';
import { siteService } from '@/services/siteService';
import type { ReaderRequest } from '@/types/site';

export default function AdminRequestsPage() {
  const qc = useQueryClient();
  const { data: rows } = useQuery({ queryKey: ['admin-requests'], queryFn: siteService.adminRequests });
  const { data: books } = useQuery({ queryKey: ['admin-books'], queryFn: siteService.adminBooks });
  const [openId, setOpenId] = useState<number | null>(null);
  const [text, setText] = useState('');
  const [picks, setPicks] = useState<Record<number, string>>({});
  const [find, setFind] = useState('');
  const [touched, setTouched] = useState(false);
  // Always show the freshest copy of the open request so a reader's new message appears after a refetch.
  const open = useMemo(() => (openId == null ? null : (rows ?? []).find((r) => r.id === openId) ?? null), [rows, openId]);
  // Requests waiting on Anand first, then most recently active.
  const sorted = useMemo(() => [...(rows ?? [])].sort((a, b) =>
    Number(b.awaitingAnand) - Number(a.awaitingAnand)
    || new Date(b.lastActivityAt ?? b.createdAt).getTime() - new Date(a.lastActivityAt ?? a.createdAt).getTime()), [rows]);

  const start = (r: ReaderRequest) => {
    setOpenId(r.id); setText(''); setTouched(false); setFind('');
    setPicks(Object.fromEntries((r.picks ?? []).map((p) => [p.book.id, p.note ?? ''])));
  };
  const close = () => setOpenId(null);
  const matches = useMemo(() => { const q = find.trim().toLowerCase(); return (books ?? []).filter((b) => b.active && (!q || b.title.toLowerCase().includes(q) || b.author.toLowerCase().includes(q))).slice(0, 12); }, [books, find]);
  const reply = useMutation({
    mutationFn: () => withToast(siteService.replyRequest(open!.id, { replyText: text.trim(), picks: Object.entries(picks).map(([bookId, note]) => ({ bookId: Number(bookId), note: note.trim() || null })) }), 'Reply sent'),
    onSuccess: () => { setText(''); setTouched(false); qc.invalidateQueries({ queryKey: ['admin-requests'] }); },
  });
  const pickCount = Object.keys(picks).length;
  const errs: string[] = [];
  if (!text.trim()) errs.push('Write a reply for the reader.');
  if (text.length > 2000) errs.push('Reply: up to 2000 characters.');
  if (pickCount > 6) errs.push('Choose at most 6 books.');
  const textBad = touched && (!text.trim() || text.length > 2000);

  const cols: ColDef<ReaderRequest>[] = [
    { field: 'orderNumber', headerName: 'Order', width: 150 },
    { headerName: 'Needs reply', width: 130, valueGetter: (p) => (p.data?.awaitingAnand ? 'Yes' : p.data?.open ? 'No' : 'Closed') },
    { field: 'requestType', headerName: 'Type', width: 130 },
    { field: 'customerName', headerName: 'Reader', width: 160 },
    { headerName: 'Asking for', flex: 2, minWidth: 220, valueGetter: (p) => (p.data?.requestType === 'RECOMMEND' ? `Loved: ${p.data?.lastLoved ?? ''}` : `${p.data?.title ?? ''}${p.data?.author ? ` – ${p.data.author}` : ''}`) },
    { headerName: 'Messages', width: 110, valueGetter: (p) => p.data?.messages?.length ?? 0 },
    { field: 'contactPhone', headerName: 'Phone', width: 140 },
    { field: 'stageLabel', headerName: 'Stage', width: 170 },
    { field: 'lastActivityAt', headerName: 'Last activity', width: 170, valueFormatter: (p) => (p.value ? new Date(p.value as string).toLocaleString('en-IN') : '') },
  ];
  const actions: RowAction<ReaderRequest>[] = [{ label: 'Open conversation', icon: MessageSquareReply, onClick: start, hidden: (r) => r.stageCode === 'CANCELLED' }];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-bold">Ask Anand requests</h1>
        <BulkUploadDialog title="Bulk upload replies" columns={['requestId', 'replyText', 'pickSlugs']} sampleRow={['12', 'Try these two next', 'persepolis;wings-of-fire']} templateName="replies-template.csv" onUpload={(file) => siteService.bulkRequests(file).then((r) => { qc.invalidateQueries({ queryKey: ['admin-requests'] }); return r; })} />
      </div>
      <p className="text-sm text-muted-foreground">Requests where the reader is waiting on you are listed first. Open one to read the whole conversation, ask a counter question, or send picks.</p>
      <AdminDataGrid<ReaderRequest> rowData={sorted} columnDefs={cols} actions={actions} emptyMessage="No requests yet." />
      <Sheet open={open != null} onOpenChange={(o) => !o && close()}>
        <SheetContent className="w-full overflow-y-auto sm:max-w-xl">
          <SheetHeader>
            <SheetTitle>Conversation · {open?.orderNumber}</SheetTitle>
            <SheetDescription>{open?.customerName || 'Reader'} · {open?.contactPhone}{open?.preferWhatsapp ? ' (WhatsApp)' : ''} · {open?.stageLabel}</SheetDescription>
          </SheetHeader>
          {open && (
            <div className="space-y-4 py-4">
              <RequestConversation request={open} perspective="ANAND" readerName={open.customerName} />
              {open.open && (
                <form className="space-y-4 border-t pt-4" noValidate onSubmit={(e) => { e.preventDefault(); setTouched(true); if (errs.length === 0) reply.mutate(); }}>
                  {touched && errs.length > 0 && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errs.map((e) => <li key={e}>{e}</li>)}</ul></div>}
                  <div><Label htmlFor="rt">Your reply</Label><Textarea id="rt" rows={4} value={text} maxLength={2000} className={textBad ? 'border-destructive focus-visible:ring-destructive' : ''} placeholder="Answer, ask a counter question, or introduce your picks…" onBlur={() => setTouched(true)} onChange={(e) => setText(e.target.value)} /></div>
                  <div><Label htmlFor="pf">Picks from the catalogue ({pickCount}/6, optional)</Label><Input id="pf" placeholder="Search title or author" value={find} onChange={(e) => setFind(e.target.value)} />
                    <ul className="mt-2 max-h-48 space-y-1 overflow-y-auto">{matches.map((b) => <li key={b.id}><label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={b.id in picks} onChange={(e) => setPicks((p) => { const n = { ...p }; if (e.target.checked) n[b.id] = ''; else delete n[b.id]; return n; })} />{b.title} <span className="text-muted-foreground">– {b.author}</span></label></li>)}</ul></div>
                  {Object.keys(picks).map((id) => { const b = (books ?? []).find((x) => x.id === Number(id)); return <div key={id}><Label htmlFor={`pn-${id}`}>Note for {b?.title}</Label><Input id={`pn-${id}`} maxLength={280} value={picks[Number(id)]} onChange={(e) => setPicks((p) => ({ ...p, [id]: e.target.value }))} /></div>; })}
                  <SheetFooter className="gap-2"><Button type="button" variant="outline" onClick={close}>Close</Button><Button type="submit" disabled={reply.isPending || errs.length > 0}>{reply.isPending ? 'Sending…' : 'Send reply'}</Button></SheetFooter>
                </form>
              )}
            </div>
          )}
        </SheetContent>
      </Sheet>
    </div>
  );
}
