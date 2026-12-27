import '@/lib/motion';
import type { SiteConfig } from '@/shell';

// Footer: oxblood ledger cloth with parchment (#FDFBF7) text in light mode. In dark mode the cloth turns washi/off-white
// (--primary flips), so every footer text colour switches to the dark brown --primary-foreground to stay readable.
const siteConfig: SiteConfig = {
  header: {
    brandName: 'Solanki Booksellers',
    logoUrl: null,
    navLinks: [
      { label: 'Books', href: '/books' },
      { label: 'Ask Anand ji', href: '/ask-anand' },
      { label: 'My orders', href: '/orders' },
      { label: 'Find the stall', href: '/find-the-stall' },
      { label: 'Our story', href: '/our-story' },
      { label: 'Support', href: '/support' },
    ],
    ctaButton: { label: 'Ask Anand ji', href: '/ask-anand' },
    showAuth: true,
    bgClass: 'bg-background',
    textClass: 'text-foreground',
    hoverClass: 'hover:text-[hsl(var(--vermilion))]',
    ctaClass: 'bg-primary text-primary-foreground hover:bg-primary/90',
  },
  footer: {
    brandName: 'Solanki Booksellers',
    tagline: 'Authentic books. Honest prices. A personal touch. Genuine books sourced through publishers and trusted distributors, up to 30% off selected titles, and Anand ji to help you find the right one. Write to us through Support: Anand ji or the team replies within one opening day.',
    address: '4 Atul Chambers, Moledina Road, opposite SGS Mall, beside Dorabjee\'s, Camp, Pune 411001',
    phone: '+919422515882',
    email: null,
    openingHours: 'Tue, Thu, Fri, Sun 10 AM–9 PM · Wed, Sat 10 AM–8 PM · Monday closed',
    quickLinks: [
      { label: 'Books', href: '/books' },
      { label: 'Ask Anand ji', href: '/ask-anand' },
      { label: 'My requests to Anand ji', href: '/ask-anand?tab=mine' },
      { label: 'My orders', href: '/orders' },
      { label: 'Find the stall', href: '/find-the-stall' },
      { label: 'Our story', href: '/our-story' },
      { label: 'Suggest an idea', href: '/ideas' },
      { label: 'Get started', href: '/get-started' },
      { label: 'My account', href: '/account' },
      { label: 'Support', href: '/support' },
      { label: 'Loyalty terms', href: '/loyalty-terms' },
      { label: 'WhatsApp +91 94225 15882', href: 'https://wa.me/919422515882', external: true },
      { label: 'Directions', href: 'https://www.google.com/maps/place/?q=place_id:ChIJxZhKsAXBwjsRD3tPGVpDd5M', external: true },
      { label: 'Books near Koregaon Park', href: '/books-near/koregaon-park' },
      { label: 'Books near Pune Station', href: '/books-near/pune-station' },
    ],
    socialLinks: [{ platform: 'whatsapp', url: 'https://wa.me/919422515882' }],
    bgClass: 'ledger-cloth [&_.text-foreground]:text-[#FDFBF7] dark:[&_.text-foreground]:text-[hsl(var(--primary-foreground))] [&_.border-border]:border-white/20 [&_*]:border-white/20 dark:[&_.border-border]:border-[hsl(var(--primary-foreground)/0.25)] dark:[&_*]:border-[hsl(var(--primary-foreground)/0.25)]',
    textClass: 'text-[#FDFBF7]/90 dark:text-[hsl(var(--primary-foreground))]',
    accentClass: 'hover:text-[#C59B27] dark:hover:text-[hsl(var(--vermilion))] underline-offset-4 hover:underline',
  },
};

export default siteConfig;
export { siteConfig };

