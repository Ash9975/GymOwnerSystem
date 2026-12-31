import axios, { AxiosInstance, InternalAxiosRequestConfig } from 'axios';
import {
  AuthResponse,
  DashboardStats,
  Member,
  MembershipPlan,
  Payment,
  PaginatedResponse,
  ExpiringMember,
  RenewMembershipResponse,
  PendingJoin,
  ApproveJoinResponse,
} from '../types';

const API_BASE_URL = import.meta.env.VITE_API_URL || '/api';

// Create axios instance
const api: AxiosInstance = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    'Content-Type': 'application/json',
  },
});

// Request interceptor to add auth token
api.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    const token = localStorage.getItem('authToken');
    if (token && config.headers) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error)
);

// Response interceptor for error handling
api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem('authToken');
      // Only redirect when actually on a protected page. Redirecting while
      // already on /login would reload the page and wipe the error message
      // shown by the login form (e.g. "Invalid email or password").
      if (window.location.pathname !== '/login') {
        window.location.href = '/login';
      }
    }
    return Promise.reject(error);
  }
);

// Auth APIs
export const authAPI = {
  login: (credentials: { email: string; password: string }) =>
    api.post<AuthResponse>('/auth/login', credentials),
  getCurrentUser: () => api.get<AuthResponse>('/auth/me'),
  /** Whether a dashboard PIN has been chosen yet (drives Choose vs Change). */
  pinStatus: () => api.get<{ configured: boolean }>('/auth/pin'),
  /**
   * Quick dashboard sign-in with email + PIN. The email identifies which
   * owner the PIN is checked against; the token comes back scoped
   * (auth_method=pin, max 12h).
   */
  pinLogin: (email: string, pin: string) =>
    api.post<AuthResponse>('/auth/pin/login', { email, pin }),
  /** Sets the PIN; currentPin is required when one already exists. */
  setPin: (pin: string, currentPin?: string) =>
    api.put<void>('/auth/pin', { pin, currentPin }),
};

// Member APIs
export const memberAPI = {
  getAll: (params?: { search?: string; page?: number; limit?: number }) =>
    api.get<PaginatedResponse<Member>>('/members', { params }),
  /** Memberships about to lapse — drives the dashboard alert banner. */
  getExpiring: (days = 7) =>
    api.get<ExpiringMember[]>('/members/expiring', { params: { days } }),
  /**
   * Owner confirms payment: extends the membership and sends the member their
   * confirmation on WhatsApp.
   */
  renew: (id: string) =>
    api.post<RenewMembershipResponse>(`/members/${id}/renew`, {}),
};

// QR join requests waiting for the owner to say yes
export const registrationAPI = {
  getPending: () => api.get<PendingJoin[]>('/qr/pending'),
  /**
   * Approve a join: creates the member, opens the membership, records the
   * payment and sends the welcome WhatsApp in one call.
   */
  approve: (id: string) => api.post<ApproveJoinResponse>(`/qr/activate/${id}`),
};

// Registration QR (owner)
export const qrAPI = {
  /**
   * PNG of the gym's join QR. Requested at 900px by default because the
   * owner's whole point is printing it — a 300px code looks fine on screen
   * and turns to mush on a wall poster.
   */
  getImage: (size = 900) =>
    api.get<Blob>('/qr/code', { params: { size }, responseType: 'blob' }),
  /** The exact URL baked into that image, shown under it and copied out. */
  getInfo: () => api.get<string>('/qr/info', { responseType: 'text' }),
};

// Membership Plan APIs — read-only from the app; plans are set up in the DB.
export const planAPI = {
  getAll: () => api.get<MembershipPlan[]>('/plans'),
};

// Payment APIs — read-only here; payments are recorded by Renew on Members.
export const paymentAPI = {
  getAll: (params?: { page?: number; limit?: number; status?: string }) =>
    api.get<PaginatedResponse<Payment>>('/payments', { params }),
};

// Dashboard APIs
export const dashboardAPI = {
  getStats: () => api.get<DashboardStats>('/dashboard/stats'),
};

// Export the api instance for custom requests
export default api;
