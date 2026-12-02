import axios from 'axios';

const tokenKey = 'loan.accessToken';
export const unauthorizedEvent = 'loan:unauthorized';

export function getAccessToken() {
  return sessionStorage.getItem(tokenKey);
}

export function saveAccessToken(token) {
  sessionStorage.setItem(tokenKey, token);
}

export function clearAccessToken() {
  sessionStorage.removeItem(tokenKey);
}

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080',
  allowAbsoluteUrls: false,
  timeout: 10000,
});

api.interceptors.request.use((request) => {
  const token = getAccessToken();
  if (token && !request.skipAuth) {
    request.headers.set('Authorization', 'Bearer ' + token);
  }
  return request;
});

api.interceptors.response.use((response) => response, (error) => {
  const token = getAccessToken();
  const sentAuthorization = error.config?.headers?.get('Authorization');

  // A stale request must never clear a newer login.
  if (error.response?.status === 401 && token && sentAuthorization === 'Bearer ' + token) {
    clearAccessToken();
    window.dispatchEvent(new Event(unauthorizedEvent));
  }
  return Promise.reject(error);
});

export default api;
