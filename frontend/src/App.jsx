import { Navigate, Route, Routes } from 'react-router-dom';
import ProtectedRoute from './auth/ProtectedRoute';
import MainLayout from './layout/MainLayout';
import Dashboard from './pages/Dashboard';
import LoginPage from './pages/LoginPage';
import PlaceholderPage from './pages/PlaceholderPage';

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<ProtectedRoute />}>
        <Route element={<MainLayout />}>
          <Route path="/dashboard" element={<Dashboard />} />
          <Route path="/customers" element={<PlaceholderPage title="Customers" />} />
          <Route path="/loans" element={<PlaceholderPage title="Loan Applications" />} />
          <Route element={<ProtectedRoute requiredRole="ADMIN" />}>
            <Route path="/credit-review" element={<PlaceholderPage title="Credit Review" />} />
            <Route path="/disbursements" element={<PlaceholderPage title="Disbursements" />} />
            <Route path="/reports" element={<PlaceholderPage title="Reports" />} />
            <Route path="/utilities" element={<PlaceholderPage title="Utilities" />} />
          </Route>
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/dashboard" replace />} />
    </Routes>
  );
}
