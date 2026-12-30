import React, { useEffect, useState, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { Search, RefreshCw, Eye } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { ExecutionStatus, ExecutionSummary, PageResponse } from '../types/api';
import { StatusBadge } from '../components/StatusBadge';
import { EmptyState, ErrorBanner, PageLoader, PaginationBar } from '../components/States';
import { formatDateTime, formatDuration } from '../lib/format';

export const ExecutionsPage: React.FC = () => {
  const [data, setData] = useState<PageResponse<ExecutionSummary> | null>(null);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError(null);
    setLoading(true);
    try {
      const params = new URLSearchParams({ page: String(page), size: '12' });
      if (search.trim()) params.set('search', search.trim());
      if (status) params.set('status', status);
      const res = await api.get<PageResponse<ExecutionSummary>>(`/executions?${params}`);
      setData(res.data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, search, status]);

  useEffect(() => {
    const t = setTimeout(load, 200);
    return () => clearTimeout(t);
  }, [load]);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Execution Monitoring</h1>
          <p className="mt-1 text-sm text-slate-500">
            Track live DAG runs, inspect task durations, retry histories, and execution logs.
          </p>
        </div>
        <button onClick={load} className="btn-secondary">
          <RefreshCw className="h-4 w-4" /> Refresh
        </button>
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}

      <div className="card flex flex-wrap items-center gap-3 p-4">
        <div className="relative min-w-[240px] flex-1">
          <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input
            className="input pl-9"
            placeholder="Search execution key, workflow name or code..."
            value={search}
            onChange={(e) => {
              setPage(0);
              setSearch(e.target.value);
            }}
          />
        </div>
        <select
          className="input w-48"
          value={status}
          onChange={(e) => {
            setPage(0);
            setStatus(e.target.value as ExecutionStatus | '');
          }}
        >
          <option value="">All Statuses</option>
          <option value="RUNNING">Running</option>
          <option value="WAITING_MANUAL">Waiting Manual</option>
          <option value="COMPLETED">Completed</option>
          <option value="FAILED">Failed</option>
          <option value="COMPENSATED">Compensated</option>
          <option value="CANCELLED">Cancelled</option>
        </select>
      </div>

      {loading ? (
        <PageLoader label="Loading executions..." />
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          title="No executions found"
          description="Try adjusting filters or execute an active workflow to inspect live telemetry."
        />
      ) : (
        <div className="card overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-3">Execution Key</th>
                  <th className="px-5 py-3">Workflow</th>
                  <th className="px-5 py-3">Trigger</th>
                  <th className="px-5 py-3">Tasks</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3">Duration</th>
                  <th className="px-5 py-3">Started</th>
                  <th className="px-5 py-3 text-right">Inspect</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {data.content.map((ex) => (
                  <tr key={ex.id} className="transition hover:bg-slate-50">
                    <td className="px-5 py-3.5">
                      <Link to={`/executions/${ex.id}`} className="font-mono text-xs font-bold text-brand-600 hover:underline">
                        {ex.executionKey}
                      </Link>
                      <div className="max-w-[160px] truncate font-mono text-[10px] text-slate-400">
                        {ex.idempotencyKey}
                      </div>
                    </td>
                    <td className="px-5 py-3.5">
                      <div className="font-semibold text-slate-900">{ex.workflowName}</div>
                      <div className="font-mono text-[11px] text-slate-400">
                        {ex.workflowCode} · v{ex.versionNumber}
                      </div>
                    </td>
                    <td className="px-5 py-3.5">
                      <div className="text-xs font-medium text-slate-700">{ex.triggerType}</div>
                      <div className="text-[11px] text-slate-400">{ex.triggeredByEmail}</div>
                    </td>
                    <td className="px-5 py-3.5 text-xs">
                      <span className="font-semibold text-emerald-700">{ex.completedTasks}</span>/{ex.totalTasks}
                      {ex.failedTasks > 0 && <span className="ml-1.5 font-semibold text-rose-600">({ex.failedTasks} err)</span>}
                    </td>
                    <td className="px-5 py-3.5">
                      <StatusBadge status={ex.status} />
                    </td>
                    <td className="px-5 py-3.5 font-mono text-xs text-slate-600">{formatDuration(ex.durationMs)}</td>
                    <td className="px-5 py-3.5 text-xs text-slate-500">{formatDateTime(ex.startedAt || ex.createdAt)}</td>
                    <td className="px-5 py-3.5 text-right">
                      <Link to={`/executions/${ex.id}`} className="btn-secondary px-2.5 py-1.5 text-xs">
                        <Eye className="h-3.5 w-3.5" /> View
                      </Link>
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
