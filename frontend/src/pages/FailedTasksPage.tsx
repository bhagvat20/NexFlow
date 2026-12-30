import React, { useEffect, useState, useCallback } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { RotateCcw, CheckCircle2, XCircle, RefreshCw, AlertTriangle, ClipboardCheck } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { PageResponse, TaskExecution } from '../types/api';
import { StatusBadge } from '../components/StatusBadge';
import { EmptyState, ErrorBanner, PageLoader, PaginationBar } from '../components/States';
import { formatDateTime } from '../lib/format';
import { useAuth } from '../context/AuthContext';

export const FailedTasksPage: React.FC = () => {
  const { isManagerOrAbove } = useAuth();
  const [params, setParams] = useSearchParams();
  const initialTab = params.get('tab') === 'manual' || !isManagerOrAbove ? 'manual' : 'failed';
  const [tab, setTab] = useState<'failed' | 'manual'>(initialTab);

  const [data, setData] = useState<PageResponse<TaskExecution> | null>(null);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [notes, setNotes] = useState<Record<number, string>>({});

  const load = useCallback(async () => {
    setError(null);
    setLoading(true);
    try {
      const endpoint = tab === 'failed' ? `/tasks/failed?page=${page}&size=12` : `/tasks/manual?page=${page}&size=12`;
      const res = await api.get<PageResponse<TaskExecution>>(endpoint);
      setData(res.data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [tab, page]);

  useEffect(() => {
    load();
  }, [load]);

  const switchTab = (next: 'failed' | 'manual') => {
    setTab(next);
    setPage(0);
    setParams(next === 'manual' ? { tab: 'manual' } : {});
  };

  const retryTask = async (task: TaskExecution) => {
    setBusyId(task.id);
    setError(null);
    try {
      await api.post(`/tasks/${task.id}/retry`);
      setToast(`Dispatched manual retry for '${task.stepName}' in ${task.executionKey}.`);
      setTimeout(() => setToast(null), 3500);
      load();
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setBusyId(null);
    }
  };

  const handleManual = async (task: TaskExecution, action: 'complete' | 'fail') => {
    setBusyId(task.id);
    setError(null);
    try {
      const note = notes[task.id]?.trim();
      await api.post(`/tasks/${task.id}/${action}`, {
        notes: action === 'complete' ? note || 'Verified and approved by operator' : undefined,
        failureReason: action === 'fail' ? note || 'Rejected during manual compliance check' : undefined,
      });
      setToast(`Task '${task.stepName}' ${action === 'complete' ? 'approved & resumed' : 'marked failed'}.`);
      setTimeout(() => setToast(null), 3500);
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
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Recovery & Manual Task Console</h1>
          <p className="mt-1 text-sm text-slate-500">
            Inspect failed tasks, trigger controlled retries, and complete human-in-the-loop manual steps.
          </p>
        </div>
        <button onClick={load} className="btn-secondary">
          <RefreshCw className="h-4 w-4" /> Refresh
        </button>
      </div>

      {/* Tabs */}
      <div className="flex gap-2 border-b border-slate-200">
        {isManagerOrAbove && (
          <button
            onClick={() => switchTab('failed')}
            className={`inline-flex items-center gap-2 border-b-2 px-4 py-2.5 text-sm font-semibold transition ${
              tab === 'failed'
                ? 'border-brand-600 text-brand-600'
                : 'border-transparent text-slate-500 hover:text-slate-900'
            }`}
          >
            <AlertTriangle className="h-4 w-4" /> Failed & Retry Queue
          </button>
        )}
        <button
          onClick={() => switchTab('manual')}
          className={`inline-flex items-center gap-2 border-b-2 px-4 py-2.5 text-sm font-semibold transition ${
            tab === 'manual'
              ? 'border-brand-600 text-brand-600'
              : 'border-transparent text-slate-500 hover:text-slate-900'
          }`}
        >
          <ClipboardCheck className="h-4 w-4" /> Manual Operator Tasks
        </button>
      </div>

      {toast && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-medium text-emerald-800">
          <CheckCircle2 className="h-4 w-4 text-emerald-600" /> {toast}
        </div>
      )}
      {error && <ErrorBanner message={error} onRetry={load} />}

      {loading ? (
        <PageLoader label="Loading task queue..." />
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          title={tab === 'failed' ? 'No failed tasks right now' : 'No pending manual tasks'}
          description={
            tab === 'failed'
              ? 'All workflow tasks are healthy. Try simulating a step failure when executing a workflow.'
              : 'All human-in-the-loop approvals have been completed.'
          }
        />
      ) : (
        <div className="space-y-3">
          {data.content.map((task) => (
            <div key={task.id} className="card p-5">
              <div className="flex flex-wrap items-start justify-between gap-4">
                <div className="min-w-[260px] flex-1">
                  <div className="flex flex-wrap items-center gap-2.5">
                    <span className="text-base font-bold text-slate-900">{task.stepName}</span>
                    <StatusBadge status={task.status} />
                    {task.failureType && (
                      <span className="rounded bg-rose-100 px-2 py-0.5 font-mono text-[10px] font-bold text-rose-700">
                        {task.failureType}
                      </span>
                    )}
                  </div>
                  <div className="mt-1 text-xs text-slate-500">
                    Workflow: <strong className="text-slate-700">{task.workflowName}</strong> · Execution:{' '}
                    <Link to={`/executions/${task.executionId}`} className="font-mono font-semibold text-brand-600 hover:underline">
                      {task.executionKey}
                    </Link>{' '}
                    · Attempts: {task.attemptCount}/{task.maxAttempts}
                  </div>
                  {task.errorMessage && (
                    <div className="mt-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-800">
                      {task.errorMessage}
                    </div>
                  )}
                  <div className="mt-2 flex flex-wrap gap-3 text-[11px] text-slate-400">
                    <span className="font-mono">IdemKey: {task.idempotencyKey}</span>
                    {task.nextRetryAt && <span>Next auto retry: {formatDateTime(task.nextRetryAt)}</span>}
                    {task.assignedUserName && <span>Assigned to: {task.assignedUserName}</span>}
                  </div>

                  {tab === 'manual' && (
                    <div className="mt-3 max-w-md">
                      <input
                        className="input text-xs"
                        placeholder="Add verification note or rejection reason..."
                        value={notes[task.id] || ''}
                        onChange={(e) => setNotes((prev) => ({ ...prev, [task.id]: e.target.value }))}
                      />
                    </div>
                  )}
                </div>

                <div className="flex shrink-0 items-center gap-2">
                  {tab === 'failed' ? (
                    <>
                      <Link to={`/executions/${task.executionId}`} className="btn-secondary text-xs">
                        Inspect
                      </Link>
                      <button
                        disabled={busyId === task.id}
                        onClick={() => retryTask(task)}
                        className="btn-primary text-xs"
                      >
                        <RotateCcw className="h-3.5 w-3.5" /> Retry Now
                      </button>
                    </>
                  ) : (
                    <>
                      <button
                        disabled={busyId === task.id}
                        onClick={() => handleManual(task, 'complete')}
                        className="btn-primary bg-emerald-600 text-xs hover:bg-emerald-700"
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" /> Approve & Complete
                      </button>
                      <button
                        disabled={busyId === task.id}
                        onClick={() => handleManual(task, 'fail')}
                        className="btn-danger text-xs"
                      >
                        <XCircle className="h-3.5 w-3.5" /> Reject
                      </button>
                    </>
                  )}
                </div>
              </div>
            </div>
          ))}

          <div className="card overflow-hidden">
            <PaginationBar
              page={data.page}
              totalPages={data.totalPages}
              totalElements={data.totalElements}
              onPageChange={setPage}
            />
          </div>
        </div>
      )}
    </div>
  );
};
