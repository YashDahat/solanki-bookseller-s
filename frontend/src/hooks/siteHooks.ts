import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useAuth } from '@/context/AuthContext';
import { siteService, type BookFilter } from '@/services/siteService';
import { withToast } from '@/lib/apiToast';

export const useShopInfo = () => useQuery({ queryKey: ['shop-info'], queryFn: siteService.shopInfo, staleTime: 60_000 });
export const useWaysToEarn = () => useQuery({ queryKey: ['ways-to-earn'], queryFn: siteService.waysToEarn, staleTime: 300_000 });
export const useStages = (code?: string | null) =>
  useQuery({ queryKey: ['stages', code], queryFn: () => siteService.stages(code as string), enabled: !!code, staleTime: 300_000 });
export const useBooks = (f: BookFilter) => useQuery({ queryKey: ['books', f], queryFn: () => siteService.books(f) });
export const useGenres = () => useQuery({ queryKey: ['genres'], queryFn: siteService.genres });
export const useBook = (slug?: string) => useQuery({ queryKey: ['book', slug], queryFn: () => siteService.book(slug as string), enabled: !!slug });
export const usePickupOptions = () => useQuery({ queryKey: ['pickup-options'], queryFn: siteService.pickupOptions });
export const useActedOn = () => useQuery({ queryKey: ['acted-on'], queryFn: siteService.actedOn });

export function useNextStep() {
  const { isAuthenticated } = useAuth();
  return useQuery({ queryKey: ['next-step'], queryFn: siteService.nextStep, enabled: isAuthenticated });
}
export function useMySuggestions() {
  const { isAuthenticated } = useAuth();
  return useQuery({ queryKey: ['my-suggestions'], queryFn: siteService.mySuggestions, enabled: isAuthenticated });
}
export function useFavouriteIds() {
  const { isAuthenticated } = useAuth();
  return useQuery({ queryKey: ['fav-ids'], queryFn: siteService.favouriteIds, enabled: isAuthenticated });
}
export function useFavourites() {
  const { isAuthenticated } = useAuth();
  return useQuery({ queryKey: ['favs'], queryFn: siteService.favourites, enabled: isAuthenticated });
}
export function useToggleFavourite() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, on }: { id: number; on: boolean }) =>
      withToast(on ? siteService.addFavourite(id) : siteService.removeFavourite(id), on ? 'Saved to favourites' : 'Removed from favourites'),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['fav-ids'] }); qc.invalidateQueries({ queryKey: ['favs'] }); },
  });
}
export function useRequestByOrder(orderId: number | null, enabled: boolean) {
  return useQuery({ queryKey: ['request-by-order', orderId], queryFn: () => siteService.requestByOrder(orderId as number), enabled: enabled && orderId != null });
}
/** The signed-in reader's Ask Anand requests, newest first. */
export function useMyRequests() {
  const { isAuthenticated } = useAuth();
  return useQuery({ queryKey: ['my-requests'], queryFn: siteService.myRequests, enabled: isAuthenticated });
}
/** Reader follow-up on an Ask Anand request; refreshes the thread, the list and the order's stage. */
export function usePostRequestMessage(requestId: number | null, orderId: number | null) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: string) => withToast(siteService.postRequestMessage(requestId as number, body), 'Sent to Anand'),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['request-by-order', orderId] });
      qc.invalidateQueries({ queryKey: ['my-requests'] });
      qc.invalidateQueries({ queryKey: ['order', orderId] });
      qc.invalidateQueries({ queryKey: ['orders', 'mine'] });
    },
  });
}
export function useBookOrderDetails(orderId: number | null, enabled: boolean) {
  return useQuery({ queryKey: ['book-order-details', orderId], queryFn: () => siteService.bookOrderDetails(orderId as number), enabled: enabled && orderId != null });
}
