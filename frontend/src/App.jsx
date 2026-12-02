import { Navigate, Route, Routes } from 'react-router-dom';
import ProtectedRoute from './auth/ProtectedRoute';
import MainLayout from './layout/MainLayout';
import CreateCustomerPage from './pages/CreateCustomerPage';
import CustomerDetailsPage from './pages/CustomerDetailsPage';
import CustomersPage from './pages/CustomersPage';
import Dashboard from './pages/Dashboard';
import LoginPage from './pages/LoginPage';
import LoanDetailsPage from './pages/LoanDetailsPage';
import LoanFormPage from './pages/LoanFormPage';
import LoanQueuePage from './pages/LoanQueuePage';
import LoansPage from './pages/LoansPage';
import ReportsPage from './pages/ReportsPage';
import UtilitiesPage from './pages/UtilitiesPage';
import './pages/customers.css';
import './pages/loans.css';

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<ProtectedRoute />}>
        <Route element={<MainLayout />}>
          <Route path="/dashboard" element={<Dashboard />} />
          <Route path="/customers" element={<CustomersPage />} />
          <Route path="/customers/new" element={<CreateCustomerPage />} />
          <Route path="/customers/:id" element={<CustomerDetailsPage />} />
          <Route path="/loans" element={<LoansPage />} />
          <Route path="/loans/new" element={<LoanFormPage />} />
          <Route path="/loans/:id" element={<LoanDetailsPage />} />
          <Route path="/loans/:id/edit" element={<LoanFormPage />} />
          <Route element={<ProtectedRoute requiredRole="ADMIN" />}>
            <Route path="/credit-review" element={<LoanQueuePage key="credit-review" creditReview />} />
            <Route path="/disbursements" element={<LoanQueuePage key="disbursements" />} />
            <Route path="/reports" element={<ReportsPage />} />
            <Route path="/utilities" element={<UtilitiesPage />} />
          </Route>
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/dashboard" replace />} />
    </Routes>
  );
}
