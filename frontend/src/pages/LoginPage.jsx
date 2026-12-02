import { useState } from 'react';
import { Navigate } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

export default function LoginPage() {
  const { employee, isLoading, login, sessionMessage } = useAuth();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');

  async function handleSubmit(event) {
    event.preventDefault();
    setErrorMessage('');
    setIsSubmitting(true);

    try {
      await login(email.trim(), password);
    } catch (error) {
      if (error.response?.status === 401) {
        setErrorMessage('The email or password is incorrect.');
      } else if (!error.response || error.response.status >= 500) {
        setErrorMessage('The sign-in service is unavailable. Please try again.');
      } else {
        setErrorMessage('Could not sign in. Check your details and try again.');
      }
    } finally {
      setIsSubmitting(false);
    }
  }

  if (isLoading) return <p className="loading-message" role="status">Checking your session…</p>;
  if (employee) return <Navigate to="/dashboard" replace />;

  return (
    <main className="login-layout">
      <section className="login-card" aria-labelledby="app-title">
        <div className="brand-panel">
          <h1 id="app-title">Loan Origination System</h1>
          <p>Employee portal</p>
        </div>

        <div className="login-panel">
          <h2>Sign in</h2>
          <form onSubmit={handleSubmit}>
            {(errorMessage || sessionMessage) && (
              <p className="error-message" role="alert">{errorMessage || sessionMessage}</p>
            )}

            <label htmlFor="email">Email</label>
            <input id="email" type="email" autoComplete="username" value={email}
              onChange={(event) => setEmail(event.target.value)} required />

            <label htmlFor="password">Password</label>
            <div className="password-field">
              <input id="password" type={showPassword ? 'text' : 'password'}
                autoComplete="current-password" value={password}
                onChange={(event) => setPassword(event.target.value)} required />
              <button type="button" onClick={() => setShowPassword(!showPassword)}>
                {showPassword ? 'Hide password' : 'Show password'}
              </button>
            </div>

            <button className="primary-button" type="submit" disabled={isSubmitting}>
              {isSubmitting ? 'Signing in…' : 'Sign in'}
            </button>
          </form>
        </div>
      </section>
    </main>
  );
}
