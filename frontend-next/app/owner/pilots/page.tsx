'use client';

import React from 'react';
import { useOwnerData, OwnerError, OwnerLoading, fmtDate } from '@/components/owner/ownerUi';
import { useI18n } from '@/lib/i18n';

type Pilot = { tenantId: number; institutionName: string; slug: string; planKey: string; startedAt: string; daysLeft: number };

export default function OwnerPilotsPage() {
  const { t } = useI18n();
  const { data, loading, error, reload } = useOwnerData<Pilot[]>('/pilots');

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">{t('ocPlatformConsole')}</span>
          <h1>{t('ocNavPilots')}</h1>
          <p className="oc-sub">{t('ocPilotsSub')}</p>
        </div>
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <div className="oc-table-wrap">
          <table className="oc-table">
            <thead><tr><th>{t('ocThInstitution')}</th><th>{t('ocThPlan')}</th><th>{t('ocThStarted')}</th><th>{t('ocThDaysLeft')}</th></tr></thead>
            <tbody>
              {data.map((p) => (
                <tr key={p.tenantId}>
                  <td><strong>{p.institutionName}</strong><br /><span className="oc-muted">{p.slug}</span></td>
                  <td>{p.planKey}</td>
                  <td>{fmtDate(p.startedAt)}</td>
                  <td><span className={`oc-chip ${p.daysLeft <= 3 ? 'oc-chip-warn' : 'oc-chip-ok'}`}>{t(p.daysLeft === 1 ? 'ocDayCount' : 'ocDaysCount', { count: p.daysLeft })}</span></td>
                </tr>
              ))}
              {data.length === 0 && <tr><td colSpan={4} className="oc-muted">{t('ocNoPilotsRunning')}</td></tr>}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
