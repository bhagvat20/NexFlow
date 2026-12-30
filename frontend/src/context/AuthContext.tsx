import React, { createContext, useContext, useState, useCallback, useEffect } from 'react';
import { api, TOKEN_KEYS } from '../lib/api';
import { RoleName, TokenResponse, UserSummary } from '../types/api';

interface AuthContextValue {
  user: UserSummary | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<UserSummary>;
  logout: () => Promise<void>;
  refreshProfile: () => Promise<void>;
  hasRole: (...roles: RoleName[]) => boolean;
  isSuperAdmin: boolean;
  isAdmin: boolean;
  isManagerOrAbove: boolean;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<UserSummary | null>(() => {
    const raw = localStorage.getItem(TOKEN_KEYS.user);
    if (!raw) return null;
    try {
      return JSON.parse(raw) as UserSummary;
    } catch {
      return null;
    }
  });
  const [loading, setLoading] = useState<boolean>(Boolean(localStorage.getItem(TOKEN_KEYS.access)));

  const refreshProfile = useCallback(async () => {
    const token = localStorage.getItem(TOKEN_KEYS.access);
    if (!token) {
      setUser(null);
      setLoading(false);
      return;
    }
    try {
      const res = await api.get<UserSummary>('/auth/me');
      setUser(res.data);
      localStorage.setItem(TOKEN_KEYS.user, JSON.stringify(res.data));
    } catch {
      setUser(null);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    refreshProfile();
  }, [refreshProfile]);

  const login = useCallback(async (email: string, password: string) => {
    const res = await api.post<TokenResponse>('/auth/login', { email, password });
    localStorage.setItem(TOKEN_KEYS.access, res.data.accessToken);
    localStorage.setItem(TOKEN_KEYS.refresh, res.data.refreshToken);
    localStorage.setItem(TOKEN_KEYS.user, JSON.stringify(res.data.user));
    setUser(res.data.user);
    return res.data.user;
  }, []);

  const logout = useCallback(async () => {
    const refreshToken = localStorage.getItem(TOKEN_KEYS.refresh);
    try {
      await api.post('/auth/logout', { refreshToken });
    } catch {
      // ignore network error during sign out
    }
    localStorage.removeItem(TOKEN_KEYS.access);
    localStorage.removeItem(TOKEN_KEYS.refresh);
    localStorage.removeItem(TOKEN_KEYS.user);
    setUser(null);
  }, []);

  const hasRole = useCallback(
    (...roles: RoleName[]) => Boolean(user?.roles.some((r) => roles.includes(r))),
    [user]
  );

  const isSuperAdmin = hasRole('SUPER_ADMIN');
  const isAdmin = isSuperAdmin || hasRole('ADMIN');
  const isManagerOrAbove = isAdmin || hasRole('WORKFLOW_MANAGER');

  return (
    <AuthContext.Provider
      value={{ user, loading, login, logout, refreshProfile, hasRole, isSuperAdmin, isAdmin, isManagerOrAbove }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
