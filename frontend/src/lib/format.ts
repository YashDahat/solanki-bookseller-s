/** ₹ with Indian digit grouping (₹1,25,000). */
export function inr(n: number | null | undefined): string {
  const v = Number(n ?? 0);
  return `₹${v.toLocaleString('en-IN', { maximumFractionDigits: 0 })}`;
}

export const SHOP = {
  name: 'Solanki Booksellers',
  phone: '+91 94225 15882',
  tel: 'tel:+919422515882',
  wa: '919422515882',
  address: '4 Atul Chambers, Moledina Road, opposite SGS Mall, beside Dorabjee\'s, Camp, Pune 411001',
  maps: 'https://www.google.com/maps/place/?q=place_id:ChIJxZhKsAXBwjsRD3tPGVpDd5M',
  googleReview: 'https://search.google.com/local/writereview?placeid=ChIJxZhKsAXBwjsRD3tPGVpDd5M',
};

export function waLink(text: string, number: string = SHOP.wa): string {
  return `https://wa.me/${number}?text=${encodeURIComponent(text)}`;
}

export function minutesLabel(m?: number | null): string {
  if (!m) return '';
  if (m < 60) return `${m} min`;
  if (m < 1440) return `${Math.round(m / 60)} hr`;
  return `${Math.round(m / 1440)} day${m >= 2880 ? 's' : ''}`;
}
