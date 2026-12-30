import React, { useEffect, useState } from 'react';
import { useNavigate, useParams, Link } from 'react-router-dom';
import {
  Plus,
  Trash2,
  ArrowUp,
  ArrowDown,
  ShieldCheck,
  Save,
  ArrowLeft,
  CheckCircle2,
  AlertTriangle,
  XCircle,
} from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import {
  HandlerInfo,
  RetryPolicy,
  StepDefinitionRequest,
  StepType,
  ValidationResult,
  WorkflowDetail,
} from '../types/api';
import { DagPreview } from '../components/DagPreview';
import { ErrorBanner, PageLoader } from '../components/States';

const EMPTY_STEP = (order: number): StepDefinitionRequest => ({
  stepCode: `STEP_${order}`,
  name: `Step ${order}`,
  description: '',
  stepOrder: order,
  stepType: 'AUTOMATIC',
  handlerKey: 'generic.http',
  compensationAction: 'WEBHOOK_COMPENSATE',
  timeoutSeconds: 60,
  assignedRole: 'OPERATOR',
  assignedUserId: null,
  retryPolicyId: null,
  dependsOnStepCodes: [],
});

export const WorkflowDesignerPage: React.FC = () => {
  const { id } = useParams();
  const isEdit = Boolean(id);
  const navigate = useNavigate();

  const [loading, setLoading] = useState(isEdit);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [handlers, setHandlers] = useState<HandlerInfo[]>([]);
  const [policies, setPolicies] = useState<RetryPolicy[]>([]);
  const [validation, setValidation] = useState<ValidationResult | null>(null);

  const [code, setCode] = useState('NEW-WORKFLOW');
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [category, setCategory] = useState('Operations');
  const [scheduleCron, setScheduleCron] = useState('');
  const [scheduleEnabled, setScheduleEnabled] = useState(false);
  const [defaultRetryPolicyId, setDefaultRetryPolicyId] = useState<number | ''>('');
  const [changeNote, setChangeNote] = useState('');
  const [steps, setSteps] = useState<StepDefinitionRequest[]>([
    {
      stepCode: 'ORDER_CREATED',
      name: 'Order Created',
      stepOrder: 1,
      stepType: 'AUTOMATIC',
      handlerKey: 'order.validate',
      compensationAction: 'ORDER_CANCEL',
      timeoutSeconds: 60,
      dependsOnStepCodes: [],
    },
    {
      stepCode: 'PAYMENT_VERIFY',
      name: 'Payment Verification',
      stepOrder: 2,
      stepType: 'AUTOMATIC',
      handlerKey: 'payment.verify',
      compensationAction: 'PAYMENT_REFUND',
      timeoutSeconds: 60,
      dependsOnStepCodes: ['ORDER_CREATED'],
    },
    {
      stepCode: 'NOTIFICATION',
      name: 'Customer Notification',
      stepOrder: 3,
      stepType: 'AUTOMATIC',
      handlerKey: 'notification.dispatch',
      compensationAction: 'NOTIFICATION_RETRACT',
      timeoutSeconds: 60,
      dependsOnStepCodes: ['PAYMENT_VERIFY'],
    },
  ]);

  useEffect(() => {
    Promise.all([
      api.get<HandlerInfo[]>('/workflows/handlers'),
      api.get<RetryPolicy[]>('/retry-policies'),
    ])
      .then(([hRes, pRes]) => {
        setHandlers(hRes.data);
        setPolicies(pRes.data);
      })
      .catch(() => {});

    if (isEdit && id) {
      api
        .get<WorkflowDetail>(`/workflows/${id}`)
        .then((res) => {
          const wf = res.data;
          setCode(wf.code);
          setName(wf.name);
          setDescription(wf.description || '');
          setCategory(wf.category);
          setScheduleCron(wf.scheduleCron || '');
          setScheduleEnabled(wf.scheduleEnabled);
          setDefaultRetryPolicyId(wf.defaultRetryPolicyId || '');
          if (wf.activeVersion?.steps.length) {
            setSteps(
              wf.activeVersion.steps.map((s) => ({
                stepCode: s.stepCode,
                name: s.name,
                description: s.description || '',
                stepOrder: s.stepOrder,
                stepType: s.stepType,
                handlerKey: s.handlerKey || 'generic.http',
                compensationAction: s.compensationAction || '',
                timeoutSeconds: s.timeoutSeconds,
                assignedRole: s.assignedRole || 'OPERATOR',
                assignedUserId: s.assignedUserId || null,
                retryPolicyId: s.retryPolicyId || null,
                dependsOnStepCodes: s.dependsOnStepCodes || [],
              }))
            );
          }
        })
        .catch((err) => setError(extractErrorMessage(err)))
        .finally(() => setLoading(false));
    }
  }, [id, isEdit]);

  const updateStep = (idx: number, patch: Partial<StepDefinitionRequest>) => {
    setSteps((prev) => prev.map((s, i) => (i === idx ? { ...s, ...patch } : s)));
    setValidation(null);
  };

  const toggleDependency = (idx: number, depCode: string) => {
    setSteps((prev) =>
      prev.map((s, i) => {
        if (i !== idx) return s;
        const set = new Set(s.dependsOnStepCodes || []);
        if (set.has(depCode)) set.delete(depCode);
        else set.add(depCode);
        return { ...s, dependsOnStepCodes: Array.from(set) };
      })
    );
    setValidation(null);
  };

  const moveStep = (idx: number, dir: -1 | 1) => {
    const target = idx + dir;
    if (target < 0 || target >= steps.length) return;
    const copy = [...steps];
    [copy[idx], copy[target]] = [copy[target], copy[idx]];
    setSteps(copy.map((s, i) => ({ ...s, stepOrder: i + 1 })));
  };

  const removeStep = (idx: number) => {
    const removedCode = steps[idx].stepCode;
    setSteps((prev) =>
      prev
        .filter((_, i) => i !== idx)
        .map((s, i) => ({
          ...s,
          stepOrder: i + 1,
          dependsOnStepCodes: (s.dependsOnStepCodes || []).filter((d) => d !== removedCode),
        }))
    );
    setValidation(null);
  };

  const addStep = () => {
    const nextOrder = steps.length + 1;
    const next = EMPTY_STEP(nextOrder);
    if (steps.length > 0) {
      next.dependsOnStepCodes = [steps[steps.length - 1].stepCode];
    }
    setSteps((prev) => [...prev, next]);
    setValidation(null);
  };

  const handleValidate = async () => {
    setError(null);
    try {
      const res = await api.post<ValidationResult>('/workflows/validate-definition', steps);
      setValidation(res.data);
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const handleSave = async (activateAfter = false) => {
    setError(null);
    if (!name.trim()) {
      setError('Workflow name is required.');
      return;
    }
    setSaving(true);
    try {
      const normalizedSteps = steps.map((s, i) => ({
        ...s,
        stepCode: s.stepCode.trim().toUpperCase().replace(/[^A-Z0-9_]/g, '_'),
        stepOrder: s.stepOrder || i + 1,
        handlerKey: s.stepType === 'AUTOMATIC' ? s.handlerKey || 'generic.http' : undefined,
        retryPolicyId: s.retryPolicyId || null,
      }));

      const payload = {
        name: name.trim(),
        description: description.trim() || undefined,
        category,
        scheduleCron: scheduleCron.trim() || undefined,
        scheduleEnabled,
        defaultRetryPolicyId: defaultRetryPolicyId === '' ? null : Number(defaultRetryPolicyId),
        changeNote: changeNote.trim() || undefined,
        steps: normalizedSteps,
      };

      const res = isEdit
        ? await api.put<WorkflowDetail>(`/workflows/${id}`, payload)
        : await api.post<WorkflowDetail>('/workflows', {
            ...payload,
            code: code.trim().toUpperCase().replace(/[^A-Z0-9_-]/g, '-'),
          });

      if (activateAfter) {
        await api.post(`/workflows/${res.data.id}/activate`);
      }
      navigate(`/workflows/${res.data.id}`);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <PageLoader label="Loading workflow definition..." />;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <Link to="/workflows" className="mb-1 inline-flex items-center gap-1 text-xs font-medium text-slate-500 hover:text-brand-600">
            <ArrowLeft className="h-3.5 w-3.5" /> Back to Workflows
          </Link>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">
            {isEdit ? `Edit Workflow · ${code}` : 'Workflow Designer'}
          </h1>
          <p className="mt-1 text-sm text-slate-500">
            Configure DAG steps, parallel dependencies, manual approvals, retry policies, and compensation actions.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button onClick={handleValidate} className="btn-secondary">
            <ShieldCheck className="h-4 w-4 text-brand-600" /> Validate DAG
          </button>
          <button disabled={saving} onClick={() => handleSave(false)} className="btn-secondary">
            <Save className="h-4 w-4" /> Save {isEdit ? 'New Version' : 'Draft'}
          </button>
          <button disabled={saving} onClick={() => handleSave(true)} className="btn-primary">
            <CheckCircle2 className="h-4 w-4" /> Save & Activate
          </button>
        </div>
      </div>

      {error && <ErrorBanner message={error} />}

      {/* Validation Banner */}
      {validation && (
        <div
          className={`rounded-xl border p-4 text-sm ${
            validation.valid ? 'border-emerald-200 bg-emerald-50 text-emerald-900' : 'border-rose-200 bg-rose-50 text-rose-900'
          }`}
        >
          <div className="flex items-center gap-2 font-bold">
            {validation.valid ? (
              <>
                <CheckCircle2 className="h-4 w-4 text-emerald-600" /> Valid DAG ({validation.executionStages.length} execution stage(s))
              </>
            ) : (
              <>
                <XCircle className="h-4 w-4 text-rose-600" /> Validation failed ({validation.errors.length} error(s))
              </>
            )}
          </div>
          {validation.errors.length > 0 && (
            <ul className="mt-2 list-disc space-y-1 pl-5 text-xs">
              {validation.errors.map((e, i) => (
                <li key={i}>{e}</li>
              ))}
            </ul>
          )}
          {validation.warnings.length > 0 && (
            <div className="mt-2 space-y-1 border-t border-black/10 pt-2 text-xs text-amber-800">
              {validation.warnings.map((w, i) => (
                <div key={i} className="flex items-center gap-1.5">
                  <AlertTriangle className="h-3.5 w-3.5 shrink-0 text-amber-600" /> {w}
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Live DAG Preview */}
      <div className="card p-5">
        <h2 className="mb-3 text-sm font-bold text-slate-900">Live DAG Execution Stage Preview</h2>
        <DagPreview steps={steps} compact />
      </div>

      {/* Metadata Form */}
      <div className="card grid grid-cols-1 gap-4 p-5 md:grid-cols-2 lg:grid-cols-3">
        <div>
          <label className="label">Workflow Code</label>
          <input
            className="input font-mono uppercase"
            value={code}
            disabled={isEdit}
            onChange={(e) => setCode(e.target.value)}
            placeholder="ORDER-PIPELINE"
          />
        </div>
        <div>
          <label className="label">Workflow Name</label>
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="Enterprise Order Pipeline" />
        </div>
        <div>
          <label className="label">Category</label>
          <select className="input" value={category} onChange={(e) => setCategory(e.target.value)}>
            <option value="Commerce">Commerce</option>
            <option value="Finance">Finance</option>
            <option value="Compliance">Compliance</option>
            <option value="Operations">Operations</option>
            <option value="IT">IT & Infra</option>
          </select>
        </div>
        <div className="md:col-span-2">
          <label className="label">Description</label>
          <input className="input" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Describe the workflow objective and failure guarantees..." />
        </div>
        <div>
          <label className="label">Default Retry Policy</label>
          <select
            className="input"
            value={defaultRetryPolicyId}
            onChange={(e) => setDefaultRetryPolicyId(e.target.value === '' ? '' : Number(e.target.value))}
          >
            <option value="">Engine Default (3x / 2s backoff)</option>
            {policies.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </select>
        </div>
        <div>
          <label className="label">Schedule Cron (Optional UTC)</label>
          <input className="input font-mono" value={scheduleCron} onChange={(e) => setScheduleCron(e.target.value)} placeholder="0 0 2 * * *" />
        </div>
        <div className="flex items-end pb-2">
          <label className="inline-flex cursor-pointer items-center gap-2 text-sm font-medium text-slate-700">
            <input
              type="checkbox"
              checked={scheduleEnabled}
              onChange={(e) => setScheduleEnabled(e.target.checked)}
              className="h-4 w-4 rounded border-slate-300 text-brand-600 focus:ring-brand-500"
            />
            Enable automatic cron scheduling
          </label>
        </div>
        <div>
          <label className="label">Version Change Note</label>
          <input className="input" value={changeNote} onChange={(e) => setChangeNote(e.target.value)} placeholder="e.g., Added parallel fraud check" />
        </div>
      </div>

      {/* Steps Builder */}
      <div className="space-y-3">
        <div className="flex items-center justify-between">
          <h2 className="text-base font-bold text-slate-900">Workflow Steps ({steps.length})</h2>
          <button onClick={addStep} className="btn-secondary">
            <Plus className="h-4 w-4" /> Add Step
          </button>
        </div>

        {steps.map((step, idx) => {
          const otherSteps = steps.filter((_, i) => i !== idx);
          return (
            <div key={idx} className="card p-5">
              <div className="mb-4 flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-3">
                <div className="flex items-center gap-2.5">
                  <span className="flex h-7 w-7 items-center justify-center rounded-lg bg-navy-900 text-xs font-bold text-white">
                    {idx + 1}
                  </span>
                  <span className="font-semibold text-slate-900">{step.name || 'Untitled Step'}</span>
                  <span className="rounded bg-slate-100 px-2 py-0.5 font-mono text-[11px] text-slate-600">
                    {step.stepCode}
                  </span>
                </div>
                <div className="flex items-center gap-1">
                  <button disabled={idx === 0} onClick={() => moveStep(idx, -1)} className="rounded p-1.5 text-slate-500 hover:bg-slate-100 disabled:opacity-30">
                    <ArrowUp className="h-4 w-4" />
                  </button>
                  <button disabled={idx === steps.length - 1} onClick={() => moveStep(idx, 1)} className="rounded p-1.5 text-slate-500 hover:bg-slate-100 disabled:opacity-30">
                    <ArrowDown className="h-4 w-4" />
                  </button>
                  <button disabled={steps.length <= 1} onClick={() => removeStep(idx)} className="rounded p-1.5 text-rose-500 hover:bg-rose-50 disabled:opacity-30">
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>
              </div>

              <div className="grid grid-cols-1 gap-3.5 md:grid-cols-2 lg:grid-cols-4">
                <div>
                  <label className="label">Step Code</label>
                  <input
                    className="input font-mono uppercase"
                    value={step.stepCode}
                    onChange={(e) => updateStep(idx, { stepCode: e.target.value.toUpperCase() })}
                  />
                </div>
                <div>
                  <label className="label">Step Name</label>
                  <input className="input" value={step.name} onChange={(e) => updateStep(idx, { name: e.target.value })} />
                </div>
                <div>
                  <label className="label">Execution Type</label>
                  <select
                    className="input"
                    value={step.stepType}
                    onChange={(e) => updateStep(idx, { stepType: e.target.value as StepType })}
                  >
                    <option value="AUTOMATIC">Automatic (Async Worker)</option>
                    <option value="MANUAL">Manual (Operator Approval)</option>
                  </select>
                </div>
                <div>
                  <label className="label">{step.stepType === 'AUTOMATIC' ? 'Task Handler' : 'Assigned Role'}</label>
                  {step.stepType === 'AUTOMATIC' ? (
                    <select
                      className="input"
                      value={step.handlerKey || 'generic.http'}
                      onChange={(e) => {
                        const chosen = handlers.find((h) => h.handlerKey === e.target.value);
                        updateStep(idx, {
                          handlerKey: e.target.value,
                          compensationAction: chosen?.defaultCompensationAction || step.compensationAction,
                        });
                      }}
                    >
                      {handlers.map((h) => (
                        <option key={h.handlerKey} value={h.handlerKey}>
                          {h.label} ({h.handlerKey})
                        </option>
                      ))}
                    </select>
                  ) : (
                    <select
                      className="input"
                      value={step.assignedRole || 'OPERATOR'}
                      onChange={(e) => updateStep(idx, { assignedRole: e.target.value })}
                    >
                      <option value="OPERATOR">Operator</option>
                      <option value="WORKFLOW_MANAGER">Workflow Manager</option>
                      <option value="ADMIN">Administrator</option>
                    </select>
                  )}
                </div>

                <div>
                  <label className="label">Compensation Action</label>
                  <input
                    className="input font-mono"
                    value={step.compensationAction || ''}
                    onChange={(e) => updateStep(idx, { compensationAction: e.target.value })}
                    placeholder="e.g., PAYMENT_REFUND"
                  />
                </div>
                <div>
                  <label className="label">Timeout (Seconds)</label>
                  <input
                    type="number"
                    min={5}
                    max={3600}
                    className="input"
                    value={step.timeoutSeconds}
                    onChange={(e) => updateStep(idx, { timeoutSeconds: Number(e.target.value) || 60 })}
                  />
                </div>
                <div>
                  <label className="label">Retry Policy Override</label>
                  <select
                    className="input"
                    value={step.retryPolicyId || ''}
                    onChange={(e) => updateStep(idx, { retryPolicyId: e.target.value ? Number(e.target.value) : null })}
                  >
                    <option value="">Use workflow default</option>
                    {policies.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.name}
                      </option>
                    ))}
                  </select>
                </div>

                <div className="md:col-span-2 lg:col-span-4">
                  <label className="label">Depends On (Select multiple for join; leave empty for parallel root)</label>
                  <div className="flex flex-wrap gap-2">
                    {otherSteps.length === 0 ? (
                      <span className="text-xs text-slate-400">No upstream steps available.</span>
                    ) : (
                      otherSteps.map((other) => {
                        const checked = (step.dependsOnStepCodes || []).includes(other.stepCode);
                        return (
                          <button
                            key={other.stepCode}
                            type="button"
                            onClick={() => toggleDependency(idx, other.stepCode)}
                            className={`rounded-full border px-3 py-1 font-mono text-[11px] font-medium transition ${
                              checked
                                ? 'border-brand-600 bg-brand-600 text-white'
                                : 'border-slate-200 bg-slate-50 text-slate-600 hover:border-slate-300'
                            }`}
                          >
                            {other.stepCode}
                          </button>
                        );
                      })
                    )}
                  </div>
                </div>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};
