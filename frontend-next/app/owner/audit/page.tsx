'use client';

import React, { useState } from 'react';
import { useOwnerData, OwnerError, OwnerLoading, LastUpdatedBar, Pager, fmtDateTime, type Page } from '@/components/owner/ownerUi';
import { useI18n } from '@/lib/i18n';

type AuditRow = {
  id: number; actorUserId: number | null; actorUsername: string | null; actorRole: string | null;
  action: string; entityType: string; entityId: number | null; ts: string; tenantId: number | null;
};

export default function OwnerAuditPage() {
  const { t } = useI18n();
  const [action, setAction] = useState('');
  const [applied, setApplied] = useState('');
  const [page, setPage] = useState(0);
  const size = 25;
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (applied) params.set('action', applied);
  const { data, loading, error, reload, lastUpdated } = useOwnerData<Page<AuditRow>>(`/audit-log?${params}`);

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavAudit')}</h1>
          <p className="oc-sub">{t('ocAuditSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={reload} />
      </header>

      <form className="oc-filters" onSubmit={(e) => { e.preventDefault(); setApplied(action); setPage(0); }}>
        <input className="oc-input" placeholder={t('ocAuditFilterPh')} value={action} onChange={(e) => setAction(e.target.value)} aria-label={t('ocAuditFilterAria')} />
        <button type="submit" className="oc-btn oc-btn-primary">{t('ocFilter')}</button>
      </form>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap">
            <table className="oc-table">
              <thead><tr><th>{t('ocThTime')}</th><th>{t('ocThActor')}</th><th>{t('ocThAction')}</th><th>{t('ocThEntity')}</th><th>{t('ocThTenant')}</th></tr></thead>
              <tbody>
                {data.items.map((a) => (
                  <tr key={a.id}>
                    <td>{fmtDateTime(a.ts)}</td>
                    <td>{a.actorUsername ?? t('ocSystem')}</td>
                    <td><code>{a.action}</code></td>
                    <td>{a.entityType}{a.entityId ? ` #${a.entityId}` : ''}</td>
                    <td>{a.tenantId ?? '—'}</td>
                  </tr>
                ))}
                {data.items.length === 0 && <tr><td colSpan={5} className="oc-muted">{t('ocNoAudit')}</td></tr>}
              </tbody>
            </table>
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}
    </div>
  );
}
