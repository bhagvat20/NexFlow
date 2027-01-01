import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Workflow, ShieldCheck, GitMerge, RotateCcw, Loader2, Eye, EyeOff } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { extractErrorMessage } from '../lib/api';

const DEMO_ACCOUNTS = [
  { role: 'Super Admin (Ananya)', email: 'ananya.kulkarni@nexflow.in', note: 'All orgs, settings, workflows' },
  { role: 'Admin (Rohan)', email: 'rohan.deshmukh@nexflow.in', note: 'Design workflows & retry policies' },
  { role: 'Manager (Priya)', email: 'priya.sharma@nexflow.in', note: 'Monitor, retry & compensate' },
  { role: 'Operator (Vikram)', email: 'vikram.nair@nexflow.in', note: 'Execute manual KYC tasks' },
];

export const LoginPage: React.FC = () => {
  const { login } = useAuth();
  const navigate = useNavigate();
  const [email, setEmail] = useState('ananya.kulkarni@nexflow.in');
  const [password, setPassword] = useState('BharatFlow@2027');
  const [showPwd, setShowPwd] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await login(email, password);
      navigate('/dashboard');
    } catch (err) {
      setError(extractErrorMessage(err, 'Invalid email or password.'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="grid min-h-screen grid-cols-1 lg:grid-cols-12">
      {/* Left Enterprise Brand Panel */}
      <div className="relative hidden flex-col justify-between overflow-hidden bg-navy-900 p-12 text-white lg:col-span-6 lg:flex">
        <div className="pointer-events-none absolute -right-24 -top-24 h-96 w-96 rounded-full bg-indigo-500/20 blur-3xl" />
        <div className="pointer-events-none absolute -bottom-32 -left-24 h-96 w-96 rounded-full bg-cyan-500/15 blur-3xl" />

        <div className="relative z-10 flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-gradient-to-br from-indigo-500 to-cyan-400 text-white shadow-lg">
            <Workflow className="h-6 w-6" />
          </div>
          <div>
            <div className="text-xl font-extrabold tracking-tight">NexFlow</div>
            <div className="text-xs font-medium uppercase tracking-widest text-indigo-300">
              Enterprise Workflow Engine
            </div>
          </div>
        </div>

        <div className="relative z-10 max-w-lg">
          <h1 className="text-4xl font-extrabold leading-tight tracking-tight">
            Orchestrate, Monitor & Recover Mission-Critical Workflows.
          </h1>
          <p className="mt-4 text-sm leading-relaxed text-slate-300">
            Design DAG pipelines with parallel task execution, exponential backoff retries, idempotency guarantees,
            Saga compensation, and immutable audit trails.
          </p>

          <div className="mt-8 space-y-4">
            {[
              { icon: GitMerge, title: 'DAG Dependency Execution', desc: 'Topological sorting with concurrent independent branches.' },
              { icon: RotateCcw, title: 'Resilient Failure Recovery', desc: 'Exponential backoff, manual overrides, and reverse compensation.' },
              { icon: ShieldCheck, title: 'Multi-Tenant RBAC & Audit', desc: 'JWT refresh rotation, org isolation, and searchable history.' },
            ].map((f) => {
              const Icon = f.icon;
              return (
                <div key={f.title} className="flex items-start gap-3.5 rounded-xl border border-navy-700/80 bg-navy-800/50 p-4">
                  <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-teal-500/15 text-teal-400">
                    <Icon className="h-5 w-5" />
                  </div>
                  <div>
                    <div className="text-sm font-semibold text-white">{f.title}</div>
                    <div className="text-xs text-slate-400">{f.desc}</div>
                  </div>
                </div>
              );
            })}
          </div>
        </div>

        <div className="relative z-10 text-xs text-slate-400">
          NexFlow v1.0 · Spring Boot 3.3 + Java 21 + React + TypeScript
        </div>
      </div>

      {/* Right Login Panel */}
      <div className="flex flex-col justify-center bg-[#F6F7FB] px-6 py-12 sm:px-12 lg:col-span-6 lg:px-16">
        <div className="mx-auto w-full max-w-md">
          <div className="mb-8 flex items-center gap-2.5 lg:hidden">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-brand-600 text-white">
              <Workflow className="h-5 w-5" />
            </div>
            <span className="text-lg font-extrabold text-navy-900">NexFlow</span>
          </div>

          <h2 className="text-2xl font-bold tracking-tight text-slate-900">Sign in to your console</h2>
          <p className="mt-1.5 text-sm text-slate-500">
            Access workflow designer, execution monitoring, and recovery tools.
          </p>

          <form onSubmit={handleSubmit} className="card mt-6 space-y-4 p-6">
            {error && (
              <div className="rounded-lg border border-rose-200 bg-rose-50 px-3.5 py-2.5 text-xs font-medium text-rose-700">
                {error}
              </div>
            )}

            <div>
              <label className="label" htmlFor="email">
                Work Email
              </label>
              <input
                id="email"
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                className="input"
                placeholder="name@bharatcommerce.in"
              />
            </div>

            <div>
              <label className="label" htmlFor="password">
                Password
              </label>
              <div className="relative">
                <input
                  id="password"
                  type={showPwd ? 'text' : 'password'}
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="input pr-10"
                  placeholder="••••••••"
                />
                <button
                  type="button"
                  onClick={() => setShowPwd((v) => !v)}
                  className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600"
                >
                  {showPwd ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </button>
              </div>
            </div>

            <button type="submit" disabled={submitting} className="btn-primary w-full py-2.5">
              {submitting ? (
                <>
                  <Loader2 className="h-4 w-4 animate-spin" /> Signing in...
                </>
              ) : (
                'Sign In'
              )}
            </button>
          </form>

          {/* Quick Role Switcher for Demo/Interviews */}
          <div className="mt-6">
            <div className="mb-2.5 flex items-center justify-between text-xs font-semibold uppercase tracking-wide text-slate-500">
              <span>Demo Accounts</span>
              <span className="font-mono text-[11px] normal-case text-slate-400">Password: BharatFlow@2027</span>
            </div>
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
              {DEMO_ACCOUNTS.map((acc) => (
                <button
                  key={acc.email}
                  type="button"
                  onClick={() => {
                    setEmail(acc.email);
                    setPassword('BharatFlow@2027');
                  }}
                  className={`rounded-lg border px-3 py-2 text-left transition ${
                    email === acc.email
                      ? 'border-brand-500 bg-brand-50/70 ring-1 ring-brand-500/20'
                      : 'border-slate-200 bg-white hover:border-slate-300'
                  }`}
                >
                  <div className="text-xs font-semibold text-slate-900">{acc.role}</div>
                  <div className="truncate text-[11px] text-slate-500">{acc.note}</div>
                </button>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
