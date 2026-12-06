// Adds `motion-ok` to <html> only when the visitor has not asked for reduced motion.
// Without it every element is fully visible and static.
try {
  if (typeof window !== 'undefined' && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
    document.documentElement.classList.add('motion-ok');
  }
} catch {
  /* no-op */
}

export {};
