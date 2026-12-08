import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { withToast } from '@/lib/apiToast';
import { siteService } from '@/services/siteService';
import '@/types/siteStock';

export default function AdminShopSettingsPage() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['shop-settings'], queryFn: siteService.shopSettings });
  const [enabled, setEnabled] = useState(true);
  const [fee, setFee] = useState('0');
  const [pin, setPin] = useState('411');
  const [wa, setWa] = useState('');
  const [hour, setHour] = useState('11');
  const [upi, setUpi] = useState('');
  const [payee, setPayee] = useState('');
  useEffect(() => { if (data) { setEnabled(data.deliveryEnabled); setFee(String(data.deliveryFeeRupees)); setPin(data.deliveryPinPrefix); setWa(data.whatsappNumber); setHour(String(data.replyByHour)); setUpi(data.upiId ?? ''); setPayee(data.upiPayeeName ?? ''); } }, [data]);

  const errs: string[] = [];
  if (!(Number(fee) >= 0 && Number(fee) <= 2000 && Number.isInteger(Number(fee)))) errs.push('Delivery fee: 0 to 2,000 rupees.');
  if (!/^\d{1,6}$/.test(pin)) errs.push('PIN prefix: 1 to 6 digits.');
  if (!/^\d{10,15}$/.test(wa)) errs.push('WhatsApp number: 10 to 15 digits with country code.');
  if (!(Number(hour) >= 0 && Number(hour) <= 23 && Number.isInteger(Number(hour)))) errs.push('Reply-by hour: 0 to 23.');
  if (upi.trim() && !/^[A-Za-z0-9.\-_]{2,}@[A-Za-z]{2,}$/.test(upi.trim())) errs.push('UPI ID must look like name@bank.');
  if (payee.length > 60) errs.push('Payee name: up to 60 characters.');
  const save = useMutation({
    mutationFn: () => withToast(siteService.saveShopSettings({ deliveryEnabled: enabled, deliveryFeeRupees: Number(fee), deliveryPinPrefix: pin, whatsappNumber: wa, replyByHour: Number(hour), upiId: upi.trim(), upiPayeeName: payee.trim() }), 'Settings saved'),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['shop-settings'] }); qc.invalidateQueries({ queryKey: ['shop-info'] }); qc.invalidateQueries({ queryKey: ['pickup-options'] }); },
  });
  return (
    <div className="max-w-xl space-y-4">
      <h1 className="text-2xl font-bold">Shop settings</h1>
      {errs.length > 0 && <div role="alert" className="rounded border border-destructive bg-destructive/10 p-3 text-sm text-destructive"><ul className="list-disc pl-5">{errs.map((e) => <li key={e}>{e}</li>)}</ul></div>}
      <label className="flex items-center justify-between">Offer Pune delivery<Switch checked={enabled} onCheckedChange={setEnabled} /></label>
      <div><Label htmlFor="fee">Delivery fee (rupees)</Label><Input id="fee" inputMode="numeric" value={fee} onChange={(e) => setFee(e.target.value)} /></div>
      <div><Label htmlFor="pin">Delivery PIN prefix</Label><Input id="pin" value={pin} onChange={(e) => setPin(e.target.value)} /></div>
      <div><Label htmlFor="wa">WhatsApp number (with 91)</Label><Input id="wa" value={wa} onChange={(e) => setWa(e.target.value)} /></div>
      <div><Label htmlFor="hr">Reply-by hour (24h)</Label><Input id="hr" inputMode="numeric" value={hour} onChange={(e) => setHour(e.target.value)} /></div>
      <div><Label htmlFor="upi">Shop UPI ID for counter sales (for example name@bank)</Label><Input id="upi" value={upi} onChange={(e) => setUpi(e.target.value)} /></div>
      <div><Label htmlFor="payee">Name shown in the customer's UPI app</Label><Input id="payee" value={payee} maxLength={60} onChange={(e) => setPayee(e.target.value)} /></div>
      <Button disabled={errs.length > 0 || save.isPending} onClick={() => save.mutate()}>{save.isPending ? 'Saving...' : 'Save'}</Button>
    </div>
  );
}
