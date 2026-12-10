// Admin shell. Generated sites add their own links to NAV.
// Mobile first: below md the nav lives in an off-canvas drawer behind a Menu button (focus-trapped, closes on
// navigation or Escape); from md up it is a sidebar that can be collapsed to icons to give pages more room.
import { useEffect, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  Image, Package, CalendarDays, Sparkles, ShoppingCart, Workflow, Plug, Store, Star,
  MessageSquare, LifeBuoy, Users, ScrollText, BadgePercent, BarChart3, MessagesSquare, Lightbulb, Settings, BookOpen,
  Menu, PanelLeftClose, PanelLeftOpen, type LucideIcon,
} from 'lucide-react';
import { useAuth } from '@/context/AuthContext';
import { Button } from '@/components/ui/button';
import { ThemeToggle } from '@/components/theme/ThemeToggle';
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from '@/components/ui/sheet';
import { cn } from '@/lib/utils';

const NAV: { to: string; label: string; icon: LucideIcon; testId: string }[] = [
  { to: '/admin/desk', label: 'Products desk', icon: BookOpen, testId: 'admin-nav-desk' },
  { to: '/admin/orders', label: 'Orders', icon: ShoppingCart, testId: 'admin-nav-orders' },
  { to: '/admin/requests', label: 'Ask Anand', icon: MessagesSquare, testId: 'admin-nav-requests' },
  { to: '/admin/suggestions', label: 'Reader ideas', icon: Lightbulb, testId: 'admin-nav-suggestions' },
  { to: '/admin/shop-settings', label: 'Shop settings', icon: Settings, testId: 'admin-nav-shop-settings' },
  { to: '/admin/media', label: 'Media library', icon: Image, testId: 'admin-nav-media' },
  { to: '/admin/products', label: 'Products', icon: Package, testId: 'admin-nav-products' },
  { to: '/admin/events', label: 'Events', icon: CalendarDays, testId: 'admin-nav-events' },
  { to: '/admin/recommendations', label: 'Recommendations', icon: Sparkles, testId: 'admin-nav-recommendations' },
  { to: '/admin/workflow', label: 'Workflow', icon: Workflow, testId: 'admin-nav-workflow' },
  { to: '/admin/connectors', label: 'Connectors', icon: Plug, testId: 'admin-nav-connectors' },
  { to: '/admin/branches', label: 'Branches', icon: Store, testId: 'admin-nav-branches' },
  { to: '/admin/reviews', label: 'Reviews', icon: Star, testId: 'admin-nav-reviews' },
  { to: '/admin/loyalty', label: 'Loyalty & Discounts', icon: BadgePercent, testId: 'admin-nav-loyalty' },
  { to: '/admin/feedback', label: 'Feedback', icon: MessageSquare, testId: 'admin-nav-feedback' },
  { to: '/admin/support', label: 'Support', icon: LifeBuoy, testId: 'admin-nav-support' },
  { to: '/admin/users', label: 'Users', icon: Users, testId: 'admin-nav-users' },
  { to: '/admin/analytics', label: 'Analytics', icon: BarChart3, testId: 'admin-nav-analytics' },
  { to: '/admin/logs', label: 'Logs', icon: ScrollText, testId: 'admin-nav-logs' },
];

const COLLAPSE_KEY = 'admin.navCollapsed';

function readCollapsed(): boolean {
  try { return localStorage.getItem(COLLAPSE_KEY) === '1'; } catch { return false; }
}

export default function AdminLayout() {
  const { logout, user } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const isStaff = user?.role === 'STAFF';
  const nav = isStaff ? NAV.filter((n) => n.to === '/admin/orders') : NAV;
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [collapsed, setCollapsed] = useState<boolean>(readCollapsed);
  const onLogout = () => { logout(); navigate('/'); };

  // Close the mobile drawer whenever the route changes (incl. browser back/forward).
  useEffect(() => { setDrawerOpen(false); }, [location.pathname]);

  const toggleCollapsed = () => {
    setCollapsed((c) => {
      const next = !c;
      try { localStorage.setItem(COLLAPSE_KEY, next ? '1' : '0'); } catch { /* storage unavailable */ }
      return next;
    });
  };

  const linkClass = (iconOnly: boolean) => ({ isActive }: { isActive: boolean }) => cn(
    'flex min-h-10 items-center gap-2 rounded-md px-3 py-2 text-sm font-medium',
    iconOnly && 'justify-center px-2',
    isActive ? 'bg-primary text-primary-foreground' : 'hover:bg-muted',
  );

  const renderNav = (iconOnly: boolean, onNavigate?: () => void) => (
    <nav aria-label="Admin" className="space-y-1">
      {nav.map(({ to, label, icon: Icon, testId }) => (
        <NavLink
          key={to}
          to={to}
          className={linkClass(iconOnly)}
          data-testid={testId}
          title={iconOnly ? label : undefined}
          aria-label={iconOnly ? label : undefined}
          onClick={onNavigate}
        >
          <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span className={iconOnly ? 'sr-only' : 'truncate'}>{label}</span>
        </NavLink>
      ))}
    </nav>
  );

  return (
    <div className="flex h-screen flex-col overflow-hidden bg-background text-foreground">
      <header className="flex shrink-0 items-center justify-between gap-2 border-b px-3 py-2 sm:px-4 sm:py-3">
        <div className="flex min-w-0 items-center gap-2">
          <Button
            variant="ghost"
            size="icon"
            className="md:hidden"
            onClick={() => setDrawerOpen(true)}
            aria-label="Open admin menu"
            aria-expanded={drawerOpen}
            aria-controls="admin-mobile-nav"
            data-testid="admin-menu-toggle"
          >
            <Menu className="h-5 w-5" aria-hidden="true" />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            className="hidden md:inline-flex"
            onClick={toggleCollapsed}
            aria-label={collapsed ? 'Expand menu' : 'Collapse menu'}
            aria-pressed={collapsed}
            data-testid="admin-nav-collapse"
          >
            {collapsed ? <PanelLeftOpen className="h-5 w-5" aria-hidden="true" /> : <PanelLeftClose className="h-5 w-5" aria-hidden="true" />}
          </Button>
          <Link to="/admin/orders" className="truncate font-bold">Admin</Link>
        </div>
        <div className="flex shrink-0 items-center gap-2 sm:gap-3">
          <Link to="/" className="hidden text-sm text-muted-foreground hover:underline sm:inline">View site</Link>
          <ThemeToggle />
          <Button variant="outline" size="sm" onClick={onLogout} data-testid="admin-logout">Log out</Button>
        </div>
      </header>

      <Sheet open={drawerOpen} onOpenChange={setDrawerOpen}>
        <SheetContent side="left" id="admin-mobile-nav" className="flex w-72 max-w-[85vw] flex-col gap-4 overflow-y-auto p-4">
          <SheetHeader className="text-left">
            <SheetTitle>Admin menu</SheetTitle>
            <SheetDescription className="sr-only">Go to a section of the admin dashboard.</SheetDescription>
          </SheetHeader>
          {renderNav(false, () => setDrawerOpen(false))}
          <Link to="/" className="mt-auto text-sm text-muted-foreground hover:underline" onClick={() => setDrawerOpen(false)}>View site</Link>
        </SheetContent>
      </Sheet>

      <div className="site-container flex min-h-0 flex-1 gap-4 py-4 md:gap-6 md:py-6">
        <aside
          className={cn('hidden shrink-0 overflow-y-auto transition-[width] md:block', collapsed ? 'w-12' : 'w-48')}
          data-testid="admin-sidebar"
        >
          {renderNav(collapsed)}
        </aside>
        <main className="min-w-0 flex-1 overflow-y-auto">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
