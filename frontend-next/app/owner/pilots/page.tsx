'use client';

import React, { useMemo, useState } from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, OwnerEmptyState, LastUpdatedBar, fmtDate } from '@/components/owner/ownerUi';
import { OwnerDeleteModal, type DeleteTarget } from '@/components/owner/OwnerDeleteModal';
import { useI18n } from '@/lib/i18n';

type Pilot = { tenantId: number; institutionName: string; slug: string; planKey: string; startedAt: string; daysLeft: number };

export default function OwnerPilotsPage() {
  const { t } = useI18n();
  const { data, loading, error, reload, lastUpdated } = useOwnerData<Pilot[]>('/pilots');
  const [q, setQ] = useState('');
  const [sortAsc, setSortAsc] = useState(true);
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget | null>(null);

  const rows = useMemo(() => {
    const list = (data ?? []).filter((p) =>
      !q.trim() || p.institutionName.toLowerCase().includes(q.toLowerCase()) || p.slug.toLowerCase().includes(q.toLowerCase())
    );
    return [...list].sort((a, b) => (a.daysLeft - b.daysLeft) * (sortAsc ? 1 : -1));
  }, [data, q, sortAsc]);

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavPilots')}</h1>
          <p className="oc-sub">{t('ocPilotsSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={reload} />
      </header>

      {data && data.length > 0 && (
        <div className="oc-filters">
          <input className="oc-input" placeholder={t('ocSearchPh')} value={q} onChange={(e) => setQ(e.target.value)} aria-label={t('ocSearchAria')} />
        </div>
      )}

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        data.length === 0 ? (
          <OwnerEmptyState kind="pilots" />
        ) : (
          <div className="oc-table-wrap">
            <table className="oc-table oc-table-sticky">
              <thead>
                <tr>
                  <th>{t('ocThInstitution')}</th>
                  <th>{t('ocThPlan')}</th>
                  <th>{t('ocThStarted')}</th>
                  <th aria-sort={sortAsc ? 'ascending' : 'descending'}>
                    <button type="button" className="oc-th-sort" onClick={() => setSortAsc((v) => !v)}>
                      {t('ocThDaysLeft')} {sortAsc ? '↑' : '↓'}
                    </button>
                  </th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {rows.map((p) => (
                  <tr key={p.tenantId}>
                    <td><strong>{p.institutionName}</strong><br /><span className="oc-muted">{p.slug}</span></td>
                    <td>{p.planKey}</td>
                    <td>{fmtDate(p.startedAt)}</td>
                    <td>
                      <span className={`oc-chip ${p.daysLeft <= 3 ? 'oc-chip-warn' : 'oc-chip-ok'}`}>
                        {p.daysLeft <= 3 ? `${t('ocExpiringSoon')} · ` : ''}
                        {t(p.daysLeft === 1 ? 'ocDayCount' : 'ocDaysCount', { count: p.daysLeft })}
                      </span>
                    </td>
                    <td className="oc-row-actions">
                      <Link href={`/owner/institutions/${p.tenantId}`} className="oc-link">{t('ocDetail')}</Link>
                      <button
                        type="button"
                        className="oc-btn oc-btn-sm oc-btn-danger-outline"
                        onClick={() => setDeleteTarget({ entityType: 'PILOT', entityId: p.tenantId })}
                      >
                        {t('ocDelete')}
                      </button>
                    </td>
                  </tr>
                ))}
                {rows.length === 0 && <tr><td colSpan={5} className="oc-muted">{t('ocNoPilotsRunning')}</td></tr>}
              </tbody>
            </table>
          </div>
        )
      )}

      <OwnerDeleteModal target={deleteTarget} onClose={() => setDeleteTarget(null)} onDeleted={reload} />
    </div>
  );
}
