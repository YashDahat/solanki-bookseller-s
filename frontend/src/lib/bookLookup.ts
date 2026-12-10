// Fills title / author / cover for an ISBN from Google Books, falling back to Open Library.
// Public, key-less APIs called straight from the admin's browser (no customer data is sent).

export interface BookMeta { title?: string; author?: string; coverUrl?: string }

const https = (u?: string) => (u ? u.replace(/^http:\/\//, 'https://') : undefined);

async function google(isbn: string): Promise<BookMeta | null> {
  const r = await fetch(`https://www.googleapis.com/books/v1/volumes?q=isbn:${isbn}`);
  if (!r.ok) return null;
  const j = (await r.json()) as { items?: { volumeInfo?: { title?: string; subtitle?: string; authors?: string[]; imageLinks?: { thumbnail?: string } } }[] };
  const v = j.items?.[0]?.volumeInfo;
  if (!v?.title) return null;
  return { title: v.title, author: v.authors?.join(', '), coverUrl: https(v.imageLinks?.thumbnail) };
}

async function openLibrary(isbn: string): Promise<BookMeta | null> {
  const r = await fetch(`https://openlibrary.org/api/books?bibkeys=ISBN:${isbn}&format=json&jscmd=data`);
  if (!r.ok) return null;
  const j = (await r.json()) as Record<string, { title?: string; authors?: { name: string }[]; cover?: { medium?: string } }>;
  const v = j[`ISBN:${isbn}`];
  if (!v?.title) return null;
  return { title: v.title, author: v.authors?.map((a) => a.name).join(', '), coverUrl: https(v.cover?.medium) };
}

export async function lookupIsbn(isbn: string): Promise<BookMeta | null> {
  try {
    return (await google(isbn)) ?? (await openLibrary(isbn));
  } catch {
    try { return await openLibrary(isbn); } catch { return null; }
  }
}
