'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { Button } from '@/components/ui/Button';
import { Input, Select } from '@/components/ui/FormControls';
import { RouteState } from '@/components/RouteState';
import { useApp } from '@/components/AppContext';
import { api, type AdminInvite } from '@/lib/api';

// Mirrors InviteService: INSTITUTION_ADMIN may invite every invitable role;
// HOD may only invite TEACHER/STUDENT. The backend enforces this regardless.
const ADMIN_ROLES = ['INSTITUTION_ADMIN', 'HOD', 'TEACHER', 'STUDENT'];
const HOD_ROLES = ['TEACHER', 'STUDENT'];
const ROLE_LABELS: Record<string, string> = {
  INSTITUTION_ADMIN: 'Institution admin',
  HOD: 'HOD',
  TEACHER: 'Teacher',
  STUDENT: 'Student',
};

function statusTone(status: string): string {
  if (status === 'PENDING') return 'badge-amber';
  if (status === 'ACCEPTED') return 'badge-green';
  return 'badge-gray';
}

export default function AdminInvitesPage() {
  const { user } = useApp();
  const isHodOnly = user.role === 'HOD';
  const roleOptions = (isHodOnly ? HOD_ROLES : ADMIN_ROLES).map((r) => ({ value: r, label: ROLE_LABELS[r] ?? r }));

  const [invites, setInvites] = useState<AdminInvite[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const [email, setEmail] = useState('');
  const [role, setRole] = useState(isHodOnly ? 'TEACHER' : 'TEACHER');
  const [createBusy, setCreateBusy] = useState(false);
  const [rowBusy, setRowBusy] = useState<number | null>(null);

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api.adminListInvites()
      .then(setInvites)
      .catch((err: unknown) => setError(err instanceof Error ? err.message : 'Unable to load invites.'))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setNotice('');
    setCreateBusy(true);
    try {
      const created = await api.adminCreateInvite(email.trim(), role);
      setNotice(`Invite created for ${created.email} (${created.role}). Check Mailpit in dev mode to open the link.`);
      setEmail('');
      load();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to create the invite.');
    } finally {
      setCreateBusy(false);
    }
  }

  async function handleRevoke(invite: AdminInvite) {
    setError('');
    setNotice('');
    setRowBusy(invite.id);
    try {
      await api.adminRevokeInvite(invite.id);
      setNotice(`Invite ${invite.id} revoked.`);
      load();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to revoke the invite.');
    } finally {
      setRowBusy(null);
    }
  }

  async function handleResend(invite: AdminInvite) {
    setError('');
    setNotice('');
    setRowBusy(invite.id);
    try {
      await api.adminResendInvite(invite.id);
      setNotice(`Invite resent to ${invite.email}.`);
      load();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to resend the invite.');
    } finally {
      setRowBusy(null);
    }
  }

  return (
    <PageLayout
      title="Invites"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Invites' }]}
    >
      <div className="section-card" style={{ marginBottom: 20 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Invite a member</span>
            <h2>Email invitation</h2>
          </div>
        </div>
        <form onSubmit={handleCreate} style={{ display: 'flex', gap: 12, flexWrap: 'wrap', alignItems: 'flex-end' }}>
          <div style={{ flex: '1 1 240px' }}>
            <Input
              id="invite-email"
              type="email"
              label="Email address"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="person@institution.edu"
              required
              disabled={createBusy}
            />
          </div>
          <div style={{ flex: '0 0 200px' }}>
            <Select
              id="invite-role"
              label="Role"
              value={role}
              onChange={(e) => setRole(e.target.value)}
              options={roleOptions}
              disabled={createBusy}
            />
          </div>
          <Button type="submit" variant="primary" loading={createBusy} disabled={!email.trim()}>
            Send invite
          </Button>
        </form>
        {isHodOnly && (
          <p className="hint" style={{ marginTop: 10 }}>As an HOD you can invite teachers and students only.</p>
        )}
      </div>

      {error && <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: 16 }}><span>{error}</span></div>}
      {notice && <div className="cs-banner cs-banner-success" role="status" style={{ borderRadius: '6px', marginBottom: 16 }}><span>{notice}</span></div>}

      <div className="section-card">
        <div className="section-head">
          <div>
            <span className="eyebrow">Invitations</span>
            <h2>All invites</h2>
          </div>
        </div>
        <RouteState loading={loading} error={''} empty={invites.length === 0} emptyMessage="No invites yet. Send one above.">
          <div className="table-wrap">
            <table>
              <caption className="sr-only">Pending and past invitations</caption>
              <thead>
                <tr><th scope="col">Email</th><th scope="col">Role</th><th scope="col">Status</th><th scope="col">Expires</th><th scope="col">Actions</th></tr>
              </thead>
              <tbody>
                {invites.map((invite) => (
                  <tr key={invite.id}>
                    <td>{invite.email}</td>
                    <td>{ROLE_LABELS[invite.role] ?? invite.role}</td>
                    <td><span className={`badge ${statusTone(invite.status)}`}>{invite.status}</span></td>
                    <td>{invite.expiresAt ? new Date(invite.expiresAt).toLocaleString() : '—'}</td>
                    <td style={{ whiteSpace: 'nowrap' }}>
                      {invite.status === 'PENDING' && (
                        <>
                          <Button type="button" variant="outline" disabled={rowBusy === invite.id} onClick={() => handleResend(invite)}>
                            Resend
                          </Button>{' '}
                          <Button type="button" variant="outline" disabled={rowBusy === invite.id} onClick={() => handleRevoke(invite)}>
                            Revoke
                          </Button>
                        </>
                      )}
                      {invite.status !== 'PENDING' && <span className="hint">—</span>}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </RouteState>
      </div>
    </PageLayout>
  );
}
