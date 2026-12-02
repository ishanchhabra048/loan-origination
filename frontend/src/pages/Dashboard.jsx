import { useAuth } from '../auth/AuthContext';

export default function Dashboard({ title }) {
  const { employee, logout } = useAuth();

  return (
    <main className="workspace">
      <header className="workspace-header">
        <p>Loan Origination System</p>
        <button type="button" className="secondary-button" onClick={logout}>Log out</button>
      </header>
      <section className="workspace-card" aria-labelledby="workspace-title">
        <h1 id="workspace-title">{title}</h1>
        <p>Welcome, {employee.name}.</p>
        <p>Role <strong>{employee.role}</strong></p>
      </section>
    </main>
  );
}
