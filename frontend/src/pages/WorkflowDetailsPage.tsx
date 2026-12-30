import React, { useEffect, useState, useCallback } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import {
  ArrowLeft,
  Play,
  PenTool,
  Power,
  Archive,
  GitBranch,
  History,
  X,
  Clock,
  ShieldCheck,
} from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { ExecutionSummary, PageResponse, WorkflowDetail } from '../types/api';
import { StatusBadge } from '../components/StatusBadge';
import { DagPreview } from '../components/DagPreview';
import { ErrorBanner, PageLoader } from '../components/States';
import { formatDateTime, formatDuration } from '../lib/format';
import { useAuth } from '../context/AuthContext';

export const WorkflowDetailsPage: React.FC = () => {
  const { id } = useParams();
  const navigate = useNavigate();
  const { isAdmin, isManagerOrAbove } = useAuth();

  const [workflow, setWorkflow] = useState<WorkflowDetail | null>(null);
  const [executions, setExecutions] = useState<ExecutionSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [runModalOpen, setRunModalOpen] = useState(false);

  // Run modal state
  const [idempotencyKey, setIdempotencyKey] = useState('');
  const [payloadText, setPayloadText] = useState('{\n  "orderId": "ORD-90124",\n  "amount": 349.50,\n  "currency": "USD"\n}');
  const [simFailSteps, setSimFailSteps] = useState<string[]>([]);
  const [autoCompensate, setAutoCompensate] = useState(false);
  const [running, setRunning] = useState(false);

  const load = useCallback(async () => {
    if (!id) return;
    setError(null);
    try {
      const [wfRes, exRes] = await Promise.all([
        api.get<WorkflowDetail>(`/workflows/${id}`),
        api.get<PageResponse<ExecutionSummary>>(`/executions?workflowId=${id}&page=0&size=10`),
      ]);
      setWorkflow(wfRes.data);
      setExecutions(exRes.data.content);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  const handleAction = async (action: 'activate' | 'deactivate' | 'archive') => {
    if (!workflow) return;
    setError(null);
    try {
      await api.post(`/workflows/${workflow.id}/${action}`);
      load();
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const triggerRun = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!workflow) return;
    setError(null);
    let parsed: Record<string, unknown> = {};
    try {
      parsed = JSON.parse(payloadText || '{}');
    } catch {
      setError('Payload must be valid JSON.');
      return;
    }
    setRunning(true);
    try {
      const res = await api.post(`/workflows/${workflow.id}/execute`, {
        idempotencyKey: idempotencyKey.trim() || undefined,
        payload: parsed,
        simulateFailSteps: simFailSteps,
        autoCompensateOnFailure: autoCompensate,
      });
      setRunModalOpen(false);
      navigate(`/executions/${res.data.id}`);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setRunning(false);
    }
  };

  if (loading) return <PageLoader label="Loading workflow details..." />;
  if (!workflow) return <ErrorBanner message={error || 'Workflow not found.'} />;

  const activeSteps = workflow.activeVersion?.steps || [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <Link to="/workflows" className="mb-1 inline-flex items-center gap-1 text-xs font-medium text-slate-500 hover:text-brand-600">
            <ArrowLeft className="h-3.5 w-3.5" /> Back to Workflows
          </Link>
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="text-2xl font-bold tracking-tight text-slate-900">{workflow.name}</h1>
            <StatusBadge status={workflow.status} />
          </div>
          <p className="mt-1 text-sm text-slate-500">{workflow.description || 'No description provided.'}</p>
          <div className="mt-2 flex flex-wrap items-center gap-3 text-xs text-slate-500">
            <span className="font-mono font-semibold text-slate-700">{workflow.code}</span>
            <span>·</span>
            <span>Version v{workflow.currentVersionNumber}</span>
            <span>·</span>
            <span>Category: {workflow.category}</span>
            {workflow.defaultRetryPolicyName && (
              <>
                <span>·</span>
                <span className="inline-flex items-center gap-1">
                  <ShieldCheck className="h-3.5 w-3.5 text-brand-600" /> {workflow.defaultRetryPolicyName}
                </span>
              </>
            )}
            {workflow.scheduleEnabled && workflow.scheduleCron && (
              <>
                <span>·</span>
                <span className="inline-flex items-center gap-1 font-mono text-blue-700">
                  <Clock className="h-3.5 w-3.5" /> {workflow.scheduleCron}
                </span>
              </>
            )}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {isManagerOrAbove && workflow.status === 'ACTIVE' && (
            <button
              onClick={() => {
                setSimFailSteps([]);
                setAutoCompensate(false);
                setIdempotencyKey(`REQ-${Date.now()}`);
                setRunModalOpen(true);
              }}
              className="btn-primary"
            >
              <Play className="h-4 w-4" /> Execute Workflow
            </button>
          )}
          {isAdmin && workflow.status !== 'ARCHIVED' && (
            <>
              <Link to={`/workflows/${workflow.id}/designer`} className="btn-secondary">
                <PenTool className="h-4 w-4" /> Edit Design
              </Link>
              <button
                onClick={() => handleAction(workflow.status === 'ACTIVE' ? 'deactivate' : 'activate')}
                className="btn-secondary"
              >
                <Power className="h-4 w-4" /> {workflow.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
              </button>
              <button onClick={() => handleAction('archive')} className="btn-secondary text-rose-600 hover:bg-rose-50">
                <Archive className="h-4 w-4" /> Archive
              </button>
            </>
          )}
        </div>
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}

      {/* DAG Visualization */}
      <div className="card p-5">
        <div className="mb-3 flex items-center gap-2">
          <GitBranch className="h-4 w-4 text-brand-600" />
          <h2 className="text-base font-bold text-slate-900">Active DAG Architecture (v{workflow.currentVersionNumber})</h2>
        </div>
        <DagPreview steps={activeSteps} />
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Recent Executions */}
        <div className="card overflow-hidden lg:col-span-8">
          <div className="border-b border-slate-200 px-5 py-4">
            <h2 className="text-base font-bold text-slate-900">Recent Executions</h2>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-5 py-3">Key</th>
                  <th className="px-5 py-3">Version</th>
                  <th className="px-5 py-3">Status</th>
                  <th className="px-5 py-3">Duration</th>
                  <th className="px-5 py-3">Started</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {executions.map((ex) => (
                  <tr key={ex.id} className="hover:bg-slate-50">
                    <td className="px-5 py-3">
                      <Link to={`/executions/${ex.id}`} className="font-mono text-xs font-semibold text-brand-600 hover:underline">
                        {ex.executionKey}
                      </Link>
                    </td>
                    <td className="px-5 py-3 font-mono text-xs text-slate-600">v{ex.versionNumber}</td>
                    <td className="px-5 py-3">
                      <StatusBadge status={ex.status} />
                    </td>
                    <td className="px-5 py-3 font-mono text-xs text-slate-600">{formatDuration(ex.durationMs)}</td>
                    <td className="px-5 py-3 text-xs text-slate-500">{formatDateTime(ex.startedAt || ex.createdAt)}</td>
                  </tr>
                ))}
                {executions.length === 0 && (
                  <tr>
                    <td colSpan={5} className="px-5 py-8 text-center text-xs text-slate-500">
                      No runs recorded for this workflow yet.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>

        {/* Version History */}
        <div className="card p-5 lg:col-span-4">
          <div className="mb-3 flex items-center gap-2">
            <History className="h-4 w-4 text-brand-600" />
            <h2 className="text-base font-bold text-slate-900">Version History</h2>
          </div>
          <div className="space-y-3">
            {workflow.versions.map((v) => (
              <div key={v.id} className="rounded-lg border border-slate-200 p-3">
                <div className="flex items-center justify-between">
                  <span className="font-mono text-xs font-bold text-slate-900">v{v.versionNumber}</span>
                  <StatusBadge status={v.status} />
                </div>
                <p className="mt-1.5 text-xs text-slate-600">{v.changeNote || 'Snapshot'}</p>
                <div className="mt-2 flex items-center justify-between text-[11px] text-slate-400">
                  <span>{v.steps.length} steps</span>
                  <span className="font-mono">#{v.definitionChecksum?.slice(0, 8)}</span>
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Execute Workflow Modal */}
      {runModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-navy-950/60 p-4">
          <form onSubmit={triggerRun} className="card w-full max-w-xl overflow-hidden shadow-elevated">
            <div className="flex items-center justify-between border-b border-slate-200 px-5 py-4">
              <div>
                <h3 className="text-base font-bold text-slate-900">Execute {workflow.name}</h3>
                <p className="text-xs text-slate-500">Runs asynchronously on v{workflow.currentVersionNumber} with idempotency protection.</p>
              </div>
              <button type="button" onClick={() => setRunModalOpen(false)} className="text-slate-400 hover:text-slate-700">
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="space-y-4 p-5">
              <div>
                <label className="label">Idempotency Key (Prevents Duplicate Runs)</label>
                <input
                  className="input font-mono"
                  value={idempotencyKey}
                  onChange={(e) => setIdempotencyKey(e.target.value)}
                  placeholder="Optional unique request key"
                />
              </div>

              <div>
                <label className="label">Input Context Payload (JSON)</label>
                <textarea
                  rows={4}
                  className="input font-mono text-xs"
                  value={payloadText}
                  onChange={(e) => setPayloadText(e.target.value)}
                />
              </div>

              <div>
                <label className="label">Simulate Failure (Optional — For Testing Retries & Recovery)</label>
                <div className="flex flex-wrap gap-2">
                  {activeSteps
                    .filter((s) => s.stepType === 'AUTOMATIC')
                    .map((s) => {
                      const active = simFailSteps.includes(s.stepCode);
                      return (
                        <button
                          key={s.stepCode}
                          type="button"
                          onClick={() =>
                            setSimFailSteps((prev) =>
                              prev.includes(s.stepCode) ? prev.filter((c) => c !== s.stepCode) : [...prev, s.stepCode]
                            )
                          }
                          className={`rounded-full border px-3 py-1 font-mono text-[11px] font-medium transition ${
                            active
                              ? 'border-rose-500 bg-rose-50 text-rose-700'
                              : 'border-slate-200 bg-white text-slate-600 hover:border-slate-300'
                          }`}
                        >
                          {s.stepCode}
                        </button>
                      );
                    })}
                </div>
              </div>

              <label className="inline-flex cursor-pointer items-center gap-2 text-xs font-medium text-slate-700">
                <input
                  type="checkbox"
                  checked={autoCompensate}
                  onChange={(e) => setAutoCompensate(e.target.checked)}
                  className="h-4 w-4 rounded border-slate-300 text-brand-600"
                />
                Automatically execute Saga compensation if retries are exhausted
              </label>
            </div>

            <div className="flex items-center justify-end gap-2 border-t border-slate-200 bg-slate-50 px-5 py-3">
              <button type="button" onClick={() => setRunModalOpen(false)} className="btn-secondary">
                Cancel
              </button>
              <button type="submit" disabled={running} className="btn-primary">
                <Play className="h-4 w-4" /> {running ? 'Starting...' : 'Start Execution'}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
