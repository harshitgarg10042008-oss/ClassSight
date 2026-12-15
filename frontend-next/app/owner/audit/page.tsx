'use client';

import React, { useState } from 'react';
import { useOwnerData, OwnerError, OwnerLoading, Pager, fmtDateTime, type Page } from '@/components/owner/ownerUi';

type AuditRow = {
  id: number; actorUserId: number | null; actorUsername: string | null; actorRole: string | null;
  action: string; entityType: string; entityId: number | null; ts: string; tenantId: number | null;
};

export default function OwnerAuditPage() {
  const [action, setAction] = useState('');
  const [applied, setApplied] = useState('');
  const [page, setPage] = useState(0);
  const size = 25;
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (applied) params.set('action', applied);
  const { data, loading, error, reload } = useOwnerData<Page<AuditRow>>(`/audit-log?${params}`);

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Audit log</h1>
          <p className="oc-sub">Owner actions and sensitive security events across the platform.</p>
        </div>
      </header>

      <form className="oc-filters" onSubmit={(e) => { e.preventDefault(); setApplied(action); setPage(0); }}>
        <input className="oc-input" placeholder="Filter by action (e.g. LOGIN, PLAN)" value={action} onChange={(e) => setAction(e.target.value)} aria-label="Filter audit actions" />
        <button type="submit" className="oc-btn oc-btn-primary">Filter</button>
      </form>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap">
            <table className="oc-table">
              <thead><tr><th>Time</th><th>Actor</th><th>Action</th><th>Entity</th><th>Tenant</th></tr></thead>
              <tbody>
                {data.items.map((a) => (
                  <tr key={a.id}>
                    <td>{fmtDateTime(a.ts)}</td>
                    <td>{a.actorUsername ?? 'system'}{a.actorRole ? <span className="oc-muted"> · {a.actorRole}</span> : null}</td>
                    <td><code>{a.action}</code></td>
                    <td>{a.entityType}{a.entityId ? ` #${a.entityId}` : ''}</td>
                    <td>{a.tenantId ?? '—'}</td>
                  </tr>
                ))}
                {data.items.length === 0 && <tr><td colSpan={5} className="oc-muted">No audit events match.</td></tr>}
              </tbody>
            </table>
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}
    </div>
  );
}
