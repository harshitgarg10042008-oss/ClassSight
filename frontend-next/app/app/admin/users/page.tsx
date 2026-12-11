'use client';

import React, { useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { api } from '@/lib/api';

export default function AdminUsersPage() {
  const [userId, setUserId] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  async function handleUnlock(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setNotice('');
    const id = Number.parseInt(userId.trim(), 10);
    if (!Number.isFinite(id) || id <= 0) {
      setError('Enter a valid numeric user ID.');
      return;
    }
    setBusy(true);
    try {
      const result = await api.adminUnlockUser(id);
      setNotice(`User ${result.username} (ID ${result.userId}) unlocked.`);
      setUserId('');
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to unlock the user.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <PageLayout
      title="Users"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Users' }]}
    >
      <div className="section-card">
        <div className="section-head">
          <div>
            <span className="eyebrow">Account recovery</span>
            <h2>Unlock a user account</h2>
          </div>
        </div>

        <div className="cs-banner cs-banner-info" role="note" style={{ borderRadius: '6px', marginBottom: 16 }}>
          <span>
            A user directory endpoint is not available yet, so there is no list of accounts to browse.
            To unlock an account, ask the user for their numeric user ID (shown in auth events) or look it up in the database, then enter it below.
          </span>
        </div>

        {error && <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: 16 }}><span>{error}</span></div>}
        {notice && <div className="cs-banner cs-banner-success" role="status" style={{ borderRadius: '6px', marginBottom: 16 }}><span>{notice}</span></div>}

        <form onSubmit={handleUnlock} style={{ display: 'flex', gap: 12, flexWrap: 'wrap', alignItems: 'flex-end', maxWidth: 480 }}>
          <div style={{ flex: '1 1 200px' }}>
            <Input
              id="unlock-user-id"
              label="User ID"
              inputMode="numeric"
              value={userId}
              onChange={(e) => setUserId(e.target.value)}
              placeholder="e.g. 42"
              required
              disabled={busy}
            />
          </div>
          <Button type="submit" variant="primary" loading={busy} disabled={!userId.trim()}>
            Unlock account
          </Button>
        </form>
      </div>
    </PageLayout>
  );
}
