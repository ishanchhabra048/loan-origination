import { Link, Navigate, Outlet } from 'react-router-dom';
import { useAuth } from './AuthContext';

export default function ProtectedRoute({ requiredRole }) {
  const { employee, isLoading } = useAuth();

  if (isLoading) return <p className="loading-message" role="status">Checking your session…</p>;
  if (!employee) return <Navigate to="/login" replace />;

  if (requiredRole && employee.role !== requiredRole) {
    return (
      <section className="app-panel">
        <h1>Access denied</h1>
        <p>This page is available to administrators only.</p>
        <Link to="/dashboard">Back to dashboard</Link>
      </section>
    );
  }

  return <Outlet />;
}
