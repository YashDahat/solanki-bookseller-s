import { useEffect } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useBooks } from '@/hooks/siteHooks';
import { BookGrid } from '@/components/site/BookParts';
import { Button } from '@/components/ui/button';
import { SHOP } from '@/lib/format';

const AREAS: Record<string, string> = {
  'koregaon-park': 'Koregaon Park', 'dhole-patil-road': 'Dhole Patil Road', 'pune-station': 'Pune Station', 'kalyani-nagar': 'Kalyani Nagar', 'mg-road-camp': 'MG Road, Camp',
};

export default function BooksNearPage() {
  const { area = '' } = useParams<{ area: string }>();
  const name = AREAS[area];
  const { data } = useBooks({ featured: true, size: 6 });
  useEffect(() => {
    if (!name) return;
    document.title = `Bookshop near ${name}, Pune | Solanki Booksellers`;
    const s = document.createElement('script');
    s.type = 'application/ld+json';
    s.text = JSON.stringify({ '@context': 'https://schema.org', '@type': 'BookStore', name: "Solanki bookseller's", telephone: '+919422515882', address: { '@type': 'PostalAddress', streetAddress: '4 Atul Chambers, Moledina Road', addressLocality: 'Pune', addressRegion: 'Maharashtra', postalCode: '411001', addressCountry: 'IN' }, geo: { '@type': 'GeoCoordinates', latitude: 18.518951, longitude: 73.87712 }, hasMap: SHOP.maps });
    document.head.appendChild(s);
    return () => { document.head.removeChild(s); };
  }, [name]);
  if (!name) return <div className="page page--narrow"><p>We don’t have a page for that area. <Link className="underline" to="/books">See all books</Link></p></div>;
  return (
    <div className="page space-y-8">
      <header className="max-w-3xl"><h1 className="font-display h-hero text-primary">Bookshop near {name}</h1>
        <p className="mt-2 text-lg">Solanki Booksellers is a short ride from {name}: find us at {SHOP.address}. Open Tuesday to Sunday, closed Mondays.</p>
        <p className="mt-2">Genuine books at honest prices, up to 30% off selected titles, and Anand ji to help you find the right one.</p>
        <div className="mt-4 flex flex-wrap gap-3"><Button asChild><Link to="/books">Find a book</Link></Button><Button asChild variant="outline"><Link to="/ask-anand">Ask Anand ji</Link></Button><Button asChild variant="outline"><a href={SHOP.maps} target="_blank" rel="noopener noreferrer">Directions</a></Button></div></header>
      {data && data.content.length > 0 && <section aria-labelledby="fb"><h2 id="fb" className="mb-3 text-2xl font-semibold text-primary">On the shelf</h2><BookGrid books={data.content} /></section>}
    </div>
  );
}
