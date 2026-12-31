import React, { createContext, useContext, useEffect, useState, ReactNode } from 'react';
import { authAPI } from '@/services/api';
import { AuthResponse } from '@/types';

interface AuthContextType {
  user: AuthResponse | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (credentials: { email: string; password: string }) => Promise<{ data: AuthResponse }>;
  /** Signs in with email + dashboard PIN — scoped session, no password typed. */
  pinLogin: (email: string, pin: string) => Promise<{ data: AuthResponse }>;
  /**
   * Adopt a session the server just handed back without a sign-in form —
   * the invite setup page, which proves the owner by their one-time link
   * and gets a token as the answer.
   */
  establishSession: (response: { data: AuthResponse }) => void;
  logout: () => void;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<AuthResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  useEffect(() => {
    const token = localStorage.getItem('authToken');
    if (token) {
      authAPI.getCurrentUser()
        .then(response => {
          setUser(response.data);
        })
        .catch(() => {
          localStorage.removeItem('authToken');
        })
        .finally(() => setIsLoading(false));
    } else {
      setIsLoading(false);
    }
  }, []);

  const establishSession = (response: { data: AuthResponse }) => {
    const token = response.data.token;
    if (!token) {
      throw new Error('Login failed: no token received from the server');
    }
    localStorage.setItem('authToken', token);
    setUser(response.data);
  };

  const login = async (credentials: { email: string; password: string }) => {
    const response = await authAPI.login(credentials);
    establishSession(response);
    return response;
  };

  const pinLogin = async (email: string, pin: string) => {
    const response = await authAPI.pinLogin(email, pin);
    establishSession(response);
    return response;
  };

  const logout = () => {
    localStorage.removeItem('authToken');
    setUser(null);
  };

  return (
    <AuthContext.Provider value={{
      user,
      isAuthenticated: !!user,
      isLoading,
      login,
      pinLogin,
      establishSession,
      logout,
    }}>
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};