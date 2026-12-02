import { NavLink } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

const links = [
  { path: '/dashboard', label: 'Dashboard' },
  { path: '/customers', label: 'Customers' },
  { path: '/loans', label: 'Loan Applications' },
  { path: '/credit-review', label: 'Credit Review', adminOnly: true },
  { path: '/disbursements', label: 'Disbursements', adminOnly: true },
  { path: '/reports', label: 'Reports', adminOnly: true },
  { path: '/utilities', label: 'Utilities', adminOnly: true },
];

export default function Sidebar({ menuOpen, onNavigate }) {
  const { employee } = useAuth();
  const visibleLinks = links.filter((link) => !link.adminOnly || employee.role === 'ADMIN');

  return (
    <nav id="main-navigation" className={menuOpen ? 'sidebar sidebar-open' : 'sidebar'}
      aria-label="Main navigation">
      {visibleLinks.map(({ path, label }) => (
        <NavLink key={path} to={path} end={path !== '/customers' && path !== '/loans'} onClick={onNavigate}>{label}</NavLink>
      ))}
    </nav>
  );
}
