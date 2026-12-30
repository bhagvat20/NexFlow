import React, { useEffect, useState, useCallback } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  Plus,
  Search,
  Play,
  Eye,
  PenTool,
  Power,
  Archive,
  Clock,
  CheckCircle2,
} from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { PageResponse, WorkflowStatus, WorkflowSummary } from '../types/api';
import { StatusBadge } from '../components/StatusBadge';
import { EmptyState, ErrorBanner, PageLoader, PaginationBar } from '../components/States';
import { relativeTime } from '../lib/format';
import { useAuth } from '../context/AuthContext';

export const WorkflowsPage: React.FC = () => {
  const { isAdmin, isManagerOrAbove } = useAuth();
  const navigate = useNavigate();
  const [data, setData] = useState<PageResponse<WorkflowSummary> | null>(null);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<string>('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [toast, setToast] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError(null);
    setLoading(true);
    try {
      const params = new URLSearchParams({ page: String(page), size: '10' });
      if (search.trim()) params.set('search', search.trim());
      if (statusFilter) params.set('status', statusFilter);
      const res = await api.get<PageResponse<WorkflowSummary>>(`/workflows?${params}`);
      setData(res.data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, search, statusFilter]);

  useEffect(() => {
    const t = setTimeout(load, 200);
    return () => clearTimeout(t);
  }, [load]);

  const performAction = async (id: number, action: 'activate' | 'deactivate' | 'archive' | 'execute') => {
    setBusyId(id);
    setError(null);
    try {
      if (action === 'execute') {
        const res = await api.post(`/workflows/${id}/execute`, {
          payload: { source: 'manual-ui', orderId: `ORD-${Math.floor(10000 + Math.random() * 89999)}`, amount: 249.0, currency: 'USD' },
        });
        navigate(`/executions/${res.data.id}`);
        return;
      }
      await api.post(`/workflows/${id}/${action}`);
      setToast(`Workflow ${action}d successfully.`);
      setTimeout(() => setToast(null), 3000);
      load();
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Workflow Management</h1>
          <p className="mt-1 text-sm text-slate-500">
            Create, validate, version, schedule, and orchestrate enterprise workflow definitions.
          </p>
        </div>
        {isAdmin && (
          <Link to="/workflows/designer" className="btn-primary">
            <Plus className="h-4 w-4" /> Create Workflow
          </Link>
        )}
      </div>

      {toast && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-medium text-emerald-800">
          <CheckCircle2 className="h-4 w-4 text-emerald-600" /> {toast}
        </div>
      )}
      {error && <ErrorBanner message={error} onRetry={load} />}

      {/* Filters */}
      <div className="card flex flex-wrap items-center gap-3 p-4">
        <div className="relative min-w-[240px] flex-1">
          <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input
            className="input pl-9"
            placeholder="Search by workflow name or code..."
            value={search}
            onChange={(e) => {
              setPage(0);
              setSearch(e.target.value);
            }}
          />
        </div>
        <select
          className="input w-44"
          value={statusFilter}
          onChange={(e) => {
            setPage(0);
            setStatusFilter(e.target.value as WorkflowStatus | '');
          }}
        >
          <option value="">All Statuses</option>
          <option value="ACTIVE">Active</option>
          <option value="DRAFT">Draft</option>
          <option value="INACTIVE">Inactive</option>
          <option value="ARCHIVED">Archived</option>
        </select>
      </div>

      {loading ? (
        <PageLoader label="Loading workflows..." />
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          title="No workflows match your filters"
          description="Try clearing your search or design a new multi-step workflow."
          action={
            isAdmin ? (
              <Link to="/workflows/designer" className="btn-primary">
                <Plus className="h-4 w-4" /> Open Workflow Designer
              </Link>
            ) : undefined
          }
        />
      ) : (
        <div className="card overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-3">Workflow</th>
                  <th className="px-5 py-3">Category</th>
                  <th className="px-5 py-3">Version</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3">Runs / Failed</th>
                  <th className="px-5 py-3">Schedule</th>
                  <th className="px-5 py-3">Updated</th>
                  <th className="px-5 py-3 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {data.content.map((wf) => (
                  <tr key={wf.id} className="transition hover:bg-slate-50">
                    <td className="px-5 py-3.5">
                      <Link to={`/workflows/${wf.id}`} className="font-semibold text-slate-900 hover:text-brand-600">
                        {wf.name}
                      </Link>
                      <div className="font-mono text-[11px] text-slate-400">
                        {wf.code} · {wf.stepCount} steps
                      </div>
                    </td>
                    <td className="px-5 py-3.5">
                      <span className="rounded-md bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-700">
                        {wf.category}
                      </span>
                    </td>
                    <td className="px-5 py-3.5 font-mono text-xs font-semibold text-slate-700">
                      v{wf.currentVersionNumber}
                    </td>
                    <td className="px-5 py-3.5">
                      <StatusBadge status={wf.status} />
                    </td>
                    <td className="px-5 py-3.5 text-xs">
                      <span className="font-semibold text-slate-900">{wf.executionCount}</span>
                      <span className="mx-1 text-slate-300">/</span>
                      <span className={wf.failedCount > 0 ? 'font-semibold text-rose-600' : 'text-slate-500'}>
                        {wf.failedCount} failed
                      </span>
                    </td>
                    <td className="px-5 py-3.5 text-xs text-slate-600">
                      {wf.scheduleEnabled && wf.scheduleCron ? (
                        <span className="inline-flex items-center gap-1 rounded-md bg-blue-50 px-2 py-0.5 font-mono text-[11px] text-blue-700">
                          <Clock className="h-3 w-3" /> {wf.scheduleCron}
                        </span>
                      ) : (
                        <span className="text-slate-400">Manual</span>
                      )}
                    </td>
                    <td className="px-5 py-3.5 text-xs text-slate-500">{relativeTime(wf.updatedAt)}</td>
                    <td className="px-5 py-3.5">
                      <div className="flex items-center justify-end gap-1">
                        {isManagerOrAbove && wf.status === 'ACTIVE' && (
                          <button
                            disabled={busyId === wf.id}
                            onClick={() => performAction(wf.id, 'execute')}
                            title="Run workflow"
                            className="rounded-lg bg-brand-50 p-1.5 text-brand-600 transition hover:bg-brand-100"
                          >
                            <Play className="h-4 w-4" />
                          </button>
                        )}
                        <Link
                          to={`/workflows/${wf.id}`}
                          title="View details"
                          className="rounded-lg p-1.5 text-slate-500 transition hover:bg-slate-100 hover:text-slate-900"
                        >
                          <Eye className="h-4 w-4" />
                        </Link>
                        {isAdmin && wf.status !== 'ARCHIVED' && (
                          <>
                            <Link
                              to={`/workflows/${wf.id}/designer`}
                              title="Edit in Designer"
                              className="rounded-lg p-1.5 text-slate-500 transition hover:bg-slate-100 hover:text-slate-900"
                            >
                              <PenTool className="h-4 w-4" />
                            </Link>
                            <button
                              disabled={busyId === wf.id}
                              onClick={() => performAction(wf.id, wf.status === 'ACTIVE' ? 'deactivate' : 'activate')}
                              title={wf.status === 'ACTIVE' ? 'Deactivate' : 'Validate & Activate'}
                              className="rounded-lg p-1.5 text-slate-500 transition hover:bg-slate-100 hover:text-emerald-700"
                            >
                              <Power className="h-4 w-4" />
                            </button>
                            <button
                              disabled={busyId === wf.id}
                              onClick={() => performAction(wf.id, 'archive')}
                              title="Archive"
                              className="rounded-lg p-1.5 text-slate-500 transition hover:bg-rose-50 hover:text-rose-600"
                            >
                              <Archive className="h-4 w-4" />
                            </button>
                          </>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <PaginationBar
            page={data.page}
            totalPages={data.totalPages}
            totalElements={data.totalElements}
            onPageChange={setPage}
          />
        </div>
      )}
    </div>
  );
};
