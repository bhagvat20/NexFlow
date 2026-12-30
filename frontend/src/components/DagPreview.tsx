import React, { useMemo } from 'react';
import { GitBranch, ArrowRight, UserCheck, Cpu } from 'lucide-react';
import { StepDto, StepDefinitionRequest } from '../types/api';
import { StatusBadge } from './StatusBadge';

type DagStepLike = (StepDto | StepDefinitionRequest) & { status?: string };

export const DagPreview: React.FC<{ steps: DagStepLike[]; compact?: boolean }> = ({ steps, compact = false }) => {
  const stages = useMemo(() => {
    if (!steps.length) return [] as DagStepLike[][];
    const byCode = new Map(steps.map((s) => [s.stepCode, s]));
    const inDeg = new Map<string, number>();
    const adj = new Map<string, string[]>();
    steps.forEach((s) => {
      inDeg.set(s.stepCode, 0);
      adj.set(s.stepCode, []);
    });
    steps.forEach((s) => {
      (s.dependsOnStepCodes || []).forEach((dep) => {
        if (byCode.has(dep)) {
          adj.get(dep)!.push(s.stepCode);
          inDeg.set(s.stepCode, (inDeg.get(s.stepCode) || 0) + 1);
        }
      });
    });

    const result: DagStepLike[][] = [];
    let current = steps.filter((s) => (inDeg.get(s.stepCode) || 0) === 0).map((s) => s.stepCode);
    const visited = new Set<string>();
    while (current.length > 0) {
      result.push(current.map((c) => byCode.get(c)!).filter(Boolean));
      const next: string[] = [];
      current.forEach((c) => {
        visited.add(c);
        (adj.get(c) || []).forEach((child) => {
          const deg = (inDeg.get(child) || 0) - 1;
          inDeg.set(child, deg);
          if (deg === 0 && !visited.has(child)) next.push(child);
        });
      });
      current = next;
    }
    const leftovers = steps.filter((s) => !visited.has(s.stepCode));
    if (leftovers.length > 0) result.push(leftovers);
    return result;
  }, [steps]);

  if (!steps.length) {
    return (
      <div className="flex items-center justify-center rounded-lg border border-dashed border-slate-200 py-8 text-xs text-slate-400">
        <GitBranch className="mr-2 h-4 w-4" /> Add steps to preview the DAG execution stages
      </div>
    );
  }

  return (
    <div className="overflow-x-auto pb-2">
      <div className="flex min-w-max items-center gap-3 px-1 py-2">
        {stages.map((stage, idx) => (
          <React.Fragment key={idx}>
            <div className="flex flex-col gap-2.5">
              <div className="text-center text-[10px] font-bold uppercase tracking-wider text-slate-400">
                Stage {idx + 1} {stage.length > 1 ? '· Parallel' : ''}
              </div>
              {stage.map((step) => {
                const isManual = step.stepType === 'MANUAL';
                return (
                  <div
                    key={step.stepCode}
                    className={`rounded-xl border bg-white shadow-sm transition ${
                      compact ? 'w-44 p-2.5' : 'w-52 p-3.5'
                    } ${
                      step.status === 'FAILED'
                        ? 'border-rose-300 ring-1 ring-rose-200'
                        : step.status === 'COMPLETED'
                        ? 'border-emerald-300'
                        : step.status === 'WAITING_MANUAL'
                        ? 'border-indigo-300 ring-1 ring-indigo-200'
                        : 'border-slate-200 hover:border-brand-300'
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <span
                        className={`inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-lg ${
                          isManual ? 'bg-indigo-50 text-indigo-600' : 'bg-brand-50 text-brand-600'
                        }`}
                      >
                        {isManual ? <UserCheck className="h-3.5 w-3.5" /> : <Cpu className="h-3.5 w-3.5" />}
                      </span>
                      <span className="truncate font-mono text-[10px] font-medium text-slate-400">{step.stepCode}</span>
                    </div>
                    <p className={`mt-2 truncate font-semibold text-slate-900 ${compact ? 'text-xs' : 'text-sm'}`}>
                      {step.name}
                    </p>
                    <p className="mt-0.5 truncate text-[11px] text-slate-500">
                      {isManual ? `Manual · ${step.assignedRole || 'Operator'}` : step.handlerKey || 'generic.http'}
                    </p>
                    {step.status && (
                      <div className="mt-2">
                        <StatusBadge status={step.status} />
                      </div>
                    )}
                    {!step.status && step.compensationAction && (
                      <p className="mt-1.5 truncate font-mono text-[10px] text-amber-700">
                        ↩ {step.compensationAction}
                      </p>
                    )}
                  </div>
                );
              })}
            </div>
            {idx < stages.length - 1 && (
              <div className="flex h-full items-center pt-5 text-slate-300">
                <ArrowRight className="h-5 w-5" />
              </div>
            )}
          </React.Fragment>
        ))}
      </div>
    </div>
  );
};
