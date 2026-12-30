import React from 'react';
import {
  CheckCircle2,
  XCircle,
  Clock,
  Loader2,
  AlertTriangle,
  RotateCcw,
  Ban,
  PauseCircle,
  ShieldAlert,
  Archive,
  FileEdit,
} from 'lucide-react';

const STATUS_STYLES: Record<string, { bg: string; text: string; ring: string; icon: React.FC<{ className?: string }> }> = {
  ACTIVE: { bg: 'bg-emerald-50', text: 'text-emerald-700', ring: 'ring-emerald-600/20', icon: CheckCircle2 },
  PUBLISHED: { bg: 'bg-emerald-50', text: 'text-emerald-700', ring: 'ring-emerald-600/20', icon: CheckCircle2 },
  COMPLETED: { bg: 'bg-emerald-50', text: 'text-emerald-700', ring: 'ring-emerald-600/20', icon: CheckCircle2 },
  SUCCEEDED: { bg: 'bg-emerald-50', text: 'text-emerald-700', ring: 'ring-emerald-600/20', icon: CheckCircle2 },
  DRAFT: { bg: 'bg-slate-100', text: 'text-slate-700', ring: 'ring-slate-500/20', icon: FileEdit },
  INACTIVE: { bg: 'bg-amber-50', text: 'text-amber-700', ring: 'ring-amber-600/20', icon: PauseCircle },
  ARCHIVED: { bg: 'bg-slate-100', text: 'text-slate-600', ring: 'ring-slate-400/20', icon: Archive },
  RUNNING: { bg: 'bg-blue-50', text: 'text-blue-700', ring: 'ring-blue-600/20', icon: Loader2 },
  READY: { bg: 'bg-sky-50', text: 'text-sky-700', ring: 'ring-sky-600/20', icon: Clock },
  PENDING: { bg: 'bg-slate-100', text: 'text-slate-600', ring: 'ring-slate-400/20', icon: Clock },
  WAITING_MANUAL: { bg: 'bg-indigo-50', text: 'text-indigo-700', ring: 'ring-indigo-600/20', icon: ShieldAlert },
  RETRY_SCHEDULED: { bg: 'bg-amber-50', text: 'text-amber-700', ring: 'ring-amber-600/20', icon: RotateCcw },
  COMPENSATING: { bg: 'bg-orange-50', text: 'text-orange-700', ring: 'ring-orange-600/20', icon: RotateCcw },
  COMPENSATED: { bg: 'bg-orange-50', text: 'text-orange-800', ring: 'ring-orange-600/20', icon: AlertTriangle },
  FAILED: { bg: 'bg-rose-50', text: 'text-rose-700', ring: 'ring-rose-600/20', icon: XCircle },
  CANCELLED: { bg: 'bg-slate-100', text: 'text-slate-600', ring: 'ring-slate-500/20', icon: Ban },
  SKIPPED: { bg: 'bg-slate-100', text: 'text-slate-500', ring: 'ring-slate-400/20', icon: Ban },
};

export const StatusBadge: React.FC<{ status?: string | null; className?: string }> = ({ status, className = '' }) => {
  const key = (status || 'PENDING').toUpperCase();
  const cfg = STATUS_STYLES[key] || STATUS_STYLES.PENDING;
  const Icon = cfg.icon;
  const spinning = key === 'RUNNING' || key === 'COMPENSATING';
  return (
    <span
      className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-semibold ring-1 ring-inset ${cfg.bg} ${cfg.text} ${cfg.ring} ${className}`}
    >
      <Icon className={`h-3.5 w-3.5 ${spinning ? 'animate-spin' : ''}`} />
      {key.replace(/_/g, ' ')}
    </span>
  );
};
