import { createContext, useContext, useEffect, useState } from 'react';
import api, { clearAccessToken, getAccessToken, saveAccessToken, unauthorizedEvent } from '../api/client';

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [session, setSession] = useState(null);
  const [isLoading, setIsLoading] = useState(() => Boolean(getAccessToken()));
  const [sessionMessage, setSessionMessage] = useState('');

  useEffect(() => {
    const controller = new AbortController();

    function handleUnauthorized() {
      setSession(null);
      setSessionMessage('Your session is no longer valid. Please sign in again.');
      setIsLoading(false);
    }

    async function restoreSession() {
      const token = getAccessToken();
      if (!token) {
        setIsLoading(false);
        return;
      }

      try {
        const { data } = await api.get('/api/auth/me', { signal: controller.signal });
        setSession({ employee: data, accessToken: token });
      } catch (error) {
        if (controller.signal.aborted || error.response?.status === 401) return;
        clearAccessToken();
        setSessionMessage('Could not verify your session. Sign in again when the server is available.');
      } finally {
        if (!controller.signal.aborted) setIsLoading(false);
      }
    }

    window.addEventListener(unauthorizedEvent, handleUnauthorized);
    restoreSession();

    return () => {
      controller.abort();
      window.removeEventListener(unauthorizedEvent, handleUnauthorized);
    };
  }, []);

  async function login(email, password) {
    setSessionMessage('');
    const { data } = await api.post('/api/auth/login', { email, password }, { skipAuth: true });
    const { accessToken, ...employee } = data;
    saveAccessToken(accessToken);
    setSession({ employee, accessToken });
  }

  function logout() {
    clearAccessToken();
    setSession(null);
    setSessionMessage('');
  }

  return (
    <AuthContext.Provider value={{
      employee: session?.employee ?? null,
      accessToken: session?.accessToken ?? null,
      isLoading,
      sessionMessage,
      login,
      logout,
    }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  return useContext(AuthContext);
}
