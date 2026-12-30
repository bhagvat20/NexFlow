import React, { useEffect, useState } from 'react';
import { Save, KeyRound, RotateCcw, Plus, CheckCircle2 } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { useAuth } from '../context/AuthContext';
import { RetryPolicy } from '../types/api';
import { ErrorBanner } from '../components/States';
import { roleLabel } from '../lib/format';

export const SettingsPage: React.FC = () => {
  const { user, refreshProfile, isAdmin } = useAuth();
  const [fullName, setFullName] = useState(user?.fullName || '');
  const [jobTitle, setJobTitle] = useState(user?.jobTitle || '');
  const [pwdForm, setPwdForm] = useState({ currentPassword: '', newPassword: '' });
  const [policies, setPolicies] = useState<RetryPolicy[]>([]);
  const [policyForm, setPolicyForm] = useState({
    name: '',
    description: '',
    maxAttempts: 3,
    initialDelayMs: 1500,
    backoffMultiplier: 2.0,
    maxDelayMs: 30000,
    retryableErrors: 'GATEWAY_TIMEOUT,TRANSIENT_SERVICE_ERROR',
  });
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<string | null>(null);

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast(null), 3500);
  };

  useEffect(() => {
    setFullName(user?.fullName || '');
    setJobTitle(user?.jobTitle || '');
  }, [user]);

  useEffect(() => {
    api.get<RetryPolicy[]>('/retry-policies').then((r) => setPolicies(r.data)).catch(() => {});
  }, []);

  const saveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      await api.put('/auth/profile', { fullName, jobTitle });
      await refreshProfile();
      showToast('Profile updated successfully.');
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const changePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      await api.post('/auth/change-password', pwdForm);
      setPwdForm({ currentPassword: '', newPassword: '' });
      showToast('Password updated. Active refresh tokens were revoked.');
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const createPolicy = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      const res = await api.post<RetryPolicy>('/retry-policies', policyForm);
      setPolicies((prev) => [...prev, res.data]);
      setPolicyForm({
        name: '',
        description: '',
        maxAttempts: 3,
        initialDelayMs: 1500,
        backoffMultiplier: 2.0,
        maxDelayMs: 30000,
        retryableErrors: 'GATEWAY_TIMEOUT,TRANSIENT_SERVICE_ERROR',
      });
      showToast('Retry policy created.');
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Profile & Engine Settings</h1>
        <p className="mt-1 text-sm text-slate-500">Manage your account credentials and organization retry backoff policies.</p>
      </div>

      {toast && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-medium text-emerald-800">
          <CheckCircle2 className="h-4 w-4 text-emerald-600" /> {toast}
        </div>
      )}
      {error && <ErrorBanner message={error} />}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        {/* Profile Card */}
        <form onSubmit={saveProfile} className="card space-y-4 p-6">
          <h2 className="text-base font-bold text-slate-900">My Profile</h2>
          <div className="rounded-lg bg-slate-50 px-3.5 py-2.5 text-xs text-slate-600">
            <div><strong>Email:</strong> {user?.email}</div>
            <div><strong>Organization:</strong> {user?.organizationName}</div>
            <div><strong>Roles:</strong> {user?.roles.map(roleLabel).join(', ')}</div>
          </div>
          <div>
            <label className="label">Full Name</label>
            <input required className="input" value={fullName} onChange={(e) => setFullName(e.target.value)} />
          </div>
          <div>
            <label className="label">Job Title</label>
            <input className="input" value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} />
          </div>
          <button type="submit" className="btn-primary">
            <Save className="h-4 w-4" /> Save Profile
          </button>
        </form>

        {/* Change Password */}
        <form onSubmit={changePassword} className="card space-y-4 p-6">
          <div className="flex items-center gap-2">
            <KeyRound className="h-4 w-4 text-brand-600" />
            <h2 className="text-base font-bold text-slate-900">Security & Password</h2>
          </div>
          <div>
            <label className="label">Current Password</label>
            <input
              required
              type="password"
              className="input"
              value={pwdForm.currentPassword}
              onChange={(e) => setPwdForm({ ...pwdForm, currentPassword: e.target.value })}
            />
          </div>
          <div>
            <label className="label">New Password (min 8 characters)</label>
            <input
              required
              minLength={8}
              type="password"
              className="input"
              value={pwdForm.newPassword}
              onChange={(e) => setPwdForm({ ...pwdForm, newPassword: e.target.value })}
            />
          </div>
          <p className="text-xs text-slate-500">
            Changing your password revokes all existing JWT refresh tokens immediately for account security.
          </p>
          <button type="submit" className="btn-secondary">
            Update Password
          </button>
        </form>
      </div>

      {/* Retry Policies */}
      <div className="card p-6">
        <div className="mb-4 flex items-center gap-2">
          <RotateCcw className="h-4 w-4 text-brand-600" />
          <h2 className="text-base font-bold text-slate-900">Configured Retry Policies</h2>
        </div>

        <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
          {policies.map((p) => (
            <div key={p.id} className="rounded-xl border border-slate-200 bg-slate-50/70 p-4">
              <div className="flex items-center justify-between gap-2">
                <span className="text-sm font-bold text-slate-900">{p.name}</span>
                <span className="rounded bg-blue-100 px-1.5 py-0.5 font-mono text-[10px] font-bold text-blue-800">
                  {p.organizationId ? 'ORG' : 'GLOBAL'}
                </span>
              </div>
              {p.description && <p className="mt-1 text-xs text-slate-500">{p.description}</p>}
              <div className="mt-3 grid grid-cols-2 gap-2 text-[11px] text-slate-600">
                <div>Max Attempts: <strong className="text-slate-900">{p.maxAttempts}</strong></div>
                <div>Initial Delay: <strong className="font-mono text-slate-900">{p.initialDelayMs}ms</strong></div>
                <div>Multiplier: <strong className="font-mono text-slate-900">{p.backoffMultiplier}×</strong></div>
                <div>Max Delay: <strong className="font-mono text-slate-900">{p.maxDelayMs}ms</strong></div>
              </div>
            </div>
          ))}
        </div>

        {isAdmin && (
          <form onSubmit={createPolicy} className="mt-6 grid grid-cols-1 gap-3 border-t border-slate-200 pt-5 md:grid-cols-3 lg:grid-cols-6">
            <div className="md:col-span-2">
              <label className="label">Policy Name</label>
              <input required className="input" value={policyForm.name} onChange={(e) => setPolicyForm({ ...policyForm, name: e.target.value })} placeholder="Aggressive API Retry" />
            </div>
            <div>
              <label className="label">Max Attempts</label>
              <input type="number" min={1} max={10} className="input" value={policyForm.maxAttempts} onChange={(e) => setPolicyForm({ ...policyForm, maxAttempts: Number(e.target.value) })} />
            </div>
            <div>
              <label className="label">Initial Delay (ms)</label>
              <input type="number" min={100} className="input" value={policyForm.initialDelayMs} onChange={(e) => setPolicyForm({ ...policyForm, initialDelayMs: Number(e.target.value) })} />
            </div>
            <div>
              <label className="label">Multiplier</label>
              <input type="number" step="0.1" min={1} max={5} className="input" value={policyForm.backoffMultiplier} onChange={(e) => setPolicyForm({ ...policyForm, backoffMultiplier: Number(e.target.value) })} />
            </div>
            <div className="flex items-end">
              <button type="submit" className="btn-primary w-full">
                <Plus className="h-4 w-4" /> Add Policy
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
};
