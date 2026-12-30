import React, { useEffect, useState, useCallback } from 'react';
import { Plus, Search, Building2, X, CheckCircle2, UserX, UserCheck } from 'lucide-react';
import { api, extractErrorMessage } from '../lib/api';
import { Organization, PageResponse, RoleDto, UserSummary } from '../types/api';
import { ErrorBanner, PageLoader, PaginationBar } from '../components/States';
import { formatDateTime, roleLabel } from '../lib/format';
import { useAuth } from '../context/AuthContext';

export const UsersPage: React.FC = () => {
  const { isAdmin, isSuperAdmin } = useAuth();
  const [users, setUsers] = useState<PageResponse<UserSummary> | null>(null);
  const [orgs, setOrgs] = useState<Organization[]>([]);
  const [roles, setRoles] = useState<RoleDto[]>([]);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<string | null>(null);

  const [userModal, setUserModal] = useState(false);
  const [orgModal, setOrgModal] = useState(false);
  const [form, setForm] = useState({ email: '', password: '', fullName: '', jobTitle: '', role: 'OPERATOR', organizationId: '' });
  const [orgForm, setOrgForm] = useState({ name: '', slug: '', description: '' });

  const load = useCallback(async () => {
    setError(null);
    setLoading(true);
    try {
      const params = new URLSearchParams({ page: String(page), size: '12' });
      if (search.trim()) params.set('search', search.trim());
      const [uRes, oRes, rRes] = await Promise.all([
        api.get<PageResponse<UserSummary>>(`/users?${params}`),
        api.get<Organization[]>('/organizations'),
        api.get<RoleDto[]>('/roles'),
      ]);
      setUsers(uRes.data);
      setOrgs(oRes.data);
      setRoles(rRes.data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [page, search]);

  useEffect(() => {
    const t = setTimeout(load, 200);
    return () => clearTimeout(t);
  }, [load]);

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast(null), 3500);
  };

  const createUser = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      await api.post('/users', {
        email: form.email,
        password: form.password,
        fullName: form.fullName,
        jobTitle: form.jobTitle || undefined,
        roles: [form.role],
        organizationId: form.organizationId ? Number(form.organizationId) : undefined,
      });
      setUserModal(false);
      setForm({ email: '', password: '', fullName: '', jobTitle: '', role: 'OPERATOR', organizationId: '' });
      showToast('User created successfully.');
      load();
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const createOrg = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      await api.post('/organizations', orgForm);
      setOrgModal(false);
      setOrgForm({ name: '', slug: '', description: '' });
      showToast('Organization created successfully.');
      load();
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const toggleStatus = async (u: UserSummary) => {
    setError(null);
    try {
      await api.patch(`/users/${u.id}/status`, { active: !u.active });
      showToast(`${u.email} ${u.active ? 'deactivated' : 'activated'}.`);
      load();
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">User & Organization Management</h1>
          <p className="mt-1 text-sm text-slate-500">Manage tenant isolation, RBAC role assignments, and account status.</p>
        </div>
        <div className="flex items-center gap-2">
          {isSuperAdmin && (
            <button onClick={() => setOrgModal(true)} className="btn-secondary">
              <Building2 className="h-4 w-4" /> New Organization
            </button>
          )}
          {isAdmin && (
            <button onClick={() => setUserModal(true)} className="btn-primary">
              <Plus className="h-4 w-4" /> Add User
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

      {/* Organizations Grid */}
      <div className="grid grid-cols-1 gap-4 md:grid-cols-2 lg:grid-cols-3">
        {orgs.map((o) => (
          <div key={o.id} className="card p-4">
            <div className="flex items-center justify-between">
              <span className="inline-flex h-9 w-9 items-center justify-center rounded-lg bg-brand-50 text-brand-600">
                <Building2 className="h-4 w-4" />
              </span>
              <span className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${o.active ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-500'}`}>
                {o.active ? 'ACTIVE' : 'DISABLED'}
              </span>
            </div>
            <h3 className="mt-3 text-sm font-bold text-slate-900">{o.name}</h3>
            <p className="font-mono text-[11px] text-slate-400">{o.slug}</p>
            {o.description && <p className="mt-1.5 text-xs text-slate-500">{o.description}</p>}
          </div>
        ))}
      </div>

      {/* Users Search + Table */}
      <div className="card overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200 px-5 py-4">
          <h2 className="text-base font-bold text-slate-900">Users</h2>
          <div className="relative w-64">
            <Search className="absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
            <input
              className="input py-1.5 pl-9 text-xs"
              placeholder="Search name or email..."
              value={search}
              onChange={(e) => {
                setPage(0);
                setSearch(e.target.value);
              }}
            />
          </div>
        </div>

        {loading ? (
          <PageLoader label="Loading users..." />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                  <tr>
                    <th className="px-5 py-3">User</th>
                    <th className="px-5 py-3">Organization</th>
                    <th className="px-5 py-3">Role(s)</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3">Last Login</th>
                    {isAdmin && <th className="px-5 py-3 text-right">Action</th>}
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {users?.content.map((u) => (
                    <tr key={u.id} className="hover:bg-slate-50">
                      <td className="px-5 py-3.5">
                        <div className="font-semibold text-slate-900">{u.fullName}</div>
                        <div className="text-xs text-slate-500">{u.email}</div>
                      </td>
                      <td className="px-5 py-3.5 text-xs text-slate-700">{u.organizationName}</td>
                      <td className="px-5 py-3.5">
                        <div className="flex flex-wrap gap-1">
                          {u.roles.map((r) => (
                            <span key={r} className="rounded-md bg-blue-50 px-2 py-0.5 text-[11px] font-semibold text-blue-700">
                              {roleLabel(r)}
                            </span>
                          ))}
                        </div>
                      </td>
                      <td className="px-5 py-3.5">
                        <span
                          className={`rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                            u.active ? 'bg-emerald-50 text-emerald-700' : 'bg-rose-50 text-rose-700'
                          }`}
                        >
                          {u.active ? 'Active' : 'Disabled'}
                        </span>
                      </td>
                      <td className="px-5 py-3.5 text-xs text-slate-500">{formatDateTime(u.lastLoginAt)}</td>
                      {isAdmin && (
                        <td className="px-5 py-3.5 text-right">
                          <button
                            onClick={() => toggleStatus(u)}
                            className="btn-secondary px-2.5 py-1.5 text-xs"
                          >
                            {u.active ? (
                              <>
                                <UserX className="h-3.5 w-3.5 text-rose-600" /> Disable
                              </>
                            ) : (
                              <>
                                <UserCheck className="h-3.5 w-3.5 text-emerald-600" /> Enable
                              </>
                            )}
                          </button>
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {users && (
              <PaginationBar
                page={users.page}
                totalPages={users.totalPages}
                totalElements={users.totalElements}
                onPageChange={setPage}
              />
            )}
          </>
        )}
      </div>

      {/* Add User Modal */}
      {userModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-navy-950/60 p-4">
          <form onSubmit={createUser} className="card w-full max-w-md shadow-elevated">
            <div className="flex items-center justify-between border-b border-slate-200 px-5 py-4">
              <h3 className="text-base font-bold text-slate-900">Create New User</h3>
              <button type="button" onClick={() => setUserModal(false)}>
                <X className="h-5 w-5 text-slate-400" />
              </button>
            </div>
            <div className="space-y-3.5 p-5">
              <div>
                <label className="label">Full Name</label>
                <input required className="input" value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
              </div>
              <div>
                <label className="label">Email</label>
                <input required type="email" className="input" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
              </div>
              <div>
                <label className="label">Temporary Password (min 8 chars)</label>
                <input required minLength={8} type="password" className="input" value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} />
              </div>
              <div>
                <label className="label">Job Title</label>
                <input className="input" value={form.jobTitle} onChange={(e) => setForm({ ...form, jobTitle: e.target.value })} />
              </div>
              <div>
                <label className="label">Role</label>
                <select className="input" value={form.role} onChange={(e) => setForm({ ...form, role: e.target.value })}>
                  {roles
                    .filter((r) => isSuperAdmin || r.name !== 'SUPER_ADMIN')
                    .map((r) => (
                      <option key={r.name} value={r.name}>
                        {roleLabel(r.name)}
                      </option>
                    ))}
                </select>
              </div>
              {isSuperAdmin && (
                <div>
                  <label className="label">Organization</label>
                  <select className="input" value={form.organizationId} onChange={(e) => setForm({ ...form, organizationId: e.target.value })}>
                    <option value="">Default (My Organization)</option>
                    {orgs.map((o) => (
                      <option key={o.id} value={o.id}>
                        {o.name}
                      </option>
                    ))}
                  </select>
                </div>
              )}
            </div>
            <div className="flex justify-end gap-2 border-t border-slate-200 bg-slate-50 px-5 py-3">
              <button type="button" onClick={() => setUserModal(false)} className="btn-secondary">
                Cancel
              </button>
              <button type="submit" className="btn-primary">
                Create User
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Add Org Modal */}
      {orgModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-navy-950/60 p-4">
          <form onSubmit={createOrg} className="card w-full max-w-md shadow-elevated">
            <div className="flex items-center justify-between border-b border-slate-200 px-5 py-4">
              <h3 className="text-base font-bold text-slate-900">Create Organization</h3>
              <button type="button" onClick={() => setOrgModal(false)}>
                <X className="h-5 w-5 text-slate-400" />
              </button>
            </div>
            <div className="space-y-3.5 p-5">
              <div>
                <label className="label">Organization Name</label>
                <input required className="input" value={orgForm.name} onChange={(e) => setOrgForm({ ...orgForm, name: e.target.value })} />
              </div>
              <div>
                <label className="label">Slug (lowercase-hyphen)</label>
                <input required pattern="^[a-z0-9-]+$" className="input font-mono" value={orgForm.slug} onChange={(e) => setOrgForm({ ...orgForm, slug: e.target.value.toLowerCase() })} />
              </div>
              <div>
                <label className="label">Description</label>
                <textarea rows={2} className="input" value={orgForm.description} onChange={(e) => setOrgForm({ ...orgForm, description: e.target.value })} />
              </div>
            </div>
            <div className="flex justify-end gap-2 border-t border-slate-200 bg-slate-50 px-5 py-3">
              <button type="button" onClick={() => setOrgModal(false)} className="btn-secondary">
                Cancel
              </button>
              <button type="submit" className="btn-primary">
                Create Org
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
