import React, { useEffect, useState, useCallback } from 'react';
import { Search, ScrollText, RefreshCw } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { AuditLog, PageResponse } from '../types/api';
import { EmptyState, ErrorBanner, PageLoader, PaginationBar } from '../components/States';
import { formatDateTime } from '../lib/format';

export const AuditLogsPage: React.FC = () => {
  const [data, setData] = useState<PageResponse<AuditLog> | null>(null);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [entityType, setEntityType] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError(null);
    setLoading(true);
    try {
      const params = new URLSearchParams({ page: String(page), size: '18' });
      if (search.trim()) params.set('search', search.trim());
      if (entityType) params.set('entityType', entityType);
      const res = await api.get<PageResponse<AuditLog>>(`/audit-logs?${params}`);
      setData(res.data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, search, entityType]);

  useEffect(() => {
    const t = setTimeout(load, 200);
    return () => clearTimeout(t);
  }, [load]);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Audit Logs</h1>
          <p className="mt-1 text-sm text-slate-500">
            Immutable compliance trail of workflow changes, executions, retries, logins, and user updates.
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
            placeholder="Search summary or actor email..."
            value={search}
            onChange={(e) => {
              setPage(0);
              setSearch(e.target.value);
            }}
          />
        </div>
        <select
          className="input w-48"
          value={entityType}
          onChange={(e) => {
            setPage(0);
            setEntityType(e.target.value);
          }}
        >
          <option value="">All Entity Types</option>
          <option value="WORKFLOW">Workflow</option>
          <option value="EXECUTION">Execution</option>
          <option value="TASK_EXECUTION">Task Execution</option>
          <option value="USER">User</option>
          <option value="ORGANIZATION">Organization</option>
          <option value="RETRY_POLICY">Retry Policy</option>
        </select>
      </div>

      {loading ? (
        <PageLoader label="Loading audit trail..." />
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          title="No audit events match"
          description="Try clearing your search or entity filter."
          icon={<ScrollText className="h-6 w-6" />}
        />
      ) : (
        <div className="card overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-3">Timestamp</th>
                  <th className="px-5 py-3">Actor</th>
                  <th className="px-5 py-3">Action</th>
                  <th className="px-5 py-3">Entity</th>
                  <th className="px-5 py-3">Summary</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {data.content.map((a) => (
                  <tr key={a.id} className="hover:bg-slate-50">
                    <td className="whitespace-nowrap px-5 py-3 font-mono text-xs text-slate-500">
                      {formatDateTime(a.createdAt)}
                    </td>
                    <td className="px-5 py-3 text-xs font-medium text-slate-800">{a.actorEmail || 'system'}</td>
                    <td className="px-5 py-3">
                      <span className="rounded bg-blue-50 px-2 py-0.5 font-mono text-[11px] font-semibold text-blue-700">
                        {a.action}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-xs text-slate-600">
                      {a.entityType}
                      {a.entityId && <span className="ml-1 font-mono text-slate-400">#{a.entityId}</span>}
                    </td>
                    <td className="px-5 py-3 text-xs text-slate-700">{a.summary}</td>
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
