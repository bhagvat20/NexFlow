import React, { useEffect, useState, useCallback, useRef } from 'react';
import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import {
  LayoutDashboard,
  GitBranch,
  PenTool,
  Activity,
  AlertTriangle,
  ScrollText,
  Users,
  BarChart3,
  Settings,
  Database,
  Bell,
  LogOut,
  Menu,
  X,
  CheckCheck,
  Workflow,
  ChevronRight,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { api } from '../lib/api';
import { NotificationItem, PageResponse } from '../types/api';
import { relativeTime, roleLabel } from '../lib/format';

export const AppLayout: React.FC = () => {
  const { user, logout, isAdmin, isManagerOrAbove } = useAuth();
  const navigate = useNavigate();
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [bellOpen, setBellOpen] = useState(false);
  const [unread, setUnread] = useState(0);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const bellRef = useRef<HTMLDivElement>(null);

  const loadNotifications = useCallback(async () => {
    try {
      const [countRes, listRes] = await Promise.all([
        api.get<{ count: number }>('/notifications/unread-count'),
        api.get<PageResponse<NotificationItem>>('/notifications?page=0&size=8'),
      ]);
      setUnread(countRes.data.count);
      setNotifications(listRes.data.content);
    } catch {
      // silent polling
    }
  }, []);

  useEffect(() => {
    loadNotifications();
    const timer = setInterval(loadNotifications, 20000);
    return () => clearInterval(timer);
  }, [loadNotifications]);

  useEffect(() => {
    const onDocClick = (e: MouseEvent) => {
      if (bellRef.current && !bellRef.current.contains(e.target as Node)) {
        setBellOpen(false);
      }
    };
    document.addEventListener('mousedown', onDocClick);
    return () => document.removeEventListener('mousedown', onDocClick);
  }, []);

  const markRead = async (item: NotificationItem) => {
    if (!item.read) {
      await api.patch(`/notifications/${item.id}/read`).catch(() => {});
      loadNotifications();
    }
    setBellOpen(false);
    if (item.linkPath) navigate(item.linkPath);
  };

  const markAllRead = async () => {
    await api.post('/notifications/read-all').catch(() => {});
    loadNotifications();
  };

  const navItems = [
    { to: '/dashboard', label: 'Dashboard', icon: LayoutDashboard, show: true },
    { to: '/workflows', label: 'Workflows', icon: GitBranch, show: true },
    { to: '/workflows/designer', label: 'Designer', icon: PenTool, show: isAdmin },
    { to: '/executions', label: 'Executions', icon: Activity, show: true },
    { to: '/failed-tasks', label: 'Recovery & Tasks', icon: AlertTriangle, show: true },
    { to: '/audit-logs', label: 'Audit Logs', icon: ScrollText, show: isManagerOrAbove },
    { to: '/users', label: 'Users & Orgs', icon: Users, show: isManagerOrAbove },
    { to: '/reports', label: 'Reports', icon: BarChart3, show: isManagerOrAbove },
    { to: '/database', label: 'Database Explorer', icon: Database, show: isAdmin },
    { to: '/settings', label: 'Settings', icon: Settings, show: true },
  ].filter((i) => i.show);

  const primaryRole = user?.roles[0] ? roleLabel(user.roles[0]) : 'Member';

  const SidebarContent = (
    <div className="flex h-full flex-col bg-navy-900 text-slate-200">
      {/* Brand */}
      <div className="flex h-16 items-center justify-between border-b border-navy-700/80 px-5">
        <div className="flex items-center gap-2.5">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-gradient-to-br from-indigo-500 to-cyan-400 text-white shadow-lg">
            <Workflow className="h-5 w-5" />
          </div>
          <div>
            <div className="text-base font-extrabold tracking-tight text-white">NexFlow</div>
            <div className="text-[10px] font-medium uppercase tracking-widest text-indigo-300">Orchestration</div>
          </div>
        </div>
        <button className="lg:hidden text-slate-400 hover:text-white" onClick={() => setSidebarOpen(false)}>
          <X className="h-5 w-5" />
        </button>
      </div>

      {/* Org Pill */}
      <div className="px-4 pt-4">
        <div className="rounded-lg border border-navy-700 bg-navy-800/80 px-3 py-2">
          <div className="text-[10px] font-semibold uppercase tracking-wider text-slate-400">Organization</div>
          <div className="truncate text-xs font-semibold text-white">{user?.organizationName || 'NexFlow'}</div>
        </div>
      </div>

      {/* Nav Links */}
      <nav className="mt-4 flex-1 space-y-1 overflow-y-auto px-3 pb-4">
        {navItems.map((item) => {
          const Icon = item.icon;
          return (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === '/workflows'}
              onClick={() => setSidebarOpen(false)}
              className={({ isActive }) =>
                `group flex items-center justify-between rounded-lg px-3 py-2.5 text-sm font-medium transition ${
                  isActive
                    ? 'bg-teal-600/20 text-teal-300 ring-1 ring-inset ring-teal-500/30'
                    : 'text-slate-300 hover:bg-white/5 hover:text-white'
                }`
              }
            >
              <span className="flex items-center gap-3">
                <Icon className="h-4 w-4 shrink-0" />
                {item.label}
              </span>
              <ChevronRight className="h-3.5 w-3.5 opacity-0 transition group-hover:opacity-60" />
            </NavLink>
          );
        })}
      </nav>

      {/* User Card */}
      <div className="border-t border-navy-700/80 p-3">
        <div className="flex items-center gap-3 rounded-lg bg-navy-800/60 p-2.5">
          <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-brand-600 text-xs font-bold text-white">
            {(user?.fullName || 'U')
              .split(' ')
              .map((w) => w[0])
              .join('')
              .slice(0, 2)
              .toUpperCase()}
          </div>
          <div className="min-w-0 flex-1">
            <div className="truncate text-xs font-semibold text-white">{user?.fullName}</div>
            <div className="truncate text-[11px] text-teal-300">{primaryRole}</div>
          </div>
          <button
            onClick={async () => {
              await logout();
              navigate('/login');
            }}
            title="Sign out"
            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-navy-700 hover:text-white"
          >
            <LogOut className="h-4 w-4" />
          </button>
        </div>
      </div>
    </div>
  );

  return (
    <div className="flex h-screen overflow-hidden bg-[#F6F7FB]">
      {/* Desktop Sidebar */}
      <aside className="hidden w-64 shrink-0 lg:block">{SidebarContent}</aside>

      {/* Mobile Drawer */}
      {sidebarOpen && (
        <div className="fixed inset-0 z-50 flex lg:hidden">
          <div className="fixed inset-0 bg-navy-950/60" onClick={() => setSidebarOpen(false)} />
          <aside className="relative z-10 w-64 shrink-0">{SidebarContent}</aside>
        </div>
      )}

      {/* Main Column */}
      <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
        <header className="flex h-16 shrink-0 items-center justify-between border-b border-slate-200 bg-white px-4 lg:px-8">
          <div className="flex items-center gap-3">
            <button
              className="rounded-lg p-2 text-slate-600 hover:bg-slate-100 lg:hidden"
              onClick={() => setSidebarOpen(true)}
            >
              <Menu className="h-5 w-5" />
            </button>
            <div className="hidden items-center gap-2 text-xs text-slate-500 sm:flex">
              <span className="inline-block h-2 w-2 rounded-full bg-emerald-500" />
              Engine Online · Async DAG Worker Pool Ready
            </div>
          </div>

          <div className="flex items-center gap-3">
            <div className="relative" ref={bellRef}>
              <button
                onClick={() => {
                  setBellOpen((o) => !o);
                  if (!bellOpen) loadNotifications();
                }}
                className="relative rounded-lg border border-slate-200 p-2 text-slate-600 transition hover:bg-slate-50 hover:text-slate-900"
                aria-label="Notifications"
              >
                <Bell className="h-4 w-4" />
                {unread > 0 && (
                  <span className="absolute -right-1 -top-1 flex h-4 min-w-[16px] items-center justify-center rounded-full bg-rose-600 px-1 text-[10px] font-bold text-white">
                    {unread > 9 ? '9+' : unread}
                  </span>
                )}
              </button>

              {bellOpen && (
                <div className="absolute right-0 z-40 mt-2 w-80 overflow-hidden rounded-xl border border-slate-200 bg-white shadow-elevated sm:w-96">
                  <div className="flex items-center justify-between border-b border-slate-100 px-4 py-3">
                    <span className="text-sm font-semibold text-slate-900">Notifications</span>
                    {unread > 0 && (
                      <button
                        onClick={markAllRead}
                        className="inline-flex items-center gap-1 text-xs font-medium text-brand-600 hover:text-brand-700"
                      >
                        <CheckCheck className="h-3.5 w-3.5" /> Mark all read
                      </button>
                    )}
                  </div>
                  <div className="max-h-80 overflow-y-auto divide-y divide-slate-100">
                    {notifications.length === 0 ? (
                      <div className="p-6 text-center text-xs text-slate-500">No notifications yet.</div>
                    ) : (
                      notifications.map((n) => (
                        <button
                          key={n.id}
                          onClick={() => markRead(n)}
                          className={`block w-full px-4 py-3 text-left transition hover:bg-slate-50 ${
                            !n.read ? 'bg-blue-50/50' : ''
                          }`}
                        >
                          <div className="flex items-start justify-between gap-2">
                            <span className="text-xs font-semibold text-slate-900">{n.title}</span>
                            <span className="shrink-0 text-[10px] text-slate-400">{relativeTime(n.createdAt)}</span>
                          </div>
                          <p className="mt-0.5 text-xs text-slate-600">{n.message}</p>
                        </button>
                      ))
                    )}
                  </div>
                </div>
              )}
            </div>

            <button
              onClick={() => navigate('/settings')}
              className="hidden items-center gap-2 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 transition hover:bg-slate-50 sm:flex"
            >
              <span>{user?.email}</span>
            </button>
          </div>
        </header>

        <main className="flex-1 overflow-y-auto p-4 lg:p-8">
          <div className="mx-auto max-w-7xl">
            <Outlet />
          </div>
        </main>
      </div>
    </div>
  );
};
