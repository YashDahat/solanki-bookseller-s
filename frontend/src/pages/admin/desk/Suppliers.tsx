import { useState } from 'react';
import { Pencil, Trash2 } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ColDef } from 'ag-grid-community';
import { AdminDataGrid } from '@/components/admin/AdminDataGrid';
import { type RowAction } from '@/components/admin/RowActionsCell';
import { BulkUploadDialog } from '@/components/admin/BulkUploadDialog';
import { StepperSheet, type WizardStep } from '@/components/admin/StepperSheet';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { Textarea } from '@/components/ui/textarea';
import { withToast } from '@/lib/apiToast';
import { productsDeskService } from '@/services/productsDeskService';
import type { Supplier, SupplierInput } from '@/types/productsDesk';

interface F { id: number | null; name: string; area: string; contact: string; whatsapp: string; email: string; notes: string; active: boolean; demo: boolean }
const blank: F = { id: null, name: '', area: '', contact: '', whatsapp: '', email: '', notes: '', active: true, demo: false };
const toForm = (s: Supplier): F => ({ id: s.id, name: s.supplierName, area: s.marketArea ?? '', contact: s.contactName ?? '', whatsapp: s.whatsappNumber ?? '', email: s.contactEmail ?? '', notes: s.supplierNotes ?? '', active: s.active, demo: s.demo });

/** Distributors the stall restocks from; WhatsApp numbers are used to send purchase orders. */
export default function Suppliers() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['suppliers'], queryFn: productsDeskService.suppliers });
  const refresh = () => { qc.invalidateQueries({ queryKey: ['suppliers'] }); qc.invalidateQueries({ queryKey: ['supplier-links'] }); qc.invalidateQueries({ queryKey: ['restock-orders'] }); };
  const [form, setForm] = useState<F | null>(null);
  const [del, setDel] = useState<Supplier | null>(null);
  const patch = (p: Partial<F>) => setForm((f) => (f ? { ...f, ...p } : f));

  const save = useMutation({
    mutationFn: (f: F) => {
      const body: SupplierInput = { supplierName: f.name.trim(), marketArea: f.area.trim() || null, contactName: f.contact.trim() || null, whatsappNumber: f.whatsapp.trim() || null, contactEmail: f.email.trim() || null, supplierNotes: f.notes.trim() || null, active: f.active, demo: f.demo };
      return withToast(f.id == null ? productsDeskService.createSupplier(body) : productsDeskService.updateSupplier(f.id, body), 'Supplier saved');
    },
    onSuccess: () => { setForm(null); refresh(); },
  });
  const remove = useMutation({ mutationFn: (id: number) => withToast(productsDeskService.deleteSupplier(id), 'Supplier deleted'), onSuccess: () => { setDel(null); refresh(); } });

  const digits = form?.whatsapp.replace(/\D/g, '') ?? '';
  const errs: string[] = [];
  if (form) {
    if (form.name.trim().length < 2 || form.name.trim().length > 120) errs.push('Supplier name is required (2-120 characters).');
    if (digits && !(/^[6-9]\d{9}$/.test(digits) || /^\d{11,15}$/.test(digits))) errs.push('WhatsApp: a 10-digit mobile, or 11-15 digits with country code.');
    if (form.email.trim() && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(form.email.trim())) errs.push('Email must look like name@example.com.');
    if (form.notes.length > 280) errs.push('Notes: up to 280 characters.');
  }
  const bad = 'border-destructive focus-visible:ring-destructive';
  const errBar = errs.length > 0 && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errs.map((e) => <li key={e}>{e}</li>)}</ul></div>;
  const nameBad = !!form && (form.name.trim().length < 2 || form.name.trim().length > 120);
  const waBad = !!digits && !(/^[6-9]\d{9}$/.test(digits) || /^\d{11,15}$/.test(digits));

  const steps: WizardStep[] = form ? [
    { id: 'who', title: 'Supplier', description: 'Name and area', error: nameBad, complete: !nameBad, content: (<div className="space-y-4">{errBar}
      <div><Label htmlFor="sp-name">Supplier name</Label><Input id="sp-name" value={form.name} maxLength={120} onChange={(e) => patch({ name: e.target.value })} className={nameBad ? bad : ''} /></div>
      <div><Label htmlFor="sp-area">Area (e.g. Camp, Appa Balwant Chowk)</Label><Input id="sp-area" value={form.area} maxLength={80} onChange={(e) => patch({ area: e.target.value })} /></div>
      <label className="flex items-center justify-between">Active<Switch checked={form.active} onCheckedChange={(active) => patch({ active })} /></label>
      <label className="flex items-center justify-between">Demo data (replace before launch)<Switch checked={form.demo} onCheckedChange={(demo) => patch({ demo })} /></label></div>) },
    { id: 'contact', title: 'Contact', description: 'WhatsApp for orders', error: waBad, complete: !!digits && !waBad, content: (<div className="space-y-4">{errBar}
      <div><Label htmlFor="sp-contact">Contact person</Label><Input id="sp-contact" value={form.contact} maxLength={80} onChange={(e) => patch({ contact: e.target.value })} /></div>
      <div><Label htmlFor="sp-wa">WhatsApp number (purchase orders go here)</Label><Input id="sp-wa" inputMode="tel" value={form.whatsapp} maxLength={18} onChange={(e) => patch({ whatsapp: e.target.value })} className={waBad ? bad : ''} /></div>
      <div><Label htmlFor="sp-email">Email (optional)</Label><Input id="sp-email" type="email" value={form.email} maxLength={120} onChange={(e) => patch({ email: e.target.value })} /></div>
      <div><Label htmlFor="sp-notes">Notes</Label><Textarea id="sp-notes" value={form.notes} maxLength={280} onChange={(e) => patch({ notes: e.target.value })} /></div></div>) },
  ] : [];

  const cols: ColDef<Supplier>[] = [
    { field: 'supplierName', headerName: 'Supplier', flex: 2, minWidth: 200 },
    { field: 'marketArea', headerName: 'Area', width: 170 },
    { field: 'contactName', headerName: 'Contact', width: 150 },
    { field: 'whatsappNumber', headerName: 'WhatsApp', width: 150, valueFormatter: (p) => p.value || 'Not set' },
    { field: 'bookCount', headerName: 'Books', width: 100 },
    { field: 'demo', headerName: 'Demo', width: 90, valueFormatter: (p) => (p.value ? 'Demo' : '') },
    { field: 'active', headerName: 'Active', width: 90 },
  ];
  const actions: RowAction<Supplier>[] = [
    { label: 'Edit', icon: Pencil, onClick: (s) => setForm(toForm(s)) },
    { label: 'Delete', icon: Trash2, danger: true, onClick: (s) => setDel(s) },
  ];

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-muted-foreground">Distributors you restock from. Set a supplier on each book in the stock matrix.</p>
        <div className="flex flex-wrap gap-2">
          <BulkUploadDialog title="Bulk upload suppliers" columns={['supplierName', 'marketArea', 'contactName', 'whatsappNumber', 'contactEmail', 'notes']} sampleRow={['Camp Book Distributors', 'Camp', 'Mr. Shah', '9822012345', '', 'English paperbacks']} templateName="suppliers-template.csv" onUpload={(file) => productsDeskService.bulkSuppliers(file).then((r) => { refresh(); return r; })} />
          <Button onClick={() => setForm({ ...blank })}>Add supplier</Button>
        </div>
      </div>
      <AdminDataGrid<Supplier> rowData={data ?? []} columnDefs={cols} actions={actions} emptyMessage="No suppliers yet." height="calc(100vh - 340px)" />
      <StepperSheet open={form != null} onOpenChange={(o) => !o && setForm(null)} title={form?.id == null ? 'New supplier' : `Edit: ${form?.name}`} steps={steps} canSave={!!form && errs.length === 0} saving={save.isPending} onSave={() => form && save.mutate(form)} />
      <ConfirmDialog open={del != null} onOpenChange={() => setDel(null)} title="Delete supplier?" description={<>“{del?.supplierName}” is removed and its {del?.bookCount ?? 0} books go back to “no supplier”.</>} confirmLabel="Delete" pendingLabel="Deleting…" pending={remove.isPending} destructive onConfirm={() => del && remove.mutate(del.id)} />
    </div>
  );
}
