import React, { useCallback, useEffect, useState } from 'react';
import { Database, HardDrive, Play, RefreshCw, Table2 } from 'lucide-react';
import { api } from '../lib/api';

interface TableStat {
  tableName: string;
  rowCount: number;
}

interface DbInfo {
  databaseName: string;
  engine: string;
  location: string;
  isLocal: boolean;
  totalTables: number;
  totalRows: number;
  tables: TableStat[];
}

interface TableData {
  tableName: string;
  columns: string[];
  rows: Record<string, any>[];
  totalRows: number;
}

const SAMPLE_QUERIES = [
  { label: 'All Workflows', sql: 'SELECT id, code, name, category, status, created_at FROM workflows ORDER BY id' },
  { label: 'Recent Executions', sql: 'SELECT id, execution_key, workflow_id, status, trigger_type, started_at, completed_at FROM workflow_executions ORDER BY id DESC LIMIT 20' },
  { label: 'Users & Roles', sql: 'SELECT id, email, full_name, job_title, active, created_at FROM users ORDER BY id' },
  { label: 'Audit Logs', sql: 'SELECT id, action, actor_email, entity_type, summary, created_at FROM audit_logs ORDER BY id DESC LIMIT 20' },
];

export const DatabaseExplorerPage: React.FC = () => {
  const [info, setInfo] = useState<DbInfo | null>(null);
  const [selectedTable, setSelectedTable] = useState('workflows');
  const [tableData, setTableData] = useState<TableData | null>(null);
  const [mode, setMode] = useState<'tables' | 'sql'>('tables');
  const [sql, setSql] = useState(SAMPLE_QUERIES[0].sql);
  const [queryRes, setQueryRes] = useState<{ columns: string[]; rows: Record<string, any>[]; rowCount: number } | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);

  const loadInfo = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const { data } = await api.get<DbInfo>('/database/info');
      setInfo(data);
      if (data.tables.length > 0 && !data.tables.some((t) => t.tableName === selectedTable)) {
        setSelectedTable(data.tables[0].tableName);
      }
    } catch (err: any) {
      setError(err?.response?.data?.message || 'Failed to load database info');
    } finally {
      setLoading(false);
    }
  }, [selectedTable]);

  const loadTable = useCallback(async (tbl: string) => {
    try {
      const { data } = await api.get<TableData>(`/database/tables/${tbl}?limit=50`);
      setTableData(data);
    } catch (err: any) {
      setError(err?.response?.data?.message || `Failed to load table ${tbl}`);
    }
  }, []);

  useEffect(() => {
    loadInfo();
  }, [loadInfo]);

  useEffect(() => {
    if (info && selectedTable) loadTable(selectedTable);
  }, [info, selectedTable, loadTable]);

  const runSql = async (customSql?: string) => {
    setError('');
    try {
      const { data } = await api.post('/database/query', { sql: customSql ?? sql });
      setQueryRes(data);
    } catch (err: any) {
      setError(err?.response?.data?.message || 'Query failed');
      setQueryRes(null);
    }
  };

  const renderGrid = (columns: string[], rows: Record<string, any>[]) => (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-xs">
        <thead className="border-b border-slate-200 bg-slate-50 text-[11px] uppercase tracking-wider text-slate-500">
          <tr>
            {columns.map((c) => (
              <th key={c} className="whitespace-nowrap px-4 py-2.5 font-semibold">{c}</th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {rows.length === 0 ? (
            <tr>
              <td colSpan={Math.max(1, columns.length)} className="px-4 py-8 text-center text-slate-400">
                No rows in this table.
              </td>
            </tr>
          ) : (
            rows.map((r, idx) => (
              <tr key={idx} className="hover:bg-slate-50">
                {columns.map((c) => (
                  <td key={c} className="max-w-xs truncate whitespace-nowrap px-4 py-2 font-mono text-slate-700">
                    {r[c] === null || r[c] === undefined ? <span className="text-slate-300">NULL</span> : String(r[c])}
                  </td>
                ))}
              </tr>
            ))
          )}
        </tbody>
      </table>
    </div>
  );

  if (loading) {
    return <div className="py-20 text-center text-sm text-slate-500">Loading NexFlow database explorer...</div>;
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Database Explorer</h1>
          <p className="text-sm text-slate-500">Browse live local NexFlow tables and run safe read-only SQL — no connection string needed.</p>
        </div>
        <div className="flex flex-wrap gap-2">
          <button
            onClick={() => setMode('tables')}
            className={`inline-flex items-center gap-2 rounded-lg px-4 py-2 text-sm font-semibold ${
              mode === 'tables' ? 'bg-navy-900 text-white' : 'border border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
            }`}
          >
            <Table2 className="h-4 w-4" /> Browse Tables
          </button>
          <button
            onClick={() => setMode('sql')}
            className={`inline-flex items-center gap-2 rounded-lg px-4 py-2 text-sm font-semibold ${
              mode === 'sql' ? 'bg-brand-600 text-white' : 'border border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
            }`}
          >
            <Play className="h-4 w-4" /> SQL Runner
          </button>
          <button
            onClick={() => { loadInfo(); if (selectedTable) loadTable(selectedTable); }}
            className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
          >
            <RefreshCw className="h-4 w-4" /> Refresh
          </button>
        </div>
      </div>

      {info && (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <div className="rounded-xl border border-slate-200 bg-white p-4">
            <div className="flex items-center gap-2 text-xs font-semibold uppercase text-slate-500"><Database className="h-4 w-4 text-brand-600" /> Database</div>
            <div className="mt-2 text-lg font-bold text-slate-900">{info.databaseName}</div>
            <div className="text-xs text-slate-500">{info.engine}</div>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-4">
            <div className="flex items-center gap-2 text-xs font-semibold uppercase text-slate-500"><Table2 className="h-4 w-4 text-emerald-600" /> Tables / Rows</div>
            <div className="mt-2 text-lg font-bold text-slate-900">{info.totalTables} / {info.totalRows}</div>
            <div className="text-xs text-emerald-600 font-medium">100% Local Embedded DB</div>
          </div>
          <div className="rounded-xl border border-slate-200 bg-white p-4 sm:col-span-2">
            <div className="flex items-center gap-2 text-xs font-semibold uppercase text-slate-500"><HardDrive className="h-4 w-4 text-navy-900" /> Local File Path</div>
            <div className="mt-2 break-all font-mono text-xs font-semibold text-brand-700">{info.location}</div>
            <div className="text-xs text-slate-500">Stored directly on your PC E: drive</div>
          </div>
        </div>
      )}

      {error && (
        <div className="rounded-lg border border-rose-200 bg-rose-50 px-4 py-2.5 text-sm font-medium text-rose-700">
          {error}
        </div>
      )}

      {mode === 'tables' && info ? (
        <div className="grid grid-cols-1 gap-5 lg:grid-cols-4">
          <div className="overflow-hidden rounded-xl border border-slate-200 bg-white lg:col-span-1">
            <div className="bg-navy-900 px-4 py-3 text-xs font-bold uppercase tracking-wider text-white">
              Tables ({info.tables.length})
            </div>
            <div className="max-h-[500px] divide-y divide-slate-100 overflow-y-auto">
              {info.tables.map((t) => (
                <button
                  key={t.tableName}
                  onClick={() => setSelectedTable(t.tableName)}
                  className={`flex w-full items-center justify-between px-4 py-2.5 text-left text-xs transition ${
                    selectedTable === t.tableName ? 'bg-blue-50 font-bold text-brand-700' : 'text-slate-700 hover:bg-slate-50'
                  }`}
                >
                  <span className="truncate font-mono">{t.tableName}</span>
                  <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-bold text-slate-600">{t.rowCount}</span>
                </button>
              ))}
            </div>
          </div>
          <div className="overflow-hidden rounded-xl border border-slate-200 bg-white lg:col-span-3">
            <div className="border-b border-slate-100 px-5 py-3.5">
              <div className="font-mono text-sm font-bold text-slate-900">{selectedTable}</div>
              <div className="text-xs text-slate-500">Showing up to 50 rows of {tableData?.totalRows ?? 0} total rows</div>
            </div>
            {tableData ? renderGrid(tableData.columns, tableData.rows) : <div className="p-8 text-center text-xs text-slate-400">Loading rows...</div>}
          </div>
        </div>
      ) : (
        <div className="space-y-4">
          <div className="rounded-xl border border-slate-200 bg-white p-5">
            <div className="mb-3 flex flex-wrap gap-2">
              {SAMPLE_QUERIES.map((q) => (
                <button
                  key={q.label}
                  onClick={() => { setSql(q.sql); runSql(q.sql); }}
                  className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs font-semibold text-slate-800 hover:border-brand-500 hover:bg-blue-50"
                >
                  {q.label}
                </button>
              ))}
            </div>
            <textarea
              className="w-full rounded-lg border border-slate-200 p-3 font-mono text-xs focus:border-brand-500 focus:outline-none"
              rows={3}
              value={sql}
              onChange={(e) => setSql(e.target.value)}
            />
            <div className="mt-3 flex items-center justify-between">
              <span className="text-xs text-slate-500">Read-only SELECT queries only (max 100 rows)</span>
              <button
                onClick={() => runSql()}
                className="inline-flex items-center gap-2 rounded-lg bg-brand-600 px-4 py-2 text-sm font-semibold text-white hover:bg-brand-700"
              >
                <Play className="h-4 w-4" /> Run Query
              </button>
            </div>
          </div>
          {queryRes && (
            <div className="overflow-hidden rounded-xl border border-slate-200 bg-white">
              <div className="border-b border-slate-100 px-5 py-2.5 text-xs font-semibold text-slate-600">
                Returned {queryRes.rowCount} row(s)
              </div>
              {renderGrid(queryRes.columns, queryRes.rows)}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
