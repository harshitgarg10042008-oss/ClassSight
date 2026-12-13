'use client';

import React, { FormEvent, useEffect, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { api, type AuditLogPage, type AuditLogRecord } from '@/lib/api';

export default function AuditLogPage() {
  const [page, setPage] = useState<AuditLogPage | null>(null);
  const [action, setAction] = useState('');
  const [entityType, setEntityType] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [pageIndex, setPageIndex] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  async function load(index = pageIndex) {
    setLoading(true);
    setError('');
    try {
      setPage(await api.getAdminAuditLog({
        action, entityType,
        from: from ? `${from}T00:00:00` : undefined,
        to: to ? `${to}T23:59:59` : undefined,
        page: index, size: 25,
      }));
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not load the audit log.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { void load(0); }, []);

  async function downloadExport(format: 'csv' | 'json') {
    setError('');
    try {
      const params = new URLSearchParams({ format });
      if (action.trim()) params.set('action', action.trim());
      if (entityType.trim()) params.set('entityType', entityType.trim());
      if (from) params.set('from', `${from}T00:00:00`);
      if (to) params.set('to', `${to}T23:59:59`);
      const res = await api.rawFetch(`/admin/audit-log/export?${params.toString()}`);
      if (!res.ok) {
        const text = await res.text();
        throw new Error(text || `Export failed (${res.status})`);
      }
      const blob = await res.blob();
      const disposition = res.headers.get('Content-Disposition') || '';
      const match = /filename="?([^";]+)"?/.exec(disposition);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = match?.[1] || `audit-log.${format}`;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Audit export failed.');
    }
  }

  function applyFilters(event: FormEvent) {
    event.preventDefault();
    setPageIndex(0);
    void load(0);
  }

  return (
    <PageLayout title="Audit log" crumbs={[
      { label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Audit log' },
    ]}>
      <div className="section-card">
        <p>Tenant-scoped records of administrative and security-sensitive changes. Request summaries omit credentials and personal request data.</p>
        <form onSubmit={applyFilters} style={{ display: 'flex', flexWrap: 'wrap', gap: 12, margin: '18px 0' }}>
          <label>Action
            <input aria-label="Filter by action" className="cs-input" value={action} onChange={(event) => setAction(event.target.value)} />
          </label>
          <label>Entity type
            <input aria-label="Filter by entity type" className="cs-input" value={entityType} onChange={(event) => setEntityType(event.target.value)} />
          </label>
          <label>From
            <input aria-label="From date" className="cs-input" type="date" value={from} onChange={(event) => setFrom(event.target.value)} />
          </label>
          <label>To
            <input aria-label="To date" className="cs-input" type="date" value={to} onChange={(event) => setTo(event.target.value)} />
          </label>
          <button type="submit" className="button-primary cs-button" disabled={loading}>Apply filters</button>
          <button type="button" className="button-secondary cs-button" onClick={() => downloadExport('csv')}>Export CSV</button>
          <button type="button" className="button-secondary cs-button" onClick={() => downloadExport('json')}>Export JSON</button>
        </form>
        <p className="hint">Audit export is an Advanced plan feature and includes up to 10,000 matching events.</p>

        {error && <div role="alert" className="alert alert-error">{error}</div>}
        {loading && <p role="status">Loading audit events…</p>}
        {!loading && page && (
          <>
            <div style={{ overflowX: 'auto' }}>
              <table style={{ width: '100%', borderCollapse: 'collapse' }}>
                <thead><tr>
                  <th scope="col">Time</th><th scope="col">Action</th><th scope="col">Entity</th>
                  <th scope="col">Actor</th><th scope="col">Summary</th>
                </tr></thead>
                <tbody>
                  {page.content.map((record: AuditLogRecord) => (
                    <tr key={record.id}>
                      <td>{new Date(record.ts).toLocaleString()}</td>
                      <td>{record.action}</td>
                      <td>{record.entityType}{record.entityId == null ? '' : ` #${record.entityId}`}</td>
                      <td>{record.actorUserId ?? 'System'}</td>
                      <td><code>{JSON.stringify(record.summary)}</code></td>
                    </tr>
                  ))}
                  {page.content.length === 0 && <tr><td colSpan={5}>No audit events match these filters.</td></tr>}
                </tbody>
              </table>
            </div>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginTop: 16 }}>
              <span>{page.totalElements.toLocaleString()} events · page {page.number + 1} of {Math.max(page.totalPages, 1)}</span>
              <div style={{ display: 'flex', gap: 8 }}>
                <button type="button" className="button-secondary cs-button" disabled={loading || page.number <= 0}
                  onClick={() => { const next = page.number - 1; setPageIndex(next); void load(next); }}>Previous</button>
                <button type="button" className="button-secondary cs-button" disabled={loading || page.number + 1 >= page.totalPages}
                  onClick={() => { const next = page.number + 1; setPageIndex(next); void load(next); }}>Next</button>
              </div>
            </div>
          </>
        )}
      </div>
    </PageLayout>
  );
}
