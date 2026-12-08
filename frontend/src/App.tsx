import { BrowserRouter, Routes, Route, Outlet, Navigate } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { AuthProvider } from '@/context/AuthContext'
import { CartProvider } from '@/cart/CartContext'
import { BranchProvider } from '@/context/BranchContext'
import { ThemeProvider } from '@/components/theme/ThemeProvider'
import { Toaster } from '@/components/ui/sonner'
import { SiteLayout } from '@/shell'
import siteConfig from '@/config/siteConfig'
import HomePage from '@/pages/HomePage'
import LoginPage from '@/pages/LoginPage'
import SignupPage from '@/pages/SignupPage'
import CartPage from '@/pages/CartPage'
import CheckoutPage from '@/pages/CheckoutPage'
import GalleryPage from '@/pages/GalleryPage'
import OrdersPage from '@/pages/OrdersPage'
import OrderDetailPage from '@/pages/OrderDetailPage'
import SupportPage from '@/pages/SupportPage'
import AccountPage from '@/pages/AccountPage'
import LoyaltyTermsPage from '@/pages/LoyaltyTermsPage'
import ForgotPasswordPage from '@/pages/ForgotPasswordPage'
import ResetPasswordPage from '@/pages/ResetPasswordPage'
import BooksPage from '@/pages/BooksPage'
import BookDetailPage from '@/pages/BookDetailPage'
import AskAnandPage from '@/pages/AskAnandPage'
import FindStallPage from '@/pages/FindStallPage'
import OurStoryPage from '@/pages/OurStoryPage'
import IdeasPage from '@/pages/IdeasPage'
import GetStartedPage from '@/pages/GetStartedPage'
import BooksNearPage from '@/pages/BooksNearPage'
import AdminMediaPage from '@/pages/admin/AdminMediaPage'
import AdminSupportPage from '@/pages/admin/AdminSupportPage'
import AdminUsersPage from '@/pages/admin/AdminUsersPage'
import AdminProductsPage from '@/pages/admin/AdminProductsPage'
import AdminEventsPage from '@/pages/admin/AdminEventsPage'
import AdminRecommendationsPage from '@/pages/admin/AdminRecommendationsPage'
import OrderBoardPage from '@/pages/admin/OrderBoardPage'
import AdminOrdersArchivePage from '@/pages/admin/AdminOrdersArchivePage'
import AdminWorkflowPage from '@/pages/admin/AdminWorkflowPage'
import AdminConnectorsPage from '@/pages/admin/AdminConnectorsPage'
import AdminBranchesPage from '@/pages/admin/AdminBranchesPage'
import AdminReviewsPage from '@/pages/admin/AdminReviewsPage'
import AdminFeedbackPage from '@/pages/admin/AdminFeedbackPage'
import AdminAnalyticsPage from '@/pages/admin/AdminAnalyticsPage'
import AdminLogsPage from '@/pages/admin/AdminLogsPage'
import AdminBooksPage from '@/pages/admin/AdminBooksPage'
import AdminRequestsPage from '@/pages/admin/AdminRequestsPage'
import AdminSuggestionsPage from '@/pages/admin/AdminSuggestionsPage'
import AdminShopSettingsPage from '@/pages/admin/AdminShopSettingsPage'
import AdminDeskPage from '@/pages/admin/AdminDeskPage'
import LoyaltyAdminLayout from '@/components/admin/LoyaltyAdminLayout'
import LoyaltyOverviewPage from '@/pages/admin/loyalty/OverviewPage'
import LoyaltyCustomersPage from '@/pages/admin/loyalty/CustomersPage'
import LoyaltyCodesPage from '@/pages/admin/loyalty/CodesPage'
import LoyaltyTriggersPage from '@/pages/admin/loyalty/TriggersPage'
import LoyaltyTiersPage from '@/pages/admin/loyalty/TiersPage'
import LoyaltyScoringPage from '@/pages/admin/loyalty/ScoringPage'
import LoyaltySettingsPage from '@/pages/admin/loyalty/SettingsPage'
import RequireAuth from '@/components/RequireAuth'
import RequireAdmin from '@/components/RequireAdmin'
import RequireBoardAccess from '@/components/RequireBoardAccess'
import AdminLayout from '@/components/AdminLayout'

const queryClient = new QueryClient()

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
      <AuthProvider>
        <BranchProvider>
        <CartProvider>
          <Toaster richColors position="bottom-left" />
          <BrowserRouter>
            <Routes>
              <Route
                element={
                  <SiteLayout config={siteConfig}>
                    <Outlet />
                  </SiteLayout>
                }
              >
                <Route path="/" element={<HomePage />} />
                <Route path="/login" element={<LoginPage />} />
                <Route path="/signup" element={<SignupPage />} />
                <Route path="/forgot-password" element={<ForgotPasswordPage />} />
                <Route path="/reset-password" element={<ResetPasswordPage />} />
                <Route path="/cart" element={<CartPage />} />
                <Route path="/books" element={<BooksPage />} />
                <Route path="/books/:slug" element={<BookDetailPage />} />
                <Route path="/books-near/:area" element={<BooksNearPage />} />
                <Route path="/ask-anand" element={<AskAnandPage />} />
                <Route path="/find-the-stall" element={<FindStallPage />} />
                <Route path="/our-story" element={<OurStoryPage />} />
                <Route path="/ideas" element={<IdeasPage />} />
                <Route path="/get-started" element={<GetStartedPage />} />
                <Route path="/gallery" element={<GalleryPage />} />
                <Route path="/loyalty-terms" element={<LoyaltyTermsPage />} />
                <Route path="/support" element={<RequireAuth><SupportPage /></RequireAuth>} />
                <Route path="/orders" element={<RequireAuth><OrdersPage /></RequireAuth>} />
                <Route path="/orders/:id" element={<RequireAuth><OrderDetailPage /></RequireAuth>} />
                <Route path="/account" element={<RequireAuth><AccountPage /></RequireAuth>} />
                <Route path="/checkout" element={<RequireAuth><CheckoutPage /></RequireAuth>} />
                <Route path="*" element={<HomePage />} />
              </Route>

              <Route
                path="/admin"
                element={<RequireBoardAccess><AdminLayout /></RequireBoardAccess>}
              >
                <Route index element={<Navigate to="orders" replace />} />
                <Route path="orders" element={<OrderBoardPage />} />
                <Route path="order-archive" element={<RequireAdmin><AdminOrdersArchivePage /></RequireAdmin>} />
                <Route path="media" element={<RequireAdmin><AdminMediaPage /></RequireAdmin>} />
                <Route path="support" element={<RequireAdmin><AdminSupportPage /></RequireAdmin>} />
                <Route path="users" element={<RequireAdmin><AdminUsersPage /></RequireAdmin>} />
                <Route path="products" element={<RequireAdmin><AdminProductsPage /></RequireAdmin>} />
                <Route path="desk" element={<RequireAdmin><AdminDeskPage /></RequireAdmin>} />
                <Route path="books" element={<RequireAdmin><AdminBooksPage /></RequireAdmin>} />
                <Route path="requests" element={<RequireAdmin><AdminRequestsPage /></RequireAdmin>} />
                <Route path="suggestions" element={<RequireAdmin><AdminSuggestionsPage /></RequireAdmin>} />
                <Route path="shop-settings" element={<RequireAdmin><AdminShopSettingsPage /></RequireAdmin>} />
                <Route path="events" element={<RequireAdmin><AdminEventsPage /></RequireAdmin>} />
                <Route path="recommendations" element={<RequireAdmin><AdminRecommendationsPage /></RequireAdmin>} />
                <Route path="workflow" element={<RequireAdmin><AdminWorkflowPage /></RequireAdmin>} />
                <Route path="connectors" element={<RequireAdmin><AdminConnectorsPage /></RequireAdmin>} />
                <Route path="branches" element={<RequireAdmin><AdminBranchesPage /></RequireAdmin>} />
                <Route path="reviews" element={<RequireAdmin><AdminReviewsPage /></RequireAdmin>} />
                <Route path="feedback" element={<RequireAdmin><AdminFeedbackPage /></RequireAdmin>} />
                <Route path="loyalty" element={<RequireAdmin><LoyaltyAdminLayout /></RequireAdmin>}>
                  <Route index element={<LoyaltyOverviewPage />} />
                  <Route path="customers" element={<LoyaltyCustomersPage />} />
                  <Route path="codes" element={<LoyaltyCodesPage />} />
                  <Route path="triggers" element={<LoyaltyTriggersPage />} />
                  <Route path="tiers" element={<LoyaltyTiersPage />} />
                  <Route path="scoring" element={<LoyaltyScoringPage />} />
                  <Route path="settings" element={<LoyaltySettingsPage />} />
                </Route>
                <Route path="analytics" element={<RequireAdmin><AdminAnalyticsPage /></RequireAdmin>} />
                <Route path="logs" element={<RequireAdmin><AdminLogsPage /></RequireAdmin>} />
              </Route>
            </Routes>
          </BrowserRouter>
        </CartProvider>
        </BranchProvider>
      </AuthProvider>
      </ThemeProvider>
    </QueryClientProvider>
  )
}
