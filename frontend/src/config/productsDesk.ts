// Products desk settings for the stall.

/** Corridor discount offered at the counter, percent off the whole sale (server caps at 30). */
export const CORRIDOR_DISCOUNT_PERCENT = 10;

export const BOOK_GENRES = ['GRAPHIC_NOVELS_MANGA', 'BOX_SETS', 'LITERARY_FICTION', 'BESTSELLERS', 'SELF_HELP', 'CHILDRENS', 'NON_FICTION', 'MARATHI'];
export const BOOK_FORMATS = ['PAPERBACK', 'HARDCOVER', 'BOX_SET'];
export const prettyEnum = (v: string) => v.replace(/_/g, ' ').toLowerCase();
