import React, { useEffect, useState, useCallback } from 'react';
import { Link, useParams } from 'react-router-dom';
import {
  ArrowLeft,
  RefreshCw,
  RotateCcw,
  Ban,
  Undo2,
  CheckCircle2,
  XCircle,
  Terminal,
  ChevronDown,
  ChevronUp,
} from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { ExecutionDetail, TaskExecution } from '../types/api';
import { StatusBadge } from '../components/StatusBadge';
import { DagPreview } from '../components/DagPreview';
import { ErrorBanner, PageLoader } from '../components/States';
import { formatDateTime, formatDuration, prettyJson } from '../lib/format';
import { useAuth } from '../context/AuthContext';

export const ExecutionDetailPage: React.FC = () => {
  const { id } = useParams();
  const { isManagerOrAbove } = useAuth();
  const [detail, setDetail] = useState<ExecutionDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [expandedTask, setExpandedTask] = useState<number | null>(null);
  const [logLevel, setLogLevel] = useState('');
  const [logSearch, setLogSearch] = useState('');
  const [toast, setToast] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!id) return;
    try {
      const res = await api.get<ExecutionDetail>(`/executions/${id}`);
      setDetail(res.data);
      setError(null);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  // Auto-poll while execution is active
  useEffect(() => {
    if (!detail) return;
    if (detail.status === 'RUNNING' || detail.status === 'PENDING' || detail.status === 'COMPENSATING') {
      const t = setInterval(load, 2000);
      return () => clearInterval(t);
    }
    const hasRetryScheduled = detail.tasks.some((tk) => tk.status === 'RETRY_SCHEDULED');
    if (hasRetryScheduled) {
      const t = setInterval(load, 2500);
      return () => clearInterval(t);
    }
  }, [detail, load]);

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast(null), 3500);
  };

  const execAction = async (path: string, message: string) => {
    setBusy(true);
    setError(null);
    try {
      await api.post(path);
      showToast(message);
      await load();
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  const manualAction = async (task: TaskExecution, action: 'complete' | 'fail') => {
    setBusy(true);
    setError(null);
    try {
      await api.post(`/tasks/${task.id}/${action}`, {
        notes: action === 'complete' ? 'Approved via Execution Monitor' : undefined,
        failureReason: action === 'fail' ? 'Rejected during manual review' : undefined,
      });
      showToast(`Manual task '${task.stepName}' ${action === 'complete' ? 'completed' : 'rejected'}.`);
      await load();
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  if (loading) return <PageLoader label="Loading execution timeline..." />;
  if (!detail) return <ErrorBanner message={error || 'Execution not found.'} />;

  const maxTaskMs = Math.max(100, ...detail.tasks.map((t) => t.durationMs || 0));
  const filteredLogs = detail.logs.filter((l) => {
    if (logLevel && l.level !== logLevel) return false;
    if (logSearch.trim() && !l.message.toLowerCase().includes(logSearch.trim().toLowerCase())) return false;
    return true;
  });

  const canCancel = isManagerOrAbove && !['COMPLETED', 'COMPENSATED', 'CANCELLED'].includes(detail.status);
  const canCompensate =
    isManagerOrAbove &&
    detail.status !== 'COMPENSATED' &&
    detail.tasks.some((t) => t.status === 'COMPLETED' && !t.compensated);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <Link to="/executions" className="mb-1 inline-flex items-center gap-1 text-xs font-medium text-slate-500 hover:text-brand-600">
            <ArrowLeft className="h-3.5 w-3.5" /> Back to Executions
          </Link>
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="font-mono text-2xl font-bold tracking-tight text-slate-900">{detail.executionKey}</h1>
            <StatusBadge status={detail.status} />
          </div>
          <p className="mt-1 text-sm text-slate-500">
            <Link to={`/workflows/${detail.workflowId}`} className="font-semibold text-brand-600 hover:underline">
              {detail.workflowName}
            </Link>{' '}
            ({detail.workflowCode} · v{detail.versionNumber}) · Triggered by {detail.triggeredByEmail} ({detail.triggerType})
          </p>
          <div className="mt-1.5 flex flex-wrap gap-3 text-xs text-slate-500">
            <span>Started: {formatDateTime(detail.startedAt)}</span>
            <span>·</span>
            <span>Duration: <strong className="font-mono text-slate-700">{formatDuration(detail.durationMs)}</strong></span>
            <span>·</span>
            <span className="font-mono">IdemKey: {detail.idempotencyKey}</span>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button onClick={load} className="btn-secondary">
            <RefreshCw className="h-4 w-4" /> Refresh
          </button>
          {canCompensate && detail.status === 'FAILED' && (
            <button
              disabled={busy}
              onClick={() => execAction(`/executions/${detail.id}/compensate`, 'Saga compensation executed.')}
              className="btn-secondary border-orange-300 text-orange-700 hover:bg-orange-50"
            >
              <Undo2 className="h-4 w-4" /> Compensate
            </button>
          )}
          {canCancel && (
            <button
              disabled={busy}
              onClick={() => execAction(`/executions/${detail.id}/cancel`, 'Execution cancelled.')}
              className="btn-danger"
            >
              <Ban className="h-4 w-4" /> Cancel
            </button>
          )}
        </div>
      </div>

      {toast && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-medium text-emerald-800">
          <CheckCircle2 className="h-4 w-4 text-emerald-600" /> {toast}
        </div>
      )}
      {error && <ErrorBanner message={error} onRetry={load} />}
      {detail.errorSummary && (
        <div className="flex items-start gap-2.5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800">
          <XCircle className="mt-0.5 h-4 w-4 shrink-0 text-rose-600" />
          <div>
            <div className="font-bold">Execution Error Summary</div>
            <p className="text-xs">{detail.errorSummary}</p>
          </div>
        </div>
      )}

      {/* Live DAG Status */}
      <div className="card p-5">
        <h2 className="mb-3 text-sm font-bold text-slate-900">DAG Execution Flow</h2>
        <DagPreview
          compact
          steps={detail.tasks.map((t) => ({
            id: t.stepId,
            stepCode: t.stepCode,
            name: t.stepName,
            stepOrder: t.stepOrder,
            stepType: t.stepType,
            handlerKey: t.handlerKey,
            compensationAction: t.compensationAction,
            timeoutSeconds: 60,
            dependsOnStepCodes: t.dependsOnStepCodes,
            status: t.status,
          }))}
        />
      </div>

      {/* Timeline & Task Breakdown */}
      <div className="card overflow-hidden">
        <div className="border-b border-slate-200 px-5 py-4">
          <h2 className="text-base font-bold text-slate-900">Task Execution Timeline</h2>
          <p className="text-xs text-slate-500">Click any step to inspect payloads, idempotency key, compensation output, and retry attempts.</p>
        </div>
        <div className="divide-y divide-slate-100">
          {detail.tasks.map((t) => {
            const expanded = expandedTask === t.id;
            const barWidth = t.durationMs ? Math.max(6, Math.min(100, (t.durationMs / maxTaskMs) * 100)) : 4;
            return (
              <div key={t.id} className="p-4 transition hover:bg-slate-50/70">
                <div className="flex flex-wrap items-center gap-4">
                  <div className="min-w-[210px] flex-1">
                    <div className="flex items-center gap-2">
                      <span className="flex h-6 w-6 items-center justify-center rounded-md bg-slate-100 font-mono text-[11px] font-bold text-slate-700">
                        {t.stepOrder}
                      </span>
                      <span className="text-sm font-semibold text-slate-900">{t.stepName}</span>
                      <span className="font-mono text-[10px] text-slate-400">{t.stepCode}</span>
                    </div>
                    <div className="mt-1 flex items-center gap-2 pl-8 text-[11px] text-slate-500">
                      <span>{t.stepType === 'MANUAL' ? 'Manual Task' : t.handlerKey}</span>
                      <span>·</span>
                      <span>Attempts: {t.attemptCount}/{t.maxAttempts}</span>
                      {t.compensationAction && (
                        <>
                          <span>·</span>
                          <span className="font-mono text-amber-700">↩ {t.compensationAction}</span>
                        </>
                      )}
                    </div>
                  </div>

                  {/* Duration Bar */}
                  <div className="hidden w-40 md:block">
                    <div className="h-2 w-full overflow-hidden rounded-full bg-slate-100">
                      <div
                        className={`h-full rounded-full ${
                          t.status === 'FAILED'
                            ? 'bg-rose-500'
                            : t.status === 'COMPENSATED'
                            ? 'bg-orange-500'
                            : t.status === 'COMPLETED'
                            ? 'bg-brand-600'
                            : 'bg-slate-300'
                        }`}
                        style={{ width: `${barWidth}%` }}
                      />
                    </div>
                    <div className="mt-1 text-right font-mono text-[10px] text-slate-500">{formatDuration(t.durationMs)}</div>
                  </div>

                  <StatusBadge status={t.status} />

                  <div className="flex items-center gap-1.5">
                    {isManagerOrAbove && (t.status === 'FAILED' || t.status === 'RETRY_SCHEDULED') && (
                      <button
                        disabled={busy}
                        onClick={() => execAction(`/tasks/${t.id}/retry`, `Manual retry queued for ${t.stepName}.`)}
                        className="btn-primary px-2.5 py-1.5 text-xs"
                      >
                        <RotateCcw className="h-3.5 w-3.5" /> Retry
                      </button>
                    )}
                    {t.status === 'WAITING_MANUAL' && (
                      <>
                        <button
                          disabled={busy}
                          onClick={() => manualAction(t, 'complete')}
                          className="btn-primary bg-emerald-600 px-2.5 py-1.5 text-xs hover:bg-emerald-700"
                        >
                          Approve
                        </button>
                        <button
                          disabled={busy}
                          onClick={() => manualAction(t, 'fail')}
                          className="btn-danger px-2.5 py-1.5 text-xs"
                        >
                          Reject
                        </button>
                      </>
                    )}
                    <button
                      onClick={() => setExpandedTask(expanded ? null : t.id)}
                      className="rounded-lg border border-slate-200 p-1.5 text-slate-500 hover:bg-white hover:text-slate-900"
                    >
                      {expanded ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
                    </button>
                  </div>
                </div>

                {expanded && (
                  <div className="mt-4 grid grid-cols-1 gap-4 rounded-xl border border-slate-200 bg-slate-50 p-4 lg:grid-cols-2">
                    <div className="space-y-2 text-xs">
                      <div>
                        <span className="font-semibold text-slate-600">Idempotency Key:</span>{' '}
                        <code className="rounded bg-white px-1.5 py-0.5 font-mono text-[11px] text-slate-800">{t.idempotencyKey}</code>
                      </div>
                      {t.errorMessage && (
                        <div className="rounded-lg border border-rose-200 bg-rose-50 p-2.5 text-rose-800">
                          <div className="font-bold">{t.failureType || 'ERROR'}</div>
                          <div>{t.errorMessage}</div>
                        </div>
                      )}
                      {t.compensated && t.compensationOutput && (
                        <div className="rounded-lg border border-orange-200 bg-orange-50 p-2.5 text-orange-800">
                          <div className="font-bold">Compensation Output</div>
                          <div>{t.compensationOutput}</div>
                        </div>
                      )}
                      <div>
                        <div className="mb-1 font-semibold text-slate-600">Task Output JSON</div>
                        <pre className="max-h-40 overflow-auto rounded-lg bg-navy-900 p-3 font-mono text-[11px] text-blue-100">
                          {prettyJson(t.outputJson) || '// No output yet'}
                        </pre>
                      </div>
                    </div>

                    <div className="text-xs">
                      <div className="mb-2 font-semibold text-slate-600">Retry History ({t.retryAttempts.length})</div>
                      {t.retryAttempts.length === 0 ? (
                        <div className="rounded-lg border border-dashed border-slate-300 bg-white p-4 text-center text-slate-400">
                          No retry attempts recorded for this task.
                        </div>
                      ) : (
                        <div className="space-y-2">
                          {t.retryAttempts.map((r) => (
                            <div key={r.id} className="rounded-lg border border-slate-200 bg-white p-2.5">
                              <div className="flex items-center justify-between">
                                <span className="font-mono font-bold text-slate-800">Attempt #{r.attemptNumber}</span>
                                <StatusBadge status={r.status} />
                              </div>
                              <div className="mt-1 flex justify-between text-[11px] text-slate-500">
                                <span>Source: {r.triggerSource}</span>
                                <span>Backoff: {formatDuration(r.delayAppliedMs)}</span>
                              </div>
                              {r.errorMessage && <p className="mt-1 text-[11px] text-rose-600">{r.errorMessage}</p>}
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </div>

      {/* Execution Logs */}
      <div className="card overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200 px-5 py-4">
          <div className="flex items-center gap-2">
            <Terminal className="h-4 w-4 text-brand-600" />
            <h2 className="text-base font-bold text-slate-900">Execution Logs ({filteredLogs.length})</h2>
          </div>
          <div className="flex items-center gap-2">
            <input
              className="input w-48 py-1.5 text-xs"
              placeholder="Filter logs..."
              value={logSearch}
              onChange={(e) => setLogSearch(e.target.value)}
            />
            <select
              className="input w-32 py-1.5 text-xs"
              value={logLevel}
              onChange={(e) => setLogLevel(e.target.value)}
            >
              <option value="">All Levels</option>
              <option value="INFO">INFO</option>
              <option value="WARN">WARN</option>
              <option value="ERROR">ERROR</option>
            </select>
          </div>
        </div>
        <div className="max-h-80 overflow-y-auto bg-navy-950 p-4 font-mono text-xs text-slate-200">
          {filteredLogs.length === 0 ? (
            <div className="py-6 text-center text-slate-500">No log entries match your filter.</div>
          ) : (
            filteredLogs.map((l) => (
              <div key={l.id} className="flex gap-3 border-b border-navy-800/60 py-1.5 last:border-0">
                <span className="shrink-0 text-slate-500">{new Date(l.createdAt).toLocaleTimeString()}</span>
                <span
                  className={`w-12 shrink-0 font-bold ${
                    l.level === 'ERROR' ? 'text-rose-400' : l.level === 'WARN' ? 'text-amber-400' : 'text-emerald-400'
                  }`}
                >
                  {l.level}
                </span>
                <span className="w-24 shrink-0 truncate text-blue-400">[{l.category}]</span>
                <span className="flex-1 text-slate-200">{l.message}</span>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
};
