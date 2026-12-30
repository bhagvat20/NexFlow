import React, { useEffect, useState, useCallback } from 'react';
import { Link } from 'react-router-dom';
import {
  GitBranch,
  Activity,
  CheckCircle2,
  XCircle,
  Clock,
  RotateCcw,
  Plus,
  RefreshCw,
  ArrowUpRight,
  Play,
} from 'lucide-react';
import {
  ResponsiveContainer,
  AreaChart,
  Area,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  PieChart,
  Pie,
  Cell,
} from 'recharts';
import { api, extractErrorMessage } from '../lib/api';
import { DashboardCharts, DashboardSummary, ExecutionSummary, PageResponse } from '../types/api';
import { StatusBadge } from '../components/StatusBadge';
import { ErrorBanner, PageLoader } from '../components/States';
import { formatDuration, relativeTime } from '../lib/format';
import { useAuth } from '../context/AuthContext';

const PIE_COLORS: Record<string, string> = {
  COMPLETED: '#10B981',
  FAILED: '#EF4444',
  RUNNING: '#2563EB',
  WAITING_MANUAL: '#6366F1',
  COMPENSATED: '#F97316',
  CANCELLED: '#94A3B8',
};

export const DashboardPage: React.FC = () => {
  const { isAdmin } = useAuth();
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [charts, setCharts] = useState<DashboardCharts | null>(null);
  const [recent, setRecent] = useState<ExecutionSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError(null);
    try {
      const [sRes, cRes, eRes] = await Promise.all([
        api.get<DashboardSummary>('/dashboard/summary'),
        api.get<DashboardCharts>('/dashboard/charts'),
        api.get<PageResponse<ExecutionSummary>>('/executions?page=0&size=8'),
      ]);
      setSummary(sRes.data);
      setCharts(cRes.data);
      setRecent(eRes.data.content);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
    const timer = setInterval(load, 15000);
    return () => clearInterval(timer);
  }, [load]);

  if (loading) return <PageLoader label="Loading live orchestration metrics..." />;

  const kpis = summary
    ? [
        { label: 'Total Workflows', value: summary.totalWorkflows, sub: `${summary.activeWorkflows} active`, icon: GitBranch, color: 'text-brand-600 bg-brand-50' },
        { label: 'Running Now', value: summary.runningExecutions, sub: `${summary.waitingManualExecutions} awaiting manual`, icon: Activity, color: 'text-sky-600 bg-sky-50' },
        { label: 'Successful Runs', value: summary.successfulExecutions, sub: `${summary.successRatePercent}% success rate`, icon: CheckCircle2, color: 'text-emerald-600 bg-emerald-50' },
        { label: 'Failed Executions', value: summary.failedExecutions, sub: `${summary.compensatedExecutions} compensated`, icon: XCircle, color: 'text-rose-600 bg-rose-50' },
        { label: 'Pending Tasks', value: summary.pendingTasks, sub: 'Queued / waiting', icon: Clock, color: 'text-indigo-600 bg-indigo-50' },
        { label: 'Total Retries', value: summary.totalRetries, sub: `Avg run ${formatDuration(summary.avgDurationMs)}`, icon: RotateCcw, color: 'text-amber-600 bg-amber-50' },
      ]
    : [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Orchestration Dashboard</h1>
          <p className="mt-1 text-sm text-slate-500">
            Real-time health, execution trends, and recovery status directly from the NexFlow engine.
          </p>
        </div>
        <div className="flex items-center gap-2.5">
          <button onClick={load} className="btn-secondary">
            <RefreshCw className="h-4 w-4" /> Refresh
          </button>
          {isAdmin && (
            <Link to="/workflows/designer" className="btn-primary">
              <Plus className="h-4 w-4" /> New Workflow
            </Link>
          )}
        </div>
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}

      {/* KPI Cards */}
      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3">
        {kpis.map((k) => {
          const Icon = k.icon;
          return (
            <div key={k.label} className="card p-5 transition hover:shadow-elevated">
              <div className="flex items-start justify-between">
                <div>
                  <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">{k.label}</p>
                  <p className="mt-2 text-3xl font-extrabold tracking-tight text-slate-900">{k.value}</p>
                  <p className="mt-1 text-xs font-medium text-slate-500">{k.sub}</p>
                </div>
                <div className={`flex h-11 w-11 items-center justify-center rounded-xl ${k.color}`}>
                  <Icon className="h-5 w-5" />
                </div>
              </div>
            </div>
          );
        })}
      </div>

      {/* Charts */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <div className="card p-5 lg:col-span-8">
          <div className="mb-4 flex items-center justify-between">
            <div>
              <h2 className="text-base font-bold text-slate-900">Execution Trend (Last 7 Days)</h2>
              <p className="text-xs text-slate-500">Completed vs. failed/compensated runs aggregated from SQL.</p>
            </div>
          </div>
          <div className="h-72">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={charts?.dailyTrend || []} margin={{ top: 8, right: 12, left: -16, bottom: 0 }}>
                <defs>
                  <linearGradient id="completedGrad" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="#2563EB" stopOpacity={0.28} />
                    <stop offset="95%" stopColor="#2563EB" stopOpacity={0.02} />
                  </linearGradient>
                  <linearGradient id="failedGrad" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="#EF4444" stopOpacity={0.25} />
                    <stop offset="95%" stopColor="#EF4444" stopOpacity={0.02} />
                  </linearGradient>
                </defs>
                <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" />
                <XAxis dataKey="date" tick={{ fontSize: 11, fill: '#64748B' }} tickFormatter={(d) => String(d).slice(5)} />
                <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748B' }} />
                <Tooltip
                  contentStyle={{ borderRadius: 10, borderColor: '#E2E8F0', fontSize: 12 }}
                />
                <Area type="monotone" dataKey="completed" name="Completed" stroke="#2563EB" strokeWidth={2.5} fill="url(#completedGrad)" />
                <Area type="monotone" dataKey="failed" name="Failed / Compensated" stroke="#EF4444" strokeWidth={2} fill="url(#failedGrad)" />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="card p-5 lg:col-span-4">
          <h2 className="text-base font-bold text-slate-900">Status Distribution</h2>
          <p className="text-xs text-slate-500">Breakdown across all recorded executions.</p>
          <div className="mt-2 h-52">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={charts?.statusBreakdown || []}
                  dataKey="count"
                  nameKey="status"
                  cx="50%"
                  cy="50%"
                  innerRadius={52}
                  outerRadius={78}
                  paddingAngle={3}
                >
                  {(charts?.statusBreakdown || []).map((entry) => (
                    <Cell key={entry.status} fill={PIE_COLORS[entry.status] || '#64748B'} />
                  ))}
                </Pie>
                <Tooltip contentStyle={{ borderRadius: 10, borderColor: '#E2E8F0', fontSize: 12 }} />
              </PieChart>
            </ResponsiveContainer>
          </div>
          <div className="mt-2 space-y-1.5">
            {(charts?.statusBreakdown || []).map((s) => (
              <div key={s.status} className="flex items-center justify-between text-xs">
                <span className="flex items-center gap-2 font-medium text-slate-700">
                  <span className="h-2.5 w-2.5 rounded-full" style={{ backgroundColor: PIE_COLORS[s.status] || '#64748B' }} />
                  {s.status.replace(/_/g, ' ')}
                </span>
                <span className="font-bold text-slate-900">{s.count}</span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Recent Execution Activity */}
      <div className="card overflow-hidden">
        <div className="flex items-center justify-between border-b border-slate-200 px-5 py-4">
          <div>
            <h2 className="text-base font-bold text-slate-900">Recent Execution Activity</h2>
            <p className="text-xs text-slate-500">Live feed of latest workflow runs and recovery states.</p>
          </div>
          <Link to="/executions" className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700">
            View all <ArrowUpRight className="h-3.5 w-3.5" />
          </Link>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <tr>
                <th className="px-5 py-3">Execution</th>
                <th className="px-5 py-3">Workflow</th>
                <th className="px-5 py-3">Trigger</th>
                <th className="px-5 py-3">Progress</th>
                <th className="px-5 py-3">Status</th>
                <th className="px-5 py-3">Duration</th>
                <th className="px-5 py-3">Started</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {recent.map((ex) => (
                <tr key={ex.id} className="transition hover:bg-slate-50">
                  <td className="px-5 py-3.5">
                    <Link to={`/executions/${ex.id}`} className="font-mono text-xs font-semibold text-brand-600 hover:underline">
                      {ex.executionKey}
                    </Link>
                  </td>
                  <td className="px-5 py-3.5">
                    <div className="font-semibold text-slate-900">{ex.workflowName}</div>
                    <div className="font-mono text-[11px] text-slate-400">
                      {ex.workflowCode} · v{ex.versionNumber}
                    </div>
                  </td>
                  <td className="px-5 py-3.5 text-xs font-medium text-slate-600">{ex.triggerType}</td>
                  <td className="px-5 py-3.5">
                    <div className="flex items-center gap-2">
                      <div className="h-1.5 w-20 overflow-hidden rounded-full bg-slate-200">
                        <div
                          className={`h-full rounded-full ${ex.failedTasks > 0 ? 'bg-rose-500' : 'bg-emerald-500'}`}
                          style={{ width: `${ex.totalTasks ? (ex.completedTasks / ex.totalTasks) * 100 : 0}%` }}
                        />
                      </div>
                      <span className="text-xs font-medium text-slate-600">
                        {ex.completedTasks}/{ex.totalTasks}
                      </span>
                    </div>
                  </td>
                  <td className="px-5 py-3.5">
                    <StatusBadge status={ex.status} />
                  </td>
                  <td className="px-5 py-3.5 font-mono text-xs text-slate-600">{formatDuration(ex.durationMs)}</td>
                  <td className="px-5 py-3.5 text-xs text-slate-500">{relativeTime(ex.startedAt || ex.createdAt)}</td>
                </tr>
              ))}
              {recent.length === 0 && (
                <tr>
                  <td colSpan={7} className="px-5 py-10 text-center text-xs text-slate-500">
                    No executions found yet. Open a workflow to trigger your first run.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Quick Action Footer Banner */}
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl bg-gradient-to-r from-navy-900 to-navy-700 p-5 text-white">
        <div>
          <h3 className="text-sm font-bold">Want to test failure detection & Saga recovery live?</h3>
          <p className="mt-0.5 text-xs text-blue-200">
            Open any active workflow, trigger an execution, and check the "Simulate Failure" option on any step.
          </p>
        </div>
        <Link to="/workflows" className="inline-flex items-center gap-2 rounded-lg bg-white px-4 py-2 text-xs font-bold text-navy-900 transition hover:bg-blue-50">
          <Play className="h-3.5 w-3.5" /> Run Workflow Demo
        </Link>
      </div>
    </div>
  );
};
