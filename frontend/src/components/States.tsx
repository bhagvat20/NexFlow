import React from 'react';
import { AlertCircle, Inbox, Loader2 } from 'lucide-react';

export const PageLoader: React.FC<{ label?: string }> = ({ label = 'Loading data...' }) => (
  <div className="flex flex-col items-center justify-center py-16 text-slate-500">
    <Loader2 className="mb-3 h-7 w-7 animate-spin text-brand-600" />
    <p className="text-sm font-medium">{label}</p>
  </div>
);

export const EmptyState: React.FC<{
  title: string;
  description: string;
  action?: React.ReactNode;
  icon?: React.ReactNode;
}> = ({ title, description, action, icon }) => (
  <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-slate-300 bg-white px-6 py-12 text-center">
    <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-full bg-slate-100 text-slate-400">
      {icon || <Inbox className="h-6 w-6" />}
    </div>
    <h3 className="text-sm font-semibold text-slate-900">{title}</h3>
    <p className="mt-1 max-w-sm text-xs text-slate-500">{description}</p>
    {action && <div className="mt-4">{action}</div>}
  </div>
);

export const ErrorBanner: React.FC<{ message: string; onRetry?: () => void }> = ({ message, onRetry }) => (
  <div className="flex items-center justify-between gap-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800">
    <div className="flex items-center gap-2.5">
      <AlertCircle className="h-4 w-4 shrink-0 text-rose-600" />
      <span>{message}</span>
    </div>
    {onRetry && (
      <button onClick={onRetry} className="shrink-0 text-xs font-semibold text-rose-700 underline hover:text-rose-900">
        Retry
      </button>
    )}
  </div>
);

export const PaginationBar: React.FC<{
  page: number;
  totalPages: number;
  totalElements: number;
  onPageChange: (next: number) => void;
}> = ({ page, totalPages, totalElements, onPageChange }) => {
  if (totalPages <= 1) return null;
  return (
    <div className="flex items-center justify-between border-t border-slate-200 px-5 py-3 text-xs text-slate-600">
      <span>
        Showing page <strong className="text-slate-900">{page + 1}</strong> of{' '}
        <strong className="text-slate-900">{Math.max(1, totalPages)}</strong> ({totalElements} total)
      </span>
      <div className="flex gap-2">
        <button
          disabled={page <= 0}
          onClick={() => onPageChange(page - 1)}
          className="btn-secondary px-3 py-1.5 text-xs"
        >
          Previous
        </button>
        <button
          disabled={page + 1 >= totalPages}
          onClick={() => onPageChange(page + 1)}
          className="btn-secondary px-3 py-1.5 text-xs"
        >
          Next
        </button>
      </div>
    </div>
  );
};
