import React, { useEffect, useState, useCallback } from 'react';
import { Download, BarChart3, AlertTriangle } from 'lucide-react';
import { ResponsiveContainer, BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip } from 'recharts';
import { api, extractErrorMessage, TOKEN_KEYS } from '../lib/api';
import { FailureHotspot, StepPerformance } from '../types/api';
import { ErrorBanner, PageLoader } from '../components/States';
import { formatDuration } from '../lib/format';

export const ReportsPage: React.FC = () => {
  const [steps, setSteps] = useState<StepPerformance[]>([]);
  const [failures, setFailures] = useState<FailureHotspot[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError(null);
    setLoading(true);
    try {
      const [sRes, fRes] = await Promise.all([
        api.get<StepPerformance[]>('/reports/step-performance'),
        api.get<FailureHotspot[]>('/reports/failures'),
      ]);
      setSteps(sRes.data);
      setFailures(fRes.data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const exportCsv = async () => {
    try {
      const token = localStorage.getItem(TOKEN_KEYS.access);
      const res = await fetch('/api/v1/reports/export', {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (!res.ok) throw new Error('Export failed');
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'nexflow-executions-report.csv';
      a.click();
      URL.revokeObjectURL(url);
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  if (loading) return <PageLoader label="Aggregating analytical reports..." />;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Analytics & Reports</h1>
          <p className="mt-1 text-sm text-slate-500">
            SQL-aggregated step latency, retry effectiveness, and failure hotspots powered by Spring JdbcTemplate.
          </p>
        </div>
        <button onClick={exportCsv} className="btn-primary">
          <Download className="h-4 w-4" /> Export Executions CSV
        </button>
      </div>

      {error && <ErrorBanner message={error} onRetry={load} />}

      {/* Step Latency Chart */}
      <div className="card p-5">
        <div className="mb-4 flex items-center gap-2">
          <BarChart3 className="h-4 w-4 text-brand-600" />
          <h2 className="text-base font-bold text-slate-900">Average Step Duration (ms)</h2>
        </div>
        <div className="h-80">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={steps} margin={{ top: 10, right: 20, left: 0, bottom: 30 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" />
              <XAxis dataKey="stepName" tick={{ fontSize: 11, fill: '#64748B' }} angle={-18} textAnchor="end" interval={0} />
              <YAxis tick={{ fontSize: 11, fill: '#64748B' }} />
              <Tooltip contentStyle={{ borderRadius: 10, borderColor: '#E2E8F0', fontSize: 12 }} />
              <Bar dataKey="avgDurationMs" name="Avg Duration (ms)" fill="#2563EB" radius={[6, 6, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      </div>

      {/* Step Performance Table */}
      <div className="card overflow-hidden">
        <div className="border-b border-slate-200 px-5 py-4">
          <h2 className="text-base font-bold text-slate-900">Step Reliability & Retry Breakdown</h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <tr>
                <th className="px-5 py-3">Step Name</th>
                <th className="px-5 py-3">Handler</th>
                <th className="px-5 py-3">Total Runs</th>
                <th className="px-5 py-3">Failed</th>
                <th className="px-5 py-3">Retries</th>
                <th className="px-5 py-3">Avg Latency</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {steps.map((s) => (
                <tr key={`${s.stepName}-${s.handlerKey}`} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-semibold text-slate-900">{s.stepName}</td>
                  <td className="px-5 py-3 font-mono text-xs text-slate-500">{s.handlerKey}</td>
                  <td className="px-5 py-3 font-semibold text-slate-800">{s.totalRuns}</td>
                  <td className="px-5 py-3 font-semibold text-rose-600">{s.failedRuns}</td>
                  <td className="px-5 py-3 font-semibold text-amber-600">{s.totalRetries}</td>
                  <td className="px-5 py-3 font-mono text-xs text-slate-600">{formatDuration(s.avgDurationMs)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* Failure Hotspots */}
      <div className="card overflow-hidden">
        <div className="flex items-center gap-2 border-b border-slate-200 px-5 py-4">
          <AlertTriangle className="h-4 w-4 text-rose-600" />
          <h2 className="text-base font-bold text-slate-900">Failure Hotspots</h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <tr>
                <th className="px-5 py-3">Workflow</th>
                <th className="px-5 py-3">Step</th>
                <th className="px-5 py-3">Failure Type</th>
                <th className="px-5 py-3">Count</th>
                <th className="px-5 py-3">Last Error</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {failures.map((f, idx) => (
                <tr key={idx} className="hover:bg-slate-50">
                  <td className="px-5 py-3">
                    <div className="font-semibold text-slate-900">{f.workflowName}</div>
                    <div className="font-mono text-[11px] text-slate-400">{f.workflowCode}</div>
                  </td>
                  <td className="px-5 py-3 text-xs font-medium text-slate-700">{f.stepName}</td>
                  <td className="px-5 py-3">
                    <span className="rounded bg-rose-50 px-2 py-0.5 font-mono text-[11px] font-bold text-rose-700">
                      {f.failureType}
                    </span>
                  </td>
                  <td className="px-5 py-3 font-bold text-slate-900">{f.failureCount}</td>
                  <td className="max-w-sm truncate px-5 py-3 text-xs text-slate-500">{f.lastError}</td>
                </tr>
              ))}
              {failures.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-5 py-8 text-center text-xs text-slate-500">
                    No active failure hotspots recorded.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
