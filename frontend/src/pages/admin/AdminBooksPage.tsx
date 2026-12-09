import { Navigate } from 'react-router-dom';

/** Books now live on the unified Products desk (stock matrix tab). */
export default function AdminBooksPage() {
  return <Navigate to="/admin/desk?tab=stock" replace />;
}
