import { useAuth } from '../auth/AuthContext';

export default function Navbar({ menuOpen, onToggleMenu }) {
  const { employee, logout } = useAuth();

  return (
    <header className="app-navbar">
      <button type="button" className="app-button menu-toggle" onClick={onToggleMenu}
        aria-expanded={menuOpen} aria-controls="main-navigation">
        Menu
      </button>
      <div className="app-brand">Loan Origination System</div>
      <div className="employee">
        <span className="employee-name">{employee.name}</span>
        <span className="employee-role">{employee.role}</span>
      </div>
      <button type="button" className="app-button" onClick={logout}>Log out</button>
    </header>
  );
}
