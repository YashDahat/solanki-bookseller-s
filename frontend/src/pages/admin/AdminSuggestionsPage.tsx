import { useState } from 'react';
import { Pencil, Trash2 } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { BulkUploadDialog } from '@/components/admin/BulkUploadDialog';
import { StepperSheet, type WizardStep } from '@/components/admin/StepperSheet';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { withToast } from '@/lib/apiToast';
import { siteService } from '@/services/siteService';
import type { SiteSuggestion } from '@/types/site';

export default function AdminSuggestionsPage() {
  const qc = useQueryClient();
  const { data: rows } = useQuery({ queryKey: ['admin-suggestions'], queryFn: siteService.adminSuggestions });
  const refresh = () => qc.invalidateQueries({ queryKey: ['admin-suggestions'] });
  const [edit, setEdit] = useState<SiteSuggestion | null>(null);
  const [status, setStatus] = useState('NEW');
  const [note, setNote] = useState('');
  const [del, setDel] = useState<SiteSuggestion | null>(null);

  const save = useMutation({ mutationFn: () => withToast(siteService.updateSuggestion(edit!.id, { text: edit!.text, area: edit!.area, status, publicNote: note.trim() || null }), 'Idea updated'), onSuccess: () => { setEdit(null); refresh(); } });
  const remove = useMutation({ mutationFn: (id: number) => withToast(siteService.deleteSuggestion(id), 'Idea deleted'), onSuccess: () => { setDel(null); refresh(); } });
  const err = status === 'DONE' && !note.trim() ? 'Add a public note to list this idea under “ideas we acted on” (optional).' : null;

  const steps: WizardStep[] = edit ? [{ id: 'status', title: 'Status', description: 'New, planned, done', complete: true, content: (
    <div className="space-y-4"><p className="rounded border bg-muted p-3">{edit.text}</p>
      {err && <div role="alert" className="rounded border border-amber-400 bg-amber-50 p-3 text-sm text-amber-900">{err}</div>}
      <div><Label>Status</Label><select className="h-10 w-full rounded-md border bg-background px-2" value={status} onChange={(e) => setStatus(e.target.value)}><option value="NEW">New</option><option value="PLANNED">Planned</option><option value="DONE">Done</option></select></div>
      <div><Label>Public note (shown under “Ideas we acted on” when Done)</Label><Textarea maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} /></div></div>) }] : [];

  const cols: ColDef<SiteSuggestion>[] = [
    { field: 'text', headerName: 'Idea', flex: 3, minWidth: 260 },
    { field: 'area', headerName: 'About', width: 120 },
    { field: 'status', headerName: 'Status', width: 120 },
    { field: 'publicNote', headerName: 'Public note', flex: 1.5, minWidth: 160 },
    { field: 'createdAt', headerName: 'Sent', width: 170, valueFormatter: (p) => (p.value ? new Date(p.value as string).toLocaleString('en-IN') : '') },
  ];
  const actions: RowAction<SiteSuggestion>[] = [
    { label: 'Update status', icon: Pencil, onClick: (s) => { setEdit(s); setStatus(s.status); setNote(s.publicNote ?? ''); } },
    { label: 'Delete', icon: Trash2, danger: true, onClick: (s) => setDel(s) },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3"><h1 className="text-2xl font-bold">Ideas from readers</h1>
        <BulkUploadDialog title="Bulk upload ideas" columns={['text', 'area', 'status', 'publicNote']} sampleRow={['Please stock more Marathi classics', 'BOOKS', 'NEW', '']} templateName="ideas-template.csv" onUpload={(file) => siteService.bulkSuggestions(file).then((r) => { refresh(); return r; })} /></div>
      <AdminDataGrid<SiteSuggestion> rowData={rows ?? []} columnDefs={cols} actions={actions} emptyMessage="No ideas yet." />
      <StepperSheet open={edit != null} onOpenChange={(o) => !o && setEdit(null)} title="Update idea" steps={steps} canSave saving={save.isPending} onSave={() => save.mutate()} />
      <ConfirmDialog open={del != null} onOpenChange={() => setDel(null)} title="Delete idea?" description="This permanently removes the idea." confirmLabel="Delete" pendingLabel="Deleting…" pending={remove.isPending} destructive onConfirm={() => del && remove.mutate(del.id)} />
    </div>
  );
}
